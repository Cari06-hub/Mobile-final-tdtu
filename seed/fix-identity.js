/**
 * fix-identity.js — Xử lý khách hàng tạo TRƯỚC khi có chống trùng CCCD / SĐT / email.
 *
 * Cách dùng (trong thư mục seed/, cần serviceAccountKey.json như seed.js):
 *   node fix-identity.js                 → CHỈ ĐỌC: liệt kê khách trùng + chỉ mục còn thiếu
 *   node fix-identity.js --backfill      → tạo cccdIndex/phoneIndex cho giá trị KHÔNG trùng,
 *                                          chuẩn hóa users.email về chữ thường
 *   node fix-identity.js --delete <uid>  → xóa hẳn 1 khách thử nghiệm (Auth + users + accounts +
 *                                          accountDirectory + kyc + profileRequests + chỉ mục).
 *                                          Từ chối nếu còn tài khoản có số dư > 0, trừ khi thêm --force.
 *
 * Quy trình khuyến nghị: chạy báo cáo → với mỗi nhóm trùng, giữ 1 khách (dòng "GIỮ"), xóa hoặc
 * sửa SĐT các khách còn lại → chạy lại báo cáo cho tới khi hết trùng → chạy --backfill.
 */

const admin = require("firebase-admin");
const serviceAccount = require("./serviceAccountKey.json");

admin.initializeApp({ credential: admin.credential.cert(serviceAccount) });
const auth = admin.auth();
const db = admin.firestore();

const args = process.argv.slice(2);
const has = (f) => args.includes(f);

function fmtDate(ts) {
  if (!ts || typeof ts.toDate !== "function") return "?";
  return ts.toDate().toISOString().slice(0, 16).replace("T", " ");
}

async function loadCustomers() {
  const snap = await db.collection("users").where("role", "==", "customer").get();
  const accSnap = await db.collection("accounts").get();
  const accByOwner = {};
  accSnap.forEach((d) => {
    const a = d.data();
    (accByOwner[a.ownerId] = accByOwner[a.ownerId] || []).push({ id: d.id, ...a });
  });
  return snap.docs.map((d) => {
    const u = d.data();
    const accs = accByOwner[d.id] || [];
    return {
      uid: d.id,
      fullName: u.fullName || "",
      email: (u.email || "").trim(),
      phone: (u.phone || "").trim(),
      cccd: (u.cccd || "").trim(),
      kycStatus: u.kycStatus || "",
      createdAt: u.createdAt,
      accounts: accs,
      balance: accs.reduce((s, a) => s + (Number(a.balance) || 0), 0),
    };
  });
}

/** Giữ khách VERIFIED trước, sau đó khách tạo sớm nhất. */
function pickKeeper(list) {
  return [...list].sort((a, b) => {
    const va = a.kycStatus === "VERIFIED" ? 0 : 1;
    const vb = b.kycStatus === "VERIFIED" ? 0 : 1;
    if (va !== vb) return va - vb;
    const ta = a.createdAt && a.createdAt.toMillis ? a.createdAt.toMillis() : Infinity;
    const tb = b.createdAt && b.createdAt.toMillis ? b.createdAt.toMillis() : Infinity;
    return ta - tb;
  })[0];
}

function groupDuplicates(customers, key, normalize = (v) => v) {
  const groups = {};
  for (const c of customers) {
    const v = normalize(c[key]);
    if (!v) continue;
    (groups[v] = groups[v] || []).push(c);
  }
  return Object.entries(groups).filter(([, list]) => list.length > 1);
}

async function report() {
  const customers = await loadCustomers();
  console.log(`\nTổng số khách hàng: ${customers.length}`);
  let dupCount = 0;

  const checks = [
    ["cccd", "CCCD", (v) => v],
    ["phone", "SĐT", (v) => v],
    ["email", "Email", (v) => v.toLowerCase()],
  ];
  for (const [key, label, norm] of checks) {
    const dups = groupDuplicates(customers, key, norm);
    if (dups.length === 0) {
      console.log(`\n✅ Không có ${label} trùng.`);
      continue;
    }
    console.log(`\n⚠️  ${label} trùng: ${dups.length} nhóm`);
    for (const [value, list] of dups) {
      dupCount++;
      const keep = pickKeeper(list);
      console.log(`\n  ${label} = ${value}`);
      for (const c of list) {
        const tag = c.uid === keep.uid ? "GIỮ " : "XỬ LÝ";
        console.log(
          `   [${tag}] uid=${c.uid} | ${c.fullName} | ${c.email} | KYC=${c.kycStatus}` +
            ` | tạo ${fmtDate(c.createdAt)} | ${c.accounts.length} TK, số dư ${c.balance.toLocaleString("vi-VN")}đ`
        );
      }
    }
  }

  // Chỉ mục còn thiếu
  let missing = 0;
  for (const c of customers) {
    for (const [col, v] of [["cccdIndex", c.cccd], ["phoneIndex", c.phone]]) {
      if (!v) continue;
      const idx = await db.collection(col).doc(v).get();
      if (!idx.exists) missing++;
    }
  }
  console.log(`\nChỉ mục còn thiếu: ${missing}`);
  console.log(
    dupCount > 0
      ? "\n➡️  Xử lý các dòng [XỬ LÝ]: xóa bằng  node fix-identity.js --delete <uid>" +
          "\n    hoặc (nếu chỉ trùng SĐT) đăng nhập officer → Sửa thông tin → đổi SĐT." +
          "\n    Hết trùng thì chạy:  node fix-identity.js --backfill"
      : missing > 0
      ? "\n➡️  Không còn trùng. Chạy:  node fix-identity.js --backfill"
      : "\n🎉 Dữ liệu đã sạch."
  );
}

async function backfill() {
  const customers = await loadCustomers();
  let created = 0, skipped = 0, emails = 0;
  for (const [key, col] of [["cccd", "cccdIndex"], ["phone", "phoneIndex"]]) {
    const owners = {};
    for (const c of customers) if (c[key]) (owners[c[key]] = owners[c[key]] || []).push(c);
    for (const [value, list] of Object.entries(owners)) {
      if (list.length > 1) {
        console.log(`  ⏭️  Bỏ qua ${col}/${value}: còn ${list.length} khách trùng, xử lý trước.`);
        skipped++;
        continue;
      }
      const ref = db.collection(col).doc(value);
      const cur = await ref.get();
      if (cur.exists) {
        if (cur.data().uid !== list[0].uid) {
          console.log(`  ⚠️  ${col}/${value} đang trỏ uid khác (${cur.data().uid}), giữ nguyên.`);
          skipped++;
        }
        continue;
      }
      await ref.set({ uid: list[0].uid, createdAt: admin.firestore.FieldValue.serverTimestamp() });
      created++;
    }
  }
  for (const c of customers) {
    const lower = c.email.toLowerCase();
    if (c.email && c.email !== lower) {
      await db.collection("users").doc(c.uid).update({ email: lower });
      emails++;
    }
  }
  console.log(`\n✅ Tạo ${created} chỉ mục, bỏ qua ${skipped}, chuẩn hóa ${emails} email.`);
}

async function deleteCustomer(uid) {
  const userRef = db.collection("users").doc(uid);
  const user = await userRef.get();
  if (!user.exists) throw new Error(`Không có users/${uid}`);
  const u = user.data();
  if (u.role !== "customer") throw new Error("Chỉ xóa được khách hàng (role = customer).");

  const accs = await db.collection("accounts").where("ownerId", "==", uid).get();
  const balance = accs.docs.reduce((s, d) => s + (Number(d.data().balance) || 0), 0);
  if (balance > 0 && !has("--force")) {
    throw new Error(
      `Khách còn số dư ${balance.toLocaleString("vi-VN")}đ trên ${accs.size} tài khoản. ` +
        "Thêm --force nếu chắc chắn đây là dữ liệu thử nghiệm."
    );
  }

  const batch = db.batch();
  for (const d of accs.docs) {
    batch.delete(d.ref);
    const num = d.data().accountNumber;
    if (num) batch.delete(db.collection("accountDirectory").doc(String(num)));
  }
  const reqs = await db.collection("profileRequests").where("uid", "==", uid).get();
  reqs.forEach((d) => batch.delete(d.ref));
  batch.delete(db.collection("kyc").doc(uid));
  for (const [col, v] of [["cccdIndex", u.cccd], ["phoneIndex", u.phone]]) {
    if (!v) continue;
    const idx = await db.collection(col).doc(String(v).trim()).get();
    if (idx.exists && idx.data().uid === uid) batch.delete(idx.ref);
  }
  batch.delete(userRef);
  await batch.commit();

  try {
    await auth.deleteUser(uid);
  } catch (e) {
    if (e.code !== "auth/user-not-found") throw e;
  }
  console.log(
    `🗑️  Đã xóa ${u.fullName} (${u.email}): ${accs.size} tài khoản, ${reqs.size} yêu cầu hồ sơ, tài khoản đăng nhập.` +
      "\n    (Lịch sử transactions được giữ lại để đối soát.)"
  );
}

(async () => {
  try {
    if (has("--delete")) {
      const uid = args[args.indexOf("--delete") + 1];
      if (!uid || uid.startsWith("--")) throw new Error("Thiếu uid: node fix-identity.js --delete <uid>");
      await deleteCustomer(uid);
    } else if (has("--backfill")) {
      await backfill();
    } else {
      await report();
    }
    process.exit(0);
  } catch (e) {
    console.error("❌", e.message);
    process.exit(1);
  }
})();

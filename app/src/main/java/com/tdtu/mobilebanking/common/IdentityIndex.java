package com.tdtu.mobilebanking.common;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Chống trùng định danh khách hàng theo nghiệp vụ ngân hàng: 1 CCCD = 1 khách (CIF), 1 SĐT = 1 khách,
 * 1 email = 1 khách (email đăng nhập do Firebase Auth đảm bảo).
 *
 * Hai lớp bảo vệ:
 *  1. {@link #checkAvailable}: kiểm tra trước để báo lỗi dễ hiểu (đọc chỉ mục + truy vấn users cho dữ liệu cũ).
 *  2. Collection {@code cccdIndex/{cccd}} và {@code phoneIndex/{phone}} được ghi CÙNG batch với hồ sơ.
 *     Security Rules chỉ cho tạo mới, không cho ghi đè -> nếu 2 máy tạo cùng lúc thì batch sau bị từ chối.
 */
public final class IdentityIndex {

    public static final String CCCD_INDEX = "cccdIndex";
    public static final String PHONE_INDEX = "phoneIndex";
    /** Field mảng trong users/{uid}: các email cũ trước khi officer duyệt đổi email. */
    public static final String PREVIOUS_EMAILS = "previousEmails";

    public static final String MSG_CCCD_TAKEN = "CCCD này đã được đăng ký cho một khách hàng khác.";
    public static final String MSG_PHONE_TAKEN = "Số điện thoại này đã được khách hàng khác sử dụng.";
    public static final String MSG_EMAIL_TAKEN = "Email này đã được khách hàng khác sử dụng.";

    public interface CheckCallback {
        /** @param error null nếu hợp lệ, ngược lại là thông báo lỗi tiếng Việt. */
        void onResult(@Nullable String error);
    }

    private IdentityIndex() {}

    public static String normalizeEmail(@Nullable String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * @param cccd          null/rỗng = không kiểm tra
     * @param phone         null/rỗng = không kiểm tra
     * @param email         null/rỗng = không kiểm tra (chỉ kiểm tra khi canQueryUsers)
     * @param selfUid       uid của chính khách đang sửa (bỏ qua bản ghi của chính mình), null khi tạo mới
     * @param canQueryUsers true khi người gọi là officer (được truy vấn users, phát hiện cả dữ liệu cũ chưa có chỉ mục)
     */
    public static void checkAvailable(@NonNull FirebaseFirestore db,
                                      @Nullable String cccd, @Nullable String phone, @Nullable String email,
                                      @Nullable String selfUid, boolean canQueryUsers,
                                      @NonNull CheckCallback cb) {
        final String c = cccd == null ? "" : cccd.trim();
        final String p = phone == null ? "" : phone.trim();
        final String e = normalizeEmail(email);

        List<Task<?>> tasks = new ArrayList<>();
        Task<DocumentSnapshot> cccdIdx = c.isEmpty() ? null : db.collection(CCCD_INDEX).document(c).get();
        Task<DocumentSnapshot> phoneIdx = p.isEmpty() ? null : db.collection(PHONE_INDEX).document(p).get();
        Task<QuerySnapshot> cccdQ = null, phoneQ = null, emailQ = null, oldEmailQ = null;
        if (canQueryUsers) {
            if (!c.isEmpty()) cccdQ = db.collection("users").whereEqualTo("cccd", c).limit(2).get();
            if (!p.isEmpty()) phoneQ = db.collection("users").whereEqualTo("phone", p).limit(2).get();
            if (!e.isEmpty()) {
                emailQ = db.collection("users").whereEqualTo("email", e).limit(2).get();
                // Email cũ của khách đã đổi email vẫn có thể là email đăng nhập (Auth chỉ đổi
                // khi khách bấm link xác minh) nên cũng coi là đã có người dùng.
                oldEmailQ = db.collection("users").whereArrayContains(PREVIOUS_EMAILS, e).limit(2).get();
            }
        }
        for (Task<?> t : new Task<?>[]{cccdIdx, phoneIdx, cccdQ, phoneQ, emailQ, oldEmailQ}) {
            if (t != null) tasks.add(t);
        }
        if (tasks.isEmpty()) {
            cb.onResult(null);
            return;
        }

        final Task<QuerySnapshot> fCccdQ = cccdQ, fPhoneQ = phoneQ, fEmailQ = emailQ, fOldEmailQ = oldEmailQ;
        Tasks.whenAllComplete(tasks).addOnCompleteListener(all -> {
            for (Task<?> t : tasks) {
                if (!t.isSuccessful()) {
                    cb.onResult("Không kiểm tra được thông tin trùng lặp. Vui lòng kiểm tra mạng và thử lại.");
                    return;
                }
            }
            if (takenByOther(cccdIdx, selfUid) || queryTaken(fCccdQ, selfUid)) {
                cb.onResult(MSG_CCCD_TAKEN);
            } else if (takenByOther(phoneIdx, selfUid) || queryTaken(fPhoneQ, selfUid)) {
                cb.onResult(MSG_PHONE_TAKEN);
            } else if (queryTaken(fEmailQ, selfUid) || queryTaken(fOldEmailQ, selfUid)) {
                cb.onResult(MSG_EMAIL_TAKEN);
            } else {
                cb.onResult(null);
            }
        });
    }

    private static boolean takenByOther(@Nullable Task<DocumentSnapshot> idx, @Nullable String selfUid) {
        if (idx == null || idx.getResult() == null || !idx.getResult().exists()) return false;
        String owner = idx.getResult().getString("uid");
        return owner == null || !owner.equals(selfUid);
    }

    private static boolean queryTaken(@Nullable Task<QuerySnapshot> q, @Nullable String selfUid) {
        if (q == null || q.getResult() == null) return false;
        for (DocumentSnapshot d : q.getResult().getDocuments()) {
            if (!d.getId().equals(selfUid)) return true;
        }
        return false;
    }

    /** Ghi chỉ mục cho khách mới (cùng batch với users/{uid}). */
    public static void putIndexes(@NonNull FirebaseFirestore db, @NonNull WriteBatch batch,
                                  @NonNull String uid, @NonNull String cccd, @NonNull String phone) {
        batch.set(db.collection(CCCD_INDEX).document(cccd.trim()), entry(uid));
        batch.set(db.collection(PHONE_INDEX).document(phone.trim()), entry(uid));
    }

    /**
     * Đổi chỉ mục khi CCCD/SĐT thay đổi: xóa chỉ mục cũ, tạo chỉ mục mới (cùng batch với update users).
     * Không làm gì nếu giá trị không đổi.
     */
    public static void swap(@NonNull FirebaseFirestore db, @NonNull WriteBatch batch, @NonNull String collection,
                            @NonNull String uid, @Nullable String oldValue, @NonNull String newValue) {
        String o = oldValue == null ? "" : oldValue.trim();
        String n = newValue.trim();
        if (o.equals(n)) return;
        if (!o.isEmpty()) batch.delete(db.collection(collection).document(o));
        batch.set(db.collection(collection).document(n), entry(uid));
    }

    /** Lỗi batch do Rules từ chối (thường vì vừa có người khác đăng ký cùng CCCD/SĐT). */
    public static String friendlyWriteError(@NonNull Exception e) {
        if (e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return "CCCD hoặc số điện thoại đã được đăng ký cho khách hàng khác (hoặc thông tin định danh đã bị khóa sau eKYC).";
        }
        return "Lỗi lưu dữ liệu: " + e.getMessage();
    }

    private static Map<String, Object> entry(String uid) {
        Map<String, Object> m = new HashMap<>();
        m.put("uid", uid);
        m.put("createdAt", FieldValue.serverTimestamp());
        return m;
    }
}

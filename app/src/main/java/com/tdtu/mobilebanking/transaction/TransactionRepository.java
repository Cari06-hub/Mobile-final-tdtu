package com.tdtu.mobilebanking.transaction;

import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.Source;
import com.tdtu.mobilebanking.common.ErrorCodes;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Engine kiểm tra và ghi giao dịch nguyên tử vào Firestore đúng theo firestore.rules.
 * Hỗ trợ đầy đủ chuyển nội bộ, rút tiền, nạp VNPay, mở/gửi tiết kiệm, trả kỳ mortgage,
 * thanh toán hóa đơn, nạp ĐT, checkout và chuyển liên ngân hàng.
 */
public class TransactionRepository {

    public interface Result<T> {
        void onSuccess(T data);
        void onError(String code, String message);
    }

    public static final String BILL_ALREADY_PAID = "BILL_ALREADY_PAID";
    private static final long DEFAULT_HIGH_VALUE_THRESHOLD = 10_000_000L;
    private static final long VNPAY_MAX_DEPOSIT = 50_000_000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /** Kiểm tra hợp lệ trước khi qua eKYC/OTP; thành công trả về ngưỡng giao dịch lớn. */
    public void precheck(TxRequest req, Result<Long> cb) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            cb.onError("UNAUTHENTICATED", "Phiên đăng nhập đã hết hạn.");
            return;
        }
        if (req.amount <= 0) {
            cb.onError("INVALID_AMOUNT", "Số tiền phải lớn hơn 0.");
            return;
        }
        if (req.type == TxType.DEPOSIT_GATEWAY && req.amount > VNPAY_MAX_DEPOSIT) {
            cb.onError(ErrorCodes.LIMIT_EXCEEDED, "Nạp qua VNPay tối đa 50.000.000 ₫ mỗi lần.");
            return;
        }
        if (req.fromAccountId == null && req.toAccountId == null) {
            cb.onError(ErrorCodes.INVALID_TARGET, "Giao dịch thiếu thông tin tài khoản.");
            return;
        }
        if (req.fromAccountId != null && req.fromAccountId.equals(req.toAccountId)) {
            cb.onError(ErrorCodes.INVALID_TARGET, "Không thể giao dịch với chính tài khoản nguồn.");
            return;
        }

        Task<DocumentSnapshot> userTask = db.collection("users").document(uid).get(Source.SERVER);
        Task<DocumentSnapshot> cfgTask = db.collection("config").document("limits").get();
        Tasks.whenAllSuccess(userTask, cfgTask).addOnSuccessListener(list -> {
            DocumentSnapshot user = (DocumentSnapshot) list.get(0);
            DocumentSnapshot cfg = (DocumentSnapshot) list.get(1);
            boolean isOfficer = "officer".equals(user.getString("role"));
            if (!isOfficer && !"VERIFIED".equals(user.getString("kycStatus"))) {
                cb.onError(ErrorCodes.KYC_REQUIRED, "Bạn cần hoàn tất xác thực eKYC trước khi giao dịch.");
                return;
            }
            // Officer không có dữ liệu khuôn mặt -> bỏ qua xác thực khuôn mặt
            if (isOfficer) {
                cb.onSuccess(Long.MAX_VALUE);
                return;
            }
            Long th = cfg.exists() ? cfg.getLong("highValueThreshold") : null;
            long threshold = th != null && th > 0 ? th : DEFAULT_HIGH_VALUE_THRESHOLD;

            if (req.fromAccountId == null) {
                cb.onSuccess(threshold);
                return;
            }
            checkSourceAccount(uid, req, threshold, cb);
        }).addOnFailureListener(e ->
                cb.onError(ErrorCodes.NETWORK_ERROR, "Không tải được cấu hình giao dịch: " + e.getMessage()));
    }

    private void checkSourceAccount(String uid, TxRequest req, long threshold, Result<Long> cb) {
        db.collection("accounts").document(req.fromAccountId).get(Source.SERVER)
                .addOnSuccessListener(acc -> {
                    if (!acc.exists() || !uid.equals(acc.getString("ownerId"))) {
                        cb.onError(ErrorCodes.PERMISSION_DENIED, "Tài khoản nguồn không hợp lệ.");
                        return;
                    }
                    if (!"ACTIVE".equals(acc.getString("status"))) {
                        cb.onError(ErrorCodes.PERMISSION_DENIED, "Tài khoản nguồn đang bị khóa.");
                        return;
                    }
                    long balance = FirestoreUtils.getLong(acc, "balance");
                    if (balance < req.amount) {
                        cb.onError(ErrorCodes.INSUFFICIENT_FUNDS, "Số dư tài khoản nguồn không đủ.");
                        return;
                    }
                    String accType = FirestoreUtils.getString(acc, "type", "");
                    Long limit = acc.getLong("dailyLimit");
                    if (!"CHECKING".equals(accType) || limit == null) {
                        cb.onSuccess(threshold);
                        return;
                    }
                    if (limit <= 0) {
                        cb.onError(ErrorCodes.LIMIT_EXCEEDED, "Hạn mức giao dịch ngày đang là 0 ₫.");
                        return;
                    }
                    checkDailyLimit(uid, req, limit, threshold, cb);
                })
                .addOnFailureListener(e ->
                        cb.onError(ErrorCodes.NETWORK_ERROR, "Không đọc được tài khoản nguồn: " + e.getMessage()));
    }

    private void checkDailyLimit(String uid, TxRequest req, long limit, long threshold, Result<Long> cb) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);

        db.collection("transactions")
                .whereArrayContains("participants", uid)
                .whereGreaterThanOrEqualTo("createdAt", new Timestamp(cal.getTime()))
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(qs -> {
                    long spentToday = 0;
                    for (DocumentSnapshot d : qs) {
                        if (req.fromAccountId.equals(d.getString("fromAccountId"))) {
                            spentToday += FirestoreUtils.getLong(d, "amount");
                        }
                    }
                    if (spentToday + req.amount > limit) {
                        long remain = Math.max(0L, limit - spentToday);
                        cb.onError(ErrorCodes.LIMIT_EXCEEDED,
                                "Vượt hạn mức ngày. Hôm nay bạn còn " + MoneyFormatter.format(remain) + ".");
                    } else {
                        cb.onSuccess(threshold);
                    }
                })
                .addOnFailureListener(e ->
                        cb.onError(ErrorCodes.NETWORK_ERROR, "Không kiểm tra được hạn mức ngày: " + e.getMessage()));
    }

    /** Thực thi trừ/cộng số dư và tạo transactions/{idempotencyKey} trong một Firestore transaction. */
    public void commit(TxRequest req, Result<String> cb) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            cb.onError("UNAUTHENTICATED", "Phiên đăng nhập đã hết hạn.");
            return;
        }
        String txId = req.idempotencyKey;
        DocumentReference txRef = db.collection("transactions").document(txId);
        DocumentReference fromRef = req.fromAccountId == null
                ? null : db.collection("accounts").document(req.fromAccountId);

        boolean createNewSaving = req.type == TxType.SAVING_DEPOSIT && req.toAccountId == null;
        boolean isMortgagePayment = req.type == TxType.MORTGAGE_PAYMENT && req.toAccountId != null;

        DocumentReference newSavingRef = createNewSaving ? db.collection("accounts").document() : null;
        DocumentReference toRef = createNewSaving
                ? newSavingRef
                : (req.toAccountId == null ? null : db.collection("accounts").document(req.toAccountId));
        String effectiveToAccountId = toRef == null ? null : toRef.getId();

        db.runTransaction(t -> {
            // 1) Tất cả lệnh đọc phải đứng trước lệnh ghi trong Firestore transaction
            DocumentSnapshot fromSnap = fromRef != null ? t.get(fromRef) : null;
            DocumentSnapshot mortgageSnap = isMortgagePayment && toRef != null ? t.get(toRef) : null;
            // Hóa đơn đã thanh toán (ở máy khác hoặc bấm 2 lần) thì không trừ tiền lần nữa
            String billId = metaValue(req, "billId");
            if (req.type == TxType.BILL && billId != null && !billId.isEmpty()) {
                DocumentSnapshot bill = t.get(db.collection("bills").document(billId));
                if (!bill.exists() || !"UNPAID".equals(bill.getString("status"))) {
                    throw new FirebaseFirestoreException(BILL_ALREADY_PAID,
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                }
            }

            if (fromSnap != null) {
                Long bal = fromSnap.getLong("balance");
                if (bal == null || bal < req.amount) {
                    throw new FirebaseFirestoreException(ErrorCodes.INSUFFICIENT_FUNDS,
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                }
                Map<String, Object> debit = new HashMap<>();
                debit.put("balance", bal - req.amount);
                debit.put("lastTxId", txId);
                t.update(fromRef, debit);
            }

            if (createNewSaving) {
                t.set(newSavingRef, buildNewSavingDoc(req, uid, txId));
            } else if (isMortgagePayment && mortgageSnap != null) {
                long currentOutstanding = mortgageSnap.contains("outstanding")
                        ? FirestoreUtils.getLong(mortgageSnap, "outstanding")
                        : FirestoreUtils.getLong(mortgageSnap, "principal");
                long principalPart = parsePositiveLong(metaValue(req, "principalPart"), req.amount);
                long deduction = Math.min(currentOutstanding, principalPart);
                long newOutstanding = Math.max(0L, currentOutstanding - deduction);
                Map<String, Object> mortgageUpdate = new HashMap<>();
                mortgageUpdate.put("outstanding", newOutstanding);
                mortgageUpdate.put("lastTxId", txId);
                t.update(toRef, mortgageUpdate);
            } else if (toRef != null) {
                // Tài khoản người nhận (có thể thuộc khách khác) được cộng bằng increment mà không cần đọc
                Map<String, Object> credit = new HashMap<>();
                credit.put("balance", FieldValue.increment(req.amount));
                credit.put("lastTxId", txId);
                t.update(toRef, credit);
            }

            t.set(txRef, buildTxDoc(req, uid, effectiveToAccountId));
            return txId;
        }).addOnSuccessListener(id -> {
            markBillPaidIfAny(req, id);
            cb.onSuccess(id);
        }).addOnFailureListener(e -> mapCommitFailure(e, cb));
    }

    private void mapCommitFailure(Exception e, Result<String> cb) {
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException fe = (FirebaseFirestoreException) e;
            if (BILL_ALREADY_PAID.equals(fe.getMessage())) {
                cb.onError(BILL_ALREADY_PAID, "Hóa đơn này đã được thanh toán.");
                return;
            }
            if (ErrorCodes.INSUFFICIENT_FUNDS.equals(fe.getMessage())) {
                cb.onError(ErrorCodes.INSUFFICIENT_FUNDS, "Số dư không đủ để thực hiện giao dịch.");
                return;
            }
            if (fe.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                cb.onError(ErrorCodes.PERMISSION_DENIED,
                        "Giao dịch bị từ chối bởi quy tắc bảo mật (có thể trùng mã giao dịch hoặc sai điều kiện).");
                return;
            }
            if (fe.getCode() == FirebaseFirestoreException.Code.UNAVAILABLE) {
                cb.onError(ErrorCodes.NETWORK_ERROR, "Mất kết nối mạng, vui lòng thử lại.");
                return;
            }
        }
        cb.onError("UNKNOWN", "Không thực hiện được giao dịch: " + e.getMessage());
    }

    private Map<String, Object> buildNewSavingDoc(TxRequest req, String uid, String txId) {
        int termMonths = (int) parsePositiveLong(metaValue(req, "termMonths"), 0L);
        double lockedRate = 0d;
        try {
            String rStr = metaValue(req, "lockedRate");
            if (rStr != null) lockedRate = Double.parseDouble(rStr);
        } catch (NumberFormatException ignored) { }

        Map<String, Object> acc = new HashMap<>();
        acc.put("ownerId", uid);
        acc.put("accountNumber", generateAccountNumber());
        acc.put("type", "SAVING");
        acc.put("balance", req.amount);
        acc.put("principal", req.amount);
        acc.put("currency", "VND");
        acc.put("status", "ACTIVE");
        acc.put("lastTxId", txId);
        acc.put("productId", metaValue(req, "productId"));
        acc.put("termMonths", termMonths);
        acc.put("lockedRate", lockedRate);
        acc.put("openedAt", FieldValue.serverTimestamp());
        acc.put("createdAt", FieldValue.serverTimestamp());
        acc.put("dailyLimit", 0L);
        return acc;
    }

    private Map<String, Object> buildTxDoc(TxRequest req, String uid, @Nullable String toAccountId) {
        String toOwnerId = metaValue(req, "toOwnerId");
        List<String> participants = new ArrayList<>();
        participants.add(uid);
        if (toOwnerId != null && !toOwnerId.isEmpty() && !toOwnerId.equals(uid)) {
            participants.add(toOwnerId);
        }

        Map<String, Object> doc = new HashMap<>();
        doc.put("type", req.type.name());
        doc.put("fromAccountId", req.fromAccountId);
        doc.put("toAccountId", toAccountId);
        doc.put("amount", req.amount);
        doc.put("createdBy", uid);
        doc.put("participants", participants);
        doc.put("status", "SUCCESS");
        doc.put("note", metaValue(req, "note"));
        doc.put("meta", req.meta);
        doc.put("createdAt", FieldValue.serverTimestamp());
        return doc;
    }

    private void markBillPaidIfAny(TxRequest req, String txId) {
        String billId = metaValue(req, "billId");
        if (billId == null || billId.isEmpty()) return;
        Map<String, Object> paid = new HashMap<>();
        paid.put("status", "PAID");
        paid.put("paidTxId", txId);
        db.collection("bills").document(billId).update(paid);
    }

    public Query historyQuery(String uid, @Nullable Date from, @Nullable Date to) {
        Query q = db.collection("transactions").whereArrayContains("participants", uid);
        if (from != null) q = q.whereGreaterThanOrEqualTo("createdAt", new Timestamp(from));
        if (to != null) q = q.whereLessThan("createdAt", new Timestamp(to));
        return q.orderBy("createdAt", Query.Direction.DESCENDING).limit(100);
    }

    public void lookupDirectory(String accountNumber, Result<DocumentSnapshot> cb) {
        db.collection("accountDirectory").document(accountNumber).get(Source.SERVER)
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        cb.onError(ErrorCodes.INVALID_TARGET, "Không tìm thấy số tài khoản " + accountNumber + ".");
                        return;
                    }
                    cb.onSuccess(doc);
                })
                .addOnFailureListener(e -> cb.onError(ErrorCodes.NETWORK_ERROR, "Lỗi tra cứu: " + e.getMessage()));
    }

    @Nullable
    private static String metaValue(TxRequest req, String key) {
        return req.meta == null ? null : req.meta.get(key);
    }

    private static long parsePositiveLong(@Nullable String raw, long fallback) {
        if (raw == null) return fallback;
        try {
            long val = Long.parseLong(raw.trim());
            return val > 0 ? val : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String generateAccountNumber() {
        long suffix = 10_000_000L + RANDOM.nextInt(90_000_000);
        return String.format(Locale.US, "1000%08d", suffix);
    }
}

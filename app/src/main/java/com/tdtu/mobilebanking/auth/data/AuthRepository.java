package com.tdtu.mobilebanking.auth.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;
import com.tdtu.mobilebanking.common.IdentityIndex;
import com.tdtu.mobilebanking.common.model.User;

public class AuthRepository {
    private static AuthRepository instance;
    private final FirebaseAuth auth;
    private final FirebaseFirestore db;

    private AuthRepository() {
        this.auth = FirebaseAuth.getInstance();
        this.db = FirebaseFirestore.getInstance();
    }

    public static AuthRepository getInstance() {
        if (instance == null) {
            instance = new AuthRepository();
        }
        return instance;
    }

    public FirebaseUser getCurrentUser() {
        return auth.getCurrentUser();
    }

    public void login(String email, String password, Callback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    String uid = result.getUser().getUid();
                    fetchUserRole(uid, callback);
                })
                .addOnFailureListener(e -> callback.onError(toFriendlyMessage(e)));
    }

    /** Đổi lỗi Firebase (tiếng Anh, khó hiểu) thành thông báo tiếng Việt rõ ràng (AUTH-03). */
    public static String toFriendlyMessage(Exception e) {
        if (e instanceof FirebaseAuthInvalidCredentialsException
                || e instanceof FirebaseAuthInvalidUserException) {
            String code = ((FirebaseAuthException) e).getErrorCode();
            if ("ERROR_USER_DISABLED".equals(code)) return "Tài khoản đã bị khóa. Vui lòng liên hệ ngân hàng.";
            return "Email hoặc mật khẩu không đúng";
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return "Bạn đã nhập sai quá nhiều lần. Vui lòng thử lại sau ít phút.";
        }
        if (e instanceof FirebaseNetworkException) {
            return "Không có kết nối mạng. Vui lòng kiểm tra và thử lại.";
        }
        return "Đăng nhập thất bại. Vui lòng thử lại.";
    }

    private void fetchUserRole(String uid, Callback callback) {
        db.collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        User user = doc.toObject(User.class);
                        if (user != null) {
                            user.uid = uid;
                            syncLoginEmail(user);
                            callback.onSuccess(user);
                        } else {
                            auth.signOut();
                            callback.onError("Không tìm thấy hồ sơ người dùng");
                        }
                    } else {
                        auth.signOut();
                        callback.onError("Không tìm thấy hồ sơ người dùng");
                    }
                })
                .addOnFailureListener(e -> {
                    auth.signOut();
                    callback.onError(e instanceof FirebaseNetworkException
                            ? "Không có kết nối mạng. Vui lòng kiểm tra và thử lại."
                            : "Không tải được hồ sơ người dùng. Vui lòng thử lại.");
                });
    }

    public void register(String email, String password, User userInfo, Callback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser newUser = result.getUser();
                    String uid = newUser.getUid();
                    userInfo.uid = uid;
                    userInfo.role = "customer";
                    userInfo.kycStatus = "PENDING";
                    userInfo.email = IdentityIndex.normalizeEmail(email);
                    userInfo.phone = userInfo.phone == null ? "" : userInfo.phone.trim();
                    userInfo.cccd = userInfo.cccd == null ? "" : userInfo.cccd.trim();
                    // Email đã được Firebase Auth đảm bảo duy nhất; kiểm tra thêm CCCD + SĐT qua chỉ mục
                    IdentityIndex.checkAvailable(db, userInfo.cccd, userInfo.phone, null, uid, false, dupError -> {
                        if (dupError != null) {
                            rollbackRegister(newUser, dupError, callback);
                            return;
                        }
                        WriteBatch batch = db.batch();
                        batch.set(db.collection("users").document(uid), userInfo);
                        IdentityIndex.putIndexes(db, batch, uid, userInfo.cccd, userInfo.phone);
                        batch.commit()
                                .addOnSuccessListener(v -> callback.onSuccess(userInfo))
                                .addOnFailureListener(e ->
                                        rollbackRegister(newUser, IdentityIndex.friendlyWriteError(e), callback));
                    });
                })
                .addOnFailureListener(e -> callback.onError(e instanceof FirebaseAuthUserCollisionException
                        ? IdentityIndex.MSG_EMAIL_TAKEN : e.getMessage()));
    }

    /** Hồ sơ không hợp lệ (trùng CCCD/SĐT) → xóa luôn tài khoản đăng nhập vừa tạo để không để lại user "mồ côi". */
    private void rollbackRegister(FirebaseUser newUser, String message, Callback callback) {
        newUser.delete().addOnCompleteListener(t -> {
            auth.signOut();
            callback.onError(message);
        });
    }

    /**
     * Officer duyệt đổi email chỉ sửa được users.email (gói Spark không có Admin SDK để đổi email Auth của người khác).
     * Khi khách đăng nhập lại, nếu email hồ sơ khác email đăng nhập → gửi link xác minh tới email MỚI;
     * khách bấm link thì Firebase Auth mới đổi email đăng nhập. Trước đó OTP vẫn gửi về email cũ đã xác thực.
     */
    private void syncLoginEmail(User user) {
        FirebaseUser fu = auth.getCurrentUser();
        if (fu == null || !"customer".equals(user.role)) return;
        String profileEmail = IdentityIndex.normalizeEmail(user.email);
        String loginEmail = IdentityIndex.normalizeEmail(fu.getEmail());
        if (profileEmail.isEmpty() || profileEmail.equals(loginEmail)) return;
        fu.verifyBeforeUpdateEmail(profileEmail)
                .addOnFailureListener(e -> android.util.Log.w("AUTH", "Không gửi được link xác minh email mới", e));
    }

    public void sendPasswordResetEmail(String email, SimpleCallback callback) {
        auth.sendPasswordResetEmail(email)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void logout() {
        auth.signOut();
    }

    public interface Callback {
        void onSuccess(User user);
        void onError(String message);
    }

    public interface SimpleCallback {
        void onSuccess();
        void onError(String message);
    }
}

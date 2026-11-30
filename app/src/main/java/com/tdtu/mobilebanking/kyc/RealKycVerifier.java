package com.tdtu.mobilebanking.kyc;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.contract.KycVerifier;

/**
 * Mở màn xác thực khuôn mặt (nav_face_verify) và trả kết quả về màn gọi.
 * Mã lỗi: UNAUTHENTICATED, NETWORK, FACE_NOT_ENROLLED, CAMERA_DENIED, CANCELLED.
 */
public class RealKycVerifier implements KycVerifier {

    public static final String REQUEST_KEY = "face_verify_result";
    public static final String KEY_OK = "ok";
    public static final String KEY_ERROR = "error";

    @Override
    public void verify(Fragment caller, Callback<Boolean> callback) {
        if (caller == null || !caller.isAdded()) {
            callback.onError("UNAUTHENTICATED");
            return;
        }
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            callback.onError("UNAUTHENTICATED");
            return;
        }
        FirebaseFirestore.getInstance().collection("kyc").document(uid).get(Source.SERVER)
                .addOnSuccessListener(doc -> {
                    if (!caller.isAdded()) return;
                    if (FaceEmbeddingHelper.readEmbedding(doc) == null) {
                        callback.onError("FACE_NOT_ENROLLED");
                        return;
                    }
                    FragmentManager fm = caller.getParentFragmentManager();
                    fm.setFragmentResultListener(REQUEST_KEY, caller, (key, result) -> {
                        fm.clearFragmentResultListener(REQUEST_KEY);
                        String error = result.getString(KEY_ERROR);
                        if (result.getBoolean(KEY_OK)) {
                            callback.onResult(true);
                        } else if (error != null) {
                            callback.onError(error);
                        } else {
                            callback.onResult(false);
                        }
                    });
                    NavHostFragment.findNavController(caller).navigate(R.id.nav_face_verify);
                })
                .addOnFailureListener(e -> callback.onError("NETWORK"));
    }
}

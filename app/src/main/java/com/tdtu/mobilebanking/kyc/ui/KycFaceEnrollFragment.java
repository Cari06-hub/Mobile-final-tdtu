package com.tdtu.mobilebanking.kyc.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.BackNav;
import com.tdtu.mobilebanking.databinding.FragmentKycFaceBinding;
import com.tdtu.mobilebanking.kyc.FaceCaptureController;
import com.tdtu.mobilebanking.kyc.FaceEmbeddingHelper;

import java.util.HashMap;
import java.util.Map;

/**
 * Đăng ký khuôn mặt (A4 Part 1): dùng chung FaceCaptureController & FaceEmbeddingHelper với bước verify.
 * Officer hỗ trợ khách có thể truyền argument "customerUid".
 */
public class KycFaceEnrollFragment extends Fragment implements FaceCaptureController.Listener {

    private FragmentKycFaceBinding b;
    private FaceCaptureController controller;
    private String targetUid;
    private boolean officerMode;

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else onStatus("Cần quyền camera để đăng ký khuôn mặt");
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentKycFaceBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        b.tvTitle.setText("Đăng ký khuôn mặt");
        BackNav.bind(this, b.btnBack);

        String argUid = getArguments() != null ? getArguments().getString("customerUid") : null;
        officerMode = argUid != null && !argUid.trim().isEmpty();
        targetUid = officerMode ? argUid.trim() : FirebaseAuth.getInstance().getUid();

        if (targetUid == null) {
            Toast.makeText(requireContext(), "Chưa xác định tài khoản để đăng ký khuôn mặt.", Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (b == null) return;
        controller = new FaceCaptureController(this, b.previewView, this);
        controller.start();
    }

    @Override
    public void onStatus(String message) {
        if (b != null) b.tvStatus.setText(message);
    }

    @Override
    public void onCaptured(float[] embedding, @Nullable Bitmap snapshot) {
        onStatus("Đang lưu dữ liệu khuôn mặt...");
        Map<String, Object> data = new HashMap<>();
        data.put("uid", targetUid);
        data.put("embedding", FaceEmbeddingHelper.toFirestoreList(embedding));
        String photoBase64 = FaceEmbeddingHelper.toBase64Jpeg(snapshot);
        if (photoBase64 != null) data.put("photoBase64", photoBase64);
        data.put("enrolledBy", FirebaseAuth.getInstance().getUid());
        data.put("enrolledAt", FieldValue.serverTimestamp());
        data.put("modelName", FaceEmbeddingHelper.MODEL_NAME);
        data.put("threshold", FaceEmbeddingHelper.DEFAULT_THRESHOLD);

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        WriteBatch batch = db.batch();
        batch.set(db.collection("kyc").document(targetUid), data, SetOptions.merge());
        batch.update(db.collection("users").document(targetUid), "kycStatus", "VERIFIED");

        batch.commit()
                .addOnSuccessListener(v -> {
                    if (!isAdded() || b == null) return;
                    Toast.makeText(requireContext(), "Đã đăng ký khuôn mặt thành công", Toast.LENGTH_SHORT).show();
                    onEnrolled();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    onStatus("Lưu thất bại: " + e.getMessage() + ". Chớp mắt để thử lại");
                    if (controller != null) controller.reset();
                });
    }

    private void onEnrolled() {
        NavController nav = NavHostFragment.findNavController(this);
        if (officerMode) {
            nav.popBackStack();
            return;
        }
        Bundle args = new Bundle();
        args.putBoolean("success", true);
        args.putString("message", "Xác thực eKYC (CCCD & Khuôn mặt) thành công!");
        try {
            nav.navigate(R.id.action_face_enroll_to_result, args);
        } catch (IllegalArgumentException e) {
            nav.popBackStack();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (controller != null) controller.shutdown();
        b = null;
    }
}

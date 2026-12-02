package com.tdtu.mobilebanking.kyc.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.tdtu.mobilebanking.common.BackNav;
import com.tdtu.mobilebanking.databinding.FragmentKycFaceBinding;
import com.tdtu.mobilebanking.kyc.FaceCaptureController;
import com.tdtu.mobilebanking.kyc.FaceEmbeddingHelper;
import com.tdtu.mobilebanking.kyc.RealKycVerifier;

import java.util.Locale;

/**
 * Màn xác thực khuôn mặt (A4 Part 2):
 * Chớp mắt (liveness) -> lấy 5 khung hình -> so khớp cosine bằng FaceNet TFLite với vector đã lưu ở kyc/{uid}.
 */
public class KycFaceVerifyFragment extends Fragment implements FaceCaptureController.Listener {

    private static final int MAX_TRIES = 3;
    private static final long RETRY_DELAY_MS = 1200L;

    private FragmentKycFaceBinding b;
    private FaceCaptureController controller;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private float[] enrolled;
    private double threshold = FaceEmbeddingHelper.DEFAULT_THRESHOLD;
    private int tries = 0;
    private boolean resultSent = false;

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else finishWith(false, "CAMERA_DENIED");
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
        b.tvTitle.setText("Xác thực khuôn mặt");
        BackNav.bind(this, b.btnBack);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        finishWith(false, "CANCELLED");
                    }
                });

        onStatus("Đang tải dữ liệu khuôn mặt...");
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            finishWith(false, "UNAUTHENTICATED");
            return;
        }
        FirebaseFirestore.getInstance().collection("kyc").document(uid).get(Source.SERVER)
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || b == null) return;
                    enrolled = FaceEmbeddingHelper.readEmbedding(doc);
                    if (enrolled == null) {
                        finishWith(false, "FACE_NOT_ENROLLED");
                        return;
                    }
                    threshold = FaceEmbeddingHelper.readThreshold(doc);
                    if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED) {
                        startCamera();
                    } else {
                        cameraPermission.launch(Manifest.permission.CAMERA);
                    }
                })
                .addOnFailureListener(e -> finishWith(false, "NETWORK"));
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
        double score = FaceEmbeddingHelper.similarity(enrolled, embedding);
        Log.d("FACE", String.format(Locale.US, "score=%.3f threshold=%.2f try=%d", score, threshold, tries + 1));
        if (score >= threshold) {
            finishWith(true, null);
        } else if (++tries >= MAX_TRIES) {
            finishWith(false, null);
        } else {
            onStatus("Chưa khớp (" + tries + "/" + MAX_TRIES + "). Nhìn thẳng và chớp mắt lại");
            mainHandler.postDelayed(() -> {
                if (b != null && !resultSent && controller != null) {
                    controller.reset();
                }
            }, RETRY_DELAY_MS);
        }
    }

    private void finishWith(boolean ok, @Nullable String error) {
        if (resultSent || !isAdded()) return;
        resultSent = true;
        Bundle result = new Bundle();
        result.putBoolean(RealKycVerifier.KEY_OK, ok);
        if (error != null) result.putString(RealKycVerifier.KEY_ERROR, error);
        getParentFragmentManager().setFragmentResult(RealKycVerifier.REQUEST_KEY, result);
        NavHostFragment.findNavController(this).popBackStack();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mainHandler.removeCallbacksAndMessages(null);
        if (controller != null) controller.shutdown();
        b = null;
    }
}

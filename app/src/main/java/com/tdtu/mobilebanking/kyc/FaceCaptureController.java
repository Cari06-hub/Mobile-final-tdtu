package com.tdtu.mobilebanking.kyc;

import android.graphics.Bitmap;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mở camera trước, kiểm tra chớp mắt (liveness), rồi lấy 5 khung hình để tính vector trung bình.
 */
public class FaceCaptureController {

    public interface Listener {
        void onStatus(String message);

        void onCaptured(float[] embedding, @Nullable Bitmap snapshot);
    }

    private enum Stage { WAIT_OPEN, WAIT_CLOSED, WAIT_REOPEN, COLLECT, DONE }

    private static final int FRAMES_NEEDED = 5;
    private static final long BLINK_TIMEOUT_MS = 8000;

    private final Fragment fragment;
    private final PreviewView previewView;
    private final Listener listener;
    private final FaceDetector detector = FaceEmbeddingHelper.newDetector();
    private final ExecutorService analyzerExecutor = Executors.newSingleThreadExecutor();
    private final List<float[]> samples = new ArrayList<>();
    private ProcessCameraProvider cameraProvider;
    private volatile Stage stage = Stage.WAIT_OPEN;
    private long stageStart;
    private String lastStatus = "";

    public FaceCaptureController(Fragment fragment, PreviewView previewView, Listener listener) {
        this.fragment = fragment;
        this.previewView = previewView;
        this.listener = listener;
    }

    public void start() {
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(fragment.requireContext());
        future.addListener(() -> {
            if (!fragment.isAdded() || fragment.getView() == null) return;
            try {
                cameraProvider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analyzerExecutor, this::analyze);
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(fragment.getViewLifecycleOwner(),
                        CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                status("Nhìn thẳng vào camera");
            } catch (Exception e) {
                status("Không mở được camera trước: " + e.getMessage());
            }
        }, ContextCompat.getMainExecutor(fragment.requireContext()));
    }

    /** Bắt đầu lại từ bước chớp mắt (dùng khi so khớp thất bại hoặc lưu lỗi). */
    public void reset() {
        samples.clear();
        lastStatus = "";
        setStage(Stage.WAIT_OPEN);
    }

    public void shutdown() {
        stage = Stage.DONE;
        if (cameraProvider != null) cameraProvider.unbindAll();
        analyzerExecutor.shutdown();
        detector.close();
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyze(@NonNull ImageProxy proxy) {
        if (proxy.getImage() == null || stage == Stage.DONE) {
            proxy.close();
            return;
        }
        InputImage image = InputImage.fromMediaImage(proxy.getImage(), proxy.getImageInfo().getRotationDegrees());
        detector.process(image)
                .addOnSuccessListener(this::handle)
                .addOnCompleteListener(t -> proxy.close());
    }

    private void handle(List<Face> faces) {
        if (stage == Stage.DONE || !fragment.isAdded()) return;
        if (faces.size() != 1) {
            status(faces.isEmpty() ? "Đưa khuôn mặt vào giữa khung hình" : "Chỉ để 1 khuôn mặt trong khung");
            return;
        }
        Face f = faces.get(0);
        Float lo = f.getLeftEyeOpenProbability();
        Float ro = f.getRightEyeOpenProbability();
        if (lo == null || ro == null) {
            status("Giữ yên khuôn mặt");
            return;
        }
        boolean straight = Math.abs(f.getHeadEulerAngleY()) < 15 && Math.abs(f.getHeadEulerAngleZ()) < 15;
        float eyes = (lo + ro) / 2f;
        boolean open = eyes > 0.6f;
        // Chớp mắt rất nhanh (~150 ms) mà camera máy ảo chỉ phân tích vài khung/giây
        // → ngưỡng "nhắm" nới ra để không bỏ lỡ (KYC-04). Ảnh in/ảnh trên màn hình
        // không bao giờ đổi trạng thái mắt nên vẫn không qua được (KYC-05).
        boolean closed = eyes < 0.4f;
        long now = SystemClock.elapsedRealtime();

        switch (stage) {
            case WAIT_OPEN:
                if (open && straight) {
                    setStage(Stage.WAIT_CLOSED);
                    status("Hãy CHỚP MẮT một lần");
                } else {
                    status("Nhìn thẳng vào camera, mở mắt");
                }
                break;
            case WAIT_CLOSED:
                if (closed) {
                    setStage(Stage.WAIT_REOPEN);
                } else if (now - stageStart > BLINK_TIMEOUT_MS) {
                    // Giữ nguyên bước chờ chớp mắt để thông báo không bị ghi đè ngay
                    // ở khung hình kế tiếp (trước đây quay về WAIT_OPEN → hiện lại
                    // "Hãy CHỚP MẮT" sau vài chục ms nên người dùng không thấy lỗi).
                    setStage(Stage.WAIT_CLOSED);
                    status("Chưa thấy chớp mắt. Hãy chớp mắt lại (không dùng ảnh chụp)");
                }
                break;
            case WAIT_REOPEN:
                if (open) {
                    samples.clear();
                    setStage(Stage.COLLECT);
                    status("Tốt! Giữ yên khuôn mặt...");
                } else if (now - stageStart > 3000) {
                    setStage(Stage.WAIT_CLOSED);
                    status("Hãy mở mắt rồi CHỚP MẮT một lần");
                }
                break;
            case COLLECT:
                if (!open || !straight) return;
                float[] e = FaceEmbeddingHelper.embed(f);
                if (e == null) return;
                samples.add(e);
                if (samples.size() >= FRAMES_NEEDED) {
                    stage = Stage.DONE;
                    Bitmap snapshot = previewView.getBitmap();
                    listener.onCaptured(FaceEmbeddingHelper.average(samples), snapshot);
                }
                break;
            default:
                break;
        }
    }

    private void setStage(Stage s) {
        stage = s;
        stageStart = SystemClock.elapsedRealtime();
    }

    private void status(String message) {
        if (!message.equals(lastStatus)) {
            lastStatus = message;
            listener.onStatus(message);
        }
    }
}

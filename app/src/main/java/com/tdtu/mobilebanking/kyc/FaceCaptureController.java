package com.tdtu.mobilebanking.kyc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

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
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Mở camera trước, kiểm tra chớp mắt (liveness) bằng ML Kit,
 * rồi lấy 3 khung hình mặt cắt từ ảnh camera để tính vector trung bình FaceNet TFLite.
 */
public class FaceCaptureController {

    public interface Listener {
        void onStatus(String message);

        void onCaptured(float[] embedding, @Nullable Bitmap snapshot);
    }

    private enum Stage { WAIT_OPEN, WAIT_CLOSED, WAIT_REOPEN, COLLECT, DONE }

    private static final String TAG = "FACE";
    private static final int FRAMES_NEEDED = 3;
    private static final long BLINK_TIMEOUT_MS = 8000;

    private final Fragment fragment;
    private final Context appContext;
    private final PreviewView previewView;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final FaceDetector detector = FaceEmbeddingHelper.newDetector();
    private final ExecutorService analyzerExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private final Object stateLock = new Object();
    private final List<float[]> samples = new ArrayList<>();

    @Nullable
    private FaceEmbeddingHelper.Embedder embedder;
    private ProcessCameraProvider cameraProvider;
    private Stage stage = Stage.WAIT_OPEN;
    private long stageStart;
    private String lastStatus = "";

    public FaceCaptureController(Fragment fragment, PreviewView previewView, Listener listener) {
        this.fragment = fragment;
        this.appContext = fragment.requireContext().getApplicationContext();
        this.previewView = previewView;
        this.listener = listener;
    }

    public void start() {
        preloadEmbedder();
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
        synchronized (stateLock) {
            samples.clear();
            lastStatus = "";
            stage = Stage.WAIT_OPEN;
            stageStart = SystemClock.elapsedRealtime();
        }
    }

    public void shutdown() {
        synchronized (stateLock) {
            stage = Stage.DONE;
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (cameraProvider != null) cameraProvider.unbindAll();
        try {
            analyzerExecutor.execute(() -> {
                if (embedder != null) {
                    embedder.close();
                    embedder = null;
                }
                detector.close();
                analyzerExecutor.shutdown();
            });
        } catch (RejectedExecutionException ignored) {
            detector.close();
        }
    }

    private void preloadEmbedder() {
        try {
            analyzerExecutor.execute(() -> {
                if (isDone()) return;
                ensureEmbedder();
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    @Nullable
    private FaceEmbeddingHelper.Embedder ensureEmbedder() {
        if (embedder != null) return embedder;
        try {
            embedder = new FaceEmbeddingHelper.Embedder(appContext);
            return embedder;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load FaceNet model", e);
            synchronized (stateLock) {
                if (stage == Stage.DONE) return null;
                stage = Stage.DONE;
            }
            mainHandler.post(() -> {
                if (!fragment.isAdded() || fragment.getView() == null) return;
                listener.onStatus("Không tải được mô hình khuôn mặt: " + e.getMessage());
            });
            return null;
        }
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyze(@NonNull ImageProxy proxy) {
        Stage currentStage;
        synchronized (stateLock) {
            currentStage = stage;
        }
        if (currentStage == Stage.DONE || proxy.getImage() == null || !inFlight.compareAndSet(false, true)) {
            proxy.close();
            return;
        }

        if (currentStage == Stage.COLLECT) {
            Bitmap upright = null;
            try {
                Bitmap raw = proxy.toBitmap();
                upright = rotateBitmap(raw, proxy.getImageInfo().getRotationDegrees());
            } catch (Exception e) {
                if (upright != null) upright.recycle();
                proxy.close();
                inFlight.set(false);
                return;
            }
            proxy.close();

            final Bitmap frameForModel = upright;
            InputImage image = InputImage.fromBitmap(frameForModel, 0);
            detector.process(image).addOnCompleteListener(task -> {
                try {
                    analyzerExecutor.execute(() -> {
                        try {
                            if (task.isSuccessful()) {
                                handle(task.getResult(), frameForModel);
                            }
                        } finally {
                            frameForModel.recycle();
                            inFlight.set(false);
                        }
                    });
                } catch (RejectedExecutionException ignored) {
                    frameForModel.recycle();
                    inFlight.set(false);
                }
            });
        } else {
            InputImage image = InputImage.fromMediaImage(proxy.getImage(), proxy.getImageInfo().getRotationDegrees());
            detector.process(image).addOnCompleteListener(task -> {
                try {
                    analyzerExecutor.execute(() -> {
                        try {
                            if (task.isSuccessful()) {
                                handle(task.getResult(), null);
                            }
                        } finally {
                            proxy.close();
                            inFlight.set(false);
                        }
                    });
                } catch (RejectedExecutionException ignored) {
                    proxy.close();
                    inFlight.set(false);
                }
            });
        }
    }

    private void handle(List<Face> faces, @Nullable Bitmap frameForModel) {
        Stage currentStage;
        long currentStageStart;
        synchronized (stateLock) {
            currentStage = stage;
            currentStageStart = stageStart;
        }
        if (currentStage == Stage.DONE || !fragment.isAdded()) return;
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

        switch (currentStage) {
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
                } else if (now - currentStageStart > BLINK_TIMEOUT_MS) {
                    // Giữ nguyên bước chờ chớp mắt để thông báo không bị ghi đè ngay
                    // ở khung hình kế tiếp (trước đây quay về WAIT_OPEN → hiện lại
                    // "Hãy CHỚP MẮT" sau vài chục ms nên người dùng không thấy lỗi).
                    setStage(Stage.WAIT_CLOSED);
                    status("Chưa thấy chớp mắt. Hãy chớp mắt lại (không dùng ảnh chụp)");
                }
                break;
            case WAIT_REOPEN:
                if (open) {
                    synchronized (stateLock) {
                        samples.clear();
                    }
                    setStage(Stage.COLLECT);
                    status("Tốt! Giữ yên khuôn mặt...");
                } else if (now - currentStageStart > 3000) {
                    setStage(Stage.WAIT_CLOSED);
                    status("Hãy mở mắt rồi CHỚP MẮT một lần");
                }
                break;
            case COLLECT:
                if (!open || !straight || frameForModel == null) return;
                FaceEmbeddingHelper.Embedder currentEmbedder = ensureEmbedder();
                if (currentEmbedder == null) return;
                Bitmap crop = FaceEmbeddingHelper.cropFace(frameForModel, f.getBoundingBox());
                if (crop == null) return;
                float[] e;
                try {
                    e = currentEmbedder.embed(crop);
                } finally {
                    if (crop != frameForModel) {
                        crop.recycle();
                    }
                }
                if (e == null) return;
                float[] averaged = null;
                synchronized (stateLock) {
                    if (stage != Stage.COLLECT) return;
                    samples.add(e);
                    if (samples.size() >= FRAMES_NEEDED) {
                        averaged = FaceEmbeddingHelper.average(samples);
                        stage = Stage.DONE;
                    }
                }
                if (averaged != null) {
                    final float[] resultEmbedding = averaged;
                    mainHandler.post(() -> {
                        if (!fragment.isAdded() || fragment.getView() == null) return;
                        Bitmap snapshot = previewView.getBitmap();
                        listener.onCaptured(resultEmbedding, snapshot);
                    });
                }
                break;
            default:
                break;
        }
    }

    private boolean isDone() {
        synchronized (stateLock) {
            return stage == Stage.DONE;
        }
    }

    private void setStage(Stage s) {
        synchronized (stateLock) {
            if (stage == Stage.DONE) return;
            stage = s;
            stageStart = SystemClock.elapsedRealtime();
        }
    }

    private void status(String message) {
        synchronized (stateLock) {
            if (stage == Stage.DONE || message.equals(lastStatus)) return;
            lastStatus = message;
        }
        mainHandler.post(() -> {
            if (isDone() || !fragment.isAdded() || fragment.getView() == null) return;
            listener.onStatus(message);
        });
    }

    private static Bitmap rotateBitmap(Bitmap src, int degrees) {
        int normalized = ((degrees % 360) + 360) % 360;
        if (normalized == 0) return src;
        Matrix m = new Matrix();
        m.postRotate(normalized);
        Bitmap rotated = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        if (rotated != src) {
            src.recycle();
        }
        return rotated;
    }
}

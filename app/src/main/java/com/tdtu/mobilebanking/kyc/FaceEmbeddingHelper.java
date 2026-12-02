package com.tdtu.mobilebanking.kyc;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import org.tensorflow.lite.Interpreter;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Vector khuôn mặt dùng CHUNG cho đăng ký và xác thực bằng FaceNet TFLite (on-device).
 * ML Kit đảm nhận phát hiện khung mặt + góc nghiêng + chớp mắt (liveness),
 * sau đó vùng mặt được cắt về 160x160, chuẩn hoá pixel (zero-mean/unit-variance)
 * và trích xuất vector embedding L2-normalized qua {@code assets/facenet.tflite}.
 */
public final class FaceEmbeddingHelper {

    public static final String MODEL_NAME = "facenet-tflite-v1";
    public static final String MODEL_ASSET = "facenet.tflite";
    public static final int DEFAULT_INPUT_SIZE = 160;
    public static final int DEFAULT_EMBEDDING_DIM = 128;
    public static final double DEFAULT_THRESHOLD = 0.55;
    private static final int MIN_FACE_CROP_PX = 40;

    private FaceEmbeddingHelper() {
    }

    public static FaceDetector newDetector() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.3f)
                .build();
        return FaceDetection.getClient(options);
    }

    /**
     * Cắt vùng khuôn mặt từ ảnh đã xoay đúng chiều theo bounding box từ ML Kit.
     * Trả về null nếu khung mặt quá nhỏ hoặc không hợp lệ.
     */
    @Nullable
    public static Bitmap cropFace(@Nullable Bitmap frame, @Nullable Rect box) {
        if (frame == null || box == null) return null;
        int left = Math.max(0, box.left);
        int top = Math.max(0, box.top);
        int right = Math.min(frame.getWidth(), box.right);
        int bottom = Math.min(frame.getHeight(), box.bottom);
        int width = right - left;
        int height = bottom - top;
        if (width < MIN_FACE_CROP_PX || height < MIN_FACE_CROP_PX) return null;
        return Bitmap.createBitmap(frame, left, top, width, height);
    }

    /**
     * Trình suy luận FaceNet TFLite dùng lại 1 Interpreter + buffer cho nhiều khung hình.
     */
    public static final class Embedder implements AutoCloseable {

        private final Interpreter interpreter;
        private final int inputSize;
        private final int embeddingDim;
        private final ByteBuffer inputBuffer;
        private final int[] pixelScratch;
        private final float[] rgbScratch;
        private final float[][] outputBuffer;

        public Embedder(Context context) throws IOException {
            MappedByteBuffer modelBuffer = loadModelFile(context, MODEL_ASSET);
            this.interpreter = createInterpreter(modelBuffer);

            int[] inShape = interpreter.getInputTensor(0).shape();
            int[] outShape = interpreter.getOutputTensor(0).shape();
            if (inShape.length != 4 || inShape[0] != 1 || inShape[1] != inShape[2] || inShape[3] != 3) {
                interpreter.close();
                throw new IllegalStateException("Unexpected FaceNet input shape");
            }
            if (outShape.length != 2 || outShape[0] != 1 || outShape[1] <= 0) {
                interpreter.close();
                throw new IllegalStateException("Unexpected FaceNet output shape");
            }
            this.inputSize = inShape[1];
            this.embeddingDim = outShape[1];

            int pixelCount = inputSize * inputSize;
            this.pixelScratch = new int[pixelCount];
            this.rgbScratch = new float[pixelCount * 3];
            this.inputBuffer = ByteBuffer.allocateDirect(4 * pixelCount * 3);
            this.inputBuffer.order(ByteOrder.nativeOrder());
            this.outputBuffer = new float[1][embeddingDim];
        }

        public int getInputSize() {
            return inputSize;
        }

        public int getEmbeddingDim() {
            return embeddingDim;
        }

        @Nullable
        public synchronized float[] embed(@Nullable Bitmap faceBitmap) {
            if (faceBitmap == null || faceBitmap.getWidth() <= 0 || faceBitmap.getHeight() <= 0) {
                return null;
            }
            Bitmap argb = faceBitmap;
            if (faceBitmap.getConfig() != Bitmap.Config.ARGB_8888) {
                argb = faceBitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (argb == null) return null;
            }
            Bitmap scaled = null;
            try {
                scaled = Bitmap.createScaledBitmap(argb, inputSize, inputSize, true);
                scaled.getPixels(pixelScratch, 0, inputSize, 0, 0, inputSize, inputSize);
                standardizeRgb(pixelScratch, rgbScratch);
                inputBuffer.rewind();
                for (float val : rgbScratch) {
                    inputBuffer.putFloat(val);
                }
                inputBuffer.rewind();
                interpreter.run(inputBuffer, outputBuffer);
                return l2Normalize(outputBuffer[0]);
            } finally {
                if (scaled != null && scaled != argb && scaled != faceBitmap) {
                    scaled.recycle();
                }
                if (argb != faceBitmap) {
                    argb.recycle();
                }
            }
        }

        @Override
        public void close() {
            interpreter.close();
        }
    }

    private static Interpreter createInterpreter(MappedByteBuffer modelBuffer) {
        Interpreter.Options options = new Interpreter.Options();
        options.setNumThreads(4);
        options.setUseXNNPACK(true);
        try {
            return new Interpreter(modelBuffer, options);
        } catch (RuntimeException e) {
            Interpreter.Options fallback = new Interpreter.Options();
            fallback.setNumThreads(4);
            return new Interpreter(modelBuffer, fallback);
        }
    }

    private static MappedByteBuffer loadModelFile(Context context, String assetPath) throws IOException {
        try (AssetFileDescriptor afd = context.getAssets().openFd(assetPath);
             FileInputStream fis = new FileInputStream(afd.getFileDescriptor());
             FileChannel channel = fis.getChannel()) {
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.getStartOffset(), afd.getLength());
        }
    }

    /**
     * Chuẩn hoá RGB theo từng ảnh (per-image standardization): {@code (x - mean) / max(std, 1/sqrt(N))}.
     */
    public static float[] standardizeRgb(int[] argbPixels) {
        float[] rgb = new float[argbPixels.length * 3];
        standardizeRgb(argbPixels, rgb);
        return rgb;
    }

    static void standardizeRgb(int[] argbPixels, float[] outRgb) {
        int n = argbPixels.length;
        if (n == 0) return;
        int total = n * 3;
        double sum = 0.0;
        for (int i = 0; i < n; i++) {
            int p = argbPixels[i];
            float r = (p >> 16) & 0xFF;
            float g = (p >> 8) & 0xFF;
            float b = p & 0xFF;
            int base = i * 3;
            outRgb[base] = r;
            outRgb[base + 1] = g;
            outRgb[base + 2] = b;
            sum += r + g + b;
        }
        float mean = (float) (sum / total);
        double sq = 0.0;
        for (int i = 0; i < total; i++) {
            float d = outRgb[i] - mean;
            sq += d * d;
        }
        float minStd = 1.0f / (float) Math.sqrt(total);
        float std = Math.max((float) Math.sqrt(sq / total), minStd);
        for (int i = 0; i < total; i++) {
            outRgb[i] = (outRgb[i] - mean) / std;
        }
    }

    public static float[] l2Normalize(float[] v) {
        float[] out = new float[v.length];
        double sq = 0.0;
        for (float x : v) {
            sq += (double) x * x;
        }
        double norm = Math.sqrt(sq);
        if (norm < 1e-12) {
            return out;
        }
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] / norm);
        }
        return out;
    }

    public static float[] average(List<float[]> samples) {
        if (samples == null || samples.isEmpty()) return new float[0];
        float[] first = samples.get(0);
        float[] avg = new float[first.length];
        int n = 0;
        for (float[] s : samples) {
            if (s == null || s.length != first.length) continue;
            for (int i = 0; i < avg.length; i++) avg[i] += s[i];
            n++;
        }
        if (n == 0) return avg;
        for (int i = 0; i < avg.length; i++) avg[i] /= n;
        return l2Normalize(avg);
    }

    /** Cosine similarity trong [-1, 1]; càng gần 1.0 càng giống nhau. */
    public static double similarity(@Nullable float[] a, @Nullable float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) return 0.0;
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            double va = a[i];
            double vb = b[i];
            dot += va * vb;
            normA += va * va;
            normB += vb * vb;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        if (denom < 1e-12) return 0.0;
        double cos = dot / denom;
        if (cos > 1.0) return 1.0;
        if (cos < -1.0) return -1.0;
        return cos;
    }

    public static List<Double> toFirestoreList(float[] v) {
        List<Double> out = new ArrayList<>(v.length);
        for (float x : v) out.add(Math.round(x * 100000.0) / 100000.0);
        return out;
    }

    /** null nếu chưa đăng ký, dữ liệu giả (chuỗi PLACEHOLDER) hoặc đăng ký bằng model cũ. */
    @Nullable
    public static float[] readEmbedding(@Nullable DocumentSnapshot doc) {
        if (doc == null || !doc.exists()) return null;
        if (!MODEL_NAME.equals(doc.getString("modelName"))) return null;
        Object raw = doc.get("embedding");
        if (!(raw instanceof List)) return null;
        List<?> list = (List<?>) raw;
        if (list.isEmpty()) return null;
        float[] v = new float[list.size()];
        for (int i = 0; i < v.length; i++) {
            Object o = list.get(i);
            if (!(o instanceof Number)) return null;
            v[i] = ((Number) o).floatValue();
        }
        return v;
    }

    public static double readThreshold(DocumentSnapshot doc) {
        Double t = doc.getDouble("threshold");
        return t != null && t > 0 && t < 1 ? t : DEFAULT_THRESHOLD;
    }

    /** Ảnh nhỏ (~25-40 KB) để lưu Firestore thay cho Cloud Storage (gói Spark). */
    @Nullable
    public static String toBase64Jpeg(@Nullable Bitmap src) {
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) return null;
        int w = 200;
        int h = Math.max(1, Math.round(src.getHeight() * (w / (float) src.getWidth())));
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 70, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } finally {
            if (small != src) {
                small.recycle();
            }
        }
    }
}

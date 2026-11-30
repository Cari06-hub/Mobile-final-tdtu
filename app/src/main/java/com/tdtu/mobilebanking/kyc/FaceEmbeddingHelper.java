package com.tdtu.mobilebanking.kyc;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceContour;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.face.FaceLandmark;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Vector khuôn mặt dùng CHUNG cho đăng ký và xác thực.
 * Cách tính: lấy các điểm đường viền ML Kit, dời gốc về giữa 2 mắt, xoay cho 2 mắt nằm ngang,
 * chia cho khoảng cách 2 mắt -> không phụ thuộc vị trí, góc nghiêng, xa/gần camera.
 * Hạn chế (ghi báo cáo): so khớp HÌNH HỌC khuôn mặt, chưa phải mô hình nhận dạng học sâu.
 */
public final class FaceEmbeddingHelper {

    public static final String MODEL_NAME = "mlkit-contour-geometry-v2";
    public static final double DEFAULT_THRESHOLD = 0.60;

    private static final int[] CONTOURS = {
            FaceContour.FACE, FaceContour.LEFT_EYEBROW_TOP, FaceContour.RIGHT_EYEBROW_TOP,
            FaceContour.LEFT_EYE, FaceContour.RIGHT_EYE, FaceContour.NOSE_BRIDGE,
            FaceContour.NOSE_BOTTOM, FaceContour.UPPER_LIP_TOP, FaceContour.LOWER_LIP_BOTTOM
    };

    private FaceEmbeddingHelper() {
    }

    public static FaceDetector newDetector() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.3f)
                .build();
        return FaceDetection.getClient(options);
    }

    /** Trả về null nếu khung hình thiếu điểm (mặt bị che, quá nghiêng...). */
    @Nullable
    public static float[] embed(Face face) {
        FaceLandmark le = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark re = face.getLandmark(FaceLandmark.RIGHT_EYE);
        if (le == null || re == null) return null;
        PointF l = le.getPosition();
        PointF r = re.getPosition();
        float cx = (l.x + r.x) / 2f;
        float cy = (l.y + r.y) / 2f;
        float dx = r.x - l.x;
        float dy = r.y - l.y;
        float eyeDist = (float) Math.hypot(dx, dy);
        if (eyeDist < 1f) return null;
        double angle = -Math.atan2(dy, dx);
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);

        List<Float> out = new ArrayList<>();
        for (int type : CONTOURS) {
            FaceContour c = face.getContour(type);
            if (c == null || c.getPoints().isEmpty()) return null;
            for (PointF p : c.getPoints()) {
                float x = (p.x - cx) / eyeDist;
                float y = (p.y - cy) / eyeDist;
                out.add(x * cos - y * sin);
                out.add(x * sin + y * cos);
            }
        }
        float[] v = new float[out.size()];
        for (int i = 0; i < v.length; i++) v[i] = out.get(i);
        return v;
    }

    public static float[] average(List<float[]> samples) {
        float[] first = samples.get(0);
        float[] avg = new float[first.length];
        int n = 0;
        for (float[] s : samples) {
            if (s.length != first.length) continue;
            for (int i = 0; i < avg.length; i++) avg[i] += s[i];
            n++;
        }
        if (n == 0) return avg;
        for (int i = 0; i < avg.length; i++) avg[i] /= n;
        return avg;
    }

    /** 1.0 = trùng khớp; 0 = lệch trung bình >= 0.25 lần khoảng cách 2 mắt. */
    public static double similarity(@Nullable float[] a, @Nullable float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) return 0;
        double sum = 0;
        for (int i = 0; i < a.length; i += 2) {
            double dx = a[i] - b[i];
            double dy = a[i + 1] - b[i + 1];
            sum += dx * dx + dy * dy;
        }
        double rms = Math.sqrt(sum / (a.length / 2.0));
        return Math.max(0, 1 - rms / 0.25);
    }

    public static List<Double> toFirestoreList(float[] v) {
        List<Double> out = new ArrayList<>(v.length);
        for (float x : v) out.add(Math.round(x * 10000) / 10000.0);
        return out;
    }

    /** null nếu chưa đăng ký, dữ liệu giả (chuỗi PLACEHOLDER) hoặc đăng ký bằng cách tính cũ. */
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
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 70, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }
}

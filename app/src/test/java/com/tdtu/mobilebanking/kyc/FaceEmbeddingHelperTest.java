package com.tdtu.mobilebanking.kyc;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FaceEmbeddingHelperTest {

    @Test
    public void similarity_identicalNormalizedVectorsReturnOne() {
        float[] a = FaceEmbeddingHelper.l2Normalize(new float[]{1f, 2f, 3f, -4f});
        float[] b = FaceEmbeddingHelper.l2Normalize(new float[]{2f, 4f, 6f, -8f});
        assertEquals(1.0, FaceEmbeddingHelper.similarity(a, b), 1e-6);
    }

    @Test
    public void similarity_orthogonalAndOppositeVectors() {
        float[] a = new float[]{1f, 0f, 0f};
        float[] ortho = new float[]{0f, 1f, 0f};
        float[] opp = new float[]{-1f, 0f, 0f};
        assertEquals(0.0, FaceEmbeddingHelper.similarity(a, ortho), 1e-6);
        assertEquals(-1.0, FaceEmbeddingHelper.similarity(a, opp), 1e-6);
    }

    @Test
    public void similarity_handlesInvalidInputsSafely() {
        assertEquals(0.0, FaceEmbeddingHelper.similarity(null, new float[]{1f}), 1e-6);
        assertEquals(0.0, FaceEmbeddingHelper.similarity(new float[]{1f}, new float[]{1f, 2f}), 1e-6);
        assertEquals(0.0, FaceEmbeddingHelper.similarity(new float[]{0f, 0f}, new float[]{1f, 1f}), 1e-6);
    }

    @Test
    public void average_l2NormalizesCentroid() {
        List<float[]> samples = Arrays.asList(
                new float[]{1f, 0f, 0f},
                new float[]{0f, 1f, 0f}
        );
        float[] avg = FaceEmbeddingHelper.average(samples);
        assertEquals(3, avg.length);
        double norm = Math.sqrt(avg[0] * avg[0] + avg[1] * avg[1] + avg[2] * avg[2]);
        assertEquals(1.0, norm, 1e-5);
        assertTrue(avg[0] > 0.7f && avg[1] > 0.7f);
    }

    @Test
    public void standardizeRgb_producesZeroMeanAndUnitVariance() {
        int[] argb = new int[]{
                0xFFFF0000, // (255, 0, 0)
                0xFF00FF00, // (0, 255, 0)
                0xFF0000FF, // (0, 0, 255)
                0xFF808080  // (128, 128, 128)
        };
        float[] out = FaceEmbeddingHelper.standardizeRgb(argb);
        assertEquals(12, out.length);
        double sum = 0.0;
        for (float v : out) sum += v;
        assertEquals(0.0, sum / out.length, 1e-5);

        double sq = 0.0;
        for (float v : out) sq += v * v;
        assertEquals(1.0, Math.sqrt(sq / out.length), 1e-5);
    }

    @Test
    public void standardizeRgb_flatColorDoesNotProduceNaN() {
        int[] argb = new int[]{0xFF000000, 0xFF000000};
        float[] out = FaceEmbeddingHelper.standardizeRgb(argb);
        for (float v : out) {
            assertEquals(0.0f, v, 1e-6f);
        }
    }
}

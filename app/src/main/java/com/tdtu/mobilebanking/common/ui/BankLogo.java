package com.tdtu.mobilebanking.common.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;

import androidx.annotation.Nullable;

import com.tdtu.mobilebanking.common.BankCatalog;
import com.tdtu.mobilebanking.databinding.ViewBankLogoBinding;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Logo ngân hàng: hiện ngay huy hiệu màu thương hiệu + chữ viết tắt, sau đó tải ảnh logo
 * (cache trong bộ nhớ). Mất mạng hay tải lỗi thì giữ huy hiệu, không ảnh hưởng chức năng.
 */
public final class BankLogo {

    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(48);
    private static final Set<String> FAILED = new HashSet<>();
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private BankLogo() {
    }

    /**
     * @param color   màu từ Firestore (vd "#00693E"), null thì lấy theo BankCatalog
     * @param logoUrl ảnh logo từ Firestore, null thì lấy theo BankCatalog
     */
    public static void bind(ViewBankLogoBinding v, String code, String shortName,
                            @Nullable String color, @Nullable String logoUrl) {
        BankCatalog.Bank known = BankCatalog.find(code);
        int bg = parse(color, known != null ? known.color : Color.parseColor("#2F6B3F"));
        String url = logoUrl != null && !logoUrl.isEmpty() ? logoUrl : known != null ? known.logoUrl() : null;

        GradientDrawable badge = new GradientDrawable();
        badge.setColor(bg);
        badge.setCornerRadius(12 * v.getRoot().getResources().getDisplayMetrics().density);
        v.tvBankBadge.setBackground(badge);
        v.tvBankBadge.setText(initials(code, shortName));
        v.tvBankBadge.setVisibility(View.VISIBLE);
        v.ivBankLogo.setVisibility(View.GONE);
        v.ivBankLogo.setImageDrawable(null);
        v.ivBankLogo.setTag(url);
        if (url == null) return;

        Bitmap cached = CACHE.get(url);
        if (cached != null) {
            show(v, cached);
            return;
        }
        synchronized (FAILED) {
            if (FAILED.contains(url)) return;
        }
        IO.execute(() -> {
            Bitmap bmp = download(url);
            if (bmp == null) {
                synchronized (FAILED) {
                    FAILED.add(url);
                }
                return;
            }
            CACHE.put(url, bmp);
            MAIN.post(() -> {
                // View có thể đã được tái sử dụng cho ngân hàng khác trong RecyclerView
                if (url.equals(v.ivBankLogo.getTag())) show(v, bmp);
            });
        });
    }

    private static void show(ViewBankLogoBinding v, Bitmap bmp) {
        v.ivBankLogo.setImageBitmap(bmp);
        v.ivBankLogo.setVisibility(View.VISIBLE);
        v.tvBankBadge.setVisibility(View.INVISIBLE);
    }

    @Nullable
    private static Bitmap download(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static int parse(@Nullable String hex, int def) {
        try {
            return hex == null || hex.isEmpty() ? def : Color.parseColor(hex);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private static String initials(String code, String shortName) {
        String c = code == null ? "" : code;
        if (c.length() <= 4) return c.toUpperCase();
        return shortName == null || shortName.isEmpty() ? c.substring(0, 3) : shortName.substring(0, 3).toUpperCase();
    }
}

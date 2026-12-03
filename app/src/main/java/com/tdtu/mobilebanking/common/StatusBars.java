package com.tdtu.mobilebanking.common;

import android.app.Activity;
import android.view.Window;

import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.tdtu.mobilebanking.R;

/**
 * Đổi màu thanh trạng thái theo từng màn (Figma bản xanh lá):
 * màn có header xanh đậm (đăng nhập, trang chủ) dùng {@link #useDark}, rời màn thì trả về {@link #useDefault}.
 */
public final class StatusBars {

    private StatusBars() {
    }

    /** Nền xanh đậm, icon trắng. */
    public static void useDark(Activity activity) {
        Window w = activity.getWindow();
        w.setStatusBarColor(ContextCompat.getColor(activity, R.color.sha_card_dark));
        WindowCompat.getInsetsController(w, w.getDecorView()).setAppearanceLightStatusBars(false);
    }

    /** Màu nền app như theme (nền kem, icon tối ở chế độ sáng). */
    public static void useDefault(Activity activity) {
        Window w = activity.getWindow();
        w.setStatusBarColor(ContextCompat.getColor(activity, R.color.background));
        WindowCompat.getInsetsController(w, w.getDecorView())
                .setAppearanceLightStatusBars(activity.getResources().getBoolean(R.bool.light_status_bar));
    }
}

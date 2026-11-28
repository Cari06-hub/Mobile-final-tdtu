package com.tdtu.mobilebanking.common;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

/**
 * Dùng chung cho nút Quay lại (←) ở mọi màn hình con.
 * Đưa thao tác về cùng OnBackPressedDispatcher với nút Back hệ thống
 * để các màn giao dịch/WebView có thể chặn và hỏi xác nhận hủy.
 */
public final class BackNav {

    private BackNav() {
    }

    public static void bind(@NonNull Fragment fragment, @NonNull View backButton) {
        backButton.setVisibility(View.VISIBLE);
        backButton.setOnClickListener(v ->
                fragment.requireActivity().getOnBackPressedDispatcher().onBackPressed());
    }

    public static void hide(@NonNull View backButton) {
        backButton.setVisibility(View.GONE);
    }
}

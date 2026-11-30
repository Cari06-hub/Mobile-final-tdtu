package com.tdtu.mobilebanking.common.ui;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.databinding.ViewErrorRetryBinding;

/** Hiển thị trạng thái lỗi kèm nút Thử lại dùng chung cho các màn danh sách. */
public final class ErrorStateView {

    private ErrorStateView() {
    }

    public static void show(@NonNull ViewErrorRetryBinding view,
                            @Nullable String message,
                            @NonNull Runnable onRetry) {
        view.getRoot().setVisibility(View.VISIBLE);
        String text = (message == null || message.trim().isEmpty())
                ? view.getRoot().getContext().getString(R.string.error_generic)
                : view.getRoot().getContext().getString(R.string.common_error_format, message);
        view.tvError.setText(text);
        view.btnRetry.setOnClickListener(v -> {
            hide(view);
            onRetry.run();
        });
    }

    public static void hide(@NonNull ViewErrorRetryBinding view) {
        view.getRoot().setVisibility(View.GONE);
    }
}

package com.tdtu.mobilebanking.common.ui;

import android.content.res.ColorStateList;

import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.tdtu.mobilebanking.R;

/** Tô nút Outlined đang chọn (nền xanh, chữ trắng) để người dùng thấy rõ lựa chọn hiện tại. */
public final class SelectableButtons {

    private SelectableButtons() {
    }

    public static void mark(MaterialButton btn, boolean selected) {
        int bg = ContextCompat.getColor(btn.getContext(), selected ? R.color.primary : R.color.surface);
        int fg = ContextCompat.getColor(btn.getContext(), selected ? R.color.on_primary : R.color.primary_dark);
        btn.setBackgroundTintList(ColorStateList.valueOf(bg));
        btn.setTextColor(fg);
        btn.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(btn.getContext(),
                selected ? R.color.primary : R.color.sha_border)));
    }

    /** Chọn đúng một nút trong nhóm. */
    public static void selectOnly(MaterialButton selected, MaterialButton... group) {
        for (MaterialButton b : group) mark(b, b == selected);
    }
}

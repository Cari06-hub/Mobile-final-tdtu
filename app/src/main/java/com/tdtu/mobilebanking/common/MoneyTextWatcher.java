package com.tdtu.mobilebanking.common;

import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.widget.EditText;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * TextWatcher tự thêm dấu chấm phân nhóm khi gõ số tiền VND.
 * Gắn vào EditText bàn phím số:
 *   MoneyTextWatcher.attach(etAmount);
 *
 * Lấy giá trị long:
 *   MoneyFormatter.parse(etAmount.getText().toString())
 */
public final class MoneyTextWatcher implements TextWatcher {

    private static final DecimalFormat FORMAT;
    static {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.US);
        s.setGroupingSeparator('.');
        FORMAT = new DecimalFormat("#,##0", s);
    }

    private final EditText editText;
    private boolean editing = false;

    private MoneyTextWatcher(EditText editText) {
        this.editText = editText;
    }

    public static void attach(EditText et) {
        et.setKeyListener(DigitsKeyListener.getInstance("0123456789."));
        et.addTextChangedListener(new MoneyTextWatcher(et));
    }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

    @Override
    public void afterTextChanged(Editable s) {
        if (editing) return;
        editing = true;
        String digits = s.toString().replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            if (s.length() > 0) s.clear();
        } else {
            if (digits.length() > 15) digits = digits.substring(0, 15);
            long val = Long.parseLong(digits);
            String formatted;
            synchronized (FORMAT) {
                formatted = FORMAT.format(val);
            }
            if (!formatted.equals(s.toString())) {
                s.replace(0, s.length(), formatted);
            }
            editText.setSelection(editText.getText().length());
        }
        editing = false;
    }
}

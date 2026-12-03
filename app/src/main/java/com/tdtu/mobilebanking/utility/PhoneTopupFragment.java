package com.tdtu.mobilebanking.utility;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.AccountPicker;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.google.android.material.button.MaterialButton;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.common.ui.SelectableButtons;
import com.tdtu.mobilebanking.databinding.FragmentPhoneTopupBinding;

/**
 * C4 - Nạp tiền điện thoại (TOPUP_PHONE). Nhà mạng tự chọn theo đầu số khi gõ (CarrierDetector);
 * người dùng vẫn bấm chọn tay được nếu số đã chuyển mạng giữ số.
 */
public class PhoneTopupFragment extends Fragment {

    private FragmentPhoneTopupBinding b;
    @Nullable private String selectedCarrier;
    private boolean manualCarrier;
    private long selectedAmount = 100_000L;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentPhoneTopupBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.util_topup_title);

        b.btnViettel.setOnClickListener(v -> selectCarrier(CarrierDetector.VIETTEL, true));
        b.btnVinaphone.setOnClickListener(v -> selectCarrier(CarrierDetector.VINAPHONE, true));
        b.btnMobifone.setOnClickListener(v -> selectCarrier(CarrierDetector.MOBIFONE, true));
        b.btnVietnamobile.setOnClickListener(v -> selectCarrier(CarrierDetector.VIETNAMOBILE, true));
        b.btnGmobile.setOnClickListener(v -> selectCarrier(CarrierDetector.GMOBILE, true));

        b.btn50k.setOnClickListener(v -> selectAmount(50_000L));
        b.btn100k.setOnClickListener(v -> selectAmount(100_000L));
        b.btn200k.setOnClickListener(v -> selectAmount(200_000L));
        b.btn500k.setOnClickListener(v -> selectAmount(500_000L));

        b.etPhone.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) { }
            @Override public void afterTextChanged(Editable s) { onPhoneChanged(s.toString()); }
        });

        selectCarrier(null, false);
        selectAmount(100_000L);

        b.btnContinue.setOnClickListener(v -> submit());
    }

    private void onPhoneChanged(String raw) {
        b.tilPhone.setError(null);
        String phone = CarrierDetector.normalize(raw);
        String detected = CarrierDetector.detect(phone);
        if (detected != null) {
            // Người dùng đã chọn tay khác nhà mạng (số chuyển mạng giữ số) thì không ghi đè
            if (!manualCarrier) selectCarrier(detected, false);
            b.tilPhone.setHelperText("Nhận diện: " + detected
                    + (manualCarrier && !detected.equals(selectedCarrier) ? " (bạn đã chọn " + selectedCarrier + ")" : ""));
        } else if (phone.length() >= 3 && phone.startsWith("0")) {
            manualCarrier = false;
            selectCarrier(null, false);
            b.tilPhone.setHelperText(null);
            b.tilPhone.setError("Đầu số " + phone.substring(0, 3) + " không thuộc nhà mạng di động nào");
        } else {
            manualCarrier = false;
            selectCarrier(null, false);
            b.tilPhone.setHelperText(getString(R.string.util_topup_auto_hint));
        }
    }

    private void selectCarrier(@Nullable String carrier, boolean manual) {
        if (manual) manualCarrier = true;
        selectedCarrier = carrier;
        MaterialButton[] all = {b.btnViettel, b.btnVinaphone, b.btnMobifone, b.btnVietnamobile, b.btnGmobile};
        for (MaterialButton btn : all) {
            SelectableButtons.mark(btn, carrier != null && btn.getText().toString().equals(carrier));
        }
        renderSummary();
    }

    private void selectAmount(long amount) {
        selectedAmount = amount;
        SelectableButtons.mark(b.btn50k, amount == 50_000L);
        SelectableButtons.mark(b.btn100k, amount == 100_000L);
        SelectableButtons.mark(b.btn200k, amount == 200_000L);
        SelectableButtons.mark(b.btn500k, amount == 500_000L);
        renderSummary();
    }

    private void renderSummary() {
        b.tvSummary.setText("Nhà mạng: " + (selectedCarrier == null ? "—" : selectedCarrier)
                + " • Mệnh giá: " + MoneyFormatter.format(selectedAmount));
    }

    private void submit() {
        String phone = CarrierDetector.normalize(b.etPhone.getText() == null ? "" : b.etPhone.getText().toString());
        if (!phone.matches("^0[0-9]{9}$")) {
            b.tilPhone.setError("Nhập số điện thoại 10 chữ số (bắt đầu bằng 0)");
            return;
        }
        if (CarrierDetector.detect(phone) == null) {
            b.tilPhone.setError("Đầu số " + phone.substring(0, 3) + " không thuộc nhà mạng di động nào");
            return;
        }
        if (selectedCarrier == null) selectCarrier(CarrierDetector.detect(phone), false);
        b.tilPhone.setError(null);
        final String carrier = selectedCarrier;

        AccountPicker.pickChecking(requireContext(), source -> {
            TxRequest req = new TxRequest.Builder()
                    .type(TxType.TOPUP_PHONE)
                    .from(source.id)
                    .amount(selectedAmount)
                    .meta("carrier", carrier)
                    .meta("phone", phone)
                    .meta("fromLabel", source.label)
                    .meta("toLabel", carrier + " - " + phone)
                    .meta("note", "Nạp tiền điện thoại " + phone + " (" + carrier + ")")
                    .build();
            TxNavigator.open(this, req);
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

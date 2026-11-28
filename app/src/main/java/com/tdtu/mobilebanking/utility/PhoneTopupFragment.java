package com.tdtu.mobilebanking.utility;

import android.os.Bundle;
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
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentPhoneTopupBinding;

/**
 * C4 - Nạp tiền điện thoại (TOPUP_PHONE).
 */
public class PhoneTopupFragment extends Fragment {

    private FragmentPhoneTopupBinding b;
    private String selectedCarrier = "Viettel";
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

        b.btnViettel.setOnClickListener(v -> selectCarrier("Viettel"));
        b.btnMobifone.setOnClickListener(v -> selectCarrier("MobiFone"));
        b.btnVinaphone.setOnClickListener(v -> selectCarrier("VinaPhone"));

        b.btn50k.setOnClickListener(v -> selectAmount(50_000L));
        b.btn100k.setOnClickListener(v -> selectAmount(100_000L));
        b.btn200k.setOnClickListener(v -> selectAmount(200_000L));
        b.btn500k.setOnClickListener(v -> selectAmount(500_000L));

        selectCarrier("Viettel");
        selectAmount(100_000L);

        b.btnContinue.setOnClickListener(v -> submit());
    }

    private void selectCarrier(String carrier) {
        selectedCarrier = carrier;
        b.tvSummary.setText("Nhà mạng: " + selectedCarrier + " • Mệnh giá: " + MoneyFormatter.format(selectedAmount));
    }

    private void selectAmount(long amount) {
        selectedAmount = amount;
        b.tvSummary.setText("Nhà mạng: " + selectedCarrier + " • Mệnh giá: " + MoneyFormatter.format(selectedAmount));
    }

    private void submit() {
        String phone = b.etPhone.getText() == null ? "" : b.etPhone.getText().toString().trim();
        if (!phone.matches("^0[0-9]{9}$")) {
            b.tilPhone.setError("Nhập số điện thoại 10 chữ số (bắt đầu bằng 0)");
            return;
        }
        b.tilPhone.setError(null);

        AccountPicker.pickChecking(requireContext(), source -> {
            TxRequest req = new TxRequest.Builder()
                    .type(TxType.TOPUP_PHONE)
                    .from(source.id)
                    .amount(selectedAmount)
                    .meta("carrier", selectedCarrier)
                    .meta("phone", phone)
                    .meta("fromLabel", source.label)
                    .meta("toLabel", selectedCarrier + " - " + phone)
                    .meta("note", "Nạp tiền điện thoại " + phone + " (" + selectedCarrier + ")")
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

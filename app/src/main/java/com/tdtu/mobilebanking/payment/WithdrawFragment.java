package com.tdtu.mobilebanking.payment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.AccountPicker;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.MoneyTextWatcher;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentWithdrawBinding;

/**
 * B - Rút tiền từ tài khoản thanh toán (đi qua ConfirmTransaction).
 */
public class WithdrawFragment extends Fragment {

    private FragmentWithdrawBinding b;
    private String sourceId;
    private String sourceLabel = "";
    private long sourceBalance = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentWithdrawBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.pay_withdraw_title);
        String preferredId = getArguments() != null ? getArguments().getString("accountId") : null;
        loadSource(preferredId);

        b.btnChangeSource.setOnClickListener(v -> AccountPicker.pickChecking(requireContext(), picked -> {
            sourceId = picked.id;
            sourceBalance = picked.balance;
            sourceLabel = picked.label;
            b.tvSource.setText(picked.label);
        }));

        b.chip500k.setOnClickListener(v -> b.etAmount.setText("500000"));
        b.chip1m.setOnClickListener(v -> b.etAmount.setText("1000000"));
        b.chip2m.setOnClickListener(v -> b.etAmount.setText("2000000"));
        b.chip5m.setOnClickListener(v -> b.etAmount.setText("5000000"));

        b.btnContinue.setOnClickListener(v -> submit());
        MoneyTextWatcher.attach(b.etAmount);
    }

    private void loadSource(@Nullable String preferredId) {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        FirebaseFirestore.getInstance().collection("accounts")
                .whereEqualTo("ownerId", uid)
                .whereEqualTo("type", "CHECKING")
                .get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    DocumentSnapshot chosen = null;
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        if (!"ACTIVE".equals(FirestoreUtils.getString(d, "status", "ACTIVE"))) continue;
                        if (preferredId != null && preferredId.equals(d.getId())) {
                            chosen = d;
                            break;
                        }
                        if (chosen == null) chosen = d;
                    }
                    if (chosen == null) {
                        b.tvSource.setText(R.string.common_no_checking);
                        b.btnContinue.setEnabled(false);
                        return;
                    }
                    sourceId = chosen.getId();
                    sourceBalance = FirestoreUtils.getLong(chosen, "balance");
                    sourceLabel = "TK •••" + FirestoreUtils.shortNumber(chosen)
                            + " (" + MoneyFormatter.format(sourceBalance) + ")";
                    b.tvSource.setText(sourceLabel);
                });
    }

    private void submit() {
        if (sourceId == null) {
            Toast.makeText(requireContext(), R.string.common_no_checking, Toast.LENGTH_SHORT).show();
            return;
        }
        long amount = MoneyFormatter.parse(b.etAmount.getText() == null ? "" : b.etAmount.getText().toString());
        if (amount <= 0) {
            b.tilAmount.setError("Số tiền rút phải lớn hơn 0");
            return;
        }
        if (amount > sourceBalance) {
            b.tilAmount.setError("Số dư không đủ");
            return;
        }
        b.tilAmount.setError(null);
        String note = b.etNote.getText() == null ? "" : b.etNote.getText().toString().trim();

        TxRequest req = new TxRequest.Builder()
                .type(TxType.WITHDRAW)
                .from(sourceId)
                .amount(amount)
                .meta("fromLabel", sourceLabel)
                .meta("toLabel", "Rút tiền mặt")
                .meta("note", note.isEmpty() ? "Rút tiền từ tài khoản" : note)
                .build();
        TxNavigator.open(this, req);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

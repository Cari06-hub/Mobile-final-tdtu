package com.tdtu.mobilebanking.utility;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.AccountPicker;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.MoneyTextWatcher;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentInterbankTransferBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * C8 - Chuyển khoản liên ngân hàng qua banks & externalAccounts (SeedData).
 */
public class InterbankTransferFragment extends Fragment {

    private FragmentInterbankTransferBinding b;
    private final List<BankItem> banks = new ArrayList<>();
    private BankItem selectedBank;
    private String verifiedAccNo;
    private String verifiedHolderName;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentInterbankTransferBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.util_interbank_title);
        loadBanks();

        b.btnPickBank.setOnClickListener(v -> showBankPicker());
        b.btnLookup.setOnClickListener(v -> lookupExternalAccount());
        b.btnSampleVcb.setOnClickListener(v -> fillSample("VCB", "0071000123456"));
        b.btnContinue.setOnClickListener(v -> submit());
        MoneyTextWatcher.attach(b.etAmount);
    }

    private void loadBanks() {
        FirebaseFirestore.getInstance().collection("banks")
                .orderBy("order", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    banks.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        banks.add(new BankItem(
                                FirestoreUtils.getString(d, "code", d.getId()),
                                FirestoreUtils.getString(d, "shortName", d.getId()),
                                FirestoreUtils.getString(d, "name", "")));
                    }
                    if (!banks.isEmpty() && selectedBank == null) {
                        selectBank(banks.get(0));
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void showBankPicker() {
        if (banks.isEmpty()) {
            Toast.makeText(requireContext(), "Chưa có danh sách ngân hàng (hãy chạy SeedData).", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[banks.size()];
        for (int i = 0; i < banks.size(); i++) {
            BankItem item = banks.get(i);
            labels[i] = item.shortName + " (" + item.code + ")";
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.util_interbank_bank)
                .setItems(labels, (dlg, which) -> selectBank(banks.get(which)))
                .show();
    }

    private void selectBank(BankItem bank) {
        selectedBank = bank;
        verifiedAccNo = null;
        verifiedHolderName = null;
        b.tvReceiverName.setVisibility(View.GONE);
        b.btnPickBank.setText(bank.shortName + " (" + bank.code + ")");
    }

    private void fillSample(String code, String accNo) {
        for (BankItem item : banks) {
            if (code.equals(item.code)) {
                selectBank(item);
                break;
            }
        }
        b.etAccNo.setText(accNo);
        lookupExternalAccount();
    }

    private void lookupExternalAccount() {
        if (selectedBank == null) {
            Toast.makeText(requireContext(), "Vui lòng chọn ngân hàng nhận.", Toast.LENGTH_SHORT).show();
            return;
        }
        String accNo = b.etAccNo.getText() == null ? "" : b.etAccNo.getText().toString().trim();
        if (accNo.isEmpty()) {
            b.tilAccNo.setError("Nhập số tài khoản nhận");
            return;
        }
        b.tilAccNo.setError(null);
        verifiedAccNo = null;
        b.tvReceiverName.setVisibility(View.GONE);
        b.btnLookup.setEnabled(false);

        String docId = selectedBank.code + "_" + accNo;
        FirebaseFirestore.getInstance().collection("externalAccounts").document(docId).get()
                .addOnSuccessListener(doc -> {
                    if (b == null) return;
                    b.btnLookup.setEnabled(true);
                    if (!doc.exists()) {
                        b.tilAccNo.setError("Không tìm thấy TK tại " + selectedBank.shortName);
                        return;
                    }
                    verifiedAccNo = accNo;
                    verifiedHolderName = FirestoreUtils.getString(doc, "holderName", "Khách hàng ngoài");
                    b.tvReceiverName.setText("Người nhận: " + verifiedHolderName);
                    b.tvReceiverName.setVisibility(View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    if (b == null) return;
                    b.btnLookup.setEnabled(true);
                    b.tilAccNo.setError(e.getMessage());
                });
    }

    private void submit() {
        if (selectedBank == null || verifiedAccNo == null) {
            b.tilAccNo.setError("Vui lòng tra cứu tài khoản ngân hàng nhận trước");
            return;
        }
        long amount = MoneyFormatter.parse(b.etAmount.getText() == null ? "" : b.etAmount.getText().toString());
        if (amount <= 0) {
            b.tilAmount.setError("Số tiền phải lớn hơn 0");
            return;
        }
        b.tilAmount.setError(null);
        String note = b.etNote.getText() == null ? "" : b.etNote.getText().toString().trim();

        AccountPicker.pickChecking(requireContext(), source -> {
            TxRequest req = new TxRequest.Builder()
                    .type(TxType.TRANSFER_EXTERNAL)
                    .from(source.id)
                    .amount(amount)
                    .meta("bankCode", selectedBank.code)
                    .meta("toAccountNumber", verifiedAccNo)
                    .meta("toName", verifiedHolderName)
                    .meta("fromLabel", source.label)
                    .meta("toLabel", selectedBank.shortName + " - " + verifiedHolderName + " (" + verifiedAccNo + ")")
                    .meta("note", note.isEmpty() ? "Chuyển liên ngân hàng " + selectedBank.shortName : note)
                    .build();
            TxNavigator.open(this, req);
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    private static final class BankItem {
        final String code, shortName, fullName;

        BankItem(String code, String shortName, String fullName) {
            this.code = code;
            this.shortName = shortName;
            this.fullName = fullName;
        }
    }
}

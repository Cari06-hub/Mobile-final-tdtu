package com.tdtu.mobilebanking.utility;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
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
import com.tdtu.mobilebanking.common.ui.BankLogo;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentInterbankTransferBinding;
import com.tdtu.mobilebanking.databinding.ItemBankBinding;
import com.tdtu.mobilebanking.databinding.SheetBankPickerBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * C8 - Chuyển khoản liên ngân hàng qua banks & externalAccounts (SeedData).
 * Chọn ngân hàng trong bottom sheet có logo + ô tìm kiếm; tra tên chủ TK khi bấm Tra cứu,
 * bấm Xong trên bàn phím hoặc khi rời ô số tài khoản.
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

        b.cardPickBank.setOnClickListener(v -> showBankPicker());
        b.btnLookup.setOnClickListener(v -> lookupExternalAccount());
        b.etAccNo.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) lookupExternalAccount();
            return false;
        });
        b.etAccNo.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && verifiedAccNo == null && accNoInput().length() >= 6) lookupExternalAccount();
        });
        // Sửa số tài khoản thì kết quả tra cứu cũ không còn đúng
        b.etAccNo.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (verifiedAccNo != null && !verifiedAccNo.equals(s.toString().trim())) {
                    verifiedAccNo = null;
                    verifiedHolderName = null;
                    b.tvReceiverName.setVisibility(View.GONE);
                }
            }
        });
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
                                FirestoreUtils.getString(d, "name", ""),
                                d.getString("color"),
                                d.getString("logoUrl")));
                    }
                })
                .addOnFailureListener(e -> {
                    if (b == null || !isAdded()) return;
                    Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void showBankPicker() {
        if (banks.isEmpty()) {
            Toast.makeText(requireContext(), R.string.util_interbank_no_banks, Toast.LENGTH_LONG).show();
            loadBanks();
            return;
        }
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        SheetBankPickerBinding sb = SheetBankPickerBinding.inflate(getLayoutInflater());
        sheet.setContentView(sb.getRoot());
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);

        BankAdapter adapter = new BankAdapter(bank -> {
            selectBank(bank);
            sheet.dismiss();
        });
        sb.rvBanks.setLayoutManager(new LinearLayoutManager(requireContext()));
        sb.rvBanks.setAdapter(adapter);
        adapter.submit(banks);
        sb.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) { }
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                List<BankItem> filtered = new ArrayList<>();
                for (BankItem it : banks) {
                    if (q.isEmpty() || it.code.toLowerCase(Locale.ROOT).contains(q)
                            || it.shortName.toLowerCase(Locale.ROOT).contains(q)
                            || it.fullName.toLowerCase(Locale.ROOT).contains(q)) {
                        filtered.add(it);
                    }
                }
                adapter.submit(filtered);
            }
        });
        sheet.show();
    }

    private void selectBank(BankItem bank) {
        selectedBank = bank;
        verifiedAccNo = null;
        verifiedHolderName = null;
        b.tvReceiverName.setVisibility(View.GONE);
        b.tvBankName.setText(bank.shortName + " (" + bank.code + ")");
        b.tvBankFullName.setText(bank.fullName);
        BankLogo.bind(b.pickLogo, bank.code, bank.shortName, bank.color, bank.logoUrl);
        if (accNoInput().length() >= 6) lookupExternalAccount();
    }

    private String accNoInput() {
        return b.etAccNo.getText() == null ? "" : b.etAccNo.getText().toString().trim();
    }

    private void lookupExternalAccount() {
        if (selectedBank == null) {
            Toast.makeText(requireContext(), "Vui lòng chọn ngân hàng nhận.", Toast.LENGTH_SHORT).show();
            return;
        }
        String accNo = accNoInput();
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
        @Nullable final String color, logoUrl;

        BankItem(String code, String shortName, String fullName,
                 @Nullable String color, @Nullable String logoUrl) {
            this.code = code;
            this.shortName = shortName;
            this.fullName = fullName;
            this.color = color;
            this.logoUrl = logoUrl;
        }
    }

    private interface OnBankClick {
        void onClick(BankItem bank);
    }

    private final class BankAdapter extends RecyclerView.Adapter<BankAdapter.VH> {
        private final List<BankItem> items = new ArrayList<>();
        private final OnBankClick click;

        BankAdapter(OnBankClick click) {
            this.click = click;
        }

        void submit(List<BankItem> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemBankBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            BankItem it = items.get(position);
            h.vb.tvShortName.setText(it.shortName + " (" + it.code + ")");
            h.vb.tvFullName.setText(it.fullName);
            h.vb.ivSelected.setVisibility(selectedBank != null && selectedBank.code.equals(it.code)
                    ? View.VISIBLE : View.GONE);
            BankLogo.bind(h.vb.logo, it.code, it.shortName, it.color, it.logoUrl);
            h.vb.getRoot().setOnClickListener(v -> click.onClick(it));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final ItemBankBinding vb;

            VH(ItemBankBinding vb) {
                super(vb.getRoot());
                this.vb = vb;
            }
        }
    }
}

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
import com.tdtu.mobilebanking.databinding.FragmentTransferBinding;
import com.tdtu.mobilebanking.transaction.TransactionRepository;

/**
 * B - Chuyển khoản nội bộ qua tra cứu accountDirectory/{accountNumber}.
 */
public class TransferFragment extends Fragment {

    private FragmentTransferBinding b;
    private final TransactionRepository txRepo = new TransactionRepository();
    private String sourceId;
    private String sourceLabel = "";
    /** Tên người gửi, lưu vào meta.fromName để người nhận thấy "Nhận từ TÊN" trong lịch sử. */
    private String senderName = "";
    private long sourceBalance = 0;

    private String targetAccountId;
    private String targetOwnerId;
    private String targetLabel;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentTransferBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String me = FirestoreUtils.uid();
        if (me != null) {
            FirebaseFirestore.getInstance().collection("users").document(me).get()
                    .addOnSuccessListener(doc -> senderName = FirestoreUtils.getString(doc, "fullName", ""));
        }
        ScreenHeader.bind(this, b.header, R.string.pay_transfer_title);
        String argAccId = getArguments() != null ? getArguments().getString("accountId") : null;
        loadInitialSource(argAccId);

        b.btnChangeSource.setOnClickListener(v -> AccountPicker.pickChecking(requireContext(), picked -> {
            sourceId = picked.id;
            sourceBalance = picked.balance;
            sourceLabel = picked.label;
            b.tvSource.setText(picked.label);
        }));

        b.btnLookup.setOnClickListener(v -> lookupReceiver());
        // Sửa số TK sau khi đã tra cứu thì phải tra lại, tránh chuyển nhầm vào TK cũ
        b.etReceiverAcc.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (targetAccountId != null) {
                    targetAccountId = null;
                    b.tvReceiverName.setVisibility(View.GONE);
                }
            }
        });
        b.btnContinue.setOnClickListener(v -> submit());
        MoneyTextWatcher.attach(b.etAmount);
    }

    private void loadInitialSource(@Nullable String preferredId) {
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

    private void lookupReceiver() {
        String accNo = b.etReceiverAcc.getText() == null
                ? "" : b.etReceiverAcc.getText().toString().trim();
        if (accNo.isEmpty()) {
            b.tilReceiver.setError("Nhập số tài khoản người nhận");
            return;
        }
        b.tilReceiver.setError(null);
        b.btnLookup.setEnabled(false);
        targetAccountId = null;
        b.tvReceiverName.setVisibility(View.GONE);

        txRepo.lookupDirectory(accNo, new TransactionRepository.Result<DocumentSnapshot>() {
            @Override
            public void onSuccess(DocumentSnapshot doc) {
                if (b == null) return;
                b.btnLookup.setEnabled(true);
                String accId = doc.getString("accountId");
                String status = FirestoreUtils.getString(doc, "status", "ACTIVE");
                String dirType = FirestoreUtils.getString(doc, "type", "CHECKING");
                if (accId == null || accId.equals(sourceId)) {
                    b.tilReceiver.setError("Không thể chuyển tới chính tài khoản nguồn.");
                    return;
                }
                if (!"ACTIVE".equals(status)) {
                    b.tilReceiver.setError("Tài khoản người nhận đang tạm khóa.");
                    return;
                }
                if (!"CHECKING".equals(dirType) && !"SAVING".equals(dirType)) {
                    b.tilReceiver.setError("Chỉ hỗ trợ chuyển vào tài khoản thanh toán/tiết kiệm.");
                    return;
                }
                targetAccountId = accId;
                targetOwnerId = FirestoreUtils.getString(doc, "ownerId", "");
                String ownerName = FirestoreUtils.getString(doc, "ownerName", "");
                if (ownerName.isEmpty()) ownerName = "Khách hàng";
                targetLabel = ownerName + " - " + accNo;
                b.tvReceiverName.setText("Người nhận: " + ownerName);
                b.tvReceiverName.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(String code, String message) {
                if (b == null) return;
                b.btnLookup.setEnabled(true);
                b.tilReceiver.setError(message);
            }
        });
    }

    private void submit() {
        if (sourceId == null) {
            Toast.makeText(requireContext(), R.string.common_no_checking, Toast.LENGTH_SHORT).show();
            return;
        }
        if (targetAccountId == null) {
            b.tilReceiver.setError("Vui lòng bấm Kiểm tra để xác minh tài khoản nhận");
            return;
        }
        long amount = MoneyFormatter.parse(b.etAmount.getText() == null
                ? "" : b.etAmount.getText().toString());
        if (amount <= 0) {
            b.tilAmount.setError("Số tiền phải lớn hơn 0");
            return;
        }
        if (amount > sourceBalance) {
            b.tilAmount.setError("Số dư tài khoản nguồn không đủ");
            return;
        }
        b.tilAmount.setError(null);
        String note = b.etNote.getText() == null ? "" : b.etNote.getText().toString().trim();

        TxRequest req = new TxRequest.Builder()
                .type(TxType.TRANSFER_INTERNAL)
                .from(sourceId)
                .to(targetAccountId)
                .amount(amount)
                .meta("toOwnerId", targetOwnerId)
                .meta("fromLabel", sourceLabel)
                .meta("toLabel", targetLabel)
                .meta("fromName", senderName)
                .meta("note", note.isEmpty() ? "Chuyển khoản nội bộ" : note)
                .build();
        TxNavigator.open(this, req);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

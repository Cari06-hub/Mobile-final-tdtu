package com.tdtu.mobilebanking.utility;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.AccountPicker;
import com.tdtu.mobilebanking.common.DateUtils;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.common.ui.AccountCardAdapter;
import com.tdtu.mobilebanking.common.ui.ErrorStateView;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentBillPaymentBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * C4 - Thanh toán hóa đơn điện/nước từ collection bills (SeedData).
 */
public class BillPaymentFragment extends Fragment {

    private FragmentBillPaymentBinding b;
    private AccountCardAdapter adapter;
    private final Map<String, DocumentSnapshot> billDocs = new HashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentBillPaymentBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.util_bills_title);
        adapter = new AccountCardAdapter(item -> payBill(billDocs.get(item.id)));
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        b.btnSearch.setOnClickListener(v -> loadBills(textOfCode()));
        b.etCode.setOnEditorActionListener((v, actionId, e) -> {
            loadBills(textOfCode());
            return true;
        });
        // Chỉ hiện hóa đơn của mã khách hàng được nhập, không liệt kê hóa đơn của người khác
        b.tvEmpty.setText("Nhập mã khách hàng trên hóa đơn điện/nước để tra cứu.");
        b.tvEmpty.setVisibility(View.VISIBLE);
    }

    private void loadBills(String filterCode) {
        if (filterCode.isEmpty()) {
            b.etCode.setError("Nhập mã khách hàng");
            return;
        }
        ErrorStateView.hide(b.errorView);
        b.tvEmpty.setVisibility(View.GONE);
        b.progress.setVisibility(View.VISIBLE);
        setInputsEnabled(false);
        FirebaseFirestore.getInstance().collection("bills")
                .whereEqualTo("customerCode", filterCode.toUpperCase(java.util.Locale.ROOT))
                .whereEqualTo("status", "UNPAID")
                .get()
                .addOnSuccessListener(snap -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    setInputsEnabled(true);
                    billDocs.clear();
                    List<AccountCardAdapter.CardItem> items = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String code = FirestoreUtils.getString(d, "customerCode", "");
                        billDocs.put(d.getId(), d);
                        String type = FirestoreUtils.getString(d, "type", "");
                        String provider = FirestoreUtils.getString(d, "provider", "");
                        String period = FirestoreUtils.getString(d, "period", "");
                        long amount = FirestoreUtils.getLong(d, "amount");
                        long dueMillis = FirestoreUtils.getMillis(d, "dueDate");

                        String title = ("ELECTRIC".equals(type) ? "Tiền điện" : "Tiền nước")
                                + " • " + provider;
                        String subtitle = "Mã KH: " + code + " | Kỳ: " + period;
                        String note = dueMillis > 0 ? "Hạn thanh toán: " + DateUtils.formatDay(dueMillis) : "";
                        items.add(new AccountCardAdapter.CardItem(
                                d.getId(), title, subtitle, MoneyFormatter.format(amount), note));
                    }
                    b.tvEmpty.setText(R.string.util_bills_empty);
                    b.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                    adapter.submit(items);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    setInputsEnabled(true);
                    b.tvEmpty.setVisibility(View.GONE);
                    ErrorStateView.show(b.errorView, e.getMessage(), () -> loadBills(filterCode));
                });
    }

    private void setInputsEnabled(boolean enabled) {
        b.btnSearch.setEnabled(enabled);
    }

    private void payBill(@Nullable DocumentSnapshot bill) {
        if (bill == null) return;
        String code = FirestoreUtils.getString(bill, "customerCode", "");
        String provider = FirestoreUtils.getString(bill, "provider", "");
        String period = FirestoreUtils.getString(bill, "period", "");
        long amount = FirestoreUtils.getLong(bill, "amount");

        AccountPicker.pickChecking(requireContext(), source -> {
            TxRequest req = new TxRequest.Builder()
                    .type(TxType.BILL)
                    .from(source.id)
                    .amount(amount)
                    .meta("billId", bill.getId())
                    .meta("fromLabel", source.label)
                    .meta("toLabel", provider + " - " + code)
                    .meta("note", "Thanh toán hóa đơn " + provider + " (" + code + " - " + period + ")")
                    .build();
            TxNavigator.open(this, req);
        });
    }

    private String textOfCode() {
        return b.etCode.getText() == null ? "" : b.etCode.getText().toString().trim();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

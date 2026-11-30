package com.tdtu.mobilebanking.payment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.ui.AccountCardAdapter;
import com.tdtu.mobilebanking.common.ui.ErrorStateView;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentAccountListBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * B - Danh sách tất cả tài khoản (Thanh toán, Tiết kiệm, Vay) của khách hàng.
 */
public class AccountListFragment extends Fragment {

    private FragmentAccountListBinding b;
    private AccountCardAdapter adapter;
    private ListenerRegistration reg;
    private final Map<String, String> typeById = new HashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentAccountListBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.pay_accounts_title);
        b.summaryLabel.setText(R.string.pay_accounts_total_checking);
        b.summaryValue.setText(MoneyFormatter.format(0));

        adapter = new AccountCardAdapter(this::openAccount);
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        b.actionButton.setVisibility(View.VISIBLE);
        b.actionButton.setText(R.string.pay_action_transfer);
        b.actionButton.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_accountList_to_transfer));

        listenAccounts();
    }

    private void listenAccounts() {
        if (reg != null) {
            reg.remove();
            reg = null;
        }
        String uid = FirestoreUtils.uid();
        if (uid == null) {
            b.progress.setVisibility(View.GONE);
            return;
        }
        ErrorStateView.hide(b.errorView);
        b.emptyText.setVisibility(View.GONE);
        b.progress.setVisibility(View.VISIBLE);
        reg = FirebaseFirestore.getInstance().collection("accounts")
                .whereEqualTo("ownerId", uid)
                .addSnapshotListener((snap, e) -> {
                    if (b == null) return;
                    b.progress.setVisibility(View.GONE);
                    if (e != null || snap == null) {
                        b.emptyText.setVisibility(View.GONE);
                        ErrorStateView.show(b.errorView,
                                e != null ? e.getMessage() : null, this::listenAccounts);
                        return;
                    }
                    ErrorStateView.hide(b.errorView);
                    typeById.clear();
                    long totalChecking = 0;
                    List<AccountCardAdapter.CardItem> cards = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String type = FirestoreUtils.getString(d, "type", "CHECKING");
                        String status = FirestoreUtils.getString(d, "status", "ACTIVE");
                        String accNo = FirestoreUtils.getString(d, "accountNumber", "•••" + FirestoreUtils.shortNumber(d));
                        typeById.put(d.getId(), type);

                        long displayAmount;
                        String title;
                        if ("MORTGAGE".equals(type)) {
                            title = "Khoản vay thế chấp";
                            displayAmount = d.contains("outstanding")
                                    ? FirestoreUtils.getLong(d, "outstanding")
                                    : FirestoreUtils.getLong(d, "principal");
                        } else if ("SAVING".equals(type)) {
                            title = "Sổ tiết kiệm";
                            displayAmount = FirestoreUtils.getLong(d, "balance");
                        } else {
                            title = "Tài khoản thanh toán";
                            displayAmount = FirestoreUtils.getLong(d, "balance");
                            if ("ACTIVE".equals(status)) totalChecking += displayAmount;
                        }
                        String note = "SAVING".equals(type) && displayAmount <= 0
                                ? getString(R.string.saving_settled_badge)
                                : ("ACTIVE".equals(status) ? "" : "Trạng thái: " + status);
                        cards.add(new AccountCardAdapter.CardItem(
                                d.getId(), title, "Số TK: " + accNo,
                                MoneyFormatter.format(displayAmount), note));
                    }
                    b.summaryValue.setText(MoneyFormatter.format(totalChecking));
                    b.emptyText.setText(R.string.pay_accounts_empty);
                    b.emptyText.setVisibility(cards.isEmpty() ? View.VISIBLE : View.GONE);
                    adapter.submit(cards);
                });
    }

    private void openAccount(AccountCardAdapter.CardItem item) {
        String type = typeById.get(item.id);
        if ("SAVING".equals(type)) {
            DeepLinkRouter.navigate(NavHostFragment.findNavController(this), DeepLinkRouter.SAVING);
        } else if ("MORTGAGE".equals(type)) {
            DeepLinkRouter.navigate(NavHostFragment.findNavController(this), DeepLinkRouter.MORTGAGE);
        } else {
            Bundle args = new Bundle();
            args.putString("accountId", item.id);
            NavHostFragment.findNavController(this)
                    .navigate(R.id.action_accountList_to_checkingDetail, args);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (reg != null) reg.remove();
        b = null;
    }
}

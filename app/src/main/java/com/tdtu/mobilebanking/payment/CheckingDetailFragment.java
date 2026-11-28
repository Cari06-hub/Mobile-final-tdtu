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

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DateUtils;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentCheckingDetailBinding;

/**
 * B - Chi tiết tài khoản thanh toán + lối tắt Nạp tiền (VNPay), Chuyển khoản, Rút tiền, Lịch sử.
 */
public class CheckingDetailFragment extends Fragment {

    private FragmentCheckingDetailBinding b;
    private ListenerRegistration reg;
    private String accountId;
    private String accountNumber = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentCheckingDetailBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.pay_checking_detail_title);
        accountId = getArguments() != null ? getArguments().getString("accountId") : null;
        if (accountId == null || accountId.isEmpty()) {
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }

        reg = FirebaseFirestore.getInstance().collection("accounts").document(accountId)
                .addSnapshotListener((doc, e) -> {
                    if (b == null) return;
                    if (e != null) {
                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (doc == null || !doc.exists()) return;
                    accountNumber = FirestoreUtils.getString(doc, "accountNumber", accountId);
                    long balance = FirestoreUtils.getLong(doc, "balance");
                    long dailyLimit = FirestoreUtils.getLong(doc, "dailyLimit");
                    String status = FirestoreUtils.getString(doc, "status", "ACTIVE");

                    b.tvBalance.setText(MoneyFormatter.format(balance));
                    b.tvAccountNumber.setText(getString(R.string.pay_checking_number, accountNumber));
                    b.tvDailyLimit.setText(getString(R.string.pay_checking_limit, MoneyFormatter.format(dailyLimit)));
                    b.tvStatus.setText(getString(R.string.pay_checking_status, status));
                });

        b.btnDeposit.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("accountId", accountId);
            args.putString("accountNumber", accountNumber);
            NavHostFragment.findNavController(this).navigate(R.id.action_checkingDetail_to_vnpay, args);
        });

        b.btnTransfer.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("accountId", accountId);
            NavHostFragment.findNavController(this).navigate(R.id.action_checkingDetail_to_transfer, args);
        });

        b.btnWithdraw.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("accountId", accountId);
            args.putString("accountNumber", accountNumber);
            NavHostFragment.findNavController(this).navigate(R.id.action_checkingDetail_to_withdraw, args);
        });

        b.btnHistory.setOnClickListener(v -> DeepLinkRouter.navigate(
                NavHostFragment.findNavController(this),
                DeepLinkRouter.history(DateUtils.monthKey(System.currentTimeMillis()), accountId)));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (reg != null) reg.remove();
        b = null;
    }
}

package com.tdtu.mobilebanking.common.home;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.ResultCallback;
import com.tdtu.mobilebanking.databinding.FragmentHomeBinding;
import com.tdtu.mobilebanking.seed.SeedData;

import java.util.Arrays;
import java.util.List;

/**
 * Trang chủ khách hàng theo Figma SHA Bank: lời chào, thẻ tổng tài sản, thao tác nhanh, lưới dịch vụ.
 * Ô nào mà module chưa merge thì hiện thông báo "đang hoàn thiện" thay vì crash.
 */
public class HomeFragment extends Fragment {

    /** Hồ sơ khách (A5) nằm ở graph nav_account của A, chưa có deepLink nên mở bằng id. */
    private static final String ROUTE_PROFILE = "profile";

    private FragmentHomeBinding b;

    /** Hàng thao tác nhanh dưới thẻ số dư (vị trí "Services rapides" trong Figma). */
    private static final List<HomeMenuAdapter.MenuItem> QUICK = Arrays.asList(
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_transfer, R.string.tile_transfer, DeepLinkRouter.TRANSFER),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_up, R.string.tile_interbank, DeepLinkRouter.INTERBANK),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_wallet, R.string.tile_accounts, DeepLinkRouter.ACCOUNTS),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_clock, R.string.tile_history, DeepLinkRouter.HISTORY)
    );

    /** Lưới "Dịch vụ tài chính" (Figma). */
    private static final List<HomeMenuAdapter.MenuItem> MENU = Arrays.asList(
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_bill, R.string.tile_bills, DeepLinkRouter.PAY_BILLS),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_phone, R.string.tile_phone, DeepLinkRouter.PAY_PHONE),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_savings, R.string.tile_saving, DeepLinkRouter.SAVING),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_loan, R.string.tile_mortgage, DeepLinkRouter.MORTGAGE),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_calendar, R.string.tile_rates, DeepLinkRouter.SAVING_RATES),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_ticket, R.string.tile_booking, DeepLinkRouter.BOOKING),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_pin, R.string.tile_branches, DeepLinkRouter.BRANCHES),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_sha_ai, R.string.tile_chatbot, DeepLinkRouter.CHATBOT)
    );

    private boolean balanceHidden = false;
    private long totalBalance = -1;
    @Nullable private String accountNumber;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentHomeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        b.quickGrid.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        b.quickGrid.setAdapter(new HomeMenuAdapter(QUICK, this::openRoute));
        b.menuGrid.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        b.menuGrid.setAdapter(new HomeMenuAdapter(MENU, this::openRoute));
        b.btnProfile.setOnClickListener(v -> openRoute(ROUTE_PROFILE));
        b.bannerSaving.setOnClickListener(v -> openRoute(DeepLinkRouter.SAVING));
        b.cardBalance.setOnClickListener(v -> openRoute(DeepLinkRouter.ACCOUNTS));
        b.btnToggleBalance.setOnClickListener(v -> {
            balanceHidden = !balanceHidden;
            renderBalance();
        });
        b.btnCopyAccount.setOnClickListener(v -> copyAccountNumber());
        loadGreeting();
        loadBalance();
    }

    private void openRoute(String route) {
        if (ROUTE_PROFILE.equals(route)) {
            NavHostFragment.findNavController(this).navigate(R.id.nav_account);
            return;
        }
        boolean ok = DeepLinkRouter.navigate(NavHostFragment.findNavController(this), route);
        if (!ok) {
            Toast.makeText(requireContext(), R.string.common_feature_not_ready, Toast.LENGTH_SHORT).show();
        }
    }

    /** Đọc users/{uid}.fullName (schema của A). Không có thì giữ lời chào mặc định. */
    private void loadGreeting() {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (b == null || !doc.exists()) return;
                    String name = FirestoreUtils.getString(doc, "fullName", "");
                    if (!name.isEmpty()) b.greeting.setText(getString(R.string.home_greeting, name));
                    if ("officer".equals(FirestoreUtils.getString(doc, "role", ""))) {
                        setupSeedButton();
                    }
                });
    }

    /** Tổng số dư các tài khoản thanh toán + tiết kiệm đang hoạt động (không tính khoản vay). */
    private void loadBalance() {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        FirebaseFirestore.getInstance().collection("accounts")
                .whereEqualTo("ownerId", uid)
                .get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    long sum = 0;
                    String number = null;
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String type = FirestoreUtils.getString(d, "type", "");
                        String status = FirestoreUtils.getString(d, "status", "ACTIVE");
                        if ("CLOSED".equals(status)) continue;
                        if ("CHECKING".equals(type) || "SAVING".equals(type)) {
                            sum += FirestoreUtils.getLong(d, "balance");
                        }
                        if ("CHECKING".equals(type) && number == null) {
                            String n = d.getString("accountNumber");
                            number = (n == null || n.isEmpty()) ? d.getId() : n;
                        }
                    }
                    totalBalance = sum;
                    accountNumber = number;
                    renderBalance();
                });
    }

    private void renderBalance() {
        if (b == null) return;
        if (totalBalance >= 0) {
            b.tvTotalBalance.setText(balanceHidden
                    ? getString(R.string.home_balance_hidden)
                    : MoneyFormatter.format(totalBalance));
        }
        b.tvAccountNumber.setText(accountNumber == null ? "—" : groupDigits(accountNumber));
    }

    /** "012345678901" -> "0123 4567 8901" cho dễ đọc. */
    private static String groupDigits(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && i % 4 == 0) out.append(' ');
            out.append(s.charAt(i));
        }
        return out.toString();
    }

    private void copyAccountNumber() {
        if (accountNumber == null) return;
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("account", accountNumber));
        Toast.makeText(requireContext(), R.string.home_account_copied, Toast.LENGTH_SHORT).show();
    }

    /** C7 - Nút nạp dữ liệu mẫu, chỉ hiện ở bản debug (APK release không có). */
    private void setupSeedButton() {
        boolean debuggable = (requireContext().getApplicationInfo().flags
                & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!debuggable) return;
        b.seedButton.setVisibility(View.VISIBLE);
        b.seedButton.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.seed_confirm)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_ok, (d, w) -> runSeed())
                .show());
    }

    private void runSeed() {
        b.seedButton.setEnabled(false);
        SeedData.uploadAll(FirebaseFirestore.getInstance(), new ResultCallback<Integer>() {
            @Override
            public void onSuccess(Integer count) {
                if (b == null) return;
                b.seedButton.setEnabled(true);
                Toast.makeText(requireContext(), getString(R.string.seed_done, count), Toast.LENGTH_LONG).show();
            }

            @Override
            public void onError(Exception e) {
                if (b == null) return;
                b.seedButton.setEnabled(true);
                Toast.makeText(requireContext(),
                        getString(R.string.common_error_format, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

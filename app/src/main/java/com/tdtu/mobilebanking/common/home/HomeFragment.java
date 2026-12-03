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
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DateUtils;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.ResultCallback;
import com.tdtu.mobilebanking.common.StatusBars;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.databinding.FragmentHomeBinding;
import com.tdtu.mobilebanking.databinding.ItemHomeTxBinding;
import com.tdtu.mobilebanking.seed.SeedData;
import com.tdtu.mobilebanking.transaction.ConfirmTransactionFragment;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Trang chủ khách hàng theo Figma SHA Bank (bản xanh lá): header chào khách, card tài khoản thanh toán
 * mặc định (số dư + Chuyển/Nạp/Rút), lưới dịch vụ, banner, giao dịch gần đây, thanh điều hướng dưới.
 * Ô nào mà module chưa có thì hiện thông báo "đang hoàn thiện" thay vì crash.
 */
public class HomeFragment extends Fragment {

    /** Hồ sơ khách (A5) nằm ở graph nav_account của A, chưa có deepLink nên mở bằng id. */
    private static final String ROUTE_PROFILE = "profile";
    private static final int RECENT_COUNT = 3;

    private FragmentHomeBinding b;

    /** Lưới "Dịch vụ" (Figma): 3 ô xanh ngân hàng, 3 ô vàng thanh toán, 2 ô hồng tiện ích. */
    private static final List<HomeMenuAdapter.MenuItem> MENU = Arrays.asList(
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_bank, R.drawable.bg_g_tile_green, R.string.tile_interbank, DeepLinkRouter.INTERBANK),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_sprout, R.drawable.bg_g_tile_green, R.string.tile_saving, DeepLinkRouter.SAVING),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_house, R.drawable.bg_g_tile_green, R.string.tile_mortgage, DeepLinkRouter.MORTGAGE),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_bolt, R.drawable.bg_g_tile_amber, R.string.tile_bills, DeepLinkRouter.PAY_BILLS),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_phone, R.drawable.bg_g_tile_amber, R.string.tile_phone, DeepLinkRouter.PAY_PHONE),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_ticket, R.drawable.bg_g_tile_amber, R.string.tile_booking, DeepLinkRouter.BOOKING),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_pin2, R.drawable.bg_g_tile_pink, R.string.tile_branches, DeepLinkRouter.BRANCHES),
            new HomeMenuAdapter.MenuItem(R.drawable.ic_g_chat2, R.drawable.bg_g_tile_pink, R.string.tile_chatbot, DeepLinkRouter.CHATBOT)
    );

    private boolean balanceHidden = false;
    private long checkingBalance = -1;
    @Nullable private String accountNumber;
    @Nullable private String checkingId;
    private final Set<String> myAccountIds = new HashSet<>();
    @Nullable private ListenerRegistration accountsReg;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentHomeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        b.menuGrid.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        b.menuGrid.setAdapter(new HomeMenuAdapter(MENU, this::openRoute));

        b.btnProfile.setOnClickListener(v -> openRoute(ROUTE_PROFILE));
        b.btnNotifications.setOnClickListener(v -> openRoute(DeepLinkRouter.HISTORY));
        b.cardBalance.setOnClickListener(v -> openRoute(DeepLinkRouter.ACCOUNTS));
        b.tvAccountNumber.setOnClickListener(v -> copyAccountNumber());
        b.btnToggleBalance.setOnClickListener(v -> {
            balanceHidden = !balanceHidden;
            renderBalance();
        });
        b.btnActTransfer.setOnClickListener(v -> openRoute(DeepLinkRouter.TRANSFER));
        b.btnActDeposit.setOnClickListener(v -> openDeposit());
        b.btnActWithdraw.setOnClickListener(v -> openRoute(DeepLinkRouter.WITHDRAW));

        b.bannerSaving.setOnClickListener(v -> openRoute(DeepLinkRouter.SAVING));
        b.bannerBills.setOnClickListener(v -> openRoute(DeepLinkRouter.PAY_BILLS));
        b.btnSeeAll.setOnClickListener(v -> openRoute(DeepLinkRouter.HISTORY));

        b.navHistory.setOnClickListener(v -> openRoute(DeepLinkRouter.HISTORY));
        b.navAssistant.setOnClickListener(v -> openRoute(DeepLinkRouter.CHATBOT));
        b.navProfile.setOnClickListener(v -> openRoute(ROUTE_PROFILE));

        loadGreeting();
        loadAccountsThenRecent();
    }

    @Override
    public void onResume() {
        super.onResume();
        StatusBars.useDark(requireActivity());
    }

    @Override
    public void onPause() {
        super.onPause();
        StatusBars.useDefault(requireActivity());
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

    /** Nạp tiền VNPay cần biết tài khoản thanh toán nhận tiền. */
    private void openDeposit() {
        if (checkingId == null) {
            Toast.makeText(requireContext(), R.string.home_no_checking, Toast.LENGTH_SHORT).show();
            return;
        }
        openRoute(DeepLinkRouter.deposit(checkingId, accountNumber));
    }

    /** Đọc users/{uid}.fullName (schema của A). Không có thì giữ lời chào mặc định. */
    private void loadGreeting() {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (b == null || !doc.exists()) return;
                    String name = FirestoreUtils.getString(doc, "fullName", "").trim();
                    if (!name.isEmpty()) {
                        b.greeting.setText(name);
                        b.btnProfile.setText(initials(name));
                    }
                    if ("officer".equals(FirestoreUtils.getString(doc, "role", ""))) {
                        setupSeedButton();
                    }
                });
    }

    /** "Nguyễn Văn An" -> "NA" (chữ đầu của họ và tên). */
    static String initials(String fullName) {
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return "";
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase(Locale.ROOT);
    }

    /**
     * Tài khoản thanh toán (CHECKING) đầu tiên đang hoạt động là tài khoản mặc định trên card.
     * Dùng snapshot listener để số dư tự cập nhật ngay sau mỗi giao dịch (kể cả khi quay lại màn này).
     */
    private void loadAccountsThenRecent() {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        if (accountsReg != null) accountsReg.remove();
        accountsReg = FirebaseFirestore.getInstance().collection("accounts")
                .whereEqualTo("ownerId", uid)
                .addSnapshotListener((snap, e) -> {
                    if (b == null) return;
                    if (e != null || snap == null) {
                        loadRecent(uid);
                        return;
                    }
                    // Fragment được giữ trên back stack nên các trường này còn giá trị cũ: phải đặt lại
                    checkingId = null;
                    checkingBalance = -1;
                    accountNumber = null;
                    myAccountIds.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        myAccountIds.add(d.getId());
                        String type = FirestoreUtils.getString(d, "type", "");
                        String status = FirestoreUtils.getString(d, "status", "ACTIVE");
                        if ("CLOSED".equals(status) || !"CHECKING".equals(type) || checkingId != null) continue;
                        checkingId = d.getId();
                        checkingBalance = FirestoreUtils.getLong(d, "balance");
                        String n = d.getString("accountNumber");
                        accountNumber = (n == null || n.isEmpty()) ? d.getId() : n;
                    }
                    renderBalance();
                    loadRecent(uid);
                });
    }

    private void renderBalance() {
        if (b == null) return;
        if (checkingBalance >= 0) {
            b.tvTotalBalance.setText(balanceHidden
                    ? getString(R.string.home_balance_hidden)
                    : MoneyFormatter.format(checkingBalance));
        }
        b.tvAccountNumber.setText(accountNumber == null
                ? getString(R.string.home_checking_label_empty)
                : getString(R.string.home_checking_label, groupDigits(accountNumber)));
    }

    /** Cùng truy vấn với màn Lịch sử (đã có index participants + createdAt), chỉ lấy vài dòng đầu. */
    private void loadRecent(String uid) {
        FirebaseFirestore.getInstance().collection("transactions")
                .whereArrayContains("participants", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(RECENT_COUNT)
                .get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    b.recentList.removeAllViews();
                    List<DocumentSnapshot> docs = snap.getDocuments();
                    for (int i = 0; i < docs.size(); i++) {
                        addRecentRow(docs.get(i), i == docs.size() - 1);
                    }
                    b.tvRecentEmpty.setText(R.string.home_recent_empty);
                    b.tvRecentEmpty.setVisibility(docs.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    if (b == null) return;
                    b.tvRecentEmpty.setText(R.string.home_recent_error);
                    b.tvRecentEmpty.setVisibility(View.VISIBLE);
                });
    }

    private void addRecentRow(DocumentSnapshot d, boolean last) {
        ItemHomeTxBinding row = ItemHomeTxBinding.inflate(getLayoutInflater(), b.recentList, false);
        TxType type = null;
        try {
            type = TxType.valueOf(FirestoreUtils.getString(d, "type", ""));
        } catch (IllegalArgumentException ignored) { }

        String fromId = d.getString("fromAccountId");
        String toId = d.getString("toAccountId");
        boolean fromMine = fromId != null && myAccountIds.contains(fromId);
        boolean toMine = toId != null && myAccountIds.contains(toId);
        boolean own = fromMine && toMine;
        boolean outgoing = fromMine && !toMine;

        long amount = FirestoreUtils.getLong(d, "amount");
        String sign = own ? "" : (outgoing ? "−" : "+");
        row.tvAmount.setText(sign + MoneyFormatter.format(amount));
        row.tvAmount.setTextColor(requireContext().getColor(
                own || outgoing ? R.color.on_surface : R.color.accent));

        row.tvTitle.setText(type == null ? FirestoreUtils.getString(d, "type", "")
                : ConfirmTransactionFragment.typeLabel(type));
        row.tvTime.setText(timeLabel(FirestoreUtils.getMillis(d, "createdAt")));

        if (!outgoing && !own) {
            row.icon.setImageResource(R.drawable.ic_g_arrow_down);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_green);
        } else if (type == TxType.BILL) {
            row.icon.setImageResource(R.drawable.ic_g_bolt);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_amber);
        } else if (type == TxType.TOPUP_PHONE) {
            row.icon.setImageResource(R.drawable.ic_g_phone);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_amber);
        } else if (type == TxType.CHECKOUT) {
            row.icon.setImageResource(R.drawable.ic_g_ticket);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_amber);
        } else if (type == TxType.WITHDRAW) {
            row.icon.setImageResource(R.drawable.ic_g_cash);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_green);
        } else if (type == TxType.SAVING_DEPOSIT) {
            row.icon.setImageResource(R.drawable.ic_g_sprout);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_green);
        } else if (type == TxType.MORTGAGE_PAYMENT) {
            row.icon.setImageResource(R.drawable.ic_g_house);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_green);
        } else {
            row.icon.setImageResource(R.drawable.ic_g_transfer);
            row.tile.setBackgroundResource(R.drawable.bg_g_tx_green);
        }

        if (!last) row.getRoot().setBackgroundResource(R.drawable.bg_g_row_divider);
        row.getRoot().setOnClickListener(v -> openRoute(DeepLinkRouter.HISTORY));
        b.recentList.addView(row.getRoot());
    }

    private String timeLabel(long millis) {
        if (millis <= 0) return "";
        String hm = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
        long now = System.currentTimeMillis();
        String day = DateUtils.formatDay(millis);
        if (day.equals(DateUtils.formatDay(now))) return getString(R.string.home_today, hm);
        if (day.equals(DateUtils.formatDay(DateUtils.addDays(now, -1)))) return getString(R.string.home_yesterday, hm);
        return day + ", " + hm;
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
        if (accountsReg != null) {
            accountsReg.remove();
            accountsReg = null;
        }
        b = null;
    }
}

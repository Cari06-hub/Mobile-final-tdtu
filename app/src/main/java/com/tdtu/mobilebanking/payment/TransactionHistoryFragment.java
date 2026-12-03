package com.tdtu.mobilebanking.payment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DateUtils;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.common.ui.ErrorStateView;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentTransactionHistoryBinding;
import com.tdtu.mobilebanking.databinding.ItemHistoryTxBinding;
import com.tdtu.mobilebanking.databinding.ItemTxDateHeaderBinding;
import com.tdtu.mobilebanking.transaction.ConfirmTransactionFragment;
import com.tdtu.mobilebanking.transaction.TransactionRepository;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * B - Lịch sử giao dịch theo Figma (bản xanh lá) "11. Lịch sử giao dịch":
 * chip chọn tháng, lọc Tất cả / Tiền vào / Tiền ra, tổng tiền vào/ra trong tháng,
 * giao dịch nhóm theo ngày trong thẻ trắng. Vẫn nhận tham số route month (YYYY-MM) và accountId.
 */
public class TransactionHistoryFragment extends Fragment {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_IN = 1;
    private static final int FILTER_OUT = 2;
    private static final int CHIP_MONTHS = 6;

    private FragmentTransactionHistoryBinding b;
    private final TransactionRepository txRepo = new TransactionRepository();
    private final Set<String> myAccountIds = new HashSet<>();
    private final List<TxItem> loaded = new ArrayList<>();
    private TxAdapter adapter;
    /** null = tất cả các tháng (chọn qua nút lọc góc phải). */
    @Nullable
    private String selectedMonth;
    @Nullable
    private String filterAccountId;
    private int direction = FILTER_ALL;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentTransactionHistoryBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.pay_history_title);
        boolean monthFromRoute = false;
        if (getArguments() != null) {
            String m = getArguments().getString("month");
            String acc = getArguments().getString("accountId");
            if (m != null && !m.trim().isEmpty() && !"null".equals(m)) {
                selectedMonth = m;
                monthFromRoute = true;
            }
            if (acc != null && !acc.trim().isEmpty() && !"null".equals(acc)) filterAccountId = acc;
        }
        // Mặc định mở tháng hiện tại như Figma
        if (!monthFromRoute) selectedMonth = DateUtils.monthKey(System.currentTimeMillis());

        adapter = new TxAdapter();
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        b.btnFilter.setOnClickListener(v -> showMonthPicker());
        b.segAll.setOnClickListener(v -> setDirection(FILTER_ALL));
        b.segIn.setOnClickListener(v -> setDirection(FILTER_IN));
        b.segOut.setOnClickListener(v -> setDirection(FILTER_OUT));
        renderSegments();
        renderMonthChips();

        loadOwnAccountsThenHistory();
    }

    // ---------------------------------------------------------------- bộ lọc

    private void renderMonthChips() {
        LinearLayout row = b.monthChips;
        row.removeAllViews();
        // Các tháng gần nhất, cũ bên trái -> mới bên phải (Figma: 10/2026, 11/2026, 12/2026)
        List<String> keys = new ArrayList<>();
        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < CHIP_MONTHS; i++) {
            keys.add(0, DateUtils.monthKey(cal.getTimeInMillis()));
            cal.add(Calendar.MONTH, -1);
        }
        if (selectedMonth != null && !keys.contains(selectedMonth)) keys.add(0, selectedMonth);

        int pad = dp(14);
        for (String key : keys) {
            TextView chip = new TextView(requireContext());
            boolean on = key.equals(selectedMonth);
            chip.setText(monthLabel(key));
            chip.setTextSize(12);
            chip.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.be_vietnam_pro_medium));
            chip.setTextColor(ContextCompat.getColor(requireContext(), on ? R.color.on_primary : R.color.on_surface));
            chip.setBackgroundResource(on ? R.drawable.bg_hist_chip_on : R.drawable.bg_hist_chip_off);
            chip.setPadding(pad, dp(7), pad, dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> selectMonth(key));
            row.addView(chip);
        }
        if (selectedMonth != null) {
            // Cuộn tới chip đang chọn (thường là tháng mới nhất bên phải)
            row.post(() -> {
                if (b != null) ((View) row.getParent()).scrollTo(row.getWidth(), 0);
            });
        }
    }

    private void selectMonth(@Nullable String key) {
        selectedMonth = key;
        renderMonthChips();
        String uid = FirestoreUtils.uid();
        if (uid != null) loadHistory(uid);
    }

    private void setDirection(int d) {
        direction = d;
        renderSegments();
        renderList();
    }

    private void renderSegments() {
        TextView[] segs = {b.segAll, b.segIn, b.segOut};
        for (int i = 0; i < segs.length; i++) {
            boolean on = i == direction;
            segs[i].setBackgroundResource(on ? R.drawable.bg_hist_seg_on : 0);
            segs[i].setTextColor(ContextCompat.getColor(requireContext(),
                    on ? R.color.on_surface : R.color.text_secondary));
        }
    }

    /** Nút lọc góc phải: chọn tháng cũ hơn hoặc xem tất cả. */
    private void showMonthPicker() {
        List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        keys.add(null);
        labels.add(getString(R.string.pay_history_all_months));
        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < 12; i++) {
            String key = DateUtils.monthKey(cal.getTimeInMillis());
            keys.add(key);
            labels.add("Tháng " + monthLabel(key));
            cal.add(Calendar.MONTH, -1);
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.pay_history_more_months)
                .setItems(labels.toArray(new String[0]), (dlg, which) -> selectMonth(keys.get(which)))
                .show();
    }

    // ---------------------------------------------------------------- dữ liệu

    private void loadOwnAccountsThenHistory() {
        String uid = FirestoreUtils.uid();
        if (uid == null) return;
        b.progress.setVisibility(View.VISIBLE);
        FirebaseFirestore.getInstance().collection("accounts")
                .whereEqualTo("ownerId", uid)
                .get()
                .addOnSuccessListener(snap -> {
                    if (!isAdded() || b == null) return;
                    myAccountIds.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) myAccountIds.add(d.getId());
                    loadHistory(uid);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    loadHistory(uid);
                });
    }

    private void loadHistory(String uid) {
        Date from = null;
        Date to = null;
        if (selectedMonth != null) {
            Date[] range = monthBounds(selectedMonth);
            if (range != null) {
                from = range[0];
                to = range[1];
            }
        }
        ErrorStateView.hide(b.errorView);
        b.tvEmpty.setVisibility(View.GONE);
        b.progress.setVisibility(View.VISIBLE);
        txRepo.historyQuery(uid, from, to).get()
                .addOnSuccessListener(snap -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    loaded.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String fromId = d.getString("fromAccountId");
                        String toId = d.getString("toAccountId");
                        if (filterAccountId != null
                                && !filterAccountId.equals(fromId)
                                && !filterAccountId.equals(toId)) {
                            continue;
                        }
                        loaded.add(toItem(d, fromId, toId));
                    }
                    renderSummary();
                    renderList();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    b.tvEmpty.setVisibility(View.GONE);
                    ErrorStateView.show(b.errorView, e.getMessage(), () -> loadHistory(uid));
                });
    }

    private void renderSummary() {
        long in = 0, out = 0;
        for (TxItem it : loaded) {
            if (it.dir == FILTER_IN) in += it.amount;
            else if (it.dir == FILTER_OUT) out += it.amount;
        }
        b.tvSumIn.setText("+" + MoneyFormatter.format(in));
        b.tvSumOut.setText(out == 0 ? MoneyFormatter.format(0) : "−" + MoneyFormatter.format(out));
    }

    /** Lọc theo chiều tiền rồi nhóm theo ngày; mỗi nhóm là một thẻ trắng bo góc. */
    private void renderList() {
        if (b == null) return;
        long now = System.currentTimeMillis();
        String todayKey = DateUtils.formatDay(now);
        String yesterdayKey = DateUtils.formatDay(DateUtils.addDays(now, -1));

        List<TxItem> shown = new ArrayList<>();
        for (TxItem it : loaded) {
            if (direction == FILTER_ALL || it.dir == direction) shown.add(it);
        }

        List<Row> rows = new ArrayList<>();
        String lastDay = null;
        int groupStart = -1;
        for (TxItem it : shown) {
            String day = it.millis > 0 ? DateUtils.formatDay(it.millis) : "";
            if (!day.equals(lastDay)) {
                closeGroup(rows, groupStart);
                String shortDay = it.millis > 0
                        ? new SimpleDateFormat("dd/MM", Locale.US).format(new Date(it.millis)) : "";
                String label = it.millis <= 0 ? "Đang đồng bộ"
                        : day.equals(todayKey) ? "Hôm nay, " + shortDay
                        : day.equals(yesterdayKey) ? "Hôm qua, " + shortDay
                        : shortDay;
                rows.add(Row.header(label));
                groupStart = rows.size();
                lastDay = day;
            }
            rows.add(Row.tx(it));
        }
        closeGroup(rows, groupStart);

        b.tvEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.submit(rows);
    }

    /** Đánh dấu vị trí trong nhóm để chọn nền bo góc trên / giữa / dưới / đơn. */
    private static void closeGroup(List<Row> rows, int start) {
        if (start < 0 || start >= rows.size()) return;
        int end = rows.size() - 1;
        for (int i = start; i <= end; i++) {
            Row r = rows.get(i);
            r.first = i == start;
            r.last = i == end;
        }
    }

    private TxItem toItem(DocumentSnapshot d, @Nullable String fromId, @Nullable String toId) {
        TxType type = null;
        try {
            type = TxType.valueOf(FirestoreUtils.getString(d, "type", ""));
        } catch (IllegalArgumentException ignored) { }

        long amount = FirestoreUtils.getLong(d, "amount");
        long millis = FirestoreUtils.getMillis(d, "createdAt");
        String note = FirestoreUtils.getString(d, "note", "");

        boolean outgoing;
        boolean own;
        if (filterAccountId != null) {
            outgoing = filterAccountId.equals(fromId);
            own = false;
        } else {
            boolean fromMine = fromId != null && myAccountIds.contains(fromId);
            boolean toMine = toId != null && myAccountIds.contains(toId);
            own = fromMine && toMine;
            outgoing = fromMine && !toMine;
        }
        int dir = own ? FILTER_ALL : (outgoing ? FILTER_OUT : FILTER_IN);

        String time = millis > 0 ? new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis)) : "";
        String sub = note.isEmpty() ? time : (time.isEmpty() ? note : time + " · " + note);
        return new TxItem(type, title(d, type, dir), sub, amount, millis, dir);
    }

    /** "Chuyển tới TRAN THI BICH", "Nhận từ ...", "Nạp tiền qua VNPay", "Hóa đơn điện · PE0100001"... */
    private String title(DocumentSnapshot d, @Nullable TxType type, int dir) {
        String base = type == null ? FirestoreUtils.getString(d, "type", "")
                : ConfirmTransactionFragment.typeLabel(type);
        if (type == null) return base;
        switch (type) {
            case TRANSFER_INTERNAL: {
                if (dir == FILTER_IN) {
                    String sender = meta(d, "fromName");
                    return sender == null ? "Nhận chuyển khoản" : "Nhận từ " + upper(sender);
                }
                if (dir == FILTER_ALL) return "Chuyển giữa tài khoản của tôi";
                String to = meta(d, "toLabel");
                if (to != null) {
                    int i = to.lastIndexOf(" - ");
                    return "Chuyển tới " + upper(i > 0 ? to.substring(0, i) : to);
                }
                return base;
            }
            case TRANSFER_EXTERNAL: {
                String name = meta(d, "toName");
                String bank = meta(d, "bankCode");
                return name == null ? base
                        : "Chuyển tới " + upper(name) + (bank == null ? "" : " · " + bank);
            }
            case DEPOSIT_GATEWAY:
                return "Nạp tiền qua VNPay";
            case COUNTER_DEPOSIT:
                return "Nạp tiền tại quầy";
            case BILL:
            case TOPUP_PHONE:
            case CHECKOUT: {
                String to = meta(d, "toLabel");
                return to == null ? base : base + " · " + to;
            }
            case MORTGAGE_PAYMENT: {
                String period = meta(d, "period");
                return period == null ? base : base + " · Kỳ " + period;
            }
            default:
                return base;
        }
    }

    @Nullable
    private static String meta(DocumentSnapshot d, String key) {
        Object m = d.get("meta");
        if (!(m instanceof Map)) return null;
        Object v = ((Map<?, ?>) m).get(key);
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private static String upper(String s) {
        return s.toUpperCase(new Locale("vi", "VN"));
    }

    /** "2026-12" -> "12/2026" */
    private static String monthLabel(String key) {
        String[] p = key.split("-");
        return p.length == 2 ? p[1] + "/" + p[0] : key;
    }

    @Nullable
    private static Date[] monthBounds(String ym) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM", Locale.US);
        fmt.setLenient(false);
        try {
            Date start = fmt.parse(ym);
            if (start == null) return null;
            Calendar cal = Calendar.getInstance();
            cal.setTime(start);
            cal.add(Calendar.MONTH, 1);
            return new Date[]{start, cal.getTime()};
        } catch (ParseException e) {
            return null;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    // ---------------------------------------------------------------- adapter

    static final class Row {
        @Nullable final String dateHeader;
        @Nullable final TxItem tx;
        boolean first, last;

        private Row(@Nullable String dateHeader, @Nullable TxItem tx) {
            this.dateHeader = dateHeader;
            this.tx = tx;
        }

        static Row header(String dateHeader) { return new Row(dateHeader, null); }
        static Row tx(TxItem tx) { return new Row(null, tx); }
    }

    static final class TxItem {
        @Nullable final TxType type;
        final String title, sub;
        final long amount, millis;
        /** FILTER_IN / FILTER_OUT; FILTER_ALL = chuyển giữa các tài khoản của chính mình. */
        final int dir;

        TxItem(@Nullable TxType type, String title, String sub, long amount, long millis, int dir) {
            this.type = type;
            this.title = title;
            this.sub = sub;
            this.amount = amount;
            this.millis = millis;
            this.dir = dir;
        }
    }

    static final class TxAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_HEADER = 0;
        private static final int TYPE_TX = 1;

        private final List<Row> list = new ArrayList<>();

        void submit(List<Row> items) {
            list.clear();
            list.addAll(items);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return list.get(position).dateHeader != null ? TYPE_HEADER : TYPE_TX;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_HEADER) {
                return new HeaderVH(ItemTxDateHeaderBinding.inflate(inf, parent, false));
            }
            return new TxVH(ItemHistoryTxBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Row row = list.get(position);
            if (h instanceof HeaderVH) {
                ((HeaderVH) h).b.tvDateHeader.setText(row.dateHeader);
                return;
            }
            TxVH th = (TxVH) h;
            TxItem it = row.tx;
            if (it == null) return;

            th.itemView.setBackgroundResource(row.first && row.last ? R.drawable.bg_hist_group_single
                    : row.first ? R.drawable.bg_hist_group_top
                    : row.last ? R.drawable.bg_hist_group_bottom
                    : R.drawable.bg_hist_group_mid);
            th.b.divider.setVisibility(row.first ? View.GONE : View.VISIBLE);

            th.b.tvTitle.setText(it.title);
            th.b.tvSub.setText(it.sub);
            th.b.tvSub.setVisibility(it.sub.isEmpty() ? View.GONE : View.VISIBLE);

            String sign = it.dir == FILTER_IN ? "+" : (it.dir == FILTER_OUT ? "−" : "");
            th.b.tvAmount.setText(sign + MoneyFormatter.format(it.amount));
            th.b.tvAmount.setTextColor(ContextCompat.getColor(th.itemView.getContext(),
                    it.dir == FILTER_IN ? R.color.accent : R.color.on_surface));

            bindIcon(th.b, it);
        }

        private static void bindIcon(ItemHistoryTxBinding v, TxItem it) {
            int icon;
            int tile = R.drawable.bg_g_tx_green;
            float rotation = 0f;
            TxType t = it.type;
            if (t == TxType.DEPOSIT_GATEWAY || t == TxType.COUNTER_DEPOSIT) {
                icon = R.drawable.ic_g_plus;
            } else if (t == TxType.BILL) {
                icon = R.drawable.ic_g_bolt;
                tile = R.drawable.bg_g_tx_amber;
            } else if (t == TxType.TOPUP_PHONE) {
                icon = R.drawable.ic_g_phone;
                tile = R.drawable.bg_g_tx_amber;
            } else if (t == TxType.CHECKOUT) {
                icon = R.drawable.ic_g_ticket;
                tile = R.drawable.bg_g_tx_amber;
            } else if (t == TxType.WITHDRAW) {
                icon = R.drawable.ic_g_cash;
            } else if (t == TxType.SAVING_DEPOSIT) {
                icon = R.drawable.ic_g_sprout;
            } else if (t == TxType.MORTGAGE_PAYMENT) {
                icon = R.drawable.ic_g_house;
            } else if (it.dir == FILTER_IN) {
                icon = R.drawable.ic_g_arrow_down;          // nhận tiền: mũi tên xuống
            } else if (it.dir == FILTER_OUT) {
                icon = R.drawable.ic_g_arrow_down;          // chuyển đi: mũi tên lên
                rotation = 180f;
            } else {
                icon = R.drawable.ic_g_transfer;
            }
            v.icon.setImageResource(icon);
            v.icon.setRotation(rotation);
            v.tile.setBackgroundResource(tile);
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        static final class HeaderVH extends RecyclerView.ViewHolder {
            final ItemTxDateHeaderBinding b;

            HeaderVH(ItemTxDateHeaderBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }

        static final class TxVH extends RecyclerView.ViewHolder {
            final ItemHistoryTxBinding b;

            TxVH(ItemHistoryTxBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}

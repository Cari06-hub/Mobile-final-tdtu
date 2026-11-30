package com.tdtu.mobilebanking.payment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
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
import com.tdtu.mobilebanking.databinding.ItemTransactionBinding;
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
import java.util.Set;

/**
 * B - Lịch sử giao dịch, hỗ trợ lọc theo tháng (YYYY-MM) và theo accountId.
 */
public class TransactionHistoryFragment extends Fragment {

    private FragmentTransactionHistoryBinding b;
    private final TransactionRepository txRepo = new TransactionRepository();
    private final Set<String> myAccountIds = new HashSet<>();
    private TxAdapter adapter;
    @Nullable
    private String selectedMonth;
    @Nullable
    private String filterAccountId;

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
        if (getArguments() != null) {
            selectedMonth = getArguments().getString("month");
            filterAccountId = getArguments().getString("accountId");
            if ("null".equals(selectedMonth) || (selectedMonth != null && selectedMonth.trim().isEmpty())) {
                selectedMonth = null;
            }
            if ("null".equals(filterAccountId) || (filterAccountId != null && filterAccountId.trim().isEmpty())) {
                filterAccountId = null;
            }
        }

        adapter = new TxAdapter();
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);
        b.btnPickMonth.setOnClickListener(v -> showMonthPicker());
        updateFilterText();

        loadOwnAccountsThenHistory();
    }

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
        b.btnPickMonth.setEnabled(false);
        txRepo.historyQuery(uid, from, to).get()
                .addOnSuccessListener(snap -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    b.btnPickMonth.setEnabled(true);

                    long now = System.currentTimeMillis();
                    String todayKey = DateUtils.formatDay(now);
                    String yesterdayKey = DateUtils.formatDay(DateUtils.addDays(now, -1));
                    String lastHeader = null;

                    List<Row> rows = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String fromId = d.getString("fromAccountId");
                        String toId = d.getString("toAccountId");
                        if (filterAccountId != null
                                && !filterAccountId.equals(fromId)
                                && !filterAccountId.equals(toId)) {
                            continue;
                        }
                        long millis = FirestoreUtils.getMillis(d, "createdAt");
                        String dayKey = millis > 0 ? DateUtils.formatDay(millis) : "Đang đồng bộ";
                        String headerLabel = dayKey.equals(todayKey) ? "Hôm nay"
                                : (dayKey.equals(yesterdayKey) ? "Hôm qua" : dayKey);
                        if (!headerLabel.equals(lastHeader)) {
                            rows.add(Row.header(headerLabel));
                            lastHeader = headerLabel;
                        }
                        rows.add(Row.tx(toItem(d, fromId, toId, millis)));
                    }
                    b.tvEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                    adapter.submit(rows);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    b.btnPickMonth.setEnabled(true);
                    b.tvEmpty.setVisibility(View.GONE);
                    ErrorStateView.show(b.errorView, e.getMessage(), () -> loadHistory(uid));
                });
    }

    private TxItem toItem(DocumentSnapshot d, @Nullable String fromId, @Nullable String toId, long millis) {
        String rawType = FirestoreUtils.getString(d, "type", "");
        String title = rawType;
        TxType parsedType = null;
        try {
            parsedType = TxType.valueOf(rawType);
            title = ConfirmTransactionFragment.typeLabel(parsedType);
        } catch (IllegalArgumentException ignored) { }

        long amount = FirestoreUtils.getLong(d, "amount");
        String note = FirestoreUtils.getString(d, "note", "");
        String timeStr = millis > 0
                ? new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis))
                : "Đang đồng bộ";

        boolean outgoing;
        if (filterAccountId != null) {
            outgoing = filterAccountId.equals(fromId);
        } else {
            boolean fromMine = fromId != null && myAccountIds.contains(fromId);
            boolean toMine = toId != null && myAccountIds.contains(toId);
            outgoing = fromMine && !toMine;
        }
        boolean ownTransfer = fromId != null && toId != null
                && myAccountIds.contains(fromId) && myAccountIds.contains(toId)
                && filterAccountId == null;
        String sign = ownTransfer ? "" : (outgoing ? "\u2212" : "+");
        int colorRes = ownTransfer ? R.color.on_surface : (outgoing ? R.color.error : R.color.success);
        return new TxItem(typeIcon(parsedType), title, sign + MoneyFormatter.format(amount),
                note, timeStr, colorRes);
    }

    private static String typeIcon(@Nullable TxType type) {
        if (type == null) return "🧾";
        switch (type) {
            case TRANSFER_INTERNAL: return "🔁";
            case TRANSFER_EXTERNAL: return "🏦";
            case WITHDRAW:          return "💵";
            case DEPOSIT_GATEWAY:   return "💳";
            case COUNTER_DEPOSIT:   return "🏢";
            case BILL:              return "💡";
            case TOPUP_PHONE:       return "📱";
            case CHECKOUT:          return "🛍️";
            case SAVING_DEPOSIT:    return "🐷";
            case MORTGAGE_PAYMENT:  return "🏠";
            default:                return "🧾";
        }
    }

    private void showMonthPicker() {
        List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        keys.add(null);
        labels.add(getString(R.string.pay_history_all_months));

        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < 6; i++) {
            String key = DateUtils.monthKey(cal.getTimeInMillis());
            keys.add(key);
            labels.add("Tháng " + key);
            cal.add(Calendar.MONTH, -1);
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Lọc theo tháng")
                .setItems(labels.toArray(new String[0]), (dlg, which) -> {
                    selectedMonth = keys.get(which);
                    updateFilterText();
                    String uid = FirestoreUtils.uid();
                    if (uid != null) loadHistory(uid);
                })
                .show();
    }

    private void updateFilterText() {
        String monthLabel = selectedMonth == null
                ? getString(R.string.pay_history_all_months)
                : "Tháng " + selectedMonth;
        b.btnPickMonth.setText(monthLabel);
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

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    static final class Row {
        @Nullable final String dateHeader;
        @Nullable final TxItem tx;

        private Row(@Nullable String dateHeader, @Nullable TxItem tx) {
            this.dateHeader = dateHeader;
            this.tx = tx;
        }

        static Row header(String dateHeader) { return new Row(dateHeader, null); }
        static Row tx(TxItem tx) { return new Row(null, tx); }
    }

    static final class TxItem {
        final String icon, title, amountText, note, time;
        final int amountColorRes;

        TxItem(String icon, String title, String amountText, String note, String time, int amountColorRes) {
            this.icon = icon;
            this.title = title;
            this.amountText = amountText;
            this.note = note;
            this.time = time;
            this.amountColorRes = amountColorRes;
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
            return new TxVH(ItemTransactionBinding.inflate(inf, parent, false));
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
            th.b.tvIcon.setText(it.icon);
            th.b.tvTitle.setText(it.title);
            th.b.tvAmount.setText(it.amountText);
            th.b.tvAmount.setTextColor(ContextCompat.getColor(
                    th.itemView.getContext(), it.amountColorRes));
            th.b.tvTime.setText(it.time);
            th.b.tvNote.setText(it.note);
            th.b.tvNote.setVisibility(it.note == null || it.note.isEmpty() ? View.GONE : View.VISIBLE);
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
            final ItemTransactionBinding b;

            TxVH(ItemTransactionBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}

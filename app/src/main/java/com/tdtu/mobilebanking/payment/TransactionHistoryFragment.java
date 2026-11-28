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
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentTransactionHistoryBinding;
import com.tdtu.mobilebanking.databinding.ItemTransactionBinding;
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
                    myAccountIds.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) myAccountIds.add(d.getId());
                    loadHistory(uid);
                })
                .addOnFailureListener(e -> loadHistory(uid));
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
        b.progress.setVisibility(View.VISIBLE);
        txRepo.historyQuery(uid, from, to).get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    b.progress.setVisibility(View.GONE);
                    List<TxItem> items = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String fromId = d.getString("fromAccountId");
                        String toId = d.getString("toAccountId");
                        if (filterAccountId != null
                                && !filterAccountId.equals(fromId)
                                && !filterAccountId.equals(toId)) {
                            continue;
                        }
                        items.add(toItem(d, fromId, toId));
                    }
                    b.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                    adapter.submit(items);
                })
                .addOnFailureListener(e -> {
                    if (b == null) return;
                    b.progress.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private TxItem toItem(DocumentSnapshot d, @Nullable String fromId, @Nullable String toId) {
        String rawType = FirestoreUtils.getString(d, "type", "");
        String title = rawType;
        try {
            title = ConfirmTransactionFragment.typeLabel(TxType.valueOf(rawType));
        } catch (IllegalArgumentException ignored) { }

        long amount = FirestoreUtils.getLong(d, "amount");
        String note = FirestoreUtils.getString(d, "note", "");
        long millis = FirestoreUtils.getMillis(d, "createdAt");
        String timeStr = millis > 0
                ? new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date(millis))
                : "Đang đồng bộ";

        boolean outgoing;
        if (filterAccountId != null) {
            outgoing = filterAccountId.equals(fromId);
        } else {
            boolean fromMine = fromId != null && myAccountIds.contains(fromId);
            boolean toMine = toId != null && myAccountIds.contains(toId);
            outgoing = fromMine && !toMine;
        }
        String sign = (fromId != null && toId != null && myAccountIds.contains(fromId) && myAccountIds.contains(toId) && filterAccountId == null)
                ? "" : (outgoing ? "-" : "+");
        return new TxItem(title, sign + MoneyFormatter.format(amount), note, timeStr, outgoing && !sign.isEmpty());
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

    static final class TxItem {
        final String title, amountText, note, time;
        final boolean isDebit;

        TxItem(String title, String amountText, String note, String time, boolean isDebit) {
            this.title = title;
            this.amountText = amountText;
            this.note = note;
            this.time = time;
            this.isDebit = isDebit;
        }
    }

    static final class TxAdapter extends RecyclerView.Adapter<TxAdapter.VH> {
        private final List<TxItem> list = new ArrayList<>();

        void submit(List<TxItem> items) {
            list.clear();
            list.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemTransactionBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            TxItem it = list.get(position);
            h.b.tvTitle.setText(it.title);
            h.b.tvAmount.setText(it.amountText);
            h.b.tvAmount.setTextColor(ContextCompat.getColor(
                    h.itemView.getContext(), it.isDebit ? R.color.error : R.color.success));
            h.b.tvTime.setText(it.time);
            h.b.tvNote.setText(it.note);
            h.b.tvNote.setVisibility(it.note == null || it.note.isEmpty() ? View.GONE : View.VISIBLE);
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        static final class VH extends RecyclerView.ViewHolder {
            final ItemTransactionBinding b;

            VH(ItemTransactionBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}

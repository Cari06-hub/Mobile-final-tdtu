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

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
import com.tdtu.mobilebanking.databinding.FragmentCheckoutBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * C4 - Màn Checkout chung cho Vé máy bay, Vé xem phim, Đặt khách sạn và Mua sắm (SeedData).
 */
public class CheckoutFragment extends Fragment {

    private static final String COL_FLIGHTS = "flights";
    private static final String COL_MOVIES = "movies";
    private static final String COL_HOTELS = "hotels";
    private static final String COL_PRODUCTS = "products";

    private FragmentCheckoutBinding b;
    private AccountCardAdapter adapter;
    private String currentCollection = COL_FLIGHTS;
    private final Map<String, DocumentSnapshot> docs = new HashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentCheckoutBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.util_booking_title);
        adapter = new AccountCardAdapter(item -> onItemSelected(docs.get(item.id), item.title));
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        b.tabFlights.setOnClickListener(v -> loadCategory(COL_FLIGHTS));
        b.tabMovies.setOnClickListener(v -> loadCategory(COL_MOVIES));
        b.tabHotels.setOnClickListener(v -> loadCategory(COL_HOTELS));
        b.tabProducts.setOnClickListener(v -> loadCategory(COL_PRODUCTS));

        loadCategory(COL_FLIGHTS);
    }

    private void loadCategory(String collection) {
        currentCollection = collection;
        ErrorStateView.hide(b.errorView);
        b.tvEmpty.setVisibility(View.GONE);
        b.progress.setVisibility(View.VISIBLE);
        setTabsEnabled(false);
        FirebaseFirestore.getInstance().collection(collection)
                .get()
                .addOnSuccessListener(snap -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    setTabsEnabled(true);
                    docs.clear();
                    List<AccountCardAdapter.CardItem> items = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        docs.put(d.getId(), d);
                        items.add(toCard(collection, d));
                    }
                    b.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                    adapter.submit(items);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || b == null) return;
                    b.progress.setVisibility(View.GONE);
                    setTabsEnabled(true);
                    b.tvEmpty.setVisibility(View.GONE);
                    ErrorStateView.show(b.errorView, e.getMessage(), () -> loadCategory(collection));
                });
    }

    private void setTabsEnabled(boolean enabled) {
        b.tabFlights.setEnabled(enabled);
        b.tabMovies.setEnabled(enabled);
        b.tabHotels.setEnabled(enabled);
        b.tabProducts.setEnabled(enabled);
    }

    private AccountCardAdapter.CardItem toCard(String collection, DocumentSnapshot d) {
        switch (collection) {
            case COL_FLIGHTS: {
                String title = FirestoreUtils.getString(d, "airline", "")
                        + " (" + FirestoreUtils.getString(d, "flightNo", "") + ")";
                String route = FirestoreUtils.getString(d, "from", "")
                        + " → " + FirestoreUtils.getString(d, "to", "");
                long depart = FirestoreUtils.getMillis(d, "departAt");
                String note = "Khởi hành: " + formatDateTime(depart)
                        + " • Còn " + FirestoreUtils.getLong(d, "seatsLeft") + " chỗ";
                return new AccountCardAdapter.CardItem(
                        d.getId(), title, route,
                        MoneyFormatter.format(FirestoreUtils.getLong(d, "price")), note);
            }
            case COL_MOVIES: {
                String title = FirestoreUtils.getString(d, "title", "");
                String cinema = FirestoreUtils.getString(d, "cinema", "");
                long show = FirestoreUtils.getMillis(d, "showtime");
                return new AccountCardAdapter.CardItem(
                        d.getId(), title, cinema,
                        MoneyFormatter.format(FirestoreUtils.getLong(d, "price")),
                        "Suất chiếu: " + formatDateTime(show));
            }
            case COL_HOTELS: {
                String name = FirestoreUtils.getString(d, "name", "");
                String city = FirestoreUtils.getString(d, "city", "");
                double rating = FirestoreUtils.getDouble(d, "rating");
                return new AccountCardAdapter.CardItem(
                        d.getId(), name, city + " • ★ " + rating,
                        MoneyFormatter.format(FirestoreUtils.getLong(d, "pricePerNight")) + "/đêm", "");
            }
            default: {
                String name = FirestoreUtils.getString(d, "name", "");
                String shop = FirestoreUtils.getString(d, "shop", "");
                return new AccountCardAdapter.CardItem(
                        d.getId(), name, shop,
                        MoneyFormatter.format(FirestoreUtils.getLong(d, "price")), "");
            }
        }
    }

    private void onItemSelected(@Nullable DocumentSnapshot d, String title) {
        if (d == null) return;
        long unitPrice = COL_HOTELS.equals(currentCollection)
                ? FirestoreUtils.getLong(d, "pricePerNight")
                : FirestoreUtils.getLong(d, "price");
        if (unitPrice <= 0) return;

        String unitLabel = COL_HOTELS.equals(currentCollection) ? "đêm" : "số lượng";
        String[] quantities = {
                "1 " + unitLabel + " — " + MoneyFormatter.format(unitPrice),
                "2 " + unitLabel + " — " + MoneyFormatter.format(unitPrice * 2),
                "3 " + unitLabel + " — " + MoneyFormatter.format(unitPrice * 3),
                "4 " + unitLabel + " — " + MoneyFormatter.format(unitPrice * 4)
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setItems(quantities, (dlg, which) -> {
                    int qty = which + 1;
                    long total = unitPrice * qty;
                    AccountPicker.pickChecking(requireContext(), source -> {
                        TxRequest req = new TxRequest.Builder()
                                .type(TxType.CHECKOUT)
                                .from(source.id)
                                .amount(total)
                                .meta("category", currentCollection)
                                .meta("itemId", d.getId())
                                .meta("quantity", String.valueOf(qty))
                                .meta("fromLabel", source.label)
                                .meta("toLabel", title + " (x" + qty + ")")
                                .meta("note", "Thanh toán " + title + " x" + qty)
                                .build();
                        TxNavigator.open(this, req);
                    });
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private static String formatDateTime(long millis) {
        if (millis <= 0) return "—";
        return DateUtils.formatDay(millis) + " "
                + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

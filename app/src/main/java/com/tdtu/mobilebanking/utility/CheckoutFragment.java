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

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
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
import com.tdtu.mobilebanking.common.ui.SelectableButtons;
import com.tdtu.mobilebanking.databinding.FragmentCheckoutBinding;
import com.tdtu.mobilebanking.databinding.SheetCheckoutQtyBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * C4 - Màn Checkout chung cho Vé máy bay, Vé xem phim, Đặt khách sạn và Mua sắm (SeedData).
 * Giờ bay / suất chiếu đã qua được dời sang tuần kế tiếp (lịch lặp hằng tuần), nên dữ liệu
 * nạp một lần vẫn luôn hiện lịch sắp tới. Chọn số lượng bằng bottom sheet có nút − / +.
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
        SelectableButtons.mark(b.tabFlights, COL_FLIGHTS.equals(collection));
        SelectableButtons.mark(b.tabMovies, COL_MOVIES.equals(collection));
        SelectableButtons.mark(b.tabHotels, COL_HOTELS.equals(collection));
        SelectableButtons.mark(b.tabProducts, COL_PRODUCTS.equals(collection));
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
                    List<DocumentSnapshot> list = new ArrayList<>(snap.getDocuments());
                    String timeField = timeField(collection);
                    if (timeField != null) {
                        list.sort((x, y) -> Long.compare(upcoming(FirestoreUtils.getMillis(x, timeField)),
                                upcoming(FirestoreUtils.getMillis(y, timeField))));
                    }
                    for (DocumentSnapshot d : list) {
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
                long depart = upcoming(FirestoreUtils.getMillis(d, "departAt"));
                String note = "Khởi hành: " + formatDateTime(depart)
                        + " • Còn " + FirestoreUtils.getLong(d, "seatsLeft") + " chỗ";
                return new AccountCardAdapter.CardItem(
                        d.getId(), title, route,
                        MoneyFormatter.format(FirestoreUtils.getLong(d, "price")), note);
            }
            case COL_MOVIES: {
                String title = FirestoreUtils.getString(d, "title", "");
                String cinema = FirestoreUtils.getString(d, "cinema", "");
                long show = upcoming(FirestoreUtils.getMillis(d, "showtime"));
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

    @Nullable
    private static String timeField(String collection) {
        if (COL_FLIGHTS.equals(collection)) return "departAt";
        if (COL_MOVIES.equals(collection)) return "showtime";
        return null;
    }

    /** Lịch bay / suất chiếu lặp hằng tuần: thời điểm đã qua thì lấy lần kế tiếp. */
    static long upcoming(long millis) {
        if (millis <= 0) return millis;
        long week = 7L * 24 * 60 * 60 * 1000;
        long now = System.currentTimeMillis() + 60 * 60 * 1000; // còn ít nhất 1 giờ để đặt
        if (millis >= now) return millis;
        long weeks = (now - millis) / week + 1;
        return millis + weeks * week;
    }

    private void onItemSelected(@Nullable DocumentSnapshot d, String title) {
        if (d == null) return;
        final String category = currentCollection;
        boolean hotel = COL_HOTELS.equals(category);
        long unitPrice = FirestoreUtils.getLong(d, hotel ? "pricePerNight" : "price");
        if (unitPrice <= 0) return;

        String unit, categoryLabel, subtitle, detail;
        int max;
        switch (category) {
            case COL_FLIGHTS:
                unit = "vé";
                categoryLabel = "Vé máy bay";
                subtitle = FirestoreUtils.getString(d, "from", "") + " → " + FirestoreUtils.getString(d, "to", "");
                detail = "Khởi hành " + formatDateTime(upcoming(FirestoreUtils.getMillis(d, "departAt")));
                long seats = FirestoreUtils.getLong(d, "seatsLeft");
                max = (int) Math.max(1, Math.min(9, seats > 0 ? seats : 9));
                break;
            case COL_MOVIES:
                unit = "vé";
                categoryLabel = "Vé xem phim";
                subtitle = FirestoreUtils.getString(d, "cinema", "");
                detail = "Suất chiếu " + formatDateTime(upcoming(FirestoreUtils.getMillis(d, "showtime")));
                max = 10;
                break;
            case COL_HOTELS:
                unit = "đêm";
                categoryLabel = "Khách sạn";
                subtitle = FirestoreUtils.getString(d, "city", "") + " • ★ " + FirestoreUtils.getDouble(d, "rating");
                detail = "Nhận phòng từ 14:00, trả phòng trước 12:00";
                max = 14;
                break;
            default:
                unit = "sản phẩm";
                categoryLabel = "Mua sắm";
                subtitle = FirestoreUtils.getString(d, "shop", "");
                detail = "Giao hàng 2-4 ngày";
                max = 10;
        }

        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        SheetCheckoutQtyBinding sb = SheetCheckoutQtyBinding.inflate(getLayoutInflater());
        sheet.setContentView(sb.getRoot());
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);

        sb.tvCategory.setText(categoryLabel);
        sb.tvTitle.setText(title);
        sb.tvSubtitle.setText(subtitle);
        sb.tvDetail.setText(detail);
        sb.tvQtyLabel.setText(hotel ? "Số đêm" : "Số lượng " + unit);
        sb.tvUnitPrice.setText(MoneyFormatter.format(unitPrice) + " / " + unit);
        sb.tvLimit.setText("Tối đa " + max + " " + unit);

        int[] qty = {1};
        Runnable render = () -> {
            sb.tvQty.setText(String.valueOf(qty[0]));
            sb.tvTotal.setText(MoneyFormatter.format(unitPrice * qty[0]));
            sb.btnMinus.setEnabled(qty[0] > 1);
            sb.btnPlus.setEnabled(qty[0] < max);
            sb.btnMinus.setAlpha(qty[0] > 1 ? 1f : 0.35f);
            sb.btnPlus.setAlpha(qty[0] < max ? 1f : 0.35f);
        };
        sb.btnMinus.setOnClickListener(v -> {
            if (qty[0] > 1) qty[0]--;
            render.run();
        });
        sb.btnPlus.setOnClickListener(v -> {
            if (qty[0] < max) qty[0]++;
            render.run();
        });
        render.run();

        sb.btnPay.setOnClickListener(v -> {
            sheet.dismiss();
            int n = qty[0];
            long total = unitPrice * n;
            AccountPicker.pickChecking(requireContext(), source -> {
                TxRequest req = new TxRequest.Builder()
                        .type(TxType.CHECKOUT)
                        .from(source.id)
                        .amount(total)
                        .meta("category", category)
                        .meta("itemId", d.getId())
                        .meta("quantity", String.valueOf(n))
                        .meta("fromLabel", source.label)
                        .meta("toLabel", title + " (x" + n + " " + unit + ")")
                        .meta("note", "Thanh toán " + categoryLabel.toLowerCase(Locale.ROOT) + ": " + title + " x" + n)
                        .build();
                TxNavigator.open(this, req);
            });
        });
        sheet.show();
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

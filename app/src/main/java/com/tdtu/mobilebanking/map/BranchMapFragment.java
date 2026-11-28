package com.tdtu.mobilebanking.map;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.FirestoreUtils;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentBranchMapBinding;
import com.tdtu.mobilebanking.seed.SeedData;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * C5 - Bản đồ chi nhánh ngân hàng:
 * Lấy GPS -> lọc 3 chi nhánh gần nhất (Haversine) -> gọi Routes API (WALK) chọn đường đi bộ ngắn nhất.
 */
public class BranchMapFragment extends Fragment implements OnMapReadyCallback {

    private FragmentBranchMapBinding b;
    private GoogleMap googleMap;
    private FusedLocationProviderClient fusedClient;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<Branch> branches = new ArrayList<>();
    private LatLng myLocation = new LatLng(SeedData.DEMO_LAT, SeedData.DEMO_LNG);
    private boolean usingFallbackLoc = true;
    private Polyline activePolyline;
    private Branch bestBranch;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) fetchCurrentLocation();
                else recommendNearestBranch();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentBranchMapBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.map_branches_title);
        fusedClient = LocationServices.getFusedLocationProviderClient(requireActivity());

        SupportMapFragment mapFragment = (SupportMapFragment)
                getChildFragmentManager().findFragmentById(R.id.mapContainer);
        if (mapFragment != null) mapFragment.getMapAsync(this);

        b.btnRecenter.setOnClickListener(v -> ensureLocationAndRecommend());
        b.btnOpenMaps.setOnClickListener(v -> openExternalMaps());

        loadBranches();
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        googleMap = map;
        googleMap.getUiSettings().setZoomControlsEnabled(true);
        renderBranchMarkers();
        ensureLocationAndRecommend();
    }

    private void loadBranches() {
        b.tvInfo.setText("Đang tải danh sách chi nhánh…");
        FirebaseFirestore.getInstance().collection("branches").get()
                .addOnSuccessListener(snap -> {
                    if (b == null) return;
                    branches.clear();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        double lat = FirestoreUtils.getDouble(d, "lat");
                        double lng = FirestoreUtils.getDouble(d, "lng");
                        if (lat == 0 && lng == 0) continue;
                        branches.add(new Branch(
                                d.getId(),
                                FirestoreUtils.getString(d, "name", d.getId()),
                                FirestoreUtils.getString(d, "address", ""),
                                FirestoreUtils.getString(d, "openHours", ""),
                                lat, lng));
                    }
                    renderBranchMarkers();
                    recommendNearestBranch();
                })
                .addOnFailureListener(e -> {
                    if (b != null) b.tvInfo.setText("Lỗi tải chi nhánh: " + e.getMessage());
                });
    }

    private void ensureLocationAndRecommend() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            fetchCurrentLocation();
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
        }
    }

    @SuppressLint("MissingPermission")
    private void fetchCurrentLocation() {
        if (googleMap != null) {
            try {
                googleMap.setMyLocationEnabled(true);
            } catch (SecurityException ignored) { }
        }
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(loc -> {
                    if (b == null) return;
                    if (loc != null) {
                        myLocation = new LatLng(loc.getLatitude(), loc.getLongitude());
                        usingFallbackLoc = false;
                    } else {
                        usingFallbackLoc = true;
                    }
                    recommendNearestBranch();
                })
                .addOnFailureListener(e -> {
                    if (b != null) recommendNearestBranch();
                });
    }

    private void renderBranchMarkers() {
        if (googleMap == null) return;
        googleMap.clear();
        activePolyline = null;
        googleMap.addMarker(new MarkerOptions()
                .position(myLocation)
                .title(usingFallbackLoc ? "Vị trí mẫu (TDTU Q.7)" : "Vị trí của bạn")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)));

        for (Branch br : branches) {
            googleMap.addMarker(new MarkerOptions()
                    .position(new LatLng(br.lat, br.lng))
                    .title(br.name)
                    .snippet(br.address));
        }
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(myLocation, 13.5f));
    }

    private void recommendNearestBranch() {
        if (b == null || branches.isEmpty()) {
            if (b != null) b.tvInfo.setText("Chưa có dữ liệu chi nhánh (hãy chạy Nạp dữ liệu mẫu).");
            return;
        }
        List<Branch> sorted = new ArrayList<>(branches);
        for (Branch br : sorted) {
            br.haversineMeters = haversineMeters(myLocation.latitude, myLocation.longitude, br.lat, br.lng);
        }
        Collections.sort(sorted, Comparator.comparingDouble(o -> o.haversineMeters));

        int topCount = Math.min(3, sorted.size());
        List<Branch> top3 = new ArrayList<>(sorted.subList(0, topCount));
        bestBranch = top3.get(0);

        renderBranchMarkers();
        String apiKey = resolveApiKey();
        if (apiKey.isEmpty()) {
            showHaversineFallback(bestBranch, "Chưa có Maps/Routes API key; hiển thị khoảng cách đường chim bay.");
            return;
        }

        b.tvInfo.setText("Đang tính đường đi bộ ngắn nhất trong 3 chi nhánh gần nhất…");
        io.execute(() -> {
            Branch shortest = null;
            int minWalkMeters = Integer.MAX_VALUE;
            String bestDuration = "";
            List<LatLng> bestPath = null;

            for (Branch candidate : top3) {
                RouteResult res = fetchWalkRoute(myLocation, candidate, apiKey);
                if (res != null && res.distanceMeters < minWalkMeters) {
                    minWalkMeters = res.distanceMeters;
                    bestDuration = res.durationText;
                    bestPath = res.points;
                    shortest = candidate;
                }
            }

            final Branch winner = shortest != null ? shortest : top3.get(0);
            final int walkMeters = minWalkMeters;
            final String durationStr = bestDuration;
            final List<LatLng> path = bestPath;

            mainHandler.post(() -> {
                if (b == null) return;
                bestBranch = winner;
                if (path != null && !path.isEmpty()) {
                    drawRoute(winner, path);
                    b.tvInfo.setText(String.format(Locale.US,
                            "Gần nhất (đi bộ): %s\n%s\nĐi bộ: ~%d m %s%s",
                            winner.name, winner.address, walkMeters,
                            durationStr.isEmpty() ? "" : "(" + durationStr + ")",
                            usingFallbackLoc ? "\n(Đang dùng vị trí mặc định TDTU)" : ""));
                } else {
                    showHaversineFallback(winner, "Không gọi được Routes API, dùng khoảng cách ước tính.");
                }
            });
        });
    }

    private void showHaversineFallback(Branch br, String note) {
        List<LatLng> straight = new ArrayList<>();
        straight.add(myLocation);
        straight.add(new LatLng(br.lat, br.lng));
        drawRoute(br, straight);
        b.tvInfo.setText(String.format(Locale.US,
                "Gần nhất: %s\n%s\nKhoảng cách ước tính: ~%.0f m\n%s",
                br.name, br.address, br.haversineMeters, note));
    }

    private void drawRoute(Branch winner, List<LatLng> points) {
        if (googleMap == null) return;
        if (activePolyline != null) activePolyline.remove();
        activePolyline = googleMap.addPolyline(new PolylineOptions()
                .addAll(points)
                .width(10f)
                .color(Color.parseColor("#1E64D8")));

        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        bounds.include(myLocation);
        bounds.include(new LatLng(winner.lat, winner.lng));
        try {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 120));
        } catch (Exception ignored) { }
    }

    private void openExternalMaps() {
        if (bestBranch == null) {
            Toast.makeText(requireContext(), "Chưa xác định được chi nhánh.", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri gmmUri = Uri.parse(String.format(Locale.US,
                "google.navigation:q=%f,%f&mode=w", bestBranch.lat, bestBranch.lng));
        Intent intent = new Intent(Intent.ACTION_VIEW, gmmUri);
        intent.setPackage("com.google.android.apps.maps");
        if (intent.resolveActivity(requireContext().getPackageManager()) != null) {
            startActivity(intent);
        } else {
            Uri webUri = Uri.parse(String.format(Locale.US,
                    "https://www.google.com/maps/dir/?api=1&destination=%f,%f&travelmode=walking",
                    bestBranch.lat, bestBranch.lng));
            startActivity(new Intent(Intent.ACTION_VIEW, webUri));
        }
    }

    private String resolveApiKey() {
        if (!BuildConfig.MAPS_API_KEY.trim().isEmpty()) return BuildConfig.MAPS_API_KEY.trim();
        String fromRes = getString(R.string.maps_api_key).trim();
        return "YOUR_MAPS_API_KEY_HERE".equals(fromRes) ? "" : fromRes;
    }

    @Nullable
    private static RouteResult fetchWalkRoute(LatLng origin, Branch dest, String apiKey) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://routes.googleapis.com/directions/v2:computeRoutes");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("X-Goog-Api-Key", apiKey);
            conn.setRequestProperty("X-Goog-FieldMask",
                    "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline");

            String body = String.format(Locale.US,
                    "{\"origin\":{\"location\":{\"latLng\":{\"latitude\":%f,\"longitude\":%f}}},"
                            + "\"destination\":{\"location\":{\"latLng\":{\"latitude\":%f,\"longitude\":%f}}},"
                            + "\"travelMode\":\"WALK\"}",
                    origin.latitude, origin.longitude, dest.lat, dest.lng);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() != 200) return null;

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject json = new JSONObject(sb.toString());
            JSONArray routes = json.optJSONArray("routes");
            if (routes == null || routes.length() == 0) return null;
            JSONObject first = routes.getJSONObject(0);
            int dist = first.optInt("distanceMeters", Integer.MAX_VALUE);
            String dur = first.optString("duration", "");
            String encoded = first.getJSONObject("polyline").optString("encodedPolyline", "");
            return new RouteResult(dist, formatDuration(dur), decodePolyline(encoded));
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String formatDuration(String raw) {
        if (!raw.endsWith("s")) return raw;
        try {
            int sec = Integer.parseInt(raw.substring(0, raw.length() - 1));
            int min = Math.max(1, Math.round(sec / 60f));
            return "~" + min + " phút đi bộ";
        } catch (NumberFormatException e) {
            return raw;
        }
    }

    private static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double earth = 6_371_000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * earth * Math.asin(Math.sqrt(a));
    }

    private static List<LatLng> decodePolyline(String encoded) {
        List<LatLng> poly = new ArrayList<>();
        int index = 0, len = encoded.length();
        int lat = 0, lng = 0;
        while (index < len) {
            int b, shift = 0, result = 0;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            shift = 0;
            result = 0;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lng += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            poly.add(new LatLng(lat / 1E5, lng / 1E5));
        }
        return poly;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    private static final class Branch {
        final String id, name, address, openHours;
        final double lat, lng;
        double haversineMeters;

        Branch(String id, String name, String address, String openHours, double lat, double lng) {
            this.id = id;
            this.name = name;
            this.address = address;
            this.openHours = openHours;
            this.lat = lat;
            this.lng = lng;
        }
    }

    private static final class RouteResult {
        final int distanceMeters;
        final String durationText;
        final List<LatLng> points;

        RouteResult(int distanceMeters, String durationText, List<LatLng> points) {
            this.distanceMeters = distanceMeters;
            this.durationText = durationText;
            this.points = points;
        }
    }
}

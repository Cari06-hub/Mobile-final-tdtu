package com.tdtu.mobilebanking.utility;

import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Nhận diện nhà mạng theo đầu số di động Việt Nam (đã gồm các đầu 11 số cũ chuyển sang 10 số năm 2018).
 * Nhận cả dạng 0xxx, 84xxx và +84xxx.
 */
public final class CarrierDetector {

    public static final String VIETTEL = "Viettel";
    public static final String VINAPHONE = "VinaPhone";
    public static final String MOBIFONE = "MobiFone";
    public static final String VIETNAMOBILE = "Vietnamobile";
    public static final String GMOBILE = "Gmobile";

    private static final Map<String, String> PREFIX = new HashMap<>();

    static {
        put(VIETTEL, "086", "096", "097", "098", "032", "033", "034", "035", "036", "037", "038", "039");
        put(VINAPHONE, "088", "091", "094", "081", "082", "083", "084", "085");
        put(MOBIFONE, "089", "090", "093", "070", "076", "077", "078", "079");
        put(VIETNAMOBILE, "092", "052", "056", "058");
        put(GMOBILE, "099", "059");
    }

    private CarrierDetector() {
    }

    private static void put(String carrier, String... prefixes) {
        for (String p : prefixes) PREFIX.put(p, carrier);
    }

    /** Chuẩn hóa về dạng 0xxxxxxxxx, bỏ khoảng trắng, dấu chấm, gạch. */
    public static String normalize(@Nullable String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("[^0-9+]", "");
        if (s.startsWith("+84")) s = "0" + s.substring(3);
        else if (s.startsWith("84") && s.length() >= 11) s = "0" + s.substring(2);
        return s.replace("+", "");
    }

    /** Nhà mạng của số điện thoại, null khi chưa đủ 3 số đầu hoặc đầu số không hợp lệ. */
    @Nullable
    public static String detect(@Nullable String raw) {
        String s = normalize(raw);
        if (s.length() < 3) return null;
        return PREFIX.get(s.substring(0, 3));
    }
}

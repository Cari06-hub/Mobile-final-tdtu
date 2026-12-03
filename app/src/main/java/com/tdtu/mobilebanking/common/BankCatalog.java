package com.tdtu.mobilebanking.common;

import android.graphics.Color;

import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Danh mục ngân hàng nhận chuyển khoản liên ngân hàng: mã, tên, màu thương hiệu và mã logo.
 * SeedData ghi danh sách này lên Firestore (collection banks); màn hình vẫn dùng được
 * màu/logo ở đây khi document cũ chưa có trường color/logoUrl.
 */
public final class BankCatalog {

    /** Logo ngân hàng do VietQR công khai, tra theo mã (VCB, ICB, ...). */
    private static final String LOGO_URL = "https://api.vietqr.io/img/%s.png";

    public static final class Bank {
        public final String code, shortName, name, logoCode;
        public final int color;

        Bank(String code, String shortName, String name, String color, String logoCode) {
            this.code = code;
            this.shortName = shortName;
            this.name = name;
            this.color = Color.parseColor(color);
            this.logoCode = logoCode;
        }

        public String logoUrl() {
            return String.format(LOGO_URL, logoCode);
        }

        public String colorHex() {
            return String.format("#%06X", 0xFFFFFF & color);
        }
    }

    public static final List<Bank> ALL = Collections.unmodifiableList(Arrays.asList(
            new Bank("VCB", "Vietcombank", "Ngân hàng TMCP Ngoại thương Việt Nam", "#00693E", "VCB"),
            new Bank("BIDV", "BIDV", "Ngân hàng TMCP Đầu tư và Phát triển Việt Nam", "#1B6F6A", "BIDV"),
            new Bank("CTG", "VietinBank", "Ngân hàng TMCP Công thương Việt Nam", "#005BAA", "ICB"),
            new Bank("AGR", "Agribank", "Ngân hàng Nông nghiệp và Phát triển Nông thôn Việt Nam", "#AE1C3F", "VBA"),
            new Bank("TCB", "Techcombank", "Ngân hàng TMCP Kỹ thương Việt Nam", "#E2231A", "TCB"),
            new Bank("MB", "MB Bank", "Ngân hàng TMCP Quân đội", "#1E3A8A", "MB"),
            new Bank("ACB", "ACB", "Ngân hàng TMCP Á Châu", "#1D4F9C", "ACB"),
            new Bank("VPB", "VPBank", "Ngân hàng TMCP Việt Nam Thịnh Vượng", "#00A859", "VPB"),
            new Bank("TPB", "TPBank", "Ngân hàng TMCP Tiên Phong", "#5C2D91", "TPB"),
            new Bank("OCB", "OCB", "Ngân hàng TMCP Phương Đông", "#008C44", "OCB"),
            new Bank("STB", "Sacombank", "Ngân hàng TMCP Sài Gòn Thương Tín", "#0C5DAA", "STB"),
            new Bank("HDB", "HDBank", "Ngân hàng TMCP Phát triển TP.HCM", "#E30613", "HDB"),
            new Bank("VIB", "VIB", "Ngân hàng TMCP Quốc tế Việt Nam", "#0066B3", "VIB"),
            new Bank("SHB", "SHB", "Ngân hàng TMCP Sài Gòn - Hà Nội", "#F37021", "SHB"),
            new Bank("MSB", "MSB", "Ngân hàng TMCP Hàng Hải Việt Nam", "#E4002B", "MSB"),
            new Bank("EIB", "Eximbank", "Ngân hàng TMCP Xuất Nhập khẩu Việt Nam", "#1B5EAB", "EIB"),
            new Bank("LPB", "LPBank", "Ngân hàng TMCP Lộc Phát Việt Nam", "#F58220", "LPB"),
            new Bank("SEAB", "SeABank", "Ngân hàng TMCP Đông Nam Á", "#D71920", "SEAB"),
            new Bank("NAB", "Nam A Bank", "Ngân hàng TMCP Nam Á", "#F26F21", "NAB"),
            new Bank("ABB", "ABBANK", "Ngân hàng TMCP An Bình", "#00A651", "ABB"),
            new Bank("BAB", "Bac A Bank", "Ngân hàng TMCP Bắc Á", "#C8961E", "BAB"),
            new Bank("PVCB", "PVcomBank", "Ngân hàng TMCP Đại Chúng Việt Nam", "#E21F26", "PVCB"),
            new Bank("KLB", "KienlongBank", "Ngân hàng TMCP Kiên Long", "#0F4C81", "KLB"),
            new Bank("CAKE", "Cake by VPBank", "Ngân hàng số Cake by VPBank", "#E5307E", "CAKE")
    ));

    private BankCatalog() {
    }

    @Nullable
    public static Bank find(@Nullable String code) {
        if (code == null) return null;
        for (Bank b : ALL) if (b.code.equalsIgnoreCase(code)) return b;
        return null;
    }
}

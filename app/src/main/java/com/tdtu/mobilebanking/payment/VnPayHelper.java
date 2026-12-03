package com.tdtu.mobilebanking.payment;

import android.net.Uri;

import com.tdtu.mobilebanking.BuildConfig;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Helper tích hợp cổng thanh toán VNPay Sandbox v2.1.0 (chữ ký HMAC-SHA512).
 */
public final class VnPayHelper {

    public static final String PAY_URL = "https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html";
    public static final String RETURN_URL = "https://tdtubank.local/vnpay_return";

    private VnPayHelper() {
    }

    public static boolean hasCredentials() {
        return !BuildConfig.VNP_TMN_CODE.trim().isEmpty()
                && !BuildConfig.VNP_HASH_SECRET.trim().isEmpty();
    }

    public static String buildPaymentUrl(String txnRef, long amountVnd, String orderInfo) throws Exception {
        TimeZone vn = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
        fmt.setTimeZone(vn);
        Calendar cal = Calendar.getInstance(vn);

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", BuildConfig.VNP_TMN_CODE.trim());
        params.put("vnp_Amount", String.valueOf(amountVnd * 100L));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", txnRef);
        params.put("vnp_OrderInfo", orderInfo);
        params.put("vnp_OrderType", "other");
        params.put("vnp_Locale", "vn");
        params.put("vnp_ReturnUrl", RETURN_URL);
        params.put("vnp_IpAddr", "127.0.0.1");
        params.put("vnp_CreateDate", fmt.format(cal.getTime()));
        cal.add(Calendar.MINUTE, 15);
        params.put("vnp_ExpireDate", fmt.format(cal.getTime()));

        String query = encodeParams(params);
        String secureHash = hmacSha512(BuildConfig.VNP_HASH_SECRET.trim(), query);
        return PAY_URL + "?" + query + "&vnp_SecureHash=" + secureHash;
    }

    public static boolean isSuccess(Uri uri) throws Exception {
        Map<String, String> params = new TreeMap<>();
        for (String key : uri.getQueryParameterNames()) {
            if (key.startsWith("vnp_")
                    && !"vnp_SecureHash".equals(key)
                    && !"vnp_SecureHashType".equals(key)) {
                String val = uri.getQueryParameter(key);
                if (val != null) params.put(key, val);
            }
        }
        String expected = hmacSha512(BuildConfig.VNP_HASH_SECRET.trim(), encodeParams(params));
        String actualHash = uri.getQueryParameter("vnp_SecureHash");
        return expected.equalsIgnoreCase(actualHash)
                && "00".equals(uri.getQueryParameter("vnp_ResponseCode"));
    }

    private static String encodeParams(Map<String, String> params) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.US_ASCII.name()))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.US_ASCII.name()));
        }
        return sb.toString();
    }

    private static String hmacSha512(String key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}

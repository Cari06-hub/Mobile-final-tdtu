package com.tdtu.mobilebanking.otp;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.common.ErrorCodes;
import com.tdtu.mobilebanking.common.contract.OtpService;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

/**
 * OTP 6 số gửi qua email, gắn chặt với idempotencyKey + số tiền.
 * Kênh gửi: (1) EmailJS qua HTTPS cổng 443 - không bị antivirus/mạng chặn như SMTP;
 * (2) Gmail SMTP 587 rồi 465 làm dự phòng. Cấu hình trong local.properties (emailjs.* / smtp.*).
 * Hết hạn sau 60s, sai tối đa 3 lần sẽ khóa (OTP_LOCKED), gửi lại sau 30s (OTP_COOLDOWN).
 * Trong bản debug nếu chưa cấu hình SMTP ở local.properties, OTP vẫn được sinh và in ra Logcat (tag "OTP")
 * để test được trên emulator/máy thật.
 */
public class EmailOtpService implements OtpService {

    public static final String OTP_COOLDOWN = "OTP_COOLDOWN";
    public static final String OTP_SEND_FAILED = "OTP_SEND_FAILED";

    private static final String TAG = "OTP";
    private static final long TTL_MS = 60_000L;
    private static final long RESEND_MS = 30_000L;
    private static final int MAX_ATTEMPTS = 3;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final class OtpSession {
        String hash;
        long amount;
        long sentAt;
        long expiresAt;
        int attempts;
    }

    private static final Map<String, OtpSession> SESSIONS = new ConcurrentHashMap<>();

    public boolean hasActiveSession(String idempotencyKey) {
        OtpSession s = SESSIONS.get(idempotencyKey);
        if (s == null) return false;
        if (s.attempts >= MAX_ATTEMPTS || System.currentTimeMillis() > s.expiresAt) {
            if (System.currentTimeMillis() > s.expiresAt) SESSIONS.remove(idempotencyKey);
            return false;
        }
        return true;
    }

    @Override
    public void sendOtp(String idempotencyKey, long amount, String recipientEmail, Callback callback) {
        long now = System.currentTimeMillis();
        OtpSession old = SESSIONS.get(idempotencyKey);
        if (old != null && old.attempts >= MAX_ATTEMPTS) {
            callback.onError(ErrorCodes.OTP_LOCKED);
            return;
        }
        if (old != null && now - old.sentAt < RESEND_MS) {
            callback.onError(OTP_COOLDOWN);
            return;
        }

        String code = String.format(Locale.US, "%06d", RANDOM.nextInt(1_000_000));
        OtpSession session = new OtpSession();
        session.amount = amount;
        session.hash = hash(code, idempotencyKey, amount);
        session.sentAt = now;
        session.expiresAt = now + TTL_MS;
        SESSIONS.put(idempotencyKey, session);

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Mã OTP debug [" + idempotencyKey + "]: " + code);
        }

        boolean hasEmailJs = !BuildConfig.EMAILJS_SERVICE_ID.isEmpty()
                && !BuildConfig.EMAILJS_TEMPLATE_ID.isEmpty() && !BuildConfig.EMAILJS_PUBLIC_KEY.isEmpty();
        boolean hasSmtp = !BuildConfig.SMTP_USER.isEmpty() && !BuildConfig.SMTP_APP_PASSWORD.isEmpty();
        if (!hasEmailJs && !hasSmtp) {
            if (BuildConfig.DEBUG) {
                MAIN.post(callback::onSuccess);
            } else {
                SESSIONS.remove(idempotencyKey);
                MAIN.post(() -> callback.onError(OTP_SEND_FAILED));
            }
            return;
        }

        IO.execute(() -> {
            if (hasEmailJs) {
                try {
                    sendViaEmailJs(recipientEmail, code, amount);
                    MAIN.post(callback::onSuccess);
                    return;
                } catch (Exception e) {
                    Log.w(TAG, "Gửi OTP qua EmailJS thất bại: " + e.getMessage());
                }
            }
            Exception last = null;
            // 587 (STARTTLS) trước; nếu mạng/antivirus chặn bước nâng cấp TLS thì thử 465 (SSL trực tiếp)
            for (boolean ssl : hasSmtp ? new boolean[]{false, true} : new boolean[0]) {
                try {
                    MimeMessage msg = new MimeMessage(mailSession(ssl));
                    msg.setFrom(new InternetAddress(BuildConfig.SMTP_USER, "SHA Bank", "UTF-8"));
                    msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipientEmail));
                    msg.setSubject("Mã OTP xác nhận giao dịch", "UTF-8");
                    msg.setText("Mã OTP của bạn là: " + code
                            + "\nSố tiền giao dịch: " + formatAmount(amount) + " VND"
                            + "\nMã có hiệu lực trong 60 giây. Không chia sẻ mã này cho bất kỳ ai.", "UTF-8");
                    Transport.send(msg);
                    MAIN.post(callback::onSuccess);
                    return;
                } catch (Exception e) {
                    last = e;
                    Log.w(TAG, "Gửi OTP qua cổng " + (ssl ? 465 : 587) + " thất bại: " + e.getMessage());
                }
            }
            Log.e(TAG, "Gửi email OTP thất bại", last);
            MAIN.post(() -> {
                SESSIONS.remove(idempotencyKey);
                callback.onError(OTP_SEND_FAILED);
            });
        });
    }

    private static String formatAmount(long amount) {
        return String.format(Locale.US, "%,d", amount).replace(',', '.');
    }

    /**
     * Gửi qua REST API của EmailJS (HTTPS). Template trên EmailJS dùng các biến
     * {{to_email}}, {{otp_code}}, {{amount}}, {{app_name}}.
     */
    private static void sendViaEmailJs(String to, String code, long amount) throws Exception {
        JSONObject params = new JSONObject()
                .put("to_email", to)
                .put("otp_code", code)
                .put("amount", formatAmount(amount) + " VND")
                .put("app_name", "SHA Bank");
        JSONObject body = new JSONObject()
                .put("service_id", BuildConfig.EMAILJS_SERVICE_ID)
                .put("template_id", BuildConfig.EMAILJS_TEMPLATE_ID)
                .put("user_id", BuildConfig.EMAILJS_PUBLIC_KEY)
                .put("template_params", params);
        if (!BuildConfig.EMAILJS_PRIVATE_KEY.isEmpty()) body.put("accessToken", BuildConfig.EMAILJS_PRIVATE_KEY);

        HttpURLConnection conn = (HttpURLConnection) new URL("https://api.emailjs.com/api/v1.0/email/send").openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = conn.getResponseCode();
            if (status != 200) {
                StringBuilder err = new StringBuilder();
                if (conn.getErrorStream() != null) {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) err.append(line);
                    }
                }
                throw new IllegalStateException("HTTP " + status + ": " + err);
            }
        } finally {
            conn.disconnect();
        }
    }

    @Override
    public void verifyOtp(String idempotencyKey, String otpInput, Callback callback) {
        OtpSession s = SESSIONS.get(idempotencyKey);
        if (s == null) {
            callback.onError(ErrorCodes.OTP_EXPIRED);
            return;
        }
        if (s.attempts >= MAX_ATTEMPTS) {
            callback.onError(ErrorCodes.OTP_LOCKED);
            return;
        }
        if (System.currentTimeMillis() > s.expiresAt) {
            SESSIONS.remove(idempotencyKey);
            callback.onError(ErrorCodes.OTP_EXPIRED);
            return;
        }
        if (hash(otpInput, idempotencyKey, s.amount).equals(s.hash)) {
            SESSIONS.remove(idempotencyKey);
            callback.onSuccess();
            return;
        }
        s.attempts++;
        callback.onError(s.attempts >= MAX_ATTEMPTS ? ErrorCodes.OTP_LOCKED : ErrorCodes.OTP_FAILED);
    }

    private static String hash(String code, String key, long amount) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest((code + "|" + key + "|" + amount).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Cấu hình SMTP Gmail: ssl=false -> 587 STARTTLS, ssl=true -> 465 SSL. */
    private static Session mailSession(boolean ssl) {
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.host", "smtp.gmail.com");
        props.put("mail.smtp.ssl.protocols", "TLSv1.2 TLSv1.3");
        props.put("mail.smtp.ssl.trust", "smtp.gmail.com");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        if (ssl) {
            props.put("mail.smtp.port", "465");
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.port", "587");
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.starttls.required", "true");
        }
        return Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(BuildConfig.SMTP_USER, BuildConfig.SMTP_APP_PASSWORD);
            }
        });
    }
}

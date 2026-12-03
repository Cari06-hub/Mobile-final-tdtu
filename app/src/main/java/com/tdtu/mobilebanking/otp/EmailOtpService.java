package com.tdtu.mobilebanking.otp;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.common.ErrorCodes;
import com.tdtu.mobilebanking.common.contract.OtpService;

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
 * OTP 6 số gửi qua email (JavaMail SMTP), gắn chặt với idempotencyKey + số tiền.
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
        /** Chỉ có ở bản debug khi email không gửi được: mã để hiện thẳng trên hộp nhập OTP. */
        volatile String debugCode;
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

    /** Bản debug: mã OTP khi email gửi thất bại (null nếu email đã gửi được hoặc là bản release). */
    @androidx.annotation.Nullable
    public static String debugCodeIfMailFailed(String idempotencyKey) {
        if (!BuildConfig.DEBUG) return null;
        OtpSession s = SESSIONS.get(idempotencyKey);
        return s == null ? null : s.debugCode;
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

        boolean hasSmtp = !BuildConfig.SMTP_USER.isEmpty() && !BuildConfig.SMTP_APP_PASSWORD.isEmpty();
        if (!hasSmtp) {
            if (BuildConfig.DEBUG) {
                session.debugCode = code;
                MAIN.post(callback::onSuccess);
            } else {
                SESSIONS.remove(idempotencyKey);
                MAIN.post(() -> callback.onError(OTP_SEND_FAILED));
            }
            return;
        }

        IO.execute(() -> {
            Exception last = null;
            // 587 (STARTTLS) trước; nếu mạng/antivirus chặn bước nâng cấp TLS thì thử 465 (SSL trực tiếp)
            for (boolean ssl : new boolean[]{false, true}) {
                try {
                    MimeMessage msg = new MimeMessage(mailSession(ssl));
                    msg.setFrom(new InternetAddress(BuildConfig.SMTP_USER, "SHA Bank", "UTF-8"));
                    msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipientEmail));
                    msg.setSubject("Mã OTP xác nhận giao dịch", "UTF-8");
                    msg.setText("Mã OTP của bạn là: " + code
                            + "\nSố tiền giao dịch: " + String.format(Locale.US, "%,d", amount) + " VND"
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
            if (BuildConfig.DEBUG) {
                // Bản debug (máy ảo hay bị antivirus/mạng chặn SMTP): vẫn cho nhập mã, mã hiện trong hộp OTP
                session.debugCode = code;
                MAIN.post(callback::onSuccess);
                return;
            }
            MAIN.post(() -> {
                SESSIONS.remove(idempotencyKey);
                callback.onError(OTP_SEND_FAILED);
            });
        });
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

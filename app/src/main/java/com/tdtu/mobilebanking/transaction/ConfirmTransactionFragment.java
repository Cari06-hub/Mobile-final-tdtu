package com.tdtu.mobilebanking.transaction;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.app.Dialog;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.BackNav;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.contract.KycVerifier;
import com.tdtu.mobilebanking.common.contract.OtpService;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.databinding.DialogTxReceiptBinding;
import com.tdtu.mobilebanking.databinding.FragmentConfirmTransactionBinding;
import com.tdtu.mobilebanking.databinding.ItemReceiptRowBinding;
import com.tdtu.mobilebanking.kyc.RealKycVerifier;
import com.tdtu.mobilebanking.otp.EmailOtpService;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Màn xác nhận giao dịch duy nhất cho toàn app (Dev B):
 * precheck -> (eKYC khuôn mặt nếu >= ngưỡng) -> OTP email -> runTransaction -> Biên lai.
 */
public class ConfirmTransactionFragment extends Fragment {

    private FragmentConfirmTransactionBinding b;
    private TxRequest req;
    private final TransactionRepository repo = new TransactionRepository();
    private final EmailOtpService otp = new EmailOtpService();
    private final KycVerifier kycVerifier = new RealKycVerifier();
    private boolean committing = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentConfirmTransactionBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        req = getArguments() == null
                ? null : (TxRequest) getArguments().getSerializable(TxNavigator.ARG_TX_REQUEST);
        if (req == null || req.type == null) {
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }

        b.header.title.setText(R.string.tx_confirm_title);
        BackNav.bind(this, b.header.btnBack);
        render();

        b.btnConfirm.setOnClickListener(v -> startPipeline());
        b.btnCancel.setOnClickListener(v -> askCancel());

        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        askCancel();
                    }
                });
    }

    /** Đã qua bước xác thực khuôn mặt (giao dịch lớn) - hiện "Khuôn mặt + OTP" trên biên lai. */
    private boolean faceVerified = false;

    private void render() {
        b.tvType.setText(getString(R.string.tx_label_type, typeLabel(req.type)));
        b.tvFrom.setText(getString(R.string.tx_label_from,
                meta("fromLabel", req.fromAccountId == null ? "Nguồn ngoài (VNPay)" : req.fromAccountId)));
        b.tvTo.setText(getString(R.string.tx_label_to, resolveToLabel()));
        b.tvAmount.setText(MoneyFormatter.format(req.amount));
        b.tvNote.setText(getString(R.string.tx_label_note, meta("note", "(không có)")));
    }

    private String resolveToLabel() {
        String custom = meta("toLabel", null);
        if (custom != null) return custom;
        if (req.type == TxType.SAVING_DEPOSIT && req.toAccountId == null) {
            return "Mở sổ mới: " + meta("productName", "Tiết kiệm");
        }
        if (req.type == TxType.MORTGAGE_PAYMENT) {
            return "Thanh toán kỳ #" + meta("period", "tiếp theo");
        }
        return req.toAccountId == null ? "Bên ngoài ngân hàng" : req.toAccountId;
    }

    private void startPipeline() {
        setBusy(true, "Đang kiểm tra điều kiện giao dịch...");
        repo.precheck(req, new TransactionRepository.Result<Long>() {
            @Override
            public void onSuccess(Long threshold) {
                if (!isAdded()) return;
                // Nạp tại quầy: chỉ officer được làm (precheck trả Long.MAX_VALUE khi là officer),
                // bỏ qua khuôn mặt nhưng vẫn gửi OTP tới email của KHÁCH để khách xác nhận tại quầy
                if (req.type == TxType.COUNTER_DEPOSIT) {
                    if (threshold == Long.MAX_VALUE) sendOrReopenOtp();
                    else fail("Chỉ nhân viên ngân hàng mới được nạp tiền tại quầy.");
                    return;
                }
                if (req.amount >= threshold) {
                    verifyFace();
                } else {
                    sendOrReopenOtp();
                }
            }

            @Override
            public void onError(String code, String message) {
                fail(message);
            }
        });
    }

    private void verifyFace() {
        setBusy(true, "Giao dịch lớn: đang mở xác thực khuôn mặt...");
        kycVerifier.verify(this, new KycVerifier.Callback<Boolean>() {
            @Override
            public void onResult(Boolean ok) {
                if (!isAdded()) return;
                if (Boolean.TRUE.equals(ok)) {
                    faceVerified = true;
                    sendOrReopenOtp();
                } else {
                    fail("Khuôn mặt không khớp với dữ liệu eKYC.");
                }
            }

            @Override
            public void onError(String errorCode) {
                fail("Xác thực khuôn mặt thất bại (" + errorCode + ").");
            }
        });
    }

    private void sendOrReopenOtp() {
        if (req.type == TxType.COUNTER_DEPOSIT) {
            // OTP gửi tới email của khách sở hữu tài khoản nhận (không phải email officer)
            String ownerId = meta("toOwnerId", null);
            if (ownerId == null || ownerId.isEmpty()) {
                fail("Không xác định được khách hàng để gửi OTP.");
                return;
            }
            setBusy(true, "Đang lấy email khách hàng...");
            FirebaseFirestore.getInstance().collection("users").document(ownerId).get(Source.SERVER)
                    .addOnSuccessListener(doc -> {
                        if (!isAdded()) return;
                        String email = doc.getString("email");
                        if (email == null || email.trim().isEmpty()) {
                            fail("Khách hàng chưa có email để nhận OTP.");
                        } else {
                            sendOtpTo(email.trim());
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (isAdded()) fail("Không lấy được email khách hàng: " + e.getMessage());
                    });
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) {
            fail("Không tìm thấy email tài khoản để nhận OTP.");
            return;
        }
        sendOtpTo(user.getEmail());
    }

    private void sendOtpTo(String email) {
        if (otp.hasActiveSession(req.idempotencyKey)) {
            showOtpDialog(email);
            return;
        }
        setBusy(true, "Đang gửi mã OTP tới email...");
        otp.sendOtp(req.idempotencyKey, req.amount, email, new OtpService.Callback() {
            @Override
            public void onSuccess() {
                if (isAdded()) showOtpDialog(email);
            }

            @Override
            public void onError(String errorCode) {
                fail(otpMessage(errorCode));
            }
        });
    }

    private void showOtpDialog(String email) {
        setBusy(true, "Chờ nhập mã OTP...");
        // Giao diện "Nhập mã Smart OTP" theo Figma (res/layout/dialog_otp.xml)
        View box = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_otp, null, false);
        EditText input = box.findViewById(R.id.etOtp);
        TextView message = box.findViewById(R.id.tvOtpMessage);
        String targetDesc = req.type == TxType.COUNTER_DEPOSIT
                ? "email khách hàng (" + maskEmail(email) + ")"
                : maskEmail(email);
        String debugCode = com.tdtu.mobilebanking.otp.EmailOtpService.debugCodeIfMailFailed(req.idempotencyKey);
        if (debugCode != null) {
            message.setText("Không gửi được email (mạng máy ảo chặn SMTP).\nBản debug - mã OTP: "
                    + debugCode + "\nMã có hiệu lực trong 60 giây.");
        } else {
            message.setText("Mã xác thực đã gửi tới " + targetDesc
                    + ". Mã có hiệu lực trong 60 giây."
                    + (BuildConfig.DEBUG ? "\nBản debug: xem Logcat tag OTP." : ""));
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(box)
                .setPositiveButton("Xác nhận", null)
                .setNeutralButton("Gửi lại", null)
                .setNegativeButton("Hủy", (x, w) -> setBusy(false, "Đã tạm dừng nhập OTP."))
                .setCancelable(false)
                .create();

        dialog.setOnShowListener(x -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String code = input.getText().toString().trim();
                if (code.length() != 6) {
                    input.setError("Mã OTP gồm 6 chữ số");
                    return;
                }
                otp.verifyOtp(req.idempotencyKey, code, new OtpService.Callback() {
                    @Override
                    public void onSuccess() {
                        dialog.dismiss();
                        commit();
                    }

                    @Override
                    public void onError(String errorCode) {
                        if ("OTP_LOCKED".equals(errorCode)) {
                            dialog.dismiss();
                            Toast.makeText(requireContext(),
                                    "Nhập sai OTP quá 3 lần. Giao dịch đã hủy.", Toast.LENGTH_LONG).show();
                            NavHostFragment.findNavController(ConfirmTransactionFragment.this).popBackStack();
                        } else {
                            input.setError(otpMessage(errorCode));
                        }
                    }
                });
            });

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    otp.sendOtp(req.idempotencyKey, req.amount, email, new OtpService.Callback() {
                        @Override
                        public void onSuccess() {
                            String c = com.tdtu.mobilebanking.otp.EmailOtpService.debugCodeIfMailFailed(req.idempotencyKey);
                            if (c != null) {
                                message.setText("Không gửi được email (mạng máy ảo chặn SMTP).\nBản debug - mã OTP mới: "
                                        + c + "\nMã có hiệu lực trong 60 giây.");
                            }
                            Toast.makeText(requireContext(), "Đã gửi lại mã OTP.", Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String errorCode) {
                            Toast.makeText(requireContext(), otpMessage(errorCode), Toast.LENGTH_SHORT).show();
                        }
                    }));
        });
        dialog.show();
    }

    private void commit() {
        committing = true;
        setBusy(true, "Đang thực hiện giao dịch...");
        repo.commit(req, new TransactionRepository.Result<String>() {
            @Override
            public void onSuccess(String txId) {
                committing = false;
                if (isAdded()) showReceipt(txId);
            }

            @Override
            public void onError(String code, String message) {
                committing = false;
                fail(message);
            }
        });
    }

    private void showReceipt(String txId) {
        setBusy(false, null);
        String time = new SimpleDateFormat("HH:mm · dd/MM/yyyy", new Locale("vi", "VN")).format(new Date());
        String from = req.fromAccountId == null
                ? (req.type == TxType.COUNTER_DEPOSIT ? "Nạp tại quầy" : "Cổng thanh toán VNPay")
                : stripBalance(meta("fromLabel", mask(req.fromAccountId)));
        String note = meta("note", null);
        String auth = getString(req.type == TxType.COUNTER_DEPOSIT ? R.string.receipt_auth_counter
                : (faceVerified ? R.string.receipt_auth_face_otp : R.string.receipt_auth_otp));

        // Người nhận + tài khoản nhận: chuyển nội bộ ("TÊN - số TK") và liên ngân hàng (toName, toAccountNumber)
        String receiverName = null;
        String receiverAcc = null;
        if (req.type == TxType.TRANSFER_EXTERNAL && meta("toName", null) != null) {
            receiverName = meta("toName", null);
            String bank = meta("bankCode", null);
            receiverAcc = groupDigits(meta("toAccountNumber", "")) + (bank == null ? "" : " · " + bank);
        } else if (req.type == TxType.TRANSFER_INTERNAL) {
            String to = meta("toLabel", "");
            int i = to.lastIndexOf(" - ");
            if (i > 0) {
                receiverName = to.substring(0, i).toUpperCase(new Locale("vi", "VN"));
                receiverAcc = groupDigits(to.substring(i + 3));
            }
        }

        Dialog dialog = new Dialog(requireContext(), R.style.Theme_MobileBankingApp);
        DialogTxReceiptBinding rb = DialogTxReceiptBinding.inflate(getLayoutInflater());
        dialog.setContentView(rb.getRoot());
        dialog.setCancelable(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        rb.tvReceiptAmount.setText(MoneyFormatter.format(req.amount));
        rb.tvReceiptTime.setText(time);
        if (receiverName != null) {
            addReceiptRow(rb, R.string.receipt_receiver, receiverName, false, false);
            addReceiptRow(rb, R.string.receipt_receiver_account, receiverAcc, false, false);
        } else {
            String to = resolveToLabel();
            if (req.toAccountId != null && to.equals(req.toAccountId)) to = mask(to);
            addReceiptRow(rb, R.string.receipt_to, to, false, false);
        }
        addReceiptRow(rb, R.string.receipt_from, from, false, false);
        addReceiptRow(rb, R.string.receipt_type, typeLabel(req.type), false, false);
        if (note != null) addReceiptRow(rb, R.string.receipt_note, note, false, false);
        addReceiptRow(rb, R.string.receipt_tx_id, shortTxId(txId), true, false);
        addReceiptRow(rb, R.string.receipt_auth, auth, false, true);

        rb.btnReceiptBack.setOnClickListener(v -> {
            dialog.dismiss();
            goHome();
        });
        rb.btnReceiptDone.setOnClickListener(v -> {
            dialog.dismiss();
            goHome();
        });
        rb.btnReceiptAnother.setOnClickListener(v -> {
            NavController nav = NavHostFragment.findNavController(this);
            dialog.dismiss();
            goHome();
            DeepLinkRouter.navigate(nav, DeepLinkRouter.TRANSFER);
        });
        String receiverLine = receiverName != null
                ? "\nNgười nhận: " + receiverName + " - " + receiverAcc
                : "\nĐến: " + resolveToLabel();
        String shareText = getString(R.string.receipt_title) + " - SHA Bank"
                + "\n" + typeLabel(req.type) + ": " + MoneyFormatter.format(req.amount)
                + receiverLine
                + "\nTừ tài khoản: " + from
                + (note != null ? "\nNội dung: " + note : "")
                + "\nThời gian: " + time
                + "\nMã giao dịch: " + txId;
        rb.btnReceiptShare.setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, shareText);
            startActivity(Intent.createChooser(send, getString(R.string.receipt_share_chooser)));
        });
        dialog.show();
    }

    private void addReceiptRow(DialogTxReceiptBinding rb, int labelRes, String value,
                               boolean copyable, boolean highlight) {
        ItemReceiptRowBinding row = ItemReceiptRowBinding.inflate(getLayoutInflater(), rb.receiptRows, false);
        row.divider.setVisibility(rb.receiptRows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        row.label.setText(labelRes);
        row.value.setText(value);
        if (highlight) row.value.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary));
        if (copyable) {
            row.action.setVisibility(View.VISIBLE);
            row.action.setImageResource(R.drawable.ic_sha_copy);
            row.action.setContentDescription(getString(R.string.receipt_tx_id));
            row.action.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("txId", req.idempotencyKey));
                Toast.makeText(requireContext(), R.string.receipt_copied, Toast.LENGTH_SHORT).show();
            });
        }
        rb.receiptRows.addView(row.getRoot());
    }

    /** "7f3c9a2e-1b2c-...-9f0e1d2cb41d" -> "7f3c9a2e-…-b41d" như Figma. */
    private static String shortTxId(String id) {
        return id.length() <= 16 ? id : id.substring(0, 9) + "…-" + id.substring(id.length() - 4);
    }

    /** "0987654321" -> "0987 6543 21" */
    private static String groupDigits(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && i % 4 == 0) out.append(' ');
            out.append(s.charAt(i));
        }
        return out.toString();
    }

    /** Bỏ phần số dư (số dư TRƯỚC giao dịch) khỏi nhãn tài khoản nguồn. */
    private static String stripBalance(String label) {
        int cut = label.length();
        int p = label.indexOf(" (");
        if (p > 0) cut = Math.min(cut, p);
        int d = label.indexOf(" — ");
        if (d > 0) cut = Math.min(cut, d);
        return label.substring(0, cut);
    }

    private static String mask(String id) {
        return id.length() <= 4 ? id : "•••" + id.substring(id.length() - 4);
    }

    private void goHome() {
        NavController nav = NavHostFragment.findNavController(this);
        if (!nav.popBackStack(R.id.homeFragment, false)) {
            nav.popBackStack(R.id.nav_transaction, true);
        }
    }

    private void askCancel() {
        if (committing) {
            Toast.makeText(requireContext(), "Đang ghi nhận giao dịch, vui lòng chờ.", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Hủy giao dịch?")
                .setMessage("Giao dịch chưa được thực hiện. Bạn có chắc muốn quay lại?")
                .setPositiveButton("Hủy giao dịch", (d, w) ->
                        NavHostFragment.findNavController(this).popBackStack())
                .setNegativeButton("Ở lại", null)
                .show();
    }

    private void fail(String message) {
        if (b == null) return;
        setBusy(false, null);
        b.tvError.setVisibility(View.VISIBLE);
        b.tvError.setText(message);
    }

    private void setBusy(boolean busy, @Nullable String status) {
        if (b == null) return;
        b.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        b.btnConfirm.setEnabled(!busy);
        b.tvStatus.setText(status == null ? "" : status);
        if (busy) b.tvError.setVisibility(View.GONE);
    }

    @Nullable
    private String meta(String key, @Nullable String fallback) {
        String v = req.meta == null ? null : req.meta.get(key);
        return v == null || v.trim().isEmpty() ? fallback : v;
    }

    private static String otpMessage(String code) {
        switch (code) {
            case "OTP_FAILED": return "Sai mã OTP.";
            case "OTP_EXPIRED": return "Mã đã hết hạn, vui lòng bấm Gửi lại.";
            case "OTP_LOCKED": return "Nhập sai quá 3 lần.";
            case EmailOtpService.OTP_COOLDOWN: return "Vui lòng chờ 30 giây rồi gửi lại.";
            case EmailOtpService.OTP_SEND_FAILED: return "Không gửi được email OTP, kiểm tra cấu hình SMTP hoặc mạng.";
            default: return code;
        }
    }

    public static String typeLabel(TxType type) {
        if (type == null) return "";
        switch (type) {
            case TRANSFER_INTERNAL: return "Chuyển khoản nội bộ";
            case TRANSFER_EXTERNAL: return "Chuyển liên ngân hàng";
            case WITHDRAW: return "Rút tiền";
            case DEPOSIT_GATEWAY: return "Nạp tiền qua VNPay";
            case COUNTER_DEPOSIT: return "Nạp tiền tại quầy";
            case BILL: return "Thanh toán hóa đơn";
            case TOPUP_PHONE: return "Nạp tiền điện thoại";
            case CHECKOUT: return "Thanh toán dịch vụ";
            case SAVING_DEPOSIT: return "Gửi tiết kiệm";
            case MORTGAGE_PAYMENT: return "Trả nợ vay";
            default: return type.name();
        }
    }

    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at <= 2 ? email : email.substring(0, 2) + "***" + email.substring(at);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}

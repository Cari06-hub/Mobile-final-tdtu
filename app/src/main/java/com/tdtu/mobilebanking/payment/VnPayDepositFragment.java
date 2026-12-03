package com.tdtu.mobilebanking.payment;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.MoneyTextWatcher;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentVnpayDepositBinding;

import java.util.UUID;

/**
 * B - Nạp tiền qua cổng VNPay Sandbox (WebView + HMAC-SHA512), sau đó qua ConfirmTransaction.
 */
public class VnPayDepositFragment extends Fragment {

    private static final long MAX_DEPOSIT = 50_000_000L;

    private FragmentVnpayDepositBinding b;
    private String accountId;
    private String accountNumber = "";
    private boolean inWebView = false;
    private boolean returnHandled = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentVnpayDepositBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.pay_vnpay_title);
        accountId = getArguments() != null ? getArguments().getString("accountId") : null;
        accountNumber = getArguments() != null ? getArguments().getString("accountNumber", "") : "";
        if (accountId == null) {
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }

        b.chip100k.setOnClickListener(v -> b.etAmount.setText("100000"));
        b.chip500k.setOnClickListener(v -> b.etAmount.setText("500000"));
        b.chip1m.setOnClickListener(v -> b.etAmount.setText("1000000"));
        b.chip5m.setOnClickListener(v -> b.etAmount.setText("5000000"));
        b.btnPay.setOnClickListener(v -> startDeposit());
        MoneyTextWatcher.attach(b.etAmount);

        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (!inWebView) {
                            NavHostFragment.findNavController(VnPayDepositFragment.this).popBackStack();
                            return;
                        }
                        if (b != null && b.webView.canGoBack()) {
                            b.webView.goBack();
                            return;
                        }
                        new MaterialAlertDialogBuilder(requireContext())
                                .setTitle("Hủy nạp tiền?")
                                .setMessage("Giao dịch qua VNPay chưa hoàn tất.")
                                .setPositiveButton("Hủy", (d, w) ->
                                        NavHostFragment.findNavController(VnPayDepositFragment.this).popBackStack())
                                .setNegativeButton("Ở lại", null)
                                .show();
                    }
                });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void startDeposit() {
        long amount = MoneyFormatter.parse(b.etAmount.getText() == null ? "" : b.etAmount.getText().toString());
        if (amount < 10_000L || amount > MAX_DEPOSIT) {
            b.tilAmount.setError("Số tiền nạp từ 10.000 ₫ đến 50.000.000 ₫");
            return;
        }
        b.tilAmount.setError(null);
        String txnRef = UUID.randomUUID().toString().replace("-", "").substring(0, 20);

        if (!VnPayHelper.hasCredentials()) {
            handleMissingCredentials(txnRef, amount);
            return;
        }

        inWebView = true;
        returnHandled = false;
        b.formGroup.setVisibility(View.GONE);
        b.webView.setVisibility(View.VISIBLE);
        WebSettings ws = b.webView.getSettings();
        ws.setJavaScriptEnabled(true);
        // Trang VNPay là ứng dụng JS dùng localStorage: thiếu DOM storage thì chỉ hiện trang trắng
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(b.webView, true);
        Toast.makeText(requireContext(), "Đang mở cổng VNPay...", Toast.LENGTH_SHORT).show();
        b.webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                // Chỉ báo khi trang chính lỗi (mất mạng, DNS...), bỏ qua lỗi ảnh/script phụ
                // Return URL là tên miền giả nên luôn lỗi DNS: đã bắt ở handleReturn, không báo
                if (request.isForMainFrame() && isAdded()
                        && !request.getUrl().toString().startsWith(VnPayHelper.RETURN_URL)) {
                    Toast.makeText(requireContext(), "Không tải được trang VNPay: "
                            + error.getDescription() + ". Kiểm tra mạng máy ảo.", Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleReturn(request.getUrl(), txnRef, amount);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                // Một số bản WebView không gọi shouldOverrideUrlLoading cho chuyển hướng 302
                if (url != null && handleReturn(Uri.parse(url), txnRef, amount)) view.stopLoading();
            }
        });

        try {
            b.webView.loadUrl(VnPayHelper.buildPaymentUrl(txnRef, amount, "Nap tien SHA Bank"));
        } catch (Exception e) {
            inWebView = false;
            b.formGroup.setVisibility(View.VISIBLE);
            b.webView.setVisibility(View.GONE);
            Toast.makeText(requireContext(), "Lỗi tạo URL VNPay: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** Bắt Return URL của VNPay; trả true nếu đã xử lý. Chỉ xử lý một lần cho mỗi lần thanh toán. */
    private boolean handleReturn(Uri uri, String txnRef, long amount) {
        if (!uri.toString().startsWith(VnPayHelper.RETURN_URL)) return false;
        if (returnHandled || !isAdded()) return true;
        returnHandled = true;
        boolean ok;
        try {
            // Chữ ký đúng + mã 00 + đúng mã đơn và đúng số tiền đã tạo (chống sửa URL trả về)
            ok = VnPayHelper.isSuccess(uri)
                    && txnRef.equals(uri.getQueryParameter("vnp_TxnRef"))
                    && String.valueOf(amount * 100L).equals(uri.getQueryParameter("vnp_Amount"));
        } catch (Exception e) {
            ok = false;
        }
        if (ok) {
            proceedToConfirm(txnRef, amount);
        } else {
            Toast.makeText(requireContext(),
                    "Thanh toán VNPay thất bại hoặc đã hủy.", Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(VnPayDepositFragment.this).popBackStack();
        }
        return true;
    }

    private void handleMissingCredentials(String txnRef, long amount) {
        if (!BuildConfig.DEBUG) {
            Toast.makeText(requireContext(), "Chưa cấu hình VNPay Sandbox trong local.properties.", Toast.LENGTH_LONG).show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("VNPay Sandbox (Chế độ thử nghiệm)")
                .setMessage("Chưa khai báo vnp.tmnCode / vnp.hashSecret trong local.properties.\n"
                        + "Bạn có muốn giả lập kết quả VNPay thành công để tiếp tục xác nhận "
                        + MoneyFormatter.format(amount) + "?")
                .setPositiveButton("Giả lập thành công", (d, w) -> proceedToConfirm(txnRef, amount))
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void proceedToConfirm(String txnRef, long amount) {
        String uid = FirebaseAuth.getInstance().getUid();
        TxRequest req = new TxRequest.Builder()
                .type(TxType.DEPOSIT_GATEWAY)
                .to(accountId)
                .amount(amount)
                .meta("toOwnerId", uid != null ? uid : "")
                .meta("fromLabel", "Cổng thanh toán VNPay")
                .meta("toLabel", accountNumber.isEmpty() ? "Tài khoản thanh toán" : "TK " + accountNumber)
                .meta("note", "Nạp tiền qua VNPay (" + txnRef + ")")
                .build();
        req.idempotencyKey = txnRef;
        TxNavigator.open(this, req);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (b != null) b.webView.destroy();
        b = null;
    }
}

package com.tdtu.mobilebanking.officer.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.IdentityIndex;
import com.tdtu.mobilebanking.common.MoneyFormatter;
import com.tdtu.mobilebanking.common.MoneyTextWatcher;
import com.tdtu.mobilebanking.common.TxNavigator;
import com.tdtu.mobilebanking.common.model.TxRequest;
import com.tdtu.mobilebanking.common.model.TxType;
import com.tdtu.mobilebanking.databinding.FragmentCustomerDetailBinding;
import com.tdtu.mobilebanking.officer.adapter.AccountListAdapter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A3 — Officer xem và sửa chi tiết khách hàng:
 * - Thông tin cá nhân (users/{uid}), trạng thái KYC
 * - Sửa thông tin khách hàng trực tiếp (theo rule isOfficer)
 * - Danh sách tài khoản (accounts where ownerId == uid)
 * - Khóa / mở từng tài khoản, sửa hạn mức ngày (CHECKING)
 * - Navigate sang OpenAccountFragment để mở thêm TK
 */
public class CustomerDetailFragment extends Fragment {

    private FragmentCustomerDetailBinding binding;
    private FirebaseFirestore db;
    private String customerId;
    private AccountListAdapter accountAdapter;
    private final List<AccountListAdapter.AccountRow> checkingAccounts = new ArrayList<>();

    private String curFullName = "";
    private String curPhone = "";
    private String curEmail = "";
    private String curCccd = "";
    private String curDob = "";
    private String curAddress = "";
    private boolean curVerified = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCustomerDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        db = FirebaseFirestore.getInstance();

        if (getArguments() != null) {
            customerId = getArguments().getString("customerId");
        }
        if (customerId == null || customerId.isEmpty()) {
            Toast.makeText(requireContext(), "Không tìm thấy khách hàng", Toast.LENGTH_SHORT).show();
            Navigation.findNavController(view).navigateUp();
            return;
        }

        setupRecyclerView();
        com.tdtu.mobilebanking.common.BackNav.bind(this, binding.btnBack);
        binding.btnEditCustomer.setOnClickListener(v -> showEditCustomerDialog());
        binding.btnOpenAccount.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("customerId", customerId);
            Navigation.findNavController(v).navigate(R.id.action_customer_detail_to_open_account, args);
        });

        // 1.3a: Officer đăng ký khuôn mặt cho khách (mở thẳng màn đăng ký khuôn mặt)
        binding.btnFaceEnroll.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("customerUid", customerId);
            Navigation.findNavController(v).navigate(R.id.nav_face_enroll, args);
        });

        // 1.3c: Nạp tiền tại quầy
        binding.btnCounterDeposit.setOnClickListener(v -> showCounterDepositDialog());

        loadCustomerData();
        loadAccounts();
    }

    private void setupRecyclerView() {
        accountAdapter = new AccountListAdapter(this::showAccountActionDialog);
        binding.rvAccounts.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvAccounts.setAdapter(accountAdapter);
    }

    private void loadCustomerData() {
        binding.progressBar.setVisibility(View.VISIBLE);
        db.collection("users").document(customerId).get()
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    if (!doc.exists()) {
                        Snackbar.make(requireView(), "Không tìm thấy người dùng", Snackbar.LENGTH_LONG).show();
                        return;
                    }
                    curFullName = safeStr(doc.getString("fullName"));
                    curEmail    = safeStr(doc.getString("email"));
                    curPhone    = safeStr(doc.getString("phone"));
                    curCccd     = safeStr(doc.getString("cccd"));
                    curDob      = safeStr(doc.getString("dob"));
                    curAddress  = safeStr(doc.getString("address"));
                    String kycStatus = safeStr(doc.getString("kycStatus"));
                    curVerified = "VERIFIED".equals(kycStatus);

                    binding.tvName.setText(curFullName);
                    binding.tvEmail.setText(curEmail);
                    binding.tvPhone.setText(curPhone);
                    binding.tvCccd.setText("CCCD: " + curCccd);
                    binding.tvDob.setText("Ngày sinh: " + curDob);
                    binding.tvAddress.setText("Địa chỉ: " + curAddress);
                    binding.tvKycStatus.setText("KYC: " + kycStatus);
                    binding.tvUid.setText("UID: " + customerId);

                    int color = "VERIFIED".equals(kycStatus)
                            ? requireContext().getColor(R.color.md_theme_primary)
                            : requireContext().getColor(R.color.md_theme_error);
                    binding.tvKycStatus.setTextColor(color);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    Snackbar.make(requireView(), "Lỗi: " + e.getMessage(), Snackbar.LENGTH_LONG).show();
                });
    }

    private void showEditCustomerDialog() {
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, 0);

        EditText etName = addEditField(layout, "Họ và tên", curFullName, InputType.TYPE_CLASS_TEXT);
        EditText etPhone = addEditField(layout, "Số điện thoại", curPhone, InputType.TYPE_CLASS_PHONE);
        EditText etCccd = addEditField(layout, "Số CCCD (12 số)", curCccd, InputType.TYPE_CLASS_NUMBER);
        EditText etDob = addEditField(layout, "Ngày sinh (dd/MM/yyyy)", curDob, InputType.TYPE_CLASS_TEXT);
        EditText etAddress = addEditField(layout, "Địa chỉ", curAddress, InputType.TYPE_CLASS_TEXT);
        if (curVerified) {
            // Nghiệp vụ ngân hàng: họ tên, CCCD, ngày sinh bị khóa sau khi đã định danh eKYC
            etName.setEnabled(false);
            etCccd.setEnabled(false);
            etDob.setEnabled(false);
        }

        AlertDialog dlg = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Sửa thông tin khách hàng")
                .setView(layout)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Lưu", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String phone = etPhone.getText().toString().trim();
            String cccd = etCccd.getText().toString().trim();
            String dob = etDob.getText().toString().trim();
            String address = etAddress.getText().toString().trim();
            if (name.isEmpty()) { etName.setError("Nhập họ tên"); return; }
            if (!phone.matches("0\\d{9}")) { etPhone.setError("SĐT phải 10 số, bắt đầu bằng 0"); return; }
            if (!cccd.matches("\\d{12}")) { etCccd.setError("CCCD phải đủ 12 số"); return; }
            v.setEnabled(false);
            Map<String, Object> updates = new HashMap<>();
            if (!curVerified) {
                updates.put("fullName", name);
                updates.put("cccd", cccd);
                updates.put("dob", dob);
            }
            updates.put("phone", phone);
            updates.put("address", address);
            final boolean cccdChanged = !curVerified && !cccd.equals(curCccd);
            final boolean phoneChanged = !phone.equals(curPhone);
            // Chống trùng CCCD/SĐT với khách khác trước khi lưu
            IdentityIndex.checkAvailable(db, cccdChanged ? cccd : null, phoneChanged ? phone : null,
                    null, customerId, true, dupError -> {
                if (dupError != null) {
                    v.setEnabled(true);
                    if (dupError.equals(IdentityIndex.MSG_CCCD_TAKEN)) etCccd.setError(dupError);
                    else if (dupError.equals(IdentityIndex.MSG_PHONE_TAKEN)) etPhone.setError(dupError);
                    else if (isAdded()) Snackbar.make(requireView(), dupError, Snackbar.LENGTH_LONG).show();
                    return;
                }
                WriteBatch batch = db.batch();
                batch.update(db.collection("users").document(customerId), updates);
                if (cccdChanged) IdentityIndex.swap(db, batch, IdentityIndex.CCCD_INDEX, customerId, curCccd, cccd);
                if (phoneChanged) IdentityIndex.swap(db, batch, IdentityIndex.PHONE_INDEX, customerId, curPhone, phone);
                commitCustomerEdit(batch, dlg, v);
            });
        });
    }

    private void commitCustomerEdit(WriteBatch batch, AlertDialog dlg, View v) {
            batch.commit()
                    .addOnSuccessListener(u -> {
                        if (!isAdded() || binding == null) return;
                        dlg.dismiss();
                        Snackbar.make(requireView(), "Đã cập nhật thông tin khách hàng",
                                Snackbar.LENGTH_SHORT).show();
                        loadCustomerData();
                    })
                    .addOnFailureListener(e -> {
                        v.setEnabled(true);
                        if (!isAdded() || binding == null) return;
                        Snackbar.make(requireView(), IdentityIndex.friendlyWriteError(e),
                                Snackbar.LENGTH_LONG).show();
                    });
    }

    private EditText addEditField(LinearLayout parent, String hint, String value, int inputType) {
        EditText et = new EditText(requireContext());
        et.setHint(hint);
        et.setText(value);
        et.setInputType(inputType);
        parent.addView(et);
        return et;
    }

    private void loadAccounts() {
        db.collection("accounts")
                .whereEqualTo("ownerId", customerId)
                .get()
                .addOnSuccessListener(qs -> {
                    if (!isAdded() || binding == null) return;
                    List<AccountListAdapter.AccountRow> rows = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : qs) {
                        AccountListAdapter.AccountRow row = new AccountListAdapter.AccountRow();
                        row.id = doc.getId();
                        row.accountNumber = safeStr(doc.getString("accountNumber"));
                        row.type = safeStr(doc.getString("type"));
                        row.status = safeStr(doc.getString("status"));
                        Long bal = doc.getLong("balance");
                        row.balance = bal != null ? bal : 0L;
                        Long dl = doc.getLong("dailyLimit");
                        row.dailyLimit = dl != null ? dl : 0L;
                        rows.add(row);
                    }
                    accountAdapter.setData(rows);
                    binding.tvNoAccounts.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                    // Lưu riêng danh sách CHECKING cho nạp tiền tại quầy
                    checkingAccounts.clear();
                    for (AccountListAdapter.AccountRow r : rows) {
                        if ("CHECKING".equals(r.type) && "ACTIVE".equals(r.status)) {
                            checkingAccounts.add(r);
                        }
                    }
                    // Khách tự đăng ký trên app chưa có TK thanh toán (Rules chỉ cho nhân viên mở):
                    // nhắc mở ngay, vì chuyển tiền / nạp tiền / thanh toán đều cần TK này
                    boolean hasChecking = false;
                    for (AccountListAdapter.AccountRow r : rows) {
                        if ("CHECKING".equals(r.type)) hasChecking = true;
                    }
                    if (!hasChecking) {
                        Snackbar.make(requireView(), "Khách chưa có tài khoản thanh toán",
                                        Snackbar.LENGTH_INDEFINITE)
                                .setAction("Mở ngay", v -> binding.btnOpenAccount.performClick())
                                .show();
                    }
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    Snackbar.make(requireView(), "Lỗi tải tài khoản: " + e.getMessage(), Snackbar.LENGTH_LONG).show();
                });
    }

    /** 1.3c: Officer nạp tiền mặt tại quầy cho khách */
    private void showCounterDepositDialog() {
        if (checkingAccounts.isEmpty()) {
            Snackbar.make(requireView(), "Khách chưa có tài khoản CHECKING đang hoạt động", Snackbar.LENGTH_LONG).show();
            return;
        }

        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, 0);

        // Chọn tài khoản đích (nếu khách có nhiều CHECKING)
        final Spinner spAccount;
        if (checkingAccounts.size() > 1) {
            String[] labels = new String[checkingAccounts.size()];
            for (int i = 0; i < checkingAccounts.size(); i++) {
                AccountListAdapter.AccountRow acc = checkingAccounts.get(i);
                labels[i] = accountLabel(acc) + " (" + MoneyFormatter.format(acc.balance) + ")";
            }
            spAccount = new Spinner(requireContext());
            spAccount.setAdapter(new ArrayAdapter<>(requireContext(),
                    android.R.layout.simple_spinner_dropdown_item, labels));
            layout.addView(spAccount);
        } else {
            spAccount = null;
        }

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Số tiền nạp (VND)");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER);
        MoneyTextWatcher.attach(etAmount);
        layout.addView(etAmount);

        EditText etNote = new EditText(requireContext());
        etNote.setHint("Ghi chú (tùy chọn)");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT);
        layout.addView(etNote);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Nạp tiền tại quầy")
                .setView(layout)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Tiếp tục", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String amountStr = etAmount.getText() == null ? "" : etAmount.getText().toString();
            long amount = MoneyFormatter.parse(amountStr);
            if (amount <= 0) {
                etAmount.setError("Số tiền phải là số dương");
                return;
            }
            dialog.dismiss();
            int idx = spAccount != null ? spAccount.getSelectedItemPosition() : 0;
            AccountListAdapter.AccountRow target = checkingAccounts.get(idx);
            String note = etNote.getText() == null ? "" : etNote.getText().toString().trim();
            String toLabel = accountLabel(target) + (curFullName.isEmpty() ? "" : " (" + curFullName + ")");

            TxRequest req = new TxRequest.Builder()
                    .type(TxType.COUNTER_DEPOSIT)
                    .to(target.id)
                    .amount(amount)
                    .meta("toOwnerId", customerId)
                    .meta("fromLabel", "Quầy giao dịch")
                    .meta("toLabel", toLabel)
                    .meta("note", note.isEmpty() ? "Nạp tiền mặt tại quầy" : note)
                    .meta("customerName", curFullName)
                    .build();
            TxNavigator.open(this, req);
        });
    }

    private static String accountLabel(AccountListAdapter.AccountRow acc) {
        if (acc.accountNumber != null && !acc.accountNumber.isEmpty()) {
            String num = acc.accountNumber;
            String tail = num.length() > 4 ? num.substring(num.length() - 4) : num;
            return "TK •••" + tail;
        }
        String id = acc.id != null ? acc.id : "";
        return "TK " + id.substring(0, Math.min(8, id.length()));
    }

    private void showAccountActionDialog(AccountListAdapter.AccountRow account) {
        boolean isActive = "ACTIVE".equals(account.status);
        String toggleAction = isActive ? "Khóa tài khoản" : "Mở tài khoản";
        String newStatus = isActive ? "LOCKED" : "ACTIVE";

        if ("CHECKING".equals(account.type)) {
            String[] items = {toggleAction, "Đổi hạn mức ngày (hiện tại: " + MoneyFormatter.format(account.dailyLimit) + ")"};
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Thao tác tài khoản CHECKING")
                    .setItems(items, (d, which) -> {
                        if (which == 0) {
                            updateAccountStatus(account.id, account.accountNumber, newStatus);
                        } else {
                            showDailyLimitDialog(account);
                        }
                    })
                    .setNegativeButton("Đóng", null)
                    .show();
        } else {
            String msg = isActive
                    ? "Khóa tài khoản " + account.type + "? Khách sẽ không giao dịch được."
                    : "Mở lại tài khoản " + account.type + " cho khách?";
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(toggleAction)
                    .setMessage(msg)
                    .setNegativeButton("Hủy", null)
                    .setPositiveButton(toggleAction, (dialog, which) -> updateAccountStatus(account.id, account.accountNumber, newStatus))
                    .show();
        }
    }

    private void showDailyLimitDialog(AccountListAdapter.AccountRow account) {
        EditText et = new EditText(requireContext());
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        MoneyTextWatcher.attach(et);
        et.setText(String.valueOf(account.dailyLimit));
        et.setHint("Hạn mức mới (VND)");
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(requireContext());
        box.setPadding(pad, pad, pad, 0);
        box.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dlg = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Cập nhật hạn mức ngày")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Lưu", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long newLimit = MoneyFormatter.parse(et.getText() == null ? "" : et.getText().toString());
            if (newLimit <= 0) {
                et.setError("Hạn mức phải là số dương");
                return;
            }
            v.setEnabled(false);
            db.collection("accounts").document(account.id)
                    .update("dailyLimit", newLimit)
                    .addOnSuccessListener(u -> {
                        if (!isAdded() || binding == null) return;
                        dlg.dismiss();
                        Snackbar.make(requireView(), "Đã cập nhật hạn mức ngày", Snackbar.LENGTH_SHORT).show();
                        loadAccounts();
                    })
                    .addOnFailureListener(e -> {
                        v.setEnabled(true);
                        if (!isAdded() || binding == null) return;
                        Snackbar.make(requireView(), "Lỗi: " + e.getMessage(), Snackbar.LENGTH_LONG).show();
                    });
        });
    }

    private void updateAccountStatus(String accountId, @androidx.annotation.Nullable String accountNumber,
                                     String newStatus) {
        if (binding == null) return;
        binding.progressBar.setVisibility(View.VISIBLE);
        Map<String, Object> update = new HashMap<>();
        update.put("status", newStatus);
        // Khóa/mở cả bản ghi tra cứu số TK: người khác tra số TK bị khóa sẽ không chuyển tiền vào được
        WriteBatch batch = db.batch();
        batch.update(db.collection("accounts").document(accountId), update);
        if (accountNumber != null && !accountNumber.isEmpty()) {
            batch.update(db.collection("accountDirectory").document(accountNumber), "status", newStatus);
        }
        batch.commit()
                .addOnSuccessListener(v -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    String msg = "LOCKED".equals(newStatus) ? "Đã khóa tài khoản" : "Đã mở tài khoản";
                    Snackbar.make(requireView(), msg, Snackbar.LENGTH_SHORT).show();
                    loadAccounts();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    Snackbar.make(requireView(), "Lỗi: " + e.getMessage(), Snackbar.LENGTH_LONG).show();
                });
    }

    private String safeStr(String s) {
        return s != null ? s : "";
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}

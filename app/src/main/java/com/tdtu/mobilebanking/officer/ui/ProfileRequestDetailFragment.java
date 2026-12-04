package com.tdtu.mobilebanking.officer.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;
import com.tdtu.mobilebanking.common.IdentityIndex;
import com.tdtu.mobilebanking.databinding.FragmentProfileRequestDetailBinding;

import java.util.Map;

/** Officer reviews a single profile-change request and approves or rejects it */
public class ProfileRequestDetailFragment extends Fragment {

    private FragmentProfileRequestDetailBinding binding;
    private FirebaseFirestore db;
    private String requestId;
    private String customerUid;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileRequestDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.header.title.setText("Chi tiết yêu cầu");
        com.tdtu.mobilebanking.common.BackNav.bind(this, binding.header.btnBack);
        db = FirebaseFirestore.getInstance();
        requestId = getArguments() != null ? getArguments().getString("requestId") : null;

        if (requestId == null) {
            Navigation.findNavController(view).navigateUp();
            return;
        }
        loadRequest(view);
    }

    @SuppressWarnings("unchecked")
    private void loadRequest(View view) {
        setLoading(true);
        db.collection("profileRequests").document(requestId)
                .get(Source.SERVER)
                .addOnSuccessListener(reqDoc -> {
                    if (!isAdded() || binding == null) return;
                    customerUid = reqDoc.getString("uid");
                    Map<String, String> changes = (Map<String, String>) reqDoc.get("requestedChanges");

                    // Load current user data to show diff
                    if (customerUid == null) { setLoading(false); return; }
                    db.collection("users").document(customerUid)
                            .get(Source.SERVER)
                            .addOnSuccessListener(userDoc -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);

                                // Current values
                                binding.tvCurrentPhone.setText(safeStr(userDoc.getString("phone")));
                                binding.tvCurrentEmail.setText(safeStr(userDoc.getString("email")));
                                binding.tvCurrentAddress.setText(safeStr(userDoc.getString("address")));
                                binding.tvCustomerName.setText(safeStr(userDoc.getString("fullName")));

                                // Requested changes
                                if (changes != null) {
                                    binding.tvNewPhone.setText(safeStr(changes.get("phone")));
                                    binding.tvNewEmail.setText(safeStr(changes.get("email")));
                                    binding.tvNewAddress.setText(safeStr(changes.get("address")));
                                }

                                // Yêu cầu đã duyệt/từ chối thì không xử lý lại (tránh đổi chỉ mục SĐT 2 lần)
                                String reqStatus = reqDoc.getString("status");
                                if (reqStatus != null && !"PENDING".equals(reqStatus)) {
                                    binding.btnApprove.setVisibility(View.GONE);
                                    binding.btnReject.setVisibility(View.GONE);
                                    Toast.makeText(requireContext(), "Yêu cầu này đã được xử lý ("
                                            + ("APPROVED".equals(reqStatus) ? "đã duyệt" : "đã từ chối") + ").",
                                            Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                binding.btnApprove.setOnClickListener(v -> approve(changes, view));
                                binding.btnReject.setOnClickListener(v -> showRejectDialog(view));
                                warnIfDuplicate(changes);
                            })
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), "Lỗi: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), "Lỗi: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void approve(Map<String, String> changes, View view) {
        if (customerUid == null || changes == null) return;
        setLoading(true);
        // Đọc SĐT hiện tại (để đổi chỉ mục) rồi kiểm tra SĐT/email mới chưa thuộc khách khác
        db.collection("users").document(customerUid).get()
                .addOnSuccessListener(userDoc -> {
                    if (!isAdded() || binding == null) return;
                    String oldPhone = userDoc.getString("phone");
                    String oldEmail = IdentityIndex.normalizeEmail(userDoc.getString("email"));
                    String newPhone = changes.containsKey("phone") ? nz(changes.get("phone")).trim() : null;
                    String newEmail = changes.containsKey("email")
                            ? IdentityIndex.normalizeEmail(changes.get("email")) : null;
                    if (newPhone != null && !newPhone.matches("0\\d{9}")) {
                        setLoading(false);
                        Toast.makeText(requireContext(), "SĐT mới không hợp lệ (10 số, bắt đầu bằng 0). Hãy từ chối yêu cầu.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    IdentityIndex.checkAvailable(db, null, newPhone, newEmail, customerUid, true, dupError -> {
                        if (!isAdded() || binding == null) return;
                        if (dupError != null) {
                            setLoading(false);
                            Toast.makeText(requireContext(), dupError + " Hãy từ chối yêu cầu này.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        commitApproval(changes, oldPhone, newPhone, oldEmail, newEmail, view);
                    });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), "Lỗi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void commitApproval(Map<String, String> changes, String oldPhone, String newPhone,
                                String oldEmail, String newEmail, View view) {
        String officerUid = FirebaseAuth.getInstance().getUid();

        WriteBatch batch = db.batch();
        // Chỉ cho đổi các trường liên hệ; email lưu chữ thường để so trùng chính xác
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String key = entry.getKey();
            if (!"phone".equals(key) && !"email".equals(key) && !"address".equals(key)) continue;
            String value = "email".equals(key) ? newEmail
                    : "phone".equals(key) ? newPhone : nz(entry.getValue()).trim();
            batch.update(db.collection("users").document(customerUid), key, value);
        }
        // Giữ lại email cũ: nó vẫn là email đăng nhập cho tới khi khách xác minh email mới,
        // nên không cho khách khác xin đổi sang email này.
        if (newEmail != null && !oldEmail.isEmpty() && !oldEmail.equals(newEmail)) {
            batch.update(db.collection("users").document(customerUid),
                    IdentityIndex.PREVIOUS_EMAILS, FieldValue.arrayUnion(oldEmail));
        }
        if (newPhone != null) {
            IdentityIndex.swap(db, batch, IdentityIndex.PHONE_INDEX, customerUid, oldPhone, newPhone);
        }
        // Update request status
        batch.update(db.collection("profileRequests").document(requestId),
                "status", "APPROVED",
                "reviewedBy", officerUid,
                "reviewedAt", FieldValue.serverTimestamp());

        batch.commit()
                .addOnSuccessListener(u -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), newEmail != null
                            ? "Đã duyệt. Lần đăng nhập tới, khách sẽ nhận link xác minh tại email mới."
                            : "Đã duyệt yêu cầu", Toast.LENGTH_LONG).show();
                    Navigation.findNavController(view).navigateUp();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), IdentityIndex.friendlyWriteError(e), Toast.LENGTH_LONG).show();
                });
    }

    /**
     * Kiểm tra trùng ngay khi mở yêu cầu: SĐT/email mới đã thuộc khách khác thì báo đỏ
     * và khóa nút Duyệt, nhân viên chỉ còn cách Từ chối.
     */
    private void warnIfDuplicate(Map<String, String> changes) {
        if (changes == null || customerUid == null) return;
        String newPhone = changes.containsKey("phone") ? nz(changes.get("phone")).trim() : null;
        String newEmail = changes.containsKey("email") ? changes.get("email") : null;
        if (newPhone == null && newEmail == null) return;
        IdentityIndex.checkAvailable(db, null, newPhone, newEmail, customerUid, true, dupError -> {
            if (!isAdded() || binding == null || dupError == null) return;
            android.widget.TextView target = IdentityIndex.MSG_PHONE_TAKEN.equals(dupError)
                    ? binding.tvNewPhone : binding.tvNewEmail;
            target.setText(target.getText() + "\n(" + dupError + ")");
            target.setTextColor(android.graphics.Color.parseColor("#D32F2F"));
            binding.btnApprove.setEnabled(false);
            binding.btnApprove.setAlpha(0.5f);
        });
    }

    private void showRejectDialog(View view) {
        EditText etReason = new EditText(requireContext());
        etReason.setHint("Lý do từ chối");
        AlertDialog dlg = new AlertDialog.Builder(requireContext())
                .setTitle("Từ chối yêu cầu")
                .setView(etReason)
                .setPositiveButton("Xác nhận", null)
                .setNegativeButton("Hủy", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = etReason.getText().toString().trim();
            if (reason.isEmpty()) {
                etReason.setError("Vui lòng nhập lý do");
                return;
            }
            dlg.dismiss();
            reject(reason, view);
        });
    }

    private void reject(String reason, View view) {
        setLoading(true);
        String officerUid = FirebaseAuth.getInstance().getUid();
        db.collection("profileRequests").document(requestId)
                .update("status", "REJECTED",
                        "reviewedBy", officerUid,
                        "reviewedAt", FieldValue.serverTimestamp(),
                        "reason", reason)
                .addOnSuccessListener(u -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), "Đã từ chối yêu cầu", Toast.LENGTH_SHORT).show();
                    Navigation.findNavController(view).navigateUp();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), "Lỗi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void setLoading(boolean loading) {
        if (binding == null) return;
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnApprove.setEnabled(!loading);
        binding.btnReject.setEnabled(!loading);
    }

    private String safeStr(String s) { return s != null ? s : "—"; }

    private static String nz(String s) { return s != null ? s : ""; }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}

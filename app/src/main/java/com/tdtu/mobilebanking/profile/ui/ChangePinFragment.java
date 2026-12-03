package com.tdtu.mobilebanking.profile.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentChangePinBinding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

/** A5 — Customer sets or changes their 6-digit transaction PIN */
public class ChangePinFragment extends Fragment {

    private FragmentChangePinBinding binding;
    private FirebaseFirestore db;
    private FirebaseUser currentUser;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentChangePinBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ScreenHeader.bind(this, binding.header, R.string.profile_change_pin);
        db = FirebaseFirestore.getInstance();
        currentUser = FirebaseAuth.getInstance().getCurrentUser();
        binding.btnConfirm.setOnClickListener(v -> changePin(view));
    }

    private void changePin(View view) {
        String currentPin = binding.etCurrentPin.getText() == null ? "" : binding.etCurrentPin.getText().toString().trim();
        String newPin = binding.etNewPin.getText() == null ? "" : binding.etNewPin.getText().toString().trim();
        String confirmPin = binding.etConfirmPin.getText() == null ? "" : binding.etConfirmPin.getText().toString().trim();

        binding.etCurrentPin.setError(null);
        binding.etNewPin.setError(null);
        binding.etConfirmPin.setError(null);

        if (!newPin.matches("\\d{6}")) {
            binding.etNewPin.setError("PIN phải đúng 6 chữ số");
            return;
        }
        if (!newPin.equals(confirmPin)) {
            binding.etConfirmPin.setError("PIN xác nhận không khớp");
            return;
        }
        if (currentUser == null) return;

        setLoading(true);
        // Load current pinHash from Firestore
        db.collection("users").document(currentUser.getUid())
                .get(Source.SERVER)
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || binding == null) return;
                    String storedHash = doc.getString("pinHash");
                    if (storedHash != null) {
                        // Existing PIN: verify currentPin
                        if (currentPin.length() != 6) {
                            setLoading(false);
                            binding.etCurrentPin.setError("Nhập PIN hiện tại (6 số)");
                            return;
                        }
                        // Chấp nhận cả hash cũ (chưa gắn uid) để người đã đặt PIN trước đây vẫn đổi được
                        boolean match = storedHash.equals(sha256(currentUser.getUid() + ":" + currentPin))
                                || storedHash.equals(sha256(currentPin));
                        if (!match) {
                            setLoading(false);
                            binding.etCurrentPin.setError("PIN hiện tại không đúng");
                            return;
                        }
                    }
                    // Save new PIN hash
                    // Gắn uid vào trước khi băm: 2 người cùng PIN có hash khác nhau, khó dò bằng bảng có sẵn
                    String newHash = sha256(currentUser.getUid() + ":" + newPin);
                    Map<String, Object> update = new HashMap<>();
                    update.put("pinHash", newHash);
                    db.collection("users").document(currentUser.getUid())
                            .update(update)
                            .addOnSuccessListener(u -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), "Đổi PIN thành công", Toast.LENGTH_SHORT).show();
                                Navigation.findNavController(view).navigateUp();
                            })
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), "Lỗi lưu PIN: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), "Lỗi tải dữ liệu: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    /** SHA-256 hash of a string, returned as hex */
    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    private void setLoading(boolean loading) {
        if (binding == null) return;
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnConfirm.setEnabled(!loading);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}

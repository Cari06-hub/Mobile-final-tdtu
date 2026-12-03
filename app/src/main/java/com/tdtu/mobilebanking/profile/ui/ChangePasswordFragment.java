package com.tdtu.mobilebanking.profile.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;

import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentChangePasswordBinding;

/** A5 — Customer changes their own password (requires re-authentication) */
public class ChangePasswordFragment extends Fragment {

    private FragmentChangePasswordBinding binding;
    private boolean forced;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentChangePasswordBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ScreenHeader.bind(this, binding.header, R.string.profile_change_password);
        forced = getArguments() != null && getArguments().getBoolean("forced", false);
        if (forced) {
            // Mật khẩu tạm: không cho vào app khi chưa đổi. Back = đăng xuất, quay về màn Đăng nhập.
            Toast.makeText(requireContext(),
                    "Bạn đang dùng mật khẩu tạm. Vui lòng đổi mật khẩu để tiếp tục.", Toast.LENGTH_LONG).show();
            requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                    new OnBackPressedCallback(true) {
                        @Override
                        public void handleOnBackPressed() {
                            FirebaseAuth.getInstance().signOut();
                            Navigation.findNavController(view).popBackStack();
                        }
                    });
        }
        binding.btnConfirm.setOnClickListener(v -> changePassword(view));
    }

    private void changePassword(View view) {
        String current = binding.etCurrentPassword.getText() == null ? "" : binding.etCurrentPassword.getText().toString();
        String newPwd = binding.etNewPassword.getText() == null ? "" : binding.etNewPassword.getText().toString();
        String confirm = binding.etConfirmPassword.getText() == null ? "" : binding.etConfirmPassword.getText().toString();

        binding.etCurrentPassword.setError(null);
        binding.etNewPassword.setError(null);
        binding.etConfirmPassword.setError(null);

        if (current.isEmpty()) {
            binding.etCurrentPassword.setError("Vui lòng nhập mật khẩu hiện tại");
            return;
        }
        if (newPwd.isEmpty()) {
            binding.etNewPassword.setError("Vui lòng nhập mật khẩu mới");
            return;
        }
        if (!isValidPassword(newPwd)) {
            binding.etNewPassword.setError("Mật khẩu phải có ít nhất 8 ký tự, gồm chữ hoa và số");
            return;
        }
        if (newPwd.equals(current)) {
            binding.etNewPassword.setError("Mật khẩu mới phải khác mật khẩu hiện tại");
            return;
        }
        if (!newPwd.equals(confirm)) {
            binding.etConfirmPassword.setError("Mật khẩu xác nhận không khớp");
            return;
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) {
            Toast.makeText(requireContext(), "Phiên đăng nhập hết hạn", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        // Must re-authenticate before updating password
        AuthCredential credential = EmailAuthProvider.getCredential(user.getEmail(), current);
        user.reauthenticate(credential)
                .addOnSuccessListener(unused -> user.updatePassword(newPwd)
                        .addOnSuccessListener(u -> {
                            if (!isAdded() || binding == null) return;
                            // Tắt cờ mật khẩu tạm (rules chỉ cho khách đặt về false)
                            FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                                    .update("mustChangePassword", false)
                                    .addOnCompleteListener(t -> {
                                        if (!isAdded() || binding == null) return;
                                        if (forced && !t.isSuccessful()) {
                                            setLoading(false);
                                            Toast.makeText(requireContext(),
                                                    "Đã đổi mật khẩu nhưng chưa cập nhật được hồ sơ. Vui lòng thử lại.",
                                                    Toast.LENGTH_LONG).show();
                                            return;
                                        }
                                        setLoading(false);
                                        Toast.makeText(requireContext(), "Đổi mật khẩu thành công", Toast.LENGTH_SHORT).show();
                                        if (forced) {
                                            Navigation.findNavController(view)
                                                    .navigate(R.id.action_force_change_to_home);
                                        } else {
                                            Navigation.findNavController(view).navigateUp();
                                        }
                                    });
                        })
                        .addOnFailureListener(e -> {
                            if (!isAdded() || binding == null) return;
                            setLoading(false);
                            Toast.makeText(requireContext(), "Lỗi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }))
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    binding.etCurrentPassword.setError("Mật khẩu hiện tại không đúng");
                });
    }

    /** Password must be >= 8 chars, contain at least one uppercase and one digit */
    private boolean isValidPassword(String pwd) {
        if (pwd.length() < 8) return false;
        boolean hasUpper = false, hasDigit = false;
        for (char c : pwd.toCharArray()) {
            if (Character.isUpperCase(c)) hasUpper = true;
            if (Character.isDigit(c)) hasDigit = true;
        }
        return hasUpper && hasDigit;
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

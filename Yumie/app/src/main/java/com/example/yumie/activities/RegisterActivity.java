package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Màn hình đăng ký tài khoản Yumie thật qua Supabase Auth REST API.
 * Truyền display_name vào user_metadata để trigger CSDL tự tạo public.profiles.
 */
public class RegisterActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_ACCOUNT_LOGIN = "extra_open_account_login";
    public static final String EXTRA_REGISTERED_EMAIL = "extra_registered_email";
    private static final String REQUEST_TAG = "RegisterActivity";

    private TextInputLayout tilRegisterName;
    private TextInputLayout tilRegisterEmail;
    private TextInputLayout tilRegisterPassword;
    private TextInputLayout tilRegisterConfirmPassword;

    private TextInputEditText etRegisterName;
    private TextInputEditText etRegisterEmail;
    private TextInputEditText etRegisterPassword;
    private TextInputEditText etRegisterConfirmPassword;

    private TextView tvRegisterError;
    private ProgressBar progressRegister;
    private MaterialButton btnRegisterSubmit;

    private AuthDAO authDAO;
    private ProfileDAO profileDAO;
    private SessionHelper sessionHelper;
    private boolean isSubmitting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        authDAO = new AuthDAO(this);
        profileDAO = new ProfileDAO(this);
        sessionHelper = new SessionHelper(this);

        tilRegisterName = findViewById(R.id.tilRegisterName);
        tilRegisterEmail = findViewById(R.id.tilRegisterEmail);
        tilRegisterPassword = findViewById(R.id.tilRegisterPassword);
        tilRegisterConfirmPassword = findViewById(R.id.tilRegisterConfirmPassword);

        etRegisterName = findViewById(R.id.etRegisterName);
        etRegisterEmail = findViewById(R.id.etRegisterEmail);
        etRegisterPassword = findViewById(R.id.etRegisterPassword);
        etRegisterConfirmPassword = findViewById(R.id.etRegisterConfirmPassword);

        tvRegisterError = findViewById(R.id.tvRegisterError);
        progressRegister = findViewById(R.id.progressRegister);
        btnRegisterSubmit = findViewById(R.id.btnRegisterSubmit);

        View btnBack = findViewById(R.id.btnRegisterBack);
        btnBack.setOnClickListener(v -> finish());

        btnRegisterSubmit.setOnClickListener(v -> attemptRegister());

        etRegisterConfirmPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptRegister();
                return true;
            }
            return false;
        });

        View layoutBackToLogin = findViewById(R.id.layoutBackToLogin);
        layoutBackToLogin.setOnClickListener(v -> returnToLoginScreen(null));

        clearErrorOnType(etRegisterName, tilRegisterName);
        clearErrorOnType(etRegisterEmail, tilRegisterEmail);
        clearErrorOnType(etRegisterPassword, tilRegisterPassword);
        clearErrorOnType(etRegisterConfirmPassword, tilRegisterConfirmPassword);
    }

    private void attemptRegister() {
        if (isSubmitting) {
            return;
        }

        String name = getTrimmedText(etRegisterName);
        String email = getTrimmedText(etRegisterEmail);
        String password = etRegisterPassword.getText() != null
                ? etRegisterPassword.getText().toString()
                : "";
        String confirmPassword = etRegisterConfirmPassword.getText() != null
                ? etRegisterConfirmPassword.getText().toString()
                : "";

        boolean valid = true;

        if (TextUtils.isEmpty(name) || name.length() > 80) {
            tilRegisterName.setError(getString(R.string.register_error_name_empty));
            valid = false;
        } else {
            tilRegisterName.setError(null);
        }

        if (TextUtils.isEmpty(email) || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilRegisterEmail.setError(getString(R.string.register_error_email_invalid));
            valid = false;
        } else {
            tilRegisterEmail.setError(null);
        }

        if (password.length() < 6) {
            tilRegisterPassword.setError(getString(R.string.register_error_password_short));
            valid = false;
        } else {
            tilRegisterPassword.setError(null);
        }

        if (!password.equals(confirmPassword)) {
            tilRegisterConfirmPassword.setError(getString(R.string.register_error_password_mismatch));
            valid = false;
        } else {
            tilRegisterConfirmPassword.setError(null);
        }

        if (!valid) {
            return;
        }

        setSubmittingState(true);
        final long attemptGeneration = sessionHelper.getSessionGeneration();
        authDAO.signUp(name, email, password, REQUEST_TAG, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != attemptGeneration) {
                    return;
                }
                setSubmittingState(false);

                if (result.emailConfirmationRequired || result.accessToken == null) {
                    // Dự án Supabase yêu cầu xác minh email: KHÔNG đánh dấu đăng nhập thành công.
                    showEmailVerificationDialog(email, result.message);
                    return;
                }

                // Nếu dự án trả về session hợp lệ ngay lập tức, lưu phiên an toàn và đọc hồ sơ thật.
                boolean saved = sessionHelper.saveSession(
                        result.accessToken,
                        result.refreshToken,
                        result.expiresAtSeconds,
                        result.user
                );
                if (!saved) {
                    showRegisterError("Đã tạo tài khoản nhưng không thể lưu phiên an toàn trên thiết bị. Vui lòng đăng nhập lại.");
                    return;
                }
                PicassoHelper.clearPrivateImageCache(RegisterActivity.this);
                Toast.makeText(
                        RegisterActivity.this,
                        R.string.register_success_toast,
                        Toast.LENGTH_SHORT
                ).show();
                fetchProfileAndOpenMain();
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setSubmittingState(false);
                showRegisterError(errorMessage);
            }
        });
    }

    private void fetchProfileAndOpenMain() {
        profileDAO.getMyProfile(sessionHelper, REQUEST_TAG, new ProfileDAO.ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                navigateToMain();
            }

            @Override
            public void onNetworkError(User cachedUser, String errorMessage) {
                navigateToMain();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                showRegisterError(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                navigateToMain();
            }
        });
    }

    private void showEmailVerificationDialog(String email, String message) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.register_verify_email_title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(R.string.register_verify_email_cta, (dialog, which) ->
                        returnToLoginScreen(email))
                .show();
    }

    private void returnToLoginScreen(String registeredEmail) {
        Intent data = new Intent();
        data.putExtra(EXTRA_OPEN_ACCOUNT_LOGIN, true);
        if (registeredEmail != null && !registeredEmail.trim().isEmpty()) {
            data.putExtra(EXTRA_REGISTERED_EMAIL, registeredEmail.trim());
        }
        setResult(RESULT_OK, data);
        finish();
    }

    private void navigateToMain() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent intent = new Intent(RegisterActivity.this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setSubmittingState(boolean submitting) {
        isSubmitting = submitting;
        btnRegisterSubmit.setEnabled(!submitting);
        btnRegisterSubmit.setText(submitting ? R.string.register_loading : R.string.register_cta);
        progressRegister.setVisibility(submitting ? View.VISIBLE : View.GONE);
        etRegisterName.setEnabled(!submitting);
        etRegisterEmail.setEnabled(!submitting);
        etRegisterPassword.setEnabled(!submitting);
        etRegisterConfirmPassword.setEnabled(!submitting);
        if (submitting) {
            tvRegisterError.setVisibility(View.GONE);
        }
    }

    private void showRegisterError(String message) {
        tvRegisterError.setText(message);
        tvRegisterError.setVisibility(View.VISIBLE);
    }

    private String getTrimmedText(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void clearErrorOnType(TextInputEditText editText, TextInputLayout inputLayout) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (inputLayout.getError() != null) {
                    inputLayout.setError(null);
                }
                if (tvRegisterError.getVisibility() == View.VISIBLE) {
                    tvRegisterError.setVisibility(View.GONE);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (authDAO != null) {
            authDAO.cancelRequests(REQUEST_TAG);
        }
        if (profileDAO != null) {
            profileDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

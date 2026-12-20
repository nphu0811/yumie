package com.example.yumie.activities;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException;
import androidx.credentials.exceptions.NoCredentialException;

import com.example.yumie.R;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.AccountInputValidator;
import com.example.yumie.utils.AuthOAuthHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.button.MaterialButton;

import java.util.Calendar;
import java.util.Locale;

/**
 * Màn hình Thông tin tài khoản (AccountInfoActivity):
 * - Email Auth chỉ đọc (không bao giờ sửa Auth email qua profiles).
 * - Tên hiển thị bắt buộc; SĐT & Ngày sinh tùy chọn (lưu owner-only).
 * - Nút Cập nhật thông tin mặc định disabled, chỉ bật khi TextWatcher phát hiện thay đổi hợp lệ so với baseline.
 * - 3 nút theo thứ tự dọc: Xóa tài khoản -> Cập nhật thông tin -> Đăng xuất.
 */
public class AccountInfoActivity extends AppCompatActivity {

    private static final String REQUEST_TAG = "AccountInfoActivity";

    private View flAvatarPicker;
    private ImageView ivAvatar;
    private ProgressBar pbLoading;
    private EditText etDisplayName;
    private EditText etEmail;
    private EditText etPhone;
    private EditText etBirthDate;
    private TextView tvStatusError;

    private MaterialButton btnPickBirthDate;
    private MaterialButton btnDeleteAccount;
    private MaterialButton btnUpdateAccount;
    private MaterialButton btnLogout;

    private SessionHelper sessionHelper;
    private AuthDAO authDAO;
    private ProfileDAO profileDAO;
    private StorageHelper storageHelper;
    private CredentialManager credentialManager;

    private AccountInputValidator.AccountBaseline baseline = new AccountInputValidator.AccountBaseline("", "", "");
    private AuthDAO.AuthAccountProviders cachedAuthProviders;
    private boolean suppressWatchers = false;
    private boolean isActionBusy = false;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickAvatarLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null && !isFinishing() && !isDestroyed()) {
                    validateAndOpenCropScreen(uri);
                }
            });

    private final ActivityResultLauncher<Intent> cropAvatarLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && !isFinishing() && !isDestroyed()) {
                    bindCachedSessionFirst();
                    loadAccountDetails();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        setContentView(R.layout.activity_account_info);

        authDAO = new AuthDAO(this);
        profileDAO = new ProfileDAO(this);
        storageHelper = new StorageHelper(this);
        credentialManager = CredentialManager.create(this);

        bindViews();
        bindCachedSessionFirst();
        setupListeners();
        loadAccountDetails();
    }

    private void bindViews() {
        flAvatarPicker = findViewById(R.id.flAccountAvatarPicker);
        ivAvatar = findViewById(R.id.ivAccountAvatar);
        pbLoading = findViewById(R.id.pbAccountLoading);
        etDisplayName = findViewById(R.id.etAccountDisplayName);
        etEmail = findViewById(R.id.etAccountEmail);
        etPhone = findViewById(R.id.etAccountPhone);
        etBirthDate = findViewById(R.id.etAccountBirthDate);
        tvStatusError = findViewById(R.id.tvAccountStatusError);
        btnPickBirthDate = findViewById(R.id.btnAccountPickBirthDate);
        btnDeleteAccount = findViewById(R.id.btnAccountDelete);
        btnUpdateAccount = findViewById(R.id.btnAccountUpdate);
        btnLogout = findViewById(R.id.btnAccountLogout);
    }

    private void bindCachedSessionFirst() {
        User cached = sessionHelper.getCurrentUser();
        applyUserToForm(cached);
    }

    private void applyUserToForm(User user) {
        suppressWatchers = true;
        String name = user != null && user.getDisplayName() != null ? user.getDisplayName() : "";
        String email = user != null && user.getEmail() != null ? user.getEmail()
                : (sessionHelper.getEmail() != null ? sessionHelper.getEmail() : "");
        String phone = user != null && user.getPhone() != null ? user.getPhone() : "";
        String birthDate = user != null && user.getBirthDate() != null ? user.getBirthDate() : "";
        String avatarUrl = user != null ? user.getAvatarUrl() : sessionHelper.getAvatarUrl();

        PicassoHelper.loadAvatarImage(this, avatarUrl, ivAvatar);
        etDisplayName.setText(name);
        etEmail.setText(email);
        etPhone.setText(phone);
        etBirthDate.setText(birthDate);

        baseline = new AccountInputValidator.AccountBaseline(name, phone, birthDate);
        suppressWatchers = false;
        evaluateUpdateButtonState();
    }

    private void setupListeners() {
        View btnBack = findViewById(R.id.btnAccountBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
        if (flAvatarPicker != null) {
            flAvatarPicker.setOnClickListener(v -> showAvatarOptionsDialog());
        }

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!suppressWatchers) {
                    evaluateUpdateButtonState();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
        etDisplayName.addTextChangedListener(watcher);
        etPhone.addTextChangedListener(watcher);
        etBirthDate.addTextChangedListener(watcher);

        btnPickBirthDate.setOnClickListener(v -> showBirthDatePicker());

        btnDeleteAccount.setOnClickListener(v -> {
            if (!isActionBusy) {
                confirmDeleteAccount();
            }
        });

        btnUpdateAccount.setOnClickListener(v -> {
            if (!isActionBusy && AccountInputValidator.canEnableUpdateButton(
                    baseline,
                    safeText(etDisplayName),
                    safeText(etPhone),
                    safeText(etBirthDate)
            )) {
                confirmUpdateAccountInfo();
            }
        });

        btnLogout.setOnClickListener(v -> {
            if (!isActionBusy) {
                confirmLogout();
            }
        });
    }

    private void showBirthDatePicker() {
        Calendar cal = Calendar.getInstance();
        String existing = safeText(etBirthDate).trim();
        if (existing.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            try {
                String[] parts = existing.split("-");
                cal.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]));
            } catch (NumberFormatException ignored) {
            }
        } else {
            cal.set(2000, Calendar.JANUARY, 1);
        }
        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (picker, year, month, dayOfMonth) -> {
                    String formatted = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
                    etBirthDate.setText(formatted);
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void evaluateUpdateButtonState() {
        if (isActionBusy) {
            btnUpdateAccount.setEnabled(false);
            return;
        }
        String name = safeText(etDisplayName);
        String phone = safeText(etPhone);
        String birthDate = safeText(etBirthDate);

        boolean changed = AccountInputValidator.hasMeaningfulChanges(baseline, name, phone, birthDate);
        boolean validName = AccountInputValidator.isValidDisplayName(name);
        boolean validPhone = AccountInputValidator.isValidOptionalPhone(phone);
        boolean validDate = AccountInputValidator.isValidOptionalBirthDate(birthDate);

        if (changed && !validName) {
            showValidationError("Tên hiển thị không được để trống (tối đa 80 ký tự).");
        } else if (changed && !validPhone) {
            showValidationError("Số điện thoại không hợp lệ (6–20 ký tự số).");
        } else if (changed && !validDate) {
            showValidationError("Ngày sinh phải theo định dạng YYYY-MM-DD (không lớn hơn hôm nay).");
        } else {
            tvStatusError.setVisibility(View.GONE);
        }

        btnUpdateAccount.setEnabled(changed && validName && validPhone && validDate);
    }

    private void showValidationError(String msg) {
        tvStatusError.setText(msg);
        tvStatusError.setVisibility(View.VISIBLE);
    }

    private void loadAccountDetails() {
        if (sessionHelper == null || profileDAO == null) {
            return;
        }
        pbLoading.setVisibility(View.VISIBLE);
        final long startGen = sessionHelper.getSessionGeneration();
        profileDAO.loadAccountDetails(sessionHelper, REQUEST_TAG, new ProfileDAO.ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGen) {
                    return;
                }
                pbLoading.setVisibility(View.GONE);
                applyUserToForm(profile);
            }

            @Override
            public void onNetworkError(User cachedUser, String errorMessage) {
                if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGen) {
                    return;
                }
                pbLoading.setVisibility(View.GONE);
                applyUserToForm(cachedUser);
                Toast.makeText(AccountInfoActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                pbLoading.setVisibility(View.GONE);
                Toast.makeText(AccountInfoActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmUpdateAccountInfo() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.account_update_confirm_title)
                .setMessage(R.string.account_update_confirm_msg)
                .setNegativeButton(R.string.common_no, null)
                .setPositiveButton(R.string.common_yes, (dialog, which) -> performUpdateAccountInfo())
                .show();
    }

    private void performUpdateAccountInfo() {
        setBusy(true);
        final long startGen = sessionHelper.getSessionGeneration();
        String name = AccountInputValidator.normalizeName(safeText(etDisplayName));
        String phone = AccountInputValidator.normalizeOptional(safeText(etPhone));
        String birthDate = AccountInputValidator.normalizeOptional(safeText(etBirthDate));

        profileDAO.updateMyAccountInfo(sessionHelper, name, phone, birthDate, REQUEST_TAG,
                new ProfileDAO.UpdateAccountCallback() {
                    @Override
                    public void onSuccess(User updatedUser, String message) {
                        if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGen) {
                            return;
                        }
                        setBusy(false);
                        applyUserToForm(updatedUser);
                        Toast.makeText(AccountInfoActivity.this, message, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        if (!isFinishing() && !isDestroyed()) {
                            setBusy(false);
                            redirectToLogin(errorMessage);
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setBusy(false);
                        showValidationError(errorMessage);
                    }
                });
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.account_logout_confirm_title)
                .setMessage(R.string.account_logout_confirm_msg)
                .setNegativeButton(R.string.common_no, null)
                .setPositiveButton(R.string.common_yes, (dialog, which) -> performLogout())
                .show();
    }

    private void performLogout() {
        setBusy(true);
        authDAO.logout(sessionHelper, (serverRevoked, isNetworkError, message) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            setBusy(false);
            Toast.makeText(AccountInfoActivity.this, message, Toast.LENGTH_SHORT).show();
            redirectToLogin(null);
        });
    }

    private void confirmDeleteAccount() {
        if (isActionBusy) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.account_delete_confirm_title)
                .setMessage(R.string.account_delete_confirm_msg)
                .setNegativeButton(R.string.common_no, null)
                .setPositiveButton(R.string.common_yes, (dialog, which) -> beginDeleteAccountReauthFlow())
                .show();
    }

    private void beginDeleteAccountReauthFlow() {
        setBusy(true);
        authDAO.getCurrentAuthProviders(sessionHelper, REQUEST_TAG, new AuthDAO.AuthProvidersCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthAccountProviders providers) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                cachedAuthProviders = providers;
                chooseReauthMethodAndRun(providers);
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    setBusy(false);
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                showSimpleAlert(getString(R.string.account_delete_incomplete_title), errorMessage);
            }
        });
    }

    private void chooseReauthMethodAndRun(AuthDAO.AuthAccountProviders providers) {
        if (providers == null) {
            beginDeleteAccountReauthFlow();
            return;
        }
        if (providers.hasPasswordProvider && providers.hasGoogleProvider) {
            String[] items = new String[]{
                    getString(R.string.account_delete_reauth_choose_password),
                    getString(R.string.account_delete_reauth_choose_google)
            };
            new AlertDialog.Builder(this)
                    .setTitle(R.string.account_delete_reauth_choose_title)
                    .setItems(items, (dialog, which) -> {
                        if (which == 0) {
                            promptPasswordReauthDialog(providers.email);
                        } else {
                            startGoogleReauthForDeleteAccount();
                        }
                    })
                    .setNegativeButton(R.string.common_no, null)
                    .show();
            return;
        }
        if (providers.hasPasswordProvider) {
            promptPasswordReauthDialog(providers.email);
            return;
        }
        if (providers.hasGoogleProvider) {
            startGoogleReauthForDeleteAccount();
            return;
        }
        String fallbackEmail = !TextUtils.isEmpty(providers.email)
                ? providers.email
                : safeText(etEmail).trim();
        if (!fallbackEmail.isEmpty()) {
            promptPasswordReauthDialog(fallbackEmail);
        } else {
            showSimpleAlert(
                    getString(R.string.account_delete_reauth_failed_title),
                    getString(R.string.account_delete_reauth_no_provider)
            );
        }
    }

    private void promptPasswordReauthDialog(String email) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(20 * getResources().getDisplayMetrics().density);
        int padV = Math.round(10 * getResources().getDisplayMetrics().density);
        container.setPadding(padH, padV, padH, padV);

        EditText etPassword = new EditText(this);
        etPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPassword.setHint(R.string.account_delete_reauth_password_hint);
        etPassword.setSingleLine(true);
        container.addView(etPassword);

        String displayEmail = !TextUtils.isEmpty(email) ? email : safeText(etEmail).trim();
        String message = displayEmail.isEmpty()
                ? getString(R.string.account_delete_reauth_password_hint)
                : "Nhập mật khẩu của tài khoản " + displayEmail + " để xác nhận xóa vĩnh viễn:";

        new AlertDialog.Builder(this)
                .setTitle(R.string.account_delete_reauth_password_title)
                .setMessage(message)
                .setView(container)
                .setNegativeButton(R.string.common_no, null)
                .setPositiveButton(R.string.account_delete_reauth_confirm_btn, (dialog, which) -> {
                    String password = etPassword.getText() != null ? etPassword.getText().toString() : "";
                    if (password.isEmpty()) {
                        showSimpleAlert(
                                getString(R.string.account_delete_reauth_failed_title),
                                getString(R.string.account_delete_reauth_password_empty)
                        );
                        return;
                    }
                    performDeleteAccount(AuthDAO.ReauthPayload.forPassword(password));
                })
                .show();
    }

    private void startGoogleReauthForDeleteAccount() {
        String webClientId = getString(R.string.google_web_client_id).trim();
        if (!AuthOAuthHelper.isValidGoogleWebClientId(webClientId)) {
            showSimpleAlert(
                    getString(R.string.account_delete_reauth_failed_title),
                    getString(R.string.auth_social_google_missing_client_id)
            );
            return;
        }

        setBusy(true);
        final long attemptGeneration = sessionHelper.getSessionGeneration();
        final AuthOAuthHelper.NoncePair noncePair = AuthOAuthHelper.generateNoncePair();

        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setServerClientId(webClientId)
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .setNonce(noncePair.hashedNonce)
                .build();

        GetCredentialRequest credentialRequest = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        credentialManager.getCredentialAsync(
                this,
                credentialRequest,
                null,
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(@NonNull GetCredentialResponse result) {
                        if (isFinishing() || isDestroyed()
                                || sessionHelper.getSessionGeneration() != attemptGeneration) {
                            return;
                        }
                        handleGoogleReauthCredential(result.getCredential(), noncePair.rawNonce);
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        if (isFinishing() || isDestroyed()
                                || sessionHelper.getSessionGeneration() != attemptGeneration) {
                            return;
                        }
                        setBusy(false);
                        if (e instanceof GetCredentialCancellationException) {
                            showSimpleAlert(
                                    getString(R.string.account_delete_reauth_failed_title),
                                    getString(R.string.auth_social_google_canceled)
                            );
                        } else if (e instanceof NoCredentialException
                                || e instanceof GetCredentialProviderConfigurationException) {
                            showSimpleAlert(
                                    getString(R.string.account_delete_reauth_failed_title),
                                    getString(R.string.auth_social_google_unavailable)
                            );
                        } else {
                            String errMsg = e.getMessage() != null ? e.getMessage().trim() : "";
                            showSimpleAlert(
                                    getString(R.string.account_delete_reauth_failed_title),
                                    errMsg.isEmpty()
                                            ? "Không thể xác thực lại tài khoản Google. Vui lòng thử lại."
                                            : "Lỗi Google Credential Manager: " + errMsg
                            );
                        }
                    }
                }
        );
    }

    private void handleGoogleReauthCredential(Credential credential, String rawNonce) {
        try {
            GoogleIdTokenCredential googleCredential;
            if (credential instanceof GoogleIdTokenCredential) {
                googleCredential = (GoogleIdTokenCredential) credential;
            } else if (credential instanceof CustomCredential
                    && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                googleCredential = GoogleIdTokenCredential.createFrom(credential.getData());
            } else {
                setBusy(false);
                showSimpleAlert(
                        getString(R.string.account_delete_reauth_failed_title),
                        "Loại thông tin xác thực không phải Google ID Token hợp lệ."
                );
                return;
            }
            String idToken = googleCredential.getIdToken();
            if (TextUtils.isEmpty(idToken)) {
                setBusy(false);
                showSimpleAlert(
                        getString(R.string.account_delete_reauth_failed_title),
                        "Google không trả về ID Token hợp lệ để xác thực lại."
                );
                return;
            }
            performDeleteAccount(AuthDAO.ReauthPayload.forGoogle(idToken, rawNonce));
        } catch (Exception e) {
            setBusy(false);
            showSimpleAlert(
                    getString(R.string.account_delete_reauth_failed_title),
                    "Không thể đọc thông tin xác thực Google: " + e.getMessage()
            );
        }
    }

    private void performDeleteAccount(AuthDAO.ReauthPayload reauthPayload) {
        setBusy(true);
        authDAO.deleteMyAccount(sessionHelper, reauthPayload, new AuthDAO.DeleteAccountCallback() {
            @Override
            public void onSuccess(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                Toast.makeText(AccountInfoActivity.this, message, Toast.LENGTH_LONG).show();
                redirectToLogin(null);
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    setBusy(false);
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                showSimpleAlert(getString(R.string.account_delete_incomplete_title), errorMessage);
            }

            @Override
            public void onError(AuthDAO.DeleteAccountErrorInfo errorInfo) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                if (errorInfo != null && errorInfo.reauthRequired) {
                    new AlertDialog.Builder(AccountInfoActivity.this)
                            .setTitle(R.string.account_delete_reauth_failed_title)
                            .setMessage(errorInfo.message)
                            .setNegativeButton(R.string.common_no, null)
                            .setPositiveButton(R.string.account_delete_reauth_retry_btn,
                                    (d, w) -> chooseReauthMethodAndRun(cachedAuthProviders))
                            .show();
                    return;
                }
                if (errorInfo != null && errorInfo.retryable) {
                    new AlertDialog.Builder(AccountInfoActivity.this)
                            .setTitle(R.string.account_delete_incomplete_title)
                            .setMessage(errorInfo.message)
                            .setNegativeButton("Đóng", null)
                            .setPositiveButton(R.string.account_delete_retry_btn,
                                    (d, w) -> performDeleteAccount(AuthDAO.ReauthPayload.forRetryOnly()))
                            .show();
                    return;
                }
                String msg = errorInfo != null && errorInfo.message != null
                        ? errorInfo.message
                        : "Không thể hoàn tất xóa tài khoản.";
                showSimpleAlert(getString(R.string.account_delete_incomplete_title), msg);
            }
        });
    }

    private void showAvatarOptionsDialog() {
        if (isFinishing() || isDestroyed() || isActionBusy) {
            return;
        }
        User cached = sessionHelper.getCurrentUser();
        final String currentAvatarUrl = cached != null ? cached.getAvatarUrl() : sessionHelper.getAvatarUrl();
        boolean hasAvatar = currentAvatarUrl != null && !currentAvatarUrl.trim().isEmpty();

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.avatar_dialog_title)
                .setMessage(R.string.avatar_public_notice)
                .setPositiveButton(R.string.avatar_option_choose, (d, which) -> launchAvatarPhotoPicker())
                .setNeutralButton(R.string.avatar_action_cancel, null);

        if (hasAvatar) {
            builder.setNegativeButton(R.string.avatar_option_remove, (d, which) -> confirmRemoveAvatar(currentAvatarUrl));
        }
        builder.show();
    }

    private void launchAvatarPhotoPicker() {
        pickAvatarLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void validateAndOpenCropScreen(@NonNull Uri selectedUri) {
        if (storageHelper == null || isFinishing() || isDestroyed()) {
            return;
        }
        storageHelper.validateSelectedImageAsync(selectedUri, REQUEST_TAG, new StorageHelper.LocalValidationCallback() {
            @Override
            public void onValid() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                User cached = sessionHelper.getCurrentUser();
                String currentAvatarUrl = cached != null ? cached.getAvatarUrl() : sessionHelper.getAvatarUrl();
                Intent cropIntent = new Intent(AccountInfoActivity.this, AvatarCropActivity.class);
                cropIntent.putExtra(AvatarCropActivity.EXTRA_IMAGE_URI, selectedUri);
                cropIntent.putExtra(AvatarCropActivity.EXTRA_OLD_AVATAR_URL, currentAvatarUrl);
                cropAvatarLauncher.launch(cropIntent);
            }

            @Override
            public void onInvalid(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(AccountInfoActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void confirmRemoveAvatar(String oldAvatarUrl) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.avatar_remove_confirm_title)
                .setMessage(R.string.avatar_remove_confirm_msg)
                .setPositiveButton(R.string.avatar_remove_confirm_btn, (d, which) -> executeRemoveAvatar(oldAvatarUrl))
                .setNegativeButton(R.string.avatar_action_cancel, null)
                .show();
    }

    private void executeRemoveAvatar(String oldAvatarUrl) {
        if (profileDAO == null || isFinishing() || isDestroyed()) {
            return;
        }
        setBusy(true);
        Toast.makeText(this, R.string.avatar_removing, Toast.LENGTH_SHORT).show();
        final String ownerId = sessionHelper.getUserId();
        final String oldOwnedPath = StorageHelper.extractOwnedUserAvatarPath(ownerId, oldAvatarUrl);

        profileDAO.updateMyAvatar(sessionHelper, null, REQUEST_TAG, new ProfileDAO.UpdateAvatarCallback() {
            @Override
            public void onSuccess(User updatedUser, String message) {
                PicassoHelper.invalidateImage(AccountInfoActivity.this, oldAvatarUrl);
                if (oldOwnedPath != null && storageHelper != null) {
                    storageHelper.cleanupReplacedUserAvatar(
                            sessionHelper,
                            oldOwnedPath,
                            "AccountAvatarRemoveCleanup",
                            new StorageHelper.DiscardCallback() {
                                @Override
                                public void onResult(boolean removed, boolean retainedReferenced, String msg) {
                                }

                                @Override
                                public void onError(String errMsg) {
                                }
                            }
                    );
                }
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                PicassoHelper.loadAvatarImage(AccountInfoActivity.this, updatedUser != null ? updatedUser.getAvatarUrl() : null, ivAvatar);
                Toast.makeText(AccountInfoActivity.this, message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    setBusy(false);
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    setBusy(false);
                    Toast.makeText(AccountInfoActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void showSimpleAlert(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Đóng", null)
                .show();
    }

    private void setBusy(boolean busy) {
        isActionBusy = busy;
        pbLoading.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (flAvatarPicker != null) {
            flAvatarPicker.setEnabled(!busy);
        }
        btnDeleteAccount.setEnabled(!busy);
        btnLogout.setEnabled(!busy);
        btnPickBirthDate.setEnabled(!busy);
        etDisplayName.setEnabled(!busy);
        etPhone.setEnabled(!busy);
        etBirthDate.setEnabled(!busy);
        evaluateUpdateButtonState();
    }

    private void redirectToLogin(String authMessage) {
        Intent intent = new Intent(this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, true);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private static String safeText(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString() : "";
    }

    @Override
    protected void onDestroy() {
        if (profileDAO != null) {
            profileDAO.cancelRequests(REQUEST_TAG);
        }
        if (authDAO != null) {
            authDAO.cancelRequests(REQUEST_TAG);
        }
        if (storageHelper != null) {
            storageHelper.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

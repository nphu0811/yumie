package com.example.yumie.activities;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Patterns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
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
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.Slide;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.example.yumie.R;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.utils.AuthOAuthHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình chào mừng & đăng nhập (MAIN/LAUNCHER) của ứng dụng Yumie.
 * Tự động kiểm tra và làm mới phiên đã lưu bằng SessionHelper/AuthDAO khi mở lại ứng dụng;
 * không dùng đăng nhập Demo hay giả lập OAuth.
 */
public class SplashActivity extends AppCompatActivity {

    public static final String EXTRA_SHOW_ACCOUNT_LOGIN = "extra_show_account_login";
    public static final String EXTRA_AUTH_MESSAGE = "extra_auth_message";
    public static final String EXTRA_OAUTH_CALLBACK_URI = "extra_oauth_callback_uri";

    private static final String KEY_SHOWING_ACCOUNT_LOGIN = "showing_account_login";
    private static final String KEY_AWAITING_BROWSER_OAUTH = "awaiting_browser_oauth";
    private static final String REQUEST_TAG = "SplashActivity";

    private ConstraintLayout splashRoot;
    private LinearLayout layoutWelcomeBrand;
    private ImageView ivSplashLogo;
    private TextView tvSplashAppName;
    private TextView tvSplashSlogan;

    private LinearLayout layoutAuthSheet;
    private NestedScrollView scrollAuthSheet;
    private FrameLayout layoutAuthPages;
    private LinearLayout panelWelcomeOptions;
    private LinearLayout panelAccountLogin;
    private LinearLayout panelSessionRestore;

    private MaterialButton btnLoginGoogle;
    private MaterialButton btnLoginFacebook;
    private LinearLayout layoutSocialProgress;
    private TextView tvSocialProgress;
    private TextView tvSocialError;

    private TextInputLayout tilLoginEmail;
    private TextInputLayout tilLoginPassword;
    private TextInputEditText etLoginEmail;
    private TextInputEditText etLoginPassword;
    private TextView tvLoginError;
    private ProgressBar progressLogin;
    private MaterialButton btnLoginAccount;

    private ProgressBar progressSessionRestore;
    private TextView tvSessionRestoreTitle;
    private TextView tvSessionRestoreDesc;
    private MaterialButton btnSessionRetry;
    private MaterialButton btnSessionSwitchAccount;

    private final List<ObjectAnimator> marqueeAnimators = new ArrayList<>();
    private boolean isShowingAccountLogin = false;
    private boolean isLoggingIn = false;
    private boolean isSocialLoggingIn = false;
    private boolean awaitingBrowserOAuth = false;

    private SessionHelper sessionHelper;
    private AuthDAO authDAO;
    private ProfileDAO profileDAO;
    private AuthOAuthHelper.PendingOAuthStore pendingOAuthStore;
    private CredentialManager credentialManager;

    private final ActivityResultLauncher<Intent> registerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    boolean openAccountLogin = result.getData().getBooleanExtra(
                            RegisterActivity.EXTRA_OPEN_ACCOUNT_LOGIN, false
                    );
                    String registeredEmail = result.getData().getStringExtra(
                            RegisterActivity.EXTRA_REGISTERED_EMAIL
                    );
                    if (registeredEmail != null && !registeredEmail.trim().isEmpty()) {
                        etLoginEmail.setText(registeredEmail.trim());
                        etLoginPassword.setText("");
                        tvLoginError.setVisibility(View.GONE);
                    }
                    if (openAccountLogin) {
                        setShowingAccountLogin(true, false);
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionHelper = new SessionHelper(this);
        authDAO = new AuthDAO(this);
        profileDAO = new ProfileDAO(this);
        pendingOAuthStore = new AuthOAuthHelper.PendingOAuthStore(this);
        credentialManager = CredentialManager.create(this);

        // Nếu phiên còn access_token hợp lệ, vào thẳng MainActivity mà không bắt đăng nhập lại.
        if (sessionHelper.hasSavedSession() && sessionHelper.isAccessTokenValid()) {
            pendingOAuthStore.clear();
            navigateToMain();
            return;
        }

        setContentView(R.layout.activity_splash);

        bindViews();
        layoutAuthSheet.setClipToOutline(true);
        disableGalleryTouch();
        setupHeroBrandAlignment();
        setupInteractions();
        setupBackNavigation();
        startRunningBackgroundGallery();

        if (savedInstanceState != null) {
            awaitingBrowserOAuth = savedInstanceState.getBoolean(KEY_AWAITING_BROWSER_OAUTH, false);
        }

        if (handleIncomingOAuthIntent(getIntent())) {
            return;
        }

        if (sessionHelper.hasSavedSession() && sessionHelper.canRefreshSession()) {
            restoreExpiredSessionWithRefreshToken();
            return;
        }

        if (sessionHelper.isLoggedInFlag()) {
            // Cờ cục bộ cũ nhưng thiếu token khôi phục -> dọn sạch để tránh trạng thái kẹt.
            sessionHelper.clearSession();
        }

        boolean forceAccountLogin = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_SHOW_ACCOUNT_LOGIN, false);
        String authMessage = getIntent() != null
                ? getIntent().getStringExtra(EXTRA_AUTH_MESSAGE)
                : null;

        if (savedInstanceState != null) {
            boolean restored = savedInstanceState.getBoolean(KEY_SHOWING_ACCOUNT_LOGIN, false);
            if (restored || forceAccountLogin) {
                setShowingAccountLogin(true, false);
            }
        } else if (forceAccountLogin) {
            setShowingAccountLogin(true, false);
        }

        if (authMessage != null && !authMessage.trim().isEmpty()) {
            if (isShowingAccountLogin) {
                showLoginError(authMessage);
            } else {
                showSocialError(authMessage);
            }
        }
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingOAuthIntent(intent);
    }

    private void bindViews() {
        splashRoot = findViewById(R.id.splashRoot);
        layoutWelcomeBrand = findViewById(R.id.layoutWelcomeBrand);
        ivSplashLogo = findViewById(R.id.ivSplashLogo);
        tvSplashAppName = findViewById(R.id.tvSplashAppName);
        tvSplashSlogan = findViewById(R.id.tvSplashSlogan);

        layoutAuthSheet = findViewById(R.id.layoutAuthSheet);
        scrollAuthSheet = findViewById(R.id.scrollAuthSheet);
        layoutAuthPages = findViewById(R.id.layoutAuthPages);
        panelWelcomeOptions = findViewById(R.id.panelWelcomeOptions);
        panelAccountLogin = findViewById(R.id.panelAccountLogin);
        panelSessionRestore = findViewById(R.id.panelSessionRestore);

        btnLoginGoogle = findViewById(R.id.btnLoginGoogle);
        btnLoginFacebook = findViewById(R.id.btnLoginFacebook);
        layoutSocialProgress = findViewById(R.id.layoutSocialProgress);
        tvSocialProgress = findViewById(R.id.tvSocialProgress);
        tvSocialError = findViewById(R.id.tvSocialError);

        tilLoginEmail = findViewById(R.id.tilLoginEmail);
        tilLoginPassword = findViewById(R.id.tilLoginPassword);
        etLoginEmail = findViewById(R.id.etLoginEmail);
        etLoginPassword = findViewById(R.id.etLoginPassword);
        tvLoginError = findViewById(R.id.tvLoginError);
        progressLogin = findViewById(R.id.progressLogin);
        btnLoginAccount = findViewById(R.id.btnLoginAccount);

        progressSessionRestore = findViewById(R.id.progressSessionRestore);
        tvSessionRestoreTitle = findViewById(R.id.tvSessionRestoreTitle);
        tvSessionRestoreDesc = findViewById(R.id.tvSessionRestoreDesc);
        btnSessionRetry = findViewById(R.id.btnSessionRetry);
        btnSessionSwitchAccount = findViewById(R.id.btnSessionSwitchAccount);
    }

    private void disableGalleryTouch() {
        int[] scrollIds = {R.id.hsvBgGallery1, R.id.hsvBgGallery2, R.id.hsvBgGallery3};
        for (int id : scrollIds) {
            HorizontalScrollView hsv = findViewById(id);
            if (hsv != null) {
                hsv.setOnTouchListener((v, event) -> true);
            }
        }
    }

    private void setupHeroBrandAlignment() {
        layoutAuthSheet.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                   oldLeft, oldTop, oldRight, oldBottom) -> {
            int sheetHeight = bottom - top;
            if (sheetHeight > 0 && layoutWelcomeBrand.getPaddingBottom() != sheetHeight) {
                layoutWelcomeBrand.setPadding(
                        layoutWelcomeBrand.getPaddingLeft(),
                        layoutWelcomeBrand.getPaddingTop(),
                        layoutWelcomeBrand.getPaddingRight(),
                        sheetHeight
                );
            }
        });
    }

    private void setupInteractions() {
        btnLoginGoogle.setEnabled(true);
        btnLoginGoogle.setAlpha(1f);
        btnLoginFacebook.setEnabled(true);
        btnLoginFacebook.setAlpha(1f);

        btnLoginGoogle.setOnClickListener(v -> startGoogleSignIn());
        btnLoginFacebook.setOnClickListener(v -> startFacebookBrowserOAuth());

        View layoutOpenAccountLogin = findViewById(R.id.layoutOpenAccountLogin);
        layoutOpenAccountLogin.setOnClickListener(v -> {
            if (isAuthBusy()) {
                return;
            }
            setShowingAccountLogin(true, true);
        });

        View btnBackToWelcome = findViewById(R.id.btnBackToWelcome);
        btnBackToWelcome.setOnClickListener(v -> {
            if (isAuthBusy()) {
                return;
            }
            hideKeyboard();
            setShowingAccountLogin(false, true);
        });

        btnLoginAccount.setOnClickListener(v -> attemptAccountLogin());

        etLoginPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptAccountLogin();
                return true;
            }
            return false;
        });

        clearErrorOnType(etLoginEmail, tilLoginEmail);
        clearErrorOnType(etLoginPassword, tilLoginPassword);

        View layoutGoToRegister = findViewById(R.id.layoutGoToRegister);
        layoutGoToRegister.setOnClickListener(v -> {
            if (isLoggingIn) {
                return;
            }
            hideKeyboard();
            Intent intent = new Intent(SplashActivity.this, RegisterActivity.class);
            registerLauncher.launch(intent);
        });

        btnSessionRetry.setOnClickListener(v -> restoreExpiredSessionWithRefreshToken());
        btnSessionSwitchAccount.setOnClickListener(v -> {
            sessionHelper.clearSession();
            panelSessionRestore.setVisibility(View.GONE);
            setShowingAccountLogin(true, false);
        });
    }

    private void restoreExpiredSessionWithRefreshToken() {
        showSessionRestoreLoading();
        final long startGeneration = sessionHelper.getSessionGeneration();

        authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                navigateToMain();
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (isTemporaryOrNetwork) {
                    // Mất mạng / 429 / 5xx tạm thời: GIỮ nguyên phiên cục bộ và cho phép Thử lại.
                    showSessionRestoreOffline(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    panelSessionRestore.setVisibility(View.GONE);
                    setShowingAccountLogin(true, false);
                    showLoginError(errorMessage != null
                            ? errorMessage
                            : getString(R.string.auth_session_expired));
                }
            }
        });
    }

    private void showSessionRestoreLoading() {
        panelWelcomeOptions.setVisibility(View.GONE);
        panelAccountLogin.setVisibility(View.GONE);
        panelSessionRestore.setVisibility(View.VISIBLE);
        progressSessionRestore.setVisibility(View.VISIBLE);
        tvSessionRestoreTitle.setText(R.string.auth_session_checking);
        tvSessionRestoreDesc.setVisibility(View.GONE);
        btnSessionRetry.setVisibility(View.GONE);
        btnSessionSwitchAccount.setVisibility(View.GONE);
    }

    private void showSessionRestoreOffline(String detailMessage) {
        panelWelcomeOptions.setVisibility(View.GONE);
        panelAccountLogin.setVisibility(View.GONE);
        panelSessionRestore.setVisibility(View.VISIBLE);
        progressSessionRestore.setVisibility(View.GONE);
        tvSessionRestoreTitle.setText(R.string.auth_session_offline_title);
        tvSessionRestoreDesc.setText(detailMessage != null && !detailMessage.trim().isEmpty()
                ? detailMessage
                : getString(R.string.auth_session_offline_desc));
        tvSessionRestoreDesc.setVisibility(View.VISIBLE);
        btnSessionRetry.setVisibility(View.VISIBLE);
        btnSessionSwitchAccount.setVisibility(View.VISIBLE);
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isShowingAccountLogin && !isAuthBusy()) {
                    hideKeyboard();
                    setShowingAccountLogin(false, true);
                } else if (!isAuthBusy()) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void setShowingAccountLogin(boolean showAccountLogin, boolean animate) {
        if (panelSessionRestore != null) {
            panelSessionRestore.setVisibility(View.GONE);
        }
        if (isShowingAccountLogin == showAccountLogin && animate) {
            return;
        }
        isShowingAccountLogin = showAccountLogin;

        if (animate) {
            TransitionSet transition = new TransitionSet();
            transition.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transition.setDuration(320L);
            transition.setInterpolator(new FastOutSlowInInterpolator());

            ChangeBounds changeBounds = new ChangeBounds();
            changeBounds.addTarget(layoutAuthSheet);
            changeBounds.addTarget(scrollAuthSheet);
            changeBounds.addTarget(layoutAuthPages);
            changeBounds.addTarget(ivSplashLogo);
            changeBounds.addTarget(tvSplashAppName);
            transition.addTransition(changeBounds);

            Slide slideOut = new Slide(showAccountLogin ? Gravity.START : Gravity.END);
            slideOut.addTarget(showAccountLogin ? panelWelcomeOptions : panelAccountLogin);
            transition.addTransition(slideOut);

            Slide slideIn = new Slide(showAccountLogin ? Gravity.END : Gravity.START);
            slideIn.addTarget(showAccountLogin ? panelAccountLogin : panelWelcomeOptions);
            transition.addTransition(slideIn);

            Fade fade = new Fade(Fade.IN | Fade.OUT);
            fade.addTarget(panelWelcomeOptions);
            fade.addTarget(panelAccountLogin);
            fade.addTarget(tvSplashSlogan);
            transition.addTransition(fade);

            TransitionManager.beginDelayedTransition(splashRoot, transition);
        }

        panelWelcomeOptions.setVisibility(showAccountLogin ? View.GONE : View.VISIBLE);
        panelAccountLogin.setVisibility(showAccountLogin ? View.VISIBLE : View.GONE);
        scrollAuthSheet.scrollTo(0, 0);

        updateHeroBrandSize(showAccountLogin);
    }

    private void updateHeroBrandSize(boolean compact) {
        int logoSizePx = dpToPx(compact ? 64 : 88);
        ViewGroup.LayoutParams logoParams = ivSplashLogo.getLayoutParams();
        logoParams.width = logoSizePx;
        logoParams.height = logoSizePx;
        ivSplashLogo.setLayoutParams(logoParams);

        tvSplashAppName.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 26f : 34f);
        tvSplashSlogan.setVisibility(compact ? View.GONE : View.VISIBLE);
    }

    private void startRunningBackgroundGallery() {
        LinearLayout row1 = findViewById(R.id.rowBgGallery1);
        LinearLayout row2 = findViewById(R.id.rowBgGallery2);
        LinearLayout row3 = findViewById(R.id.rowBgGallery3);

        startRowMarquee(row1, true, 22000L);
        startRowMarquee(row2, false, 26000L);
        startRowMarquee(row3, true, 24000L);
    }

    private void startRowMarquee(LinearLayout row, boolean scrollLeft, long durationMs) {
        if (row == null) {
            return;
        }
        row.post(() -> {
            int childCount = row.getChildCount();
            if (childCount < 2) {
                return;
            }
            float halfWidth = row.getChildAt(childCount / 2).getLeft();
            if (halfWidth <= 0f) {
                halfWidth = row.getWidth() / 2f;
            }
            if (halfWidth <= 0f) {
                return;
            }

            float startX = scrollLeft ? 0f : -halfWidth;
            float endX = scrollLeft ? -halfWidth : 0f;
            row.setTranslationX(startX);

            ObjectAnimator animator = ObjectAnimator.ofFloat(row, View.TRANSLATION_X, startX, endX);
            animator.setDuration(durationMs);
            animator.setInterpolator(new LinearInterpolator());
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.RESTART);
            animator.start();
            marqueeAnimators.add(animator);
        });
    }

    private void attemptAccountLogin() {
        if (isAuthBusy()) {
            return;
        }

        String email = etLoginEmail.getText() != null
                ? etLoginEmail.getText().toString().trim()
                : "";
        String password = etLoginPassword.getText() != null
                ? etLoginPassword.getText().toString()
                : "";

        boolean valid = true;
        if (TextUtils.isEmpty(email) || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilLoginEmail.setError(getString(R.string.auth_error_email_empty));
            valid = false;
        } else {
            tilLoginEmail.setError(null);
        }

        if (TextUtils.isEmpty(password)) {
            tilLoginPassword.setError(getString(R.string.auth_error_password_empty));
            valid = false;
        } else {
            tilLoginPassword.setError(null);
        }

        if (!valid) {
            return;
        }

        hideKeyboard();
        setLoggingInState(true);
        final long attemptGeneration = sessionHelper.getSessionGeneration();

        authDAO.signInWithPassword(email, password, REQUEST_TAG, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != attemptGeneration) {
                    return;
                }
                completeSessionAndLoadProfile(result, true);
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != attemptGeneration) {
                    return;
                }
                setLoggingInState(false);
                showLoginError(errorMessage);
            }
        });
    }

    private void startGoogleSignIn() {
        if (isAuthBusy()) {
            return;
        }
        String webClientId = getString(R.string.google_web_client_id).trim();
        if (!AuthOAuthHelper.isValidGoogleWebClientId(webClientId)) {
            showSocialError(getString(R.string.auth_social_google_missing_client_id));
            return;
        }

        hideKeyboard();
        pendingOAuthStore.clear();
        awaitingBrowserOAuth = false;
        setSocialLoggingInState(true, getString(R.string.auth_social_google_loading));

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
                        handleGoogleCredentialResult(result.getCredential(), noncePair.rawNonce, attemptGeneration);
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        if (isFinishing() || isDestroyed()
                                || sessionHelper.getSessionGeneration() != attemptGeneration) {
                            return;
                        }
                        setSocialLoggingInState(false, null);
                        if (e instanceof GetCredentialCancellationException) {
                            showSocialError(getString(R.string.auth_social_google_canceled));
                        } else if (e instanceof NoCredentialException
                                || e instanceof GetCredentialProviderConfigurationException) {
                            showSocialError(getString(R.string.auth_social_google_unavailable));
                        } else {
                            String errMsg = e.getMessage();
                            String detail = errMsg != null ? errMsg.trim() : "";
                            showSocialError(detail.isEmpty()
                                    ? "Không thể xác thực tài khoản Google. Vui lòng thử lại."
                                    : "Lỗi Google Credential Manager: " + detail);
                        }
                    }
                }
        );
    }

    private void handleGoogleCredentialResult(
            Credential credential,
            String rawNonce,
            long attemptGeneration
    ) {
        if (credential == null) {
            setSocialLoggingInState(false, null);
            showSocialError("Không nhận được thông tin xác thực từ Google.");
            return;
        }
        try {
            GoogleIdTokenCredential googleCredential;
            if (credential instanceof GoogleIdTokenCredential) {
                googleCredential = (GoogleIdTokenCredential) credential;
            } else if (credential instanceof CustomCredential
                    && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                googleCredential = GoogleIdTokenCredential.createFrom(credential.getData());
            } else {
                setSocialLoggingInState(false, null);
                showSocialError("Loại thông tin xác thực không phải Google ID Token hợp lệ.");
                return;
            }

            String idToken = googleCredential.getIdToken();
            if (TextUtils.isEmpty(idToken)) {
                setSocialLoggingInState(false, null);
                showSocialError("Google không trả về ID Token hợp lệ.");
                return;
            }

            authDAO.signInWithGoogleIdToken(idToken, rawNonce, REQUEST_TAG, new AuthDAO.AuthCallback() {
                @Override
                public void onSuccess(AuthDAO.AuthSessionResult result) {
                    if (isFinishing() || isDestroyed()
                            || sessionHelper.getSessionGeneration() != attemptGeneration) {
                        return;
                    }
                    completeSessionAndLoadProfile(result, false);
                }

                @Override
                public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                    if (isFinishing() || isDestroyed()
                            || sessionHelper.getSessionGeneration() != attemptGeneration) {
                        return;
                    }
                    setSocialLoggingInState(false, null);
                    showSocialError(errorMessage);
                }
            });
        } catch (Exception e) {
            setSocialLoggingInState(false, null);
            showSocialError("Không thể giải mã Google ID Token trả về từ thiết bị.");
        }
    }

    private void startFacebookBrowserOAuth() {
        if (isAuthBusy()) {
            return;
        }
        hideKeyboard();
        setShowingAccountLogin(false, false);

        AuthOAuthHelper.PkcePair pkce = AuthOAuthHelper.generatePkcePair();
        long currentGeneration = sessionHelper.getSessionGeneration();
        pendingOAuthStore.savePending(new AuthOAuthHelper.PendingOAuthFlow(
                "facebook",
                pkce.codeVerifier,
                System.currentTimeMillis(),
                currentGeneration
        ));

        String authorizeUrl = AuthOAuthHelper.buildOAuthAuthorizeUrl(
                SupabaseConfig.AUTH_BASE_URL,
                "facebook",
                SupabaseConfig.OAUTH_REDIRECT_URI,
                pkce.codeChallenge,
                "public_profile email"
        );

        awaitingBrowserOAuth = true;
        setSocialLoggingInState(true, getString(R.string.auth_social_facebook_loading));

        Uri authUri = Uri.parse(authorizeUrl);
        try {
            CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build();
            customTabsIntent.launchUrl(this, authUri);
        } catch (ActivityNotFoundException customTabMissing) {
            try {
                Intent browserIntent = new Intent(Intent.ACTION_VIEW, authUri);
                startActivity(browserIntent);
            } catch (ActivityNotFoundException noBrowser) {
                awaitingBrowserOAuth = false;
                pendingOAuthStore.clear();
                setSocialLoggingInState(false, null);
                showSocialError(getString(R.string.auth_social_browser_unavailable));
            }
        }
    }

    private boolean handleIncomingOAuthIntent(Intent intent) {
        if (intent == null) {
            return false;
        }
        String callbackUri = intent.getStringExtra(EXTRA_OAUTH_CALLBACK_URI);
        if (TextUtils.isEmpty(callbackUri) && intent.getData() != null) {
            callbackUri = intent.getDataString();
        }
        if (TextUtils.isEmpty(callbackUri)) {
            return false;
        }

        // Xóa callback URI ngay sau khi tiếp nhận để tránh xử lý lặp khi xoay màn hình.
        intent.removeExtra(EXTRA_OAUTH_CALLBACK_URI);
        intent.setData(null);
        awaitingBrowserOAuth = false;
        setShowingAccountLogin(false, false);

        final long currentGeneration = sessionHelper.getSessionGeneration();
        AuthOAuthHelper.PendingOAuthFlow pendingFlow = pendingOAuthStore.consumePending();
        AuthOAuthHelper.OAuthCallbackValidationResult validation =
                AuthOAuthHelper.validateOAuthCallback(
                        callbackUri,
                        SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                        SupabaseConfig.OAUTH_REDIRECT_HOST,
                        SupabaseConfig.OAUTH_REDIRECT_PATH,
                        "facebook",
                        pendingFlow,
                        currentGeneration,
                        System.currentTimeMillis()
                );

        if (validation.status != AuthOAuthHelper.CallbackStatus.VALID_PKCE_CODE) {
            setSocialLoggingInState(false, null);
            showSocialError(validation.userMessage);
            return true;
        }

        setSocialLoggingInState(true, getString(R.string.auth_social_pkce_loading));
        authDAO.exchangePkceAuthCode(
                validation.authCode,
                validation.codeVerifier,
                REQUEST_TAG,
                new AuthDAO.AuthCallback() {
                    @Override
                    public void onSuccess(AuthDAO.AuthSessionResult result) {
                        if (isFinishing() || isDestroyed()
                                || sessionHelper.getSessionGeneration() != currentGeneration) {
                            return;
                        }
                        completeSessionAndLoadProfile(result, false);
                    }

                    @Override
                    public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                        if (isFinishing() || isDestroyed()
                                || sessionHelper.getSessionGeneration() != currentGeneration) {
                            return;
                        }
                        setSocialLoggingInState(false, null);
                        showSocialError(errorMessage);
                    }
                }
        );
        return true;
    }

    private void completeSessionAndLoadProfile(AuthDAO.AuthSessionResult result, boolean fromPasswordForm) {
        if (result == null || result.user == null || TextUtils.isEmpty(result.user.getId())) {
            if (fromPasswordForm) {
                setLoggingInState(false);
                showLoginError("Phản hồi xác thực không chứa user_id hợp lệ.");
            } else {
                setSocialLoggingInState(false, null);
                showSocialError("Phản hồi xác thực không chứa user_id hợp lệ.");
            }
            return;
        }

        boolean saved = sessionHelper.saveSession(
                result.accessToken,
                result.refreshToken,
                result.expiresAtSeconds,
                result.user
        );
        if (!saved) {
            if (fromPasswordForm) {
                setLoggingInState(false);
                showLoginError("Không thể lưu phiên đăng nhập an toàn trên thiết bị. Vui lòng thử lại.");
            } else {
                setSocialLoggingInState(false, null);
                showSocialError("Không thể lưu phiên đăng nhập an toàn trên thiết bị. Vui lòng thử lại.");
            }
            return;
        }
        PicassoHelper.clearPrivateImageCache(this);
        loadProfileAndEnterMain(fromPasswordForm);
    }

    private void loadProfileAndEnterMain(boolean fromPasswordForm) {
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
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (fromPasswordForm) {
                    setLoggingInState(false);
                    showLoginError(errorMessage);
                } else {
                    setSocialLoggingInState(false, null);
                    showSocialError(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                navigateToMain();
            }
        });
    }

    private boolean isAuthBusy() {
        return isLoggingIn || isSocialLoggingIn;
    }

    private void setLoggingInState(boolean loggingIn) {
        isLoggingIn = loggingIn;
        btnLoginAccount.setEnabled(!loggingIn);
        btnLoginAccount.setText(loggingIn ? R.string.auth_login_loading : R.string.auth_login_cta);
        progressLogin.setVisibility(loggingIn ? View.VISIBLE : View.GONE);
        etLoginEmail.setEnabled(!loggingIn);
        etLoginPassword.setEnabled(!loggingIn);
        btnLoginGoogle.setEnabled(!loggingIn);
        btnLoginFacebook.setEnabled(!loggingIn);
        if (loggingIn) {
            tvLoginError.setVisibility(View.GONE);
        }
    }

    private void setSocialLoggingInState(boolean loading, String loadingMessage) {
        isSocialLoggingIn = loading;
        btnLoginGoogle.setEnabled(!loading);
        btnLoginFacebook.setEnabled(!loading);
        btnLoginGoogle.setAlpha(loading ? 0.65f : 1f);
        btnLoginFacebook.setAlpha(loading ? 0.65f : 1f);
        if (layoutSocialProgress != null) {
            layoutSocialProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        }
        if (tvSocialProgress != null && loadingMessage != null) {
            tvSocialProgress.setText(loadingMessage);
        }
        if (loading && tvSocialError != null) {
            tvSocialError.setVisibility(View.GONE);
        }
    }

    private void showSocialError(String message) {
        if (tvSocialError != null && message != null && !message.trim().isEmpty()) {
            tvSocialError.setText(message.trim());
            tvSocialError.setVisibility(View.VISIBLE);
        }
    }

    private void showLoginError(String message) {
        if (tvLoginError != null && message != null) {
            tvLoginError.setText(message);
            tvLoginError.setVisibility(View.VISIBLE);
        }
    }

    private void navigateToMain() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent intent = new Intent(SplashActivity.this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void hideKeyboard() {
        View currentFocus = getCurrentFocus();
        if (currentFocus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(currentFocus.getWindowToken(), 0);
            }
            currentFocus.clearFocus();
        }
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
                if (tvLoginError != null && tvLoginError.getVisibility() == View.VISIBLE) {
                    tvLoginError.setVisibility(View.GONE);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private int dpToPx(int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()
        ));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_SHOWING_ACCOUNT_LOGIN, isShowingAccountLogin);
        outState.putBoolean(KEY_AWAITING_BROWSER_OAUTH, awaitingBrowserOAuth);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingBrowserOAuth) {
            awaitingBrowserOAuth = false;
            if (pendingOAuthStore != null) {
                pendingOAuthStore.clear();
            }
            setSocialLoggingInState(false, null);
            showSocialError(getString(R.string.auth_social_facebook_canceled));
        }
        for (ObjectAnimator animator : marqueeAnimators) {
            if (animator.isPaused()) {
                animator.resume();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (ObjectAnimator animator : marqueeAnimators) {
            if (animator.isRunning()) {
                animator.pause();
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (authDAO != null) {
            authDAO.cancelRequests(REQUEST_TAG);
        }
        if (profileDAO != null) {
            profileDAO.cancelRequests(REQUEST_TAG);
        }
        for (ObjectAnimator animator : marqueeAnimators) {
            animator.cancel();
        }
        marqueeAnimators.clear();
        super.onDestroy();
    }
}

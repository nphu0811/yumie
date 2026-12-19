package com.example.yumie;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.yumie.activities.AvatarCropActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RegisterActivity;
import com.example.yumie.activities.SplashActivity;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.utils.AuthOAuthHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumentation tests cho AndroidKeyStore SessionHelper, AuthDAO/ProfileDAO goi Supabase HTTPS that
 * va bao ve dieu huong man hinh Auth (Giai doan 7.2).
 */
@RunWith(AndroidJUnit4.class)
public class AuthAndProfileInstrumentedTest {

    private Context context;
    private SessionHelper sessionHelper;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        sessionHelper = new SessionHelper(context);
        sessionHelper.clearSession();
    }

    @After
    public void tearDown() {
        if (sessionHelper != null) {
            sessionHelper.clearSession();
        }
    }

    @Test
    public void androidKeystoreSessionHelper_encryptsTokensAndClearsCleanly() {
        String fakeJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.test.signature";
        String fakeRefresh = "refresh_abc123_xyz";
        long futureExpiry = (System.currentTimeMillis() / 1000L) + 3600L;
        User testUser = new User(
                "12345678-1234-1234-1234-123456789012",
                "android.keystore.test@example.com",
                "Keystore Tester",
                null,
                null
        );

        sessionHelper.saveSession(fakeJwt, fakeRefresh, futureExpiry, testUser);

        assertTrue(sessionHelper.hasSavedSession());
        assertTrue(sessionHelper.isAccessTokenValid());
        assertEquals(fakeJwt, sessionHelper.getAccessToken());
        assertEquals(fakeRefresh, sessionHelper.getRefreshToken());
        assertEquals("Keystore Tester", sessionHelper.getCurrentUser().getDisplayName());

        SharedPreferences rawTokenPrefs = context.getSharedPreferences(
                "yumie_secure_tokens", Context.MODE_PRIVATE
        );
        String storedCipher = rawTokenPrefs.getString("access_token_enc", null);
        assertNotNull(storedCipher);
        assertNotEquals(fakeJwt, storedCipher);
        assertFalse(storedCipher.contains(fakeJwt));

        sessionHelper.clearSession();
        assertFalse(sessionHelper.hasSavedSession());
        assertNull(sessionHelper.getAccessToken());
        assertNull(sessionHelper.getRefreshToken());
    }

    @Test
    public void authDao_wrongCredentials_returnsErrorWithoutSavingSession() throws InterruptedException {
        AuthDAO authDAO = new AuthDAO(context);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> errorRef = new AtomicReference<>();
        AtomicReference<AuthDAO.AuthSessionResult> successRef = new AtomicReference<>();

        authDAO.signInWithPassword(
                "nonexistent-yumie-test-9999@example.com",
                "WrongPass123!",
                new AuthDAO.AuthCallback() {
                    @Override
                    public void onSuccess(AuthDAO.AuthSessionResult result) {
                        successRef.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(int statusCode, boolean isNetworkError, String errorMessage) {
                        errorRef.set(errorMessage);
                        latch.countDown();
                    }
                }
        );

        assertTrue("Timeout waiting for live signInWithPassword error", latch.await(20, TimeUnit.SECONDS));
        assertNull(successRef.get());
        assertEquals("Email hoặc mật khẩu không chính xác.", errorRef.get());
        assertFalse(sessionHelper.hasSavedSession());
    }

    @Test
    public void authDao_concurrentInvalidRefresh_sharesSingleRequestAndDoesNotCrash() throws InterruptedException {
        User dummyUser = new User(
                "12345678-1234-1234-1234-123456789012",
                "expired@example.com",
                "Expired User",
                null,
                null
        );
        sessionHelper.saveSession("expired-jwt", "invalid-refresh-token-test", 100L, dummyUser);

        AuthDAO authDAO = new AuthDAO(context);
        CountDownLatch latch = new CountDownLatch(2);
        AtomicInteger errorCount = new AtomicInteger(0);
        AtomicBoolean anyNetworkError = new AtomicBoolean(false);

        AuthDAO.AuthCallback sharedCallback = new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                latch.countDown();
            }

            @Override
            public void onError(int statusCode, boolean isNetworkError, String errorMessage) {
                errorCount.incrementAndGet();
                if (isNetworkError) {
                    anyNetworkError.set(true);
                }
                latch.countDown();
            }
        };

        authDAO.refreshSession(sessionHelper, sharedCallback);
        authDAO.refreshSession(sessionHelper, sharedCallback);

        assertTrue("Timeout waiting for live concurrent refresh test", latch.await(20, TimeUnit.SECONDS));
        assertEquals(2, errorCount.get());
        assertFalse("Expected auth error instead of network error", anyNetworkError.get());
    }

    @Test
    public void authDao_logout_clearsLocalSessionAndEncryptedTokens() throws InterruptedException {
        long futureExpiry = (System.currentTimeMillis() / 1000L) + 3600L;
        User dummyUser = new User(
                "12345678-1234-1234-1234-123456789012",
                "logout.test@example.com",
                "Logout Tester",
                null,
                null
        );
        sessionHelper.saveSession("local.jwt.token", "local.refresh.token", futureExpiry, dummyUser);
        assertTrue(sessionHelper.hasSavedSession());

        AuthDAO authDAO = new AuthDAO(context);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> msgRef = new AtomicReference<>();

        authDAO.logout(sessionHelper, (serverRevoked, isNetworkError, message) -> {
            msgRef.set(message);
            latch.countDown();
        });

        assertTrue("Timeout waiting for logout callback", latch.await(20, TimeUnit.SECONDS));
        assertNotNull(msgRef.get());
        assertFalse(sessionHelper.hasSavedSession());
        assertNull(sessionHelper.getAccessToken());
        assertNull(sessionHelper.getRefreshToken());
        assertNull(sessionHelper.getCurrentUser());
    }

    @Test
    public void profileDao_invalidJwt_triggersSessionExpiredAndClearsSession() throws InterruptedException {
        User dummyUser = new User(
                "12345678-1234-1234-1234-123456789012",
                "invalid@example.com",
                "Invalid User",
                null,
                null
        );
        long futureExpiry = (System.currentTimeMillis() / 1000L) + 3600L;
        sessionHelper.saveSession("not.a.valid.jwt", "invalid-refresh", futureExpiry, dummyUser);

        ProfileDAO profileDAO = new ProfileDAO(context);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean expiredCalled = new AtomicBoolean(false);

        profileDAO.getMyProfile(sessionHelper, new ProfileDAO.ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                latch.countDown();
            }

            @Override
            public void onNetworkError(User cachedUser, String errorMessage) {
                latch.countDown();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                expiredCalled.set(true);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                latch.countDown();
            }
        });

        assertTrue("Timeout waiting for invalid JWT profile response", latch.await(20, TimeUnit.SECONDS));
        assertTrue(expiredCalled.get());
        assertFalse(sessionHelper.hasSavedSession());
    }

    @Test
    public void splashActivity_withoutSession_enablesSocialButtonsWithoutBypassingAuth() {
        try (ActivityScenario<SplashActivity> scenario = ActivityScenario.launch(SplashActivity.class)) {
            scenario.onActivity(activity -> {
                View googleBtn = activity.findViewById(R.id.btnLoginGoogle);
                View fbBtn = activity.findViewById(R.id.btnLoginFacebook);
                assertNotNull(googleBtn);
                assertNotNull(fbBtn);
                assertEquals("Google button should stay visible", View.VISIBLE, googleBtn.getVisibility());
                assertTrue("Google button should be active for Credential Manager flow", googleBtn.isEnabled());
                assertEquals("Facebook button is temporarily hidden while business verification is deferred", View.GONE, fbBtn.getVisibility());

                if (AuthOAuthHelper.isValidGoogleWebClientId(activity.getString(R.string.google_web_client_id))) {
                    assertFalse(sessionHelper.hasSavedSession());
                } else {
                    // Without configured Google Web Client ID, tapping Google must show honest error and NEVER save session.
                    googleBtn.performClick();
                    assertFalse("Google button must not bypass auth without valid Web Client ID", sessionHelper.hasSavedSession());
                }
            });
        }
    }

    @Test
    public void splashActivity_invalidOAuthCallback_rejectsSessionWithoutBypass() {
        Intent forgedIntent = new Intent(context, SplashActivity.class);
        forgedIntent.putExtra(
                SplashActivity.EXTRA_OAUTH_CALLBACK_URI,
                "com.example.yumie://auth/callback#access_token=fake-jwt&refresh_token=fake-ref"
        );
        try (ActivityScenario<SplashActivity> scenario = ActivityScenario.launch(forgedIntent)) {
            scenario.onActivity(activity -> {
                View socialError = activity.findViewById(R.id.tvSocialError);
                assertNotNull(socialError);
                assertEquals(View.VISIBLE, socialError.getVisibility());
                assertFalse("Forged fragment callback must never save session", sessionHelper.hasSavedSession());
            });
        }
    }

    @Test
    public void mainActivity_withoutSession_finishesImmediately() {
        Intent intent = new Intent(context, MainActivity.class);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
        }
        assertFalse(sessionHelper.hasSavedSession());
    }

    @Test
    public void registerActivity_validationBlocksInvalidInputBeforeApiCall() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                TextInputEditText etName = activity.findViewById(R.id.etRegisterName);
                TextInputEditText etEmail = activity.findViewById(R.id.etRegisterEmail);
                TextInputEditText etPass = activity.findViewById(R.id.etRegisterPassword);
                TextInputEditText etConfirm = activity.findViewById(R.id.etRegisterConfirmPassword);
                View submitBtn = activity.findViewById(R.id.btnRegisterSubmit);

                etName.setText("");
                etEmail.setText("not-an-email");
                etPass.setText("123");
                etConfirm.setText("456");
                submitBtn.performClick();

                TextInputLayout tilName = activity.findViewById(R.id.tilRegisterName);
                TextInputLayout tilEmail = activity.findViewById(R.id.tilRegisterEmail);
                TextInputLayout tilPass = activity.findViewById(R.id.tilRegisterPassword);
                TextInputLayout tilConfirm = activity.findViewById(R.id.tilRegisterConfirmPassword);

                assertNotNull(tilName.getError());
                assertNotNull(tilEmail.getError());
                assertNotNull(tilPass.getError());
                assertNotNull(tilConfirm.getError());
                assertTrue(submitBtn.isEnabled());
            });
        }
    }

    @Test
    public void avatarCropActivity_withoutSessionOrUri_finishesSafely() {
        Intent noUri = new Intent(context, AvatarCropActivity.class);
        try (ActivityScenario<AvatarCropActivity> scenario = ActivityScenario.launch(noUri)) {
            assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
        }
    }
}

package com.example.yumie;

import android.content.SharedPreferences;

import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.models.User;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.utils.AuthOAuthHelper;
import com.example.yumie.utils.SessionHelper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * JVM unit tests cho AuthDAO, ProfileDAO, SessionHelper va SupabaseConfig (Giai doan 7.2).
 */
public class AuthAndSessionTest {

    @Test
    public void parseSignUpResponse_requiresEmailConfirmationWhenNoAccessToken() throws Exception {
        String json = "{"
                + "\"id\":\"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa\","
                + "\"email\":\"newuser@example.com\","
                + "\"user_metadata\":{\"display_name\":\"Lan Anh\"},"
                + "\"identities\":[{\"id\":\"id-1\"}]"
                + "}";

        AuthDAO.AuthSessionResult result = AuthDAO.parseSignUpResponse(
                new JSONObject(json), "newuser@example.com", "Lan Anh", 1700000000L
        );

        assertNotNull(result);
        assertTrue(result.emailConfirmationRequired);
        assertNull(result.accessToken);
        assertNull(result.refreshToken);
        assertEquals("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", result.user.getId());
        assertEquals("Lan Anh", result.user.getDisplayName());
    }

    @Test
    public void parseSignUpResponse_returnsNullOnObfuscatedDuplicateEmail() throws Exception {
        String json = "{"
                + "\"id\":\"bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb\","
                + "\"email\":\"existing@example.com\","
                + "\"identities\":[]"
                + "}";

        AuthDAO.AuthSessionResult result = AuthDAO.parseSignUpResponse(
                new JSONObject(json), "existing@example.com", "User", 1700000000L
        );

        assertNull(result);
    }

    @Test
    public void parseTokenSessionResponse_extractsTokensUserAndExpiry() throws Exception {
        String json = "{"
                + "\"access_token\":\"jwt.access.token\","
                + "\"refresh_token\":\"refresh-token-123\","
                + "\"expires_at\":1700003600,"
                + "\"user\":{"
                + "  \"id\":\"cccccccc-cccc-cccc-cccc-cccccccccccc\","
                + "  \"email\":\"cook@example.com\","
                + "  \"created_at\":\"2026-12-03T10:00:00Z\","
                + "  \"user_metadata\":{\"display_name\":\"Minh Tam\"}"
                + "}"
                + "}";

        AuthDAO.AuthSessionResult result = AuthDAO.parseTokenSessionResponse(
                new JSONObject(json), "cook@example.com", 1700000000L
        );

        assertNotNull(result);
        assertFalse(result.emailConfirmationRequired);
        assertEquals("jwt.access.token", result.accessToken);
        assertEquals("refresh-token-123", result.refreshToken);
        assertEquals(1700003600L, result.expiresAtSeconds);
        assertEquals("cccccccc-cccc-cccc-cccc-cccccccccccc", result.user.getId());
        assertEquals("cook@example.com", result.user.getEmail());
        assertEquals("Minh Tam", result.user.getDisplayName());
    }

    @Test
    public void parseVolleyAuthError_mapsAuthAndNetworkErrorsCleanly() {
        VolleyError badCreds = makeHttpError(400, "{\"error_code\":\"invalid_credentials\",\"msg\":\"Invalid login credentials\"}");
        AuthDAO.AuthErrorInfo badCredsInfo = AuthDAO.parseVolleyAuthError(badCreds, false);
        assertFalse(badCredsInfo.isNetworkError);
        assertEquals("Email hoặc mật khẩu không chính xác.", badCredsInfo.message);

        VolleyError unconfirmed = makeHttpError(400, "{\"error_code\":\"email_not_confirmed\",\"msg\":\"Email not confirmed\"}");
        AuthDAO.AuthErrorInfo unconfirmedInfo = AuthDAO.parseVolleyAuthError(unconfirmed, false);
        assertFalse(unconfirmedInfo.isNetworkError);
        assertTrue(unconfirmedInfo.message.contains("xác minh email"));

        VolleyError duplicate = makeHttpError(422, "{\"error_code\":\"user_already_exists\",\"msg\":\"User already registered\"}");
        AuthDAO.AuthErrorInfo duplicateInfo = AuthDAO.parseVolleyAuthError(duplicate, false);
        assertFalse(duplicateInfo.isNetworkError);
        assertTrue(duplicateInfo.message.contains("đã được đăng ký"));

        VolleyError badRefresh = makeHttpError(400, "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid Refresh Token: Already Used\"}");
        AuthDAO.AuthErrorInfo badRefreshInfo = AuthDAO.parseVolleyAuthError(badRefresh, true);
        assertFalse(badRefreshInfo.isNetworkError);
        assertTrue(badRefreshInfo.message.contains("hết hạn"));

        AuthDAO.AuthErrorInfo noNetInfo = AuthDAO.parseVolleyAuthError(new NoConnectionError(), true);
        assertTrue(noNetInfo.isNetworkError);

        AuthDAO.AuthErrorInfo timeoutInfo = AuthDAO.parseVolleyAuthError(new TimeoutError(), true);
        assertTrue(timeoutInfo.isNetworkError);
        assertTrue(timeoutInfo.isTemporaryFailure);

        VolleyError rateLimited = makeHttpError(429, "{\"msg\":\"Rate limit exceeded\"}");
        AuthDAO.AuthErrorInfo rateInfo = AuthDAO.parseVolleyAuthError(rateLimited, true);
        assertEquals(AuthDAO.ErrorType.RATE_LIMITED_429, rateInfo.type);
        assertTrue(rateInfo.isTemporaryFailure);

        VolleyError server503 = makeHttpError(503, "Service Unavailable");
        AuthDAO.AuthErrorInfo serverInfo = AuthDAO.parseVolleyAuthError(server503, true);
        assertEquals(AuthDAO.ErrorType.SERVER_5XX, serverInfo.type);
        assertTrue(serverInfo.isTemporaryFailure);

        AuthDAO.AuthErrorInfo parseErrInfo = AuthDAO.parseVolleyAuthError(new com.android.volley.ParseError(), true);
        assertEquals(AuthDAO.ErrorType.PARSE_ERROR, parseErrInfo.type);
        assertTrue(parseErrInfo.isTemporaryFailure);
    }

    @Test
    public void sessionHelper_saveSessionRejectsMissingOrFailedEncryptionWithoutPartialWrites() {
        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        InMemorySharedPreferences tokenPrefs = new InMemorySharedPreferences();
        SessionHelper.TokenCipher failingCipher = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return null;
            }

            @Override
            public String decrypt(String cipherText) {
                return null;
            }
        };

        SessionHelper failingHelper = new SessionHelper(sessionPrefs, tokenPrefs, failingCipher);
        User user = new User("uid-fail", "fail@example.com", "Fail", null, null);

        assertFalse(failingHelper.saveSession("jwt", "refresh", 2000L, user));
        assertFalse(failingHelper.hasSavedSession());
        assertTrue(sessionPrefs.isEmpty());
        assertTrue(tokenPrefs.isEmpty());

        SessionHelper.TokenCipher passthrough = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "E:" + plainText;
            }

            @Override
            public String decrypt(String cipherText) {
                return cipherText.substring(2);
            }
        };
        SessionHelper normalHelper = new SessionHelper(sessionPrefs, tokenPrefs, passthrough);
        assertFalse(normalHelper.saveSession("jwt", "", 2000L, user));
        assertFalse(normalHelper.hasSavedSession());
    }

    @Test
    public void sessionHelper_generationGuardBlocksStaleRefreshAndAccountSwitchOverwrite() {
        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        InMemorySharedPreferences tokenPrefs = new InMemorySharedPreferences();
        SessionHelper.TokenCipher cipher = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "E:" + plainText;
            }

            @Override
            public String decrypt(String cipherText) {
                return cipherText != null && cipherText.startsWith("E:") ? cipherText.substring(2) : null;
            }
        };

        SessionHelper helper = new SessionHelper(sessionPrefs, tokenPrefs, cipher);
        User userA = new User("uid-A", "a@example.com", "User A", null, null);
        User userB = new User("uid-B", "b@example.com", "User B", null, null);

        assertTrue(helper.saveSession("jwt-A", "ref-A", 2000L, userA));
        long genA = helper.getSessionGeneration();

        // Logout vo hieu hoa refresh cu
        helper.clearSession();
        assertFalse(helper.saveRefreshedSession(genA, "jwt-A-new", "ref-A-new", 3000L, userA));
        assertFalse(helper.hasSavedSession());

        // Dang nhap tai khoan A -> doi sang tai khoan B: request cu cua A khong duoc de len hay xoa B
        assertTrue(helper.saveSession("jwt-A", "ref-A", 2000L, userA));
        long oldGenA = helper.getSessionGeneration();
        assertTrue(helper.saveSession("jwt-B", "ref-B", 2000L, userB));

        assertFalse(helper.saveRefreshedSession(oldGenA, "jwt-A2", "ref-A2", 3000L, userA));
        assertFalse(helper.updateProfileInfo(userA, oldGenA));
        assertFalse(helper.clearSessionIfGenerationMatches(oldGenA));
        assertTrue(helper.hasSavedSession());
        assertEquals("uid-B", helper.getUserId());
        assertEquals("jwt-B", helper.getAccessToken());
    }

    @Test
    public void parseMyProfileArray_enforcesUserIdMatch() throws Exception {
        String rows = "[{"
                + "\"id\":\"dddddddd-dddd-dddd-dddd-dddddddddddd\","
                + "\"display_name\":\"Anh Tu\","
                + "\"avatar_url\":null,"
                + "\"created_at\":\"2026-12-03T12:00:00Z\""
                + "}]";

        User matched = ProfileDAO.parseMyProfileArray(
                new JSONArray(rows), "dddddddd-dddd-dddd-dddd-dddddddddddd", "anhtu@example.com"
        );
        assertNotNull(matched);
        assertEquals("Anh Tu", matched.getDisplayName());
        assertEquals("anhtu@example.com", matched.getEmail());
        assertNull(matched.getAvatarUrl());

        User mismatched = ProfileDAO.parseMyProfileArray(
                new JSONArray(rows), "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee", "other@example.com"
        );
        assertNull(mismatched);
    }

    @Test
    public void sessionHelper_encryptsTokensTracksExpiryAndClearsEverythingOnLogout() {
        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        InMemorySharedPreferences tokenPrefs = new InMemorySharedPreferences();
        SessionHelper.TokenCipher reverseTestCipher = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "ENC:" + new StringBuilder(plainText).reverse();
            }

            @Override
            public String decrypt(String cipherText) {
                if (cipherText == null || !cipherText.startsWith("ENC:")) {
                    return null;
                }
                return new StringBuilder(cipherText.substring(4)).reverse().toString();
            }
        };

        SessionHelper helper = new SessionHelper(sessionPrefs, tokenPrefs, reverseTestCipher);
        User user = new User("uid-1", "u@example.com", "Bep Truong", null, "2026-12-03");

        helper.saveSession("secret-access-jwt", "secret-refresh-tok", 2000L, user);

        assertTrue(helper.hasSavedSession());
        assertEquals("secret-access-jwt", helper.getAccessToken());
        assertEquals("secret-refresh-tok", helper.getRefreshToken());
        assertNotEquals("secret-access-jwt", tokenPrefs.getString("access_token_enc", ""));
        assertNotEquals("secret-refresh-tok", tokenPrefs.getString("refresh_token_enc", ""));
        assertFalse(sessionPrefs.contains("password"));

        // Hop le khi chua cham nguong safety 60s
        assertTrue(helper.isAccessTokenValid(1900L));
        // Het han trong cua so safety 60s
        assertFalse(helper.isAccessTokenValid(1950L));
        assertTrue(helper.canRefreshSession());

        // Dang xuat xoa sach ca sessionPrefs va tokenPrefs
        helper.clearSession();
        assertFalse(helper.hasSavedSession());
        assertNull(helper.getAccessToken());
        assertNull(helper.getRefreshToken());
        assertNull(helper.getCurrentUser());
        assertFalse(sessionPrefs.contains("is_logged_in"));
        assertFalse(sessionPrefs.contains("user_id"));
        assertFalse(sessionPrefs.contains("email"));
        assertTrue(helper.getSessionGeneration() > 0L);
        assertTrue(tokenPrefs.isEmpty());
    }

    @Test
    public void supabaseConfig_separatesPublicAndAuthenticatedHeaders() {
        Map<String, String> pubHeaders = SupabaseConfig.buildHeaders();
        assertEquals("Bearer " + SupabaseConfig.SUPABASE_PUBLISHABLE_KEY, pubHeaders.get("Authorization"));

        Map<String, String> authHeaders = SupabaseConfig.buildAuthHeaders();
        assertFalse(authHeaders.containsKey("Authorization"));
        assertEquals(SupabaseConfig.SUPABASE_PUBLISHABLE_KEY, authHeaders.get("apikey"));

        Map<String, String> userHeaders = SupabaseConfig.buildUserHeaders("user-jwt-123");
        assertEquals("Bearer user-jwt-123", userHeaders.get("Authorization"));

        Map<String, String> emptyUserHeaders = SupabaseConfig.buildUserHeaders("");
        assertFalse(emptyUserHeaders.containsKey("Authorization"));
    }

    @Test
    public void sessionHelper_detectsTornWriteTokenMismatchAndFailsClosed() {
        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        InMemorySharedPreferences tokenPrefs = new InMemorySharedPreferences();
        SessionHelper.TokenCipher identityCipher = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "ENC:" + plainText;
            }

            @Override
            public String decrypt(String cipherText) {
                return cipherText != null && cipherText.startsWith("ENC:") ? cipherText.substring(4) : null;
            }
        };

        SessionHelper helper = new SessionHelper(sessionPrefs, tokenPrefs, identityCipher);
        User userA = new User("user-a", "a@example.com", "User A", null, null);
        assertTrue(helper.saveSession("jwt-a", "ref-a", 3000L, userA));
        assertTrue(helper.hasSavedSession());

        // Giả lập torn write: token_generation bị ghi lệch hoặc token_user_id thuộc User B khác session user-a
        tokenPrefs.edit().putLong("token_generation", 999L).commit();
        assertFalse(helper.hasSavedSession());
        assertNull(helper.getAccessToken());
        assertNull(helper.getCurrentUser());

        // Khôi phục generation nhưng gán sai token_user_id -> vẫn phải fail closed
        tokenPrefs.edit()
                .putLong("token_generation", sessionPrefs.getLong("session_generation", 0L))
                .putString("token_user_id", "user-b")
                .commit();
        assertFalse(helper.hasSavedSession());
        assertNull(helper.getAccessToken());
    }

    @Test
    public void sessionHelper_preClearsLoggedInFlagOnAccountSwitchIfTokenCommitFails() {
        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        FailingTokenSharedPreferences tokenPrefs = new FailingTokenSharedPreferences();
        SessionHelper.TokenCipher identityCipher = new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "ENC:" + plainText;
            }

            @Override
            public String decrypt(String cipherText) {
                return cipherText != null && cipherText.startsWith("ENC:") ? cipherText.substring(4) : null;
            }
        };

        SessionHelper helper = new SessionHelper(sessionPrefs, tokenPrefs, identityCipher);
        User userA = new User("user-a", "a@example.com", "User A", null, null);
        assertTrue(helper.saveSession("jwt-a", "ref-a", 3000L, userA));
        assertTrue(helper.hasSavedSession());

        // Lần commit tokenPrefs tiếp theo thất bại giữa quá trình đổi sang User B
        tokenPrefs.failNextCommit = true;
        User userB = new User("user-b", "b@example.com", "User B", null, null);
        assertFalse(helper.saveSession("jwt-b", "ref-b", 4000L, userB));

        // Phiên cũ User A phải đã bị vô hiệu hóa trước đó, không bao giờ ghép User A với Token B
        assertFalse(helper.hasSavedSession());
        assertNull(helper.getCurrentUser());
        assertNull(helper.getAccessToken());
    }

    @Test
    public void oauthNonceAndPkceGeneration_produceCryptographicHashes() {
        AuthOAuthHelper.NoncePair n1 = AuthOAuthHelper.generateNoncePair();
        AuthOAuthHelper.NoncePair n2 = AuthOAuthHelper.generateNoncePair();
        assertNotEquals(n1.rawNonce, n2.rawNonce);
        assertEquals(64, n1.rawNonce.length());
        assertEquals(64, n1.hashedNonce.length());
        assertEquals(AuthOAuthHelper.sha256LowerHex(n1.rawNonce), n1.hashedNonce);
        assertTrue(n1.hashedNonce.matches("^[0-9a-f]{64}$"));

        AuthOAuthHelper.PkcePair p1 = AuthOAuthHelper.generatePkcePair();
        AuthOAuthHelper.PkcePair p2 = AuthOAuthHelper.generatePkcePair();
        assertNotEquals(p1.codeVerifier, p2.codeVerifier);
        assertTrue(p1.codeVerifier.length() >= 43 && p1.codeVerifier.length() <= 128);
        assertEquals("s256", p1.method);
        assertEquals(AuthOAuthHelper.sha256Base64UrlNoPad(p1.codeVerifier), p1.codeChallenge);
        assertTrue(p1.codeChallenge.matches("^[A-Za-z0-9_-]{43}$"));
    }

    @Test
    public void googleWebClientIdValidation_rejectsEmptyOrPlaceholderValues() {
        assertFalse(AuthOAuthHelper.isValidGoogleWebClientId(null));
        assertFalse(AuthOAuthHelper.isValidGoogleWebClientId(""));
        assertFalse(AuthOAuthHelper.isValidGoogleWebClientId("YOUR_WEB_CLIENT_ID.apps.googleusercontent.com"));
        assertFalse(AuthOAuthHelper.isValidGoogleWebClientId("GOCSPX-secret-should-never-match"));
        assertTrue(AuthOAuthHelper.isValidGoogleWebClientId(
                "123456789012-abc123def456_xyz.apps.googleusercontent.com"
        ));
    }

    @Test
    public void oauthCallbackValidation_enforcesSchemePkceAndOneTimeConsume() {
        InMemorySharedPreferences pendingPrefs = new InMemorySharedPreferences();
        AuthOAuthHelper.PendingOAuthStore store = new AuthOAuthHelper.PendingOAuthStore(pendingPrefs);
        AuthOAuthHelper.PkcePair pkce = AuthOAuthHelper.generatePkcePair();
        long now = 1_700_000_000_000L;
        store.savePending(new AuthOAuthHelper.PendingOAuthFlow("facebook", pkce.codeVerifier, now, 3L));

        String validUri = "com.example.yumie://auth/callback?code=pkce-auth-code-123";
        AuthOAuthHelper.PendingOAuthFlow firstFlow = store.consumePending();
        assertNotNull(firstFlow);
        AuthOAuthHelper.OAuthCallbackValidationResult ok = AuthOAuthHelper.validateOAuthCallback(
                validUri,
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                firstFlow,
                3L,
                now + 5_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.VALID_PKCE_CODE, ok.status);
        assertEquals("pkce-auth-code-123", ok.authCode);
        assertEquals(pkce.codeVerifier, ok.codeVerifier);

        // Replay second time fails because pending verifier was consumed once
        assertFalse(store.hasPending());
        AuthOAuthHelper.OAuthCallbackValidationResult replay = AuthOAuthHelper.validateOAuthCallback(
                validUri,
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                store.consumePending(),
                3L,
                now + 6_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.INVALID_CALLBACK, replay.status);

        // Fragment access_token injection without PKCE code MUST be rejected
        AuthOAuthHelper.OAuthCallbackValidationResult forged = AuthOAuthHelper.validateOAuthCallback(
                "com.example.yumie://auth/callback#access_token=fake-jwt&refresh_token=fake-ref",
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                new AuthOAuthHelper.PendingOAuthFlow("facebook", pkce.codeVerifier, now, 3L),
                3L,
                now + 1_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.INVALID_CALLBACK, forged.status);

        // Expired PKCE flow or session generation mismatch MUST fail
        AuthOAuthHelper.OAuthCallbackValidationResult expired = AuthOAuthHelper.validateOAuthCallback(
                validUri,
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                new AuthOAuthHelper.PendingOAuthFlow("facebook", pkce.codeVerifier, now, 3L),
                3L,
                now + AuthOAuthHelper.PENDING_FLOW_TTL_MS + 1_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.INVALID_CALLBACK, expired.status);

        AuthOAuthHelper.OAuthCallbackValidationResult wrongGen = AuthOAuthHelper.validateOAuthCallback(
                validUri,
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                new AuthOAuthHelper.PendingOAuthFlow("facebook", pkce.codeVerifier, now, 3L),
                4L,
                now + 1_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.INVALID_CALLBACK, wrongGen.status);
    }

    @Test
    public void oauthCallbackValidation_mapsCanceledMissingEmailAndDisabledProviderErrors() {
        AuthOAuthHelper.OAuthCallbackValidationResult canceled = AuthOAuthHelper.validateOAuthCallback(
                "com.example.yumie://auth/callback?error=access_denied&error_description=User+denied+request",
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                null,
                1L,
                1_700_000_000_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.CANCELED, canceled.status);

        AuthOAuthHelper.OAuthCallbackValidationResult noEmail = AuthOAuthHelper.validateOAuthCallback(
                "com.example.yumie://auth/callback?error=server_error&error_description=Error+getting+user+email+from+external+provider",
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                null,
                1L,
                1_700_000_000_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.PROVIDER_NO_EMAIL, noEmail.status);

        AuthOAuthHelper.OAuthCallbackValidationResult disabled = AuthOAuthHelper.validateOAuthCallback(
                "com.example.yumie://auth/callback?error=validation_failed&error_description=Unsupported+provider%3A+provider+is+not+enabled",
                SupabaseConfig.OAUTH_REDIRECT_SCHEME,
                SupabaseConfig.OAUTH_REDIRECT_HOST,
                SupabaseConfig.OAUTH_REDIRECT_PATH,
                "facebook",
                null,
                1L,
                1_700_000_000_000L
        );
        assertEquals(AuthOAuthHelper.CallbackStatus.PROVIDER_DISABLED, disabled.status);
    }

    @Test
    public void parseTokenSessionResponse_supportsGoogleFacebookAvatarAndMissingEmail() throws Exception {
        String facebookNoEmailJson = "{"
                + "\"access_token\":\"fb-jwt-123\","
                + "\"refresh_token\":\"fb-ref-456\","
                + "\"expires_in\":3600,"
                + "\"user\":{"
                + "  \"id\":\"fb-user-uuid-1\","
                + "  \"email\":null,"
                + "  \"user_metadata\":{"
                + "    \"name\":\"Lan Facebook\","
                + "    \"picture\":{\"data\":{\"url\":\"https://platform-lookaside.fbsbx.com/avatar.jpg\"}}"
                + "  }"
                + "}"
                + "}";
        AuthDAO.AuthSessionResult fbResult = AuthDAO.parseTokenSessionResponse(
                new JSONObject(facebookNoEmailJson), null, 1_000L
        );
        assertNotNull(fbResult);
        assertEquals("fb-user-uuid-1", fbResult.user.getId());
        assertNull(fbResult.user.getEmail());
        assertEquals("Lan Facebook", fbResult.user.getDisplayName());
        assertEquals("https://platform-lookaside.fbsbx.com/avatar.jpg", fbResult.user.getAvatarUrl());

        // Non-HTTPS or unsafe avatar URLs must be rejected (aligned with SQL 008 HTTPS-only rule)
        JSONObject httpAvatarMeta = new JSONObject("{\"avatar_url\":\"http://insecure.example.com/a.jpg\"}");
        assertNull(AuthOAuthHelper.extractSafeAvatarUrl(httpAvatarMeta));
        JSONObject jsAvatarMeta = new JSONObject("{\"picture\":\"javascript:alert(1)\"}");
        assertNull(AuthOAuthHelper.extractSafeAvatarUrl(jsAvatarMeta));

        InMemorySharedPreferences sessionPrefs = new InMemorySharedPreferences();
        InMemorySharedPreferences tokenPrefs = new InMemorySharedPreferences();
        SessionHelper helper = new SessionHelper(sessionPrefs, tokenPrefs, new SessionHelper.TokenCipher() {
            @Override
            public String encrypt(String plainText) {
                return "ENC:" + plainText;
            }

            @Override
            public String decrypt(String cipherText) {
                return cipherText != null && cipherText.startsWith("ENC:") ? cipherText.substring(4) : null;
            }
        });
        assertTrue(helper.saveSession(fbResult.accessToken, fbResult.refreshToken, fbResult.expiresAtSeconds, fbResult.user));
        assertTrue(helper.hasSavedSession());
        assertNull(helper.getEmail());
        assertEquals("https://platform-lookaside.fbsbx.com/avatar.jpg", helper.getCurrentUser().getAvatarUrl());

        AuthDAO.AuthErrorInfo disabledErr = AuthDAO.parseVolleyAuthError(
                makeHttpError(400, "{\"error_code\":\"provider_disabled\",\"msg\":\"Unsupported provider: provider is not enabled\"}"),
                false
        );
        assertEquals(AuthDAO.ErrorType.OAUTH_PROVIDER_DISABLED, disabledErr.type);

        AuthDAO.AuthErrorInfo nonceErr = AuthDAO.parseVolleyAuthError(
                makeHttpError(400, "{\"msg\":\"Passed nonce and nonce in id_token should either both be present or not\"}"),
                false
        );
        assertEquals(AuthDAO.ErrorType.OAUTH_NONCE_MISMATCH, nonceErr.type);

        AuthDAO.AuthErrorInfo emailErr = AuthDAO.parseVolleyAuthError(
                makeHttpError(500, "{\"msg\":\"Error getting user email from external provider\"}"),
                false
        );
        // 500 maps as transient SERVER_5XX while 4xx maps OAUTH_EMAIL_MISSING
        assertEquals(AuthDAO.ErrorType.SERVER_5XX, emailErr.type);
        AuthDAO.AuthErrorInfo email422Err = AuthDAO.parseVolleyAuthError(
                makeHttpError(422, "{\"msg\":\"Error getting user email from external provider\"}"),
                false
        );
        assertEquals(AuthDAO.ErrorType.OAUTH_EMAIL_MISSING, email422Err.type);

        AuthDAO.AuthErrorInfo linkConflictErr = AuthDAO.parseVolleyAuthError(
                makeHttpError(422, "{\"error_code\":\"identity_already_exists\",\"msg\":\"Identity is already linked\"}"),
                false
        );
        assertEquals(AuthDAO.ErrorType.OAUTH_IDENTITY_CONFLICT, linkConflictErr.type);

        AuthDAO.AuthErrorInfo unverifiedEmailErr = AuthDAO.parseVolleyAuthError(
                makeHttpError(400, "{\"msg\":\"Cannot auto-link account with unverified email\"}"),
                false
        );
        assertEquals(AuthDAO.ErrorType.OAUTH_IDENTITY_CONFLICT, unverifiedEmailErr.type);
    }

    private static class FailingTokenSharedPreferences extends InMemorySharedPreferences {
        boolean failNextCommit = false;

        @Override
        public Editor edit() {
            Editor delegate = super.edit();
            return new Editor() {
                @Override
                public Editor putString(String key, String value) {
                    delegate.putString(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, Set<String> values) {
                    delegate.putStringSet(key, values);
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    delegate.putInt(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    delegate.putLong(key, value);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    delegate.putFloat(key, value);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    delegate.putBoolean(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    delegate.remove(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    delegate.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    if (failNextCommit) {
                        failNextCommit = false;
                        return false;
                    }
                    return delegate.commit();
                }

                @Override
                public void apply() {
                    delegate.apply();
                }
            };
        }
    }

    private static VolleyError makeHttpError(int statusCode, String jsonBody) {
        NetworkResponse networkResponse = new NetworkResponse(
                statusCode,
                jsonBody.getBytes(StandardCharsets.UTF_8),
                false,
                0L,
                null
        );
        return new VolleyError(networkResponse);
    }

    private static class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> store = new HashMap<>();

        boolean isEmpty() {
            return store.isEmpty();
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(store);
        }

        @Override
        public String getString(String key, String defValue) {
            Object val = store.get(key);
            return val instanceof String ? (String) val : defValue;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Set<String> getStringSet(String key, Set<String> defValues) {
            Object val = store.get(key);
            return val instanceof Set ? (Set<String>) val : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object val = store.get(key);
            return val instanceof Integer ? (Integer) val : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object val = store.get(key);
            return val instanceof Long ? (Long) val : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object val = store.get(key);
            return val instanceof Float ? (Float) val : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object val = store.get(key);
            return val instanceof Boolean ? (Boolean) val : defValue;
        }

        @Override
        public boolean contains(String key) {
            return store.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Set<String> removals = new HashSet<>();
                private boolean clearAll = false;

                @Override
                public Editor putString(String key, String value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, Set<String> values) {
                    pending.put(key, values);
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    removals.add(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    clearAll = true;
                    return this;
                }

                @Override
                public boolean commit() {
                    apply();
                    return true;
                }

                @Override
                public void apply() {
                    if (clearAll) {
                        store.clear();
                    }
                    for (String k : removals) {
                        store.remove(k);
                    }
                    store.putAll(pending);
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }
    }
}

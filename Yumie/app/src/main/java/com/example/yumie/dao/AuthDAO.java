package com.example.yumie.dao;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.ParseError;
import com.android.volley.Request;
import com.android.volley.Response;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.HttpHeaderParser;
import com.android.volley.toolbox.JsonObjectRequest;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.network.VolleySingleton;
import com.example.yumie.utils.AuthOAuthHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.SearchHistoryHelper;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.utils.UserMediaJournal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;

/**
 * DAO gọi Supabase Auth REST API (/auth/v1/signup, /token, /logout) bằng Volley.
 * Bảo vệ chống race condition bằng session_generation, phân loại lỗi chi tiết
 * và không bao giờ ghi log mật khẩu hoặc token phiên.
 */
public class AuthDAO {

    private static final int AUTH_TIMEOUT_MS = 15000;
    private static final String REFRESH_REQUEST_TAG = "AuthDAO_Refresh";

    public enum ErrorType {
        NONE,
        AUTH_INVALID_CREDENTIALS,
        AUTH_EMAIL_NOT_CONFIRMED,
        AUTH_USER_EXISTS,
        AUTH_WEAK_PASSWORD,
        AUTH_INVALID_EMAIL,
        OAUTH_PROVIDER_DISABLED,
        OAUTH_NONCE_MISMATCH,
        OAUTH_EMAIL_MISSING,
        OAUTH_IDENTITY_CONFLICT,
        OAUTH_INVALID_GRANT,
        SESSION_REVOKED,
        TIMEOUT,
        NO_NETWORK,
        RATE_LIMITED_429,
        SERVER_5XX,
        PARSE_ERROR,
        STORAGE_ERROR,
        STALE_SESSION,
        UNKNOWN
    }

    public static class AuthSessionResult {
        public final User user;
        public final String accessToken;
        public final String refreshToken;
        public final long expiresAtSeconds;
        public final boolean emailConfirmationRequired;
        public final String message;

        public AuthSessionResult(
                User user,
                String accessToken,
                String refreshToken,
                long expiresAtSeconds,
                boolean emailConfirmationRequired,
                String message
        ) {
            this.user = user;
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresAtSeconds = expiresAtSeconds;
            this.emailConfirmationRequired = emailConfirmationRequired;
            this.message = message;
        }
    }

    public static class AuthErrorInfo {
        public final ErrorType type;
        public final int statusCode;
        public final boolean isNetworkError;
        public final boolean isTemporaryFailure;
        public final String message;

        public AuthErrorInfo(
                ErrorType type,
                int statusCode,
                boolean isNetworkError,
                boolean isTemporaryFailure,
                String message
        ) {
            this.type = type;
            this.statusCode = statusCode;
            this.isNetworkError = isNetworkError;
            this.isTemporaryFailure = isTemporaryFailure;
            this.message = message;
        }
    }

    public interface AuthCallback {
        void onSuccess(AuthSessionResult result);

        void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage);
    }

    public interface LogoutCallback {
        void onComplete(boolean serverRevoked, boolean isNetworkError, String message);
    }

    public interface DeleteAccountCallback {
        void onSuccess(String message);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);

        default void onError(DeleteAccountErrorInfo errorInfo) {
            onError(errorInfo != null && errorInfo.message != null
                    ? errorInfo.message
                    : "Không thể xóa tài khoản trên máy chủ.");
        }
    }

    public static final class AuthAccountProviders {
        public final boolean hasPasswordProvider;
        public final boolean hasGoogleProvider;
        public final String email;

        public AuthAccountProviders(boolean hasPasswordProvider, boolean hasGoogleProvider, String email) {
            this.hasPasswordProvider = hasPasswordProvider;
            this.hasGoogleProvider = hasGoogleProvider;
            this.email = email;
        }
    }

    public interface AuthProvidersCallback {
        void onSuccess(AuthAccountProviders providers);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);

        default void onError(DeleteAccountErrorInfo errorInfo) {
            onError(errorInfo != null && errorInfo.message != null
                    ? errorInfo.message
                    : "Không thể xóa tài khoản trên máy chủ.");
        }
    }

    public static final class ReauthPayload {
        public final String method;
        public final String password;
        public final String idToken;
        public final String rawNonce;
        public final boolean retryOnly;

        private ReauthPayload(String method, String password, String idToken, String rawNonce, boolean retryOnly) {
            this.method = method;
            this.password = password;
            this.idToken = idToken;
            this.rawNonce = rawNonce;
            this.retryOnly = retryOnly;
        }

        public static ReauthPayload forPassword(String password) {
            return new ReauthPayload("password", password != null ? password : "", null, null, false);
        }

        public static ReauthPayload forGoogle(String idToken, String rawNonce) {
            return new ReauthPayload("google", null, idToken, rawNonce, false);
        }

        public static ReauthPayload forRetryOnly() {
            return new ReauthPayload(null, null, null, null, true);
        }

        public JSONObject toRequestJson() throws JSONException {
            JSONObject root = new JSONObject();
            if (retryOnly) {
                return root;
            }
            JSONObject reauth = new JSONObject();
            reauth.put("method", method);
            if ("password".equals(method)) {
                reauth.put("password", password != null ? password : "");
            } else if ("google".equals(method)) {
                reauth.put("id_token", idToken != null ? idToken : "");
                reauth.put("nonce", rawNonce != null ? rawNonce : "");
            }
            root.put("reauth", reauth);
            return root;
        }
    }

    public static final class DeleteAccountErrorInfo {
        public final String code;
        public final boolean retryable;
        public final boolean reauthRequired;
        public final boolean alreadyCompleted;
        public final String message;

        public DeleteAccountErrorInfo(
                String code,
                boolean retryable,
                boolean reauthRequired,
                boolean alreadyCompleted,
                String message
        ) {
            this.code = code;
            this.retryable = retryable;
            this.reauthRequired = reauthRequired;
            this.alreadyCompleted = alreadyCompleted;
            this.message = message;
        }
    }

    public static AuthAccountProviders parseAuthUserProviders(JSONObject userObj, String fallbackEmail) {
        if (userObj == null) {
            return new AuthAccountProviders(
                    fallbackEmail != null && !fallbackEmail.trim().isEmpty(),
                    false,
                    fallbackEmail
            );
        }
        String email = optCleanString(userObj, "email");
        if (email == null) {
            email = fallbackEmail;
        }
        boolean hasPassword = false;
        boolean hasGoogle = false;

        JSONObject appMeta = userObj.optJSONObject("app_metadata");
        if (appMeta != null) {
            JSONArray providers = appMeta.optJSONArray("providers");
            if (providers != null) {
                for (int i = 0; i < providers.length(); i++) {
                    String p = providers.optString(i, "").trim().toLowerCase(java.util.Locale.ROOT);
                    if ("email".equals(p)) {
                        hasPassword = true;
                    } else if ("google".equals(p)) {
                        hasGoogle = true;
                    }
                }
            }
            String singleProvider = optCleanString(appMeta, "provider");
            if ("email".equalsIgnoreCase(singleProvider)) {
                hasPassword = true;
            } else if ("google".equalsIgnoreCase(singleProvider)) {
                hasGoogle = true;
            }
        }

        JSONArray identities = userObj.optJSONArray("identities");
        if (identities != null) {
            for (int i = 0; i < identities.length(); i++) {
                JSONObject ident = identities.optJSONObject(i);
                if (ident == null) {
                    continue;
                }
                String p = optCleanString(ident, "provider");
                if ("email".equalsIgnoreCase(p)) {
                    hasPassword = true;
                } else if ("google".equalsIgnoreCase(p)) {
                    hasGoogle = true;
                }
            }
        }

        return new AuthAccountProviders(hasPassword, hasGoogle, email);
    }

    public static DeleteAccountErrorInfo parseDeleteAccountErrorResponse(int statusCode, String rawBody) {
        String code = "";
        String serverMsg = "";
        boolean retryable = false;
        if (rawBody != null && rawBody.trim().startsWith("{")) {
            try {
                JSONObject json = new JSONObject(rawBody.trim());
                String parsedCode = optCleanString(json, "code");
                code = parsedCode != null ? parsedCode.trim().toUpperCase(java.util.Locale.ROOT) : "";
                String parsedErr = optCleanString(json, "error");
                serverMsg = parsedErr != null ? parsedErr.trim() : "";
                retryable = json.optBoolean("retryable", false);
            } catch (JSONException ignored) {
            }
        }

        boolean reauthRequired = statusCode == 403 && (
                "REAUTH_REQUIRED".equals(code)
                        || "REAUTH_FAILED".equals(code)
                        || "REAUTH_MISMATCH".equals(code)
                        || "REAUTH_EXPIRED".equals(code)
                        || "REAUTH_NONCE_MISMATCH".equals(code)
        );
        boolean alreadyCompleted = statusCode == 409 && "ALREADY_COMPLETED".equals(code);
        String displayMessage = !serverMsg.isEmpty()
                ? serverMsg
                : "Không thể xóa tài khoản trên máy chủ (HTTP " + statusCode + "). Bạn có thể thử lại.";
        return new DeleteAccountErrorInfo(code, retryable, reauthRequired, alreadyCompleted, displayMessage);
    }

    /**
     * Đọc các phương thức xác thực đã liên kết của người dùng hiện tại từ /auth/v1/user
     * để yêu cầu đúng luồng xác thực lại (Email/Password hoặc Google Credential Manager).
     */
    public void getCurrentAuthProviders(
            SessionHelper sessionHelper,
            Object requestTag,
            AuthProvidersCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        ensureValidSession(sessionHelper, new AuthCallback() {
            @Override
            public void onSuccess(AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                fetchCurrentAuthProviders(sessionHelper, startGeneration, result.accessToken, false, requestTag, callback);
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                } else {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    private void fetchCurrentAuthProviders(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            boolean alreadyRetried,
            Object requestTag,
            AuthProvidersCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String url = SupabaseConfig.AUTH_BASE_URL + "/user";
        JsonObjectRequest req = new JsonObjectRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    callback.onSuccess(parseAuthUserProviders(response, sessionHelper.getEmail()));
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode : 0;
                    if (statusCode == 401 && !alreadyRetried && sessionHelper.canRefreshSession()) {
                        refreshSession(sessionHelper, new AuthCallback() {
                            @Override
                            public void onSuccess(AuthSessionResult result) {
                                if (sessionHelper.getSessionGeneration() != expectedGeneration
                                        || !sessionHelper.hasSavedSession()) {
                                    return;
                                }
                                fetchCurrentAuthProviders(
                                        sessionHelper, expectedGeneration, result.accessToken, true, requestTag, callback
                                );
                            }

                            @Override
                            public void onError(int refreshStatus, boolean isTemp, String refreshErr) {
                                if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                                    return;
                                }
                                if (FavoriteDAO.isUnrecoverableSessionError(refreshStatus, isTemp)) {
                                    sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                                    FavoriteSessionCache.clear();
                                    callback.onSessionExpired(refreshErr);
                                } else {
                                    callback.onError(refreshErr);
                                }
                            }
                        });
                        return;
                    }
                    if (statusCode == 401) {
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        FavoriteSessionCache.clear();
                        callback.onSessionExpired("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
                        return;
                    }
                    AuthErrorInfo info = parseVolleyAuthError(error, false);
                    callback.onError(info.message);
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };
        enqueueAuthRequest(req, requestTag);
    }

    /**
     * Xóa vĩnh viễn tài khoản Yumie đang đăng nhập qua Supabase Edge Function delete-account.
     * Yêu cầu chứng cứ xác thực lại (mật khẩu hoặc Google ID Token + nonce); tuyệt đối không gửi user_id từ client.
     */
    public void deleteMyAccount(SessionHelper sessionHelper, DeleteAccountCallback callback) {
        deleteMyAccount(sessionHelper, null, callback);
    }

    public void deleteMyAccount(
            SessionHelper sessionHelper,
            ReauthPayload reauthPayload,
            DeleteAccountCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        if (reauthPayload == null) {
            callback.onError(new DeleteAccountErrorInfo(
                    "REAUTH_REQUIRED",
                    false,
                    true,
                    false,
                    "Yêu cầu xác thực lại danh tính trước khi xóa tài khoản."
            ));
            return;
        }

        final JSONObject requestJson;
        try {
            requestJson = reauthPayload.toRequestJson();
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói thông tin xác thực lại.");
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        final String targetUserId = sessionHelper.getUserId();

        ensureValidSession(sessionHelper, new AuthCallback() {
            @Override
            public void onSuccess(AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                executeDeleteAccountRequest(
                        sessionHelper,
                        startGeneration,
                        targetUserId,
                        result.accessToken,
                        requestJson,
                        false,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                } else {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    private void executeDeleteAccountRequest(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String expectedUserId,
            String accessToken,
            JSONObject requestJson,
            boolean alreadyRetried,
            DeleteAccountCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String url = SupabaseConfig.FUNCTIONS_BASE_URL + "/delete-account";
        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                url,
                requestJson,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    boolean deleted = response != null && response.optBoolean("deleted", false);
                    if (!deleted) {
                        String errMsg = response != null
                                ? response.optString("error", "Không thể xác nhận kết quả xóa tài khoản từ máy chủ.")
                                : "Không thể xác nhận kết quả xóa tài khoản từ máy chủ.";
                        callback.onError(errMsg);
                        return;
                    }
                    cleanupAllLocalStateAfterAccountDeletion(sessionHelper, expectedUserId);
                    callback.onSuccess("Đã xóa tài khoản Yumie và toàn bộ dữ liệu liên quan.");
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode
                            : 0;
                    if (statusCode == 401 && !alreadyRetried && sessionHelper.canRefreshSession()) {
                        refreshSession(sessionHelper, new AuthCallback() {
                            @Override
                            public void onSuccess(AuthSessionResult result) {
                                if (sessionHelper.getSessionGeneration() != expectedGeneration
                                        || !sessionHelper.hasSavedSession()) {
                                    return;
                                }
                                executeDeleteAccountRequest(
                                        sessionHelper,
                                        expectedGeneration,
                                        expectedUserId,
                                        result.accessToken,
                                        requestJson,
                                        true,
                                        callback
                                );
                            }

                            @Override
                            public void onError(int refreshStatus, boolean isTemporaryOrNetwork, String refreshErr) {
                                if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                                    return;
                                }
                                if (FavoriteDAO.isUnrecoverableSessionError(refreshStatus, isTemporaryOrNetwork)) {
                                    sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                                    FavoriteSessionCache.clear();
                                    callback.onSessionExpired(refreshErr);
                                } else {
                                    callback.onError(refreshErr);
                                }
                            }
                        });
                        return;
                    }
                    if (statusCode == 401) {
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        FavoriteSessionCache.clear();
                        callback.onSessionExpired("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
                        return;
                    }
                    if (statusCode == 404) {
                        callback.onError("Dịch vụ xóa tài khoản (Edge Function delete-account) chưa được triển khai trên Supabase.");
                        return;
                    }
                    if (error instanceof NoConnectionError || error instanceof TimeoutError || statusCode == 0) {
                        callback.onError(new DeleteAccountErrorInfo(
                                "NETWORK_RETRY",
                                true,
                                false,
                                false,
                                "Mất kết nối hoặc quá thời gian khi xóa tài khoản. Bạn có thể bấm Thử lại để hoàn tất an toàn."
                        ));
                        return;
                    }
                    String body = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                            : "";
                    DeleteAccountErrorInfo errInfo = parseDeleteAccountErrorResponse(statusCode, body);
                    if (errInfo.alreadyCompleted) {
                        cleanupAllLocalStateAfterAccountDeletion(sessionHelper, expectedUserId);
                        callback.onSuccess("Tài khoản Yumie đã được xóa hoàn tất.");
                        return;
                    }
                    callback.onError(errInfo);
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };

        request.setRetryPolicy(new DefaultRetryPolicy(25000, 0, 1.0f));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, REFRESH_REQUEST_TAG);
    }

    private void cleanupAllLocalStateAfterAccountDeletion(SessionHelper sessionHelper, String userId) {
        if (sessionHelper != null) {
            sessionHelper.clearSession();
        }
        new AuthOAuthHelper.PendingOAuthStore(appContext).clear();
        if (userId != null && !userId.trim().isEmpty()) {
            new UserMediaJournal(appContext).clearAllForUser(userId.trim());
            new SearchHistoryHelper(appContext).clearHistory(userId.trim());
            new com.example.yumie.utils.RecipeWheelConfigStore(appContext).clearAllForUser(userId.trim());
        }
        clearCredentialManagerStateQuietly();
        invalidatePendingRefreshes("Tài khoản đã bị xóa.");
        PicassoHelper.clearPrivateImageCache(appContext);
        volley.getRequestQueue().getCache().clear();
        FavoriteSessionCache.clear();
    }

    private static final Object REFRESH_LOCK = new Object();
    private static boolean refreshInProgress = false;
    private static long activeRefreshGeneration = -1L;
    private static final ArrayList<AuthCallback> pendingRefreshCallbacks = new ArrayList<>();

    private final Context appContext;
    private final VolleySingleton volley;

    public AuthDAO(Context context) {
        this.appContext = context.getApplicationContext();
        this.volley = VolleySingleton.getInstance(this.appContext);
    }

    public void cancelRequests(Object tag) {
        volley.cancelPendingRequests(tag);
    }

    public void signUp(String displayName, String email, String password, AuthCallback callback) {
        signUp(displayName, email, password, null, callback);
    }

    /**
     * Đăng ký tài khoản mới trên Supabase Auth và truyền display_name vào metadata.
     */
    public void signUp(
            String displayName,
            String email,
            String password,
            Object requestTag,
            AuthCallback callback
    ) {
        if (callback == null) {
            return;
        }
        String cleanName = displayName != null ? displayName.trim() : "";
        String cleanEmail = email != null ? email.trim() : "";
        String rawPassword = password != null ? password : "";

        JSONObject metadata = new JSONObject();
        JSONObject body = new JSONObject();
        try {
            metadata.put("display_name", cleanName);
            body.put("email", cleanEmail);
            body.put("password", rawPassword);
            body.put("data", metadata);
        } catch (JSONException e) {
            callback.onError(0, false, "Không thể tạo dữ liệu đăng ký.");
            return;
        }

        String url = SupabaseConfig.AUTH_BASE_URL + "/signup";
        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                url,
                body,
                response -> {
                    AuthSessionResult result = parseSignUpResponse(
                            response,
                            cleanEmail,
                            cleanName,
                            System.currentTimeMillis() / 1000L
                    );
                    if (result == null) {
                        callback.onError(
                                409,
                                false,
                                "Email này đã được đăng ký. Vui lòng đăng nhập hoặc kiểm tra email xác minh."
                        );
                        return;
                    }
                    callback.onSuccess(result);
                },
                error -> {
                    AuthErrorInfo info = parseVolleyAuthError(error, false);
                    callback.onError(info.statusCode, info.isTemporaryFailure, info.message);
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildAuthHeaders();
            }
        };

        enqueueAuthRequest(request, requestTag);
    }

    public void signInWithPassword(String email, String password, AuthCallback callback) {
        signInWithPassword(email, password, null, callback);
    }

    /**
     * Đăng nhập tài khoản thật bằng email và mật khẩu qua /auth/v1/token?grant_type=password.
     */
    public void signInWithPassword(
            String email,
            String password,
            Object requestTag,
            AuthCallback callback
    ) {
        if (callback == null) {
            return;
        }
        String cleanEmail = email != null ? email.trim() : "";
        String rawPassword = password != null ? password : "";

        JSONObject body = new JSONObject();
        try {
            body.put("email", cleanEmail);
            body.put("password", rawPassword);
        } catch (JSONException e) {
            callback.onError(0, false, "Không thể tạo dữ liệu đăng nhập.");
            return;
        }

        executeTokenExchangeRequest(
                SupabaseConfig.AUTH_BASE_URL + "/token?grant_type=password",
                body,
                cleanEmail,
                requestTag,
                callback
        );
    }

    /**
     * Xác thực Google ID Token lấy từ Android Credential Manager với Supabase Auth (/token?grant_type=id_token).
     * Luôn gửi kèm rawNonce để Supabase kiểm tra SHA-256(rawNonce) == nonce trong ID Token.
     */
    public void signInWithGoogleIdToken(
            String idToken,
            String rawNonce,
            Object requestTag,
            AuthCallback callback
    ) {
        if (callback == null) {
            return;
        }
        String cleanToken = idToken != null ? idToken.trim() : "";
        String cleanNonce = rawNonce != null ? rawNonce.trim() : "";
        if (cleanToken.isEmpty() || cleanNonce.isEmpty()) {
            callback.onError(400, false, "Thiếu Google ID Token hoặc nonce bảo mật hợp lệ.");
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("provider", "google");
            body.put("id_token", cleanToken);
            body.put("nonce", cleanNonce);
        } catch (JSONException e) {
            callback.onError(0, false, "Không thể tạo yêu cầu xác thực Google.");
            return;
        }

        executeTokenExchangeRequest(
                SupabaseConfig.AUTH_BASE_URL + "/token?grant_type=id_token",
                body,
                null,
                requestTag,
                callback
        );
    }

    /**
     * Đổi mã auth_code + code_verifier PKCE từ Deep Link OAuth lấy phiên Supabase (/token?grant_type=pkce).
     */
    public void exchangePkceAuthCode(
            String authCode,
            String codeVerifier,
            Object requestTag,
            AuthCallback callback
    ) {
        if (callback == null) {
            return;
        }
        String cleanCode = authCode != null ? authCode.trim() : "";
        String cleanVerifier = codeVerifier != null ? codeVerifier.trim() : "";
        if (cleanCode.isEmpty() || cleanVerifier.isEmpty()) {
            callback.onError(400, false, "Callback OAuth thiếu mã xác thực hoặc PKCE verifier.");
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("auth_code", cleanCode);
            body.put("code_verifier", cleanVerifier);
        } catch (JSONException e) {
            callback.onError(0, false, "Không thể tạo yêu cầu trao đổi mã PKCE.");
            return;
        }

        executeTokenExchangeRequest(
                SupabaseConfig.AUTH_BASE_URL + "/token?grant_type=pkce",
                body,
                null,
                requestTag,
                callback
        );
    }

    private void executeTokenExchangeRequest(
            String url,
            JSONObject body,
            String fallbackEmail,
            Object requestTag,
            AuthCallback callback
    ) {
        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                url,
                body,
                response -> {
                    AuthSessionResult result = parseTokenSessionResponse(
                            response,
                            fallbackEmail,
                            System.currentTimeMillis() / 1000L
                    );
                    if (result == null) {
                        callback.onError(0, true, "Phản hồi phiên đăng nhập từ máy chủ không hợp lệ.");
                        return;
                    }
                    callback.onSuccess(result);
                },
                error -> {
                    AuthErrorInfo info = parseVolleyAuthError(error, false);
                    callback.onError(info.statusCode, info.isTemporaryFailure, info.message);
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildAuthHeaders();
            }
        };

        enqueueAuthRequest(request, requestTag);
    }

    /**
     * Đảm bảo phiên hiện tại còn hạn dùng; tự động refresh bằng refresh_token nếu access_token đã hết hạn.
     */
    public void ensureValidSession(SessionHelper sessionHelper, AuthCallback callback) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onError(401, false, "Chưa có phiên đăng nhập.");
            return;
        }

        if (sessionHelper.isAccessTokenValid()) {
            User currentUser = sessionHelper.getCurrentUser();
            String accessToken = sessionHelper.getAccessToken();
            String refreshToken = sessionHelper.getRefreshToken();
            if (currentUser != null && !TextUtils.isEmpty(currentUser.getId())
                    && !TextUtils.isEmpty(accessToken) && !TextUtils.isEmpty(refreshToken)) {
                callback.onSuccess(new AuthSessionResult(
                        currentUser,
                        accessToken,
                        refreshToken,
                        sessionHelper.getExpiresAtSeconds(),
                        false,
                        null
                ));
                return;
            }
        }

        refreshSession(sessionHelper, callback);
    }

    /**
     * Làm mới phiên bằng refresh_token qua /auth/v1/token?grant_type=refresh_token.
     * Chỉ gộp các request thuộc cùng một session_generation và bỏ qua kết quả cũ nếu người dùng đã logout/đổi tài khoản.
     */
    public void refreshSession(SessionHelper sessionHelper, AuthCallback callback) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.canRefreshSession()) {
            callback.onError(401, false, "Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        final long refreshGeneration = sessionHelper.getSessionGeneration();
        final String refreshToken = sessionHelper.getRefreshToken();
        if (refreshToken == null || refreshToken.trim().isEmpty()) {
            callback.onError(401, false, "Không đọc được refresh token cục bộ. Vui lòng đăng nhập lại.");
            return;
        }

        ArrayList<AuthCallback> staleCallbacksToNotify = null;
        boolean shouldSendRequest = false;

        synchronized (REFRESH_LOCK) {
            if (refreshInProgress && activeRefreshGeneration != refreshGeneration) {
                // Dọn callback thuộc thế hệ cũ nếu người dùng vừa đổi phiên.
                staleCallbacksToNotify = new ArrayList<>(pendingRefreshCallbacks);
                pendingRefreshCallbacks.clear();
                refreshInProgress = false;
                volley.cancelPendingRequests(REFRESH_REQUEST_TAG);
            }

            pendingRefreshCallbacks.add(callback);
            if (!refreshInProgress) {
                refreshInProgress = true;
                activeRefreshGeneration = refreshGeneration;
                shouldSendRequest = true;
            }
        }

        if (staleCallbacksToNotify != null) {
            for (int i = 0; i < staleCallbacksToNotify.size(); i++) {
                staleCallbacksToNotify.get(i).onError(401, false, "Phiên đăng nhập đã thay đổi.");
            }
        }

        if (!shouldSendRequest) {
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("refresh_token", refreshToken);
        } catch (JSONException e) {
            dispatchRefreshError(
                    refreshGeneration,
                    400,
                    false,
                    "Không thể tạo yêu cầu làm mới phiên."
            );
            return;
        }

        final String expectedEmail = sessionHelper.getEmail();
        String url = SupabaseConfig.AUTH_BASE_URL + "/token?grant_type=refresh_token";
        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                url,
                body,
                response -> {
                    // Nếu đã logout hoặc đổi tài khoản trong lúc chờ mạng, tuyệt đối KHÔNG ghi lại phiên cũ.
                    if (sessionHelper.getSessionGeneration() != refreshGeneration
                            || !sessionHelper.hasSavedSession()) {
                        dispatchRefreshError(
                                refreshGeneration,
                                401,
                                false,
                                "Phiên cũ đã kết thúc trước khi làm mới hoàn tất."
                        );
                        return;
                    }

                    AuthSessionResult result = parseTokenSessionResponse(
                            response,
                            expectedEmail,
                            System.currentTimeMillis() / 1000L
                    );
                    if (result == null) {
                        dispatchRefreshError(
                                refreshGeneration,
                                0,
                                true,
                                "Phản hồi làm mới phiên từ máy chủ không hợp lệ."
                        );
                        return;
                    }

                    boolean saved = sessionHelper.saveRefreshedSession(
                            refreshGeneration,
                            result.accessToken,
                            result.refreshToken,
                            result.expiresAtSeconds,
                            result.user
                    );
                    if (!saved) {
                        boolean stale = sessionHelper.getSessionGeneration() != refreshGeneration;
                        dispatchRefreshError(
                                refreshGeneration,
                                stale ? 401 : 0,
                                !stale,
                                stale
                                        ? "Phiên cũ đã bị hủy sau khi đăng xuất hoặc đổi tài khoản."
                                        : "Không thể lưu phiên mới sau khi mã hóa cục bộ."
                        );
                        return;
                    }
                    dispatchRefreshSuccess(refreshGeneration, result);
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != refreshGeneration) {
                        dispatchRefreshError(
                                refreshGeneration,
                                401,
                                false,
                                "Phiên cũ đã bị hủy."
                        );
                        return;
                    }
                    AuthErrorInfo info = parseVolleyAuthError(error, true);
                    dispatchRefreshError(
                            refreshGeneration,
                            info.statusCode,
                            info.isTemporaryFailure,
                            info.message
                    );
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildAuthHeaders();
            }
        };

        enqueueAuthRequest(request, REFRESH_REQUEST_TAG);
    }

    /**
     * Gọi /auth/v1/logout để thu hồi phiên phía server, tăng session_generation
     * để vô hiệu hóa mọi request đang chạy của phiên cũ và xóa sạch token cục bộ.
     */
    public void logout(SessionHelper sessionHelper, LogoutCallback callback) {
        String accessToken = sessionHelper != null ? sessionHelper.getAccessToken() : null;
        if (sessionHelper != null) {
            sessionHelper.clearSession();
        }
        new AuthOAuthHelper.PendingOAuthStore(appContext).clear();
        clearCredentialManagerStateQuietly();
        invalidatePendingRefreshes("Phiên đăng nhập đã kết thúc do người dùng đăng xuất.");
        PicassoHelper.clearPrivateImageCache(appContext);
        volley.getRequestQueue().getCache().clear();

        if (accessToken == null || accessToken.trim().isEmpty()) {
            if (callback != null) {
                callback.onComplete(false, false, "Đã đăng xuất khỏi thiết bị.");
            }
            return;
        }

        String url = SupabaseConfig.AUTH_BASE_URL + "/logout";
        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                url,
                new JSONObject(),
                response -> {
                    if (callback != null) {
                        callback.onComplete(true, false, "Đã đăng xuất khỏi Yumie.");
                    }
                },
                error -> {
                    AuthErrorInfo info = parseVolleyAuthError(error, false);
                    if (callback != null) {
                        callback.onComplete(
                                false,
                                info.isNetworkError || info.isTemporaryFailure,
                                "Đã xóa phiên trên thiết bị này, nhưng chưa xác nhận thu hồi phiên phía máy chủ."
                        );
                    }
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }

            @Override
            protected Response<JSONObject> parseNetworkResponse(NetworkResponse response) {
                if (response != null && (response.data == null || response.data.length == 0)) {
                    return Response.success(
                            new JSONObject(),
                            HttpHeaderParser.parseCacheHeaders(response)
                    );
                }
                return super.parseNetworkResponse(response);
            }
        };

        enqueueAuthRequest(request, null);
    }

    private void clearCredentialManagerStateQuietly() {
        try {
            CredentialManager credentialManager = CredentialManager.create(appContext);
            credentialManager.clearCredentialStateAsync(
                    new ClearCredentialStateRequest(),
                    null,
                    Runnable::run,
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override
                        public void onResult(Void result) {
                        }

                        @Override
                        public void onError(@NonNull ClearCredentialException e) {
                        }
                    }
            );
        } catch (Throwable ignored) {
            // Bỏ qua nếu môi trường thiết bị chưa cài Google Play Services cho Credential Manager.
        }
    }

    private void invalidatePendingRefreshes(String reason) {
        ArrayList<AuthCallback> snapshot;
        synchronized (REFRESH_LOCK) {
            snapshot = new ArrayList<>(pendingRefreshCallbacks);
            pendingRefreshCallbacks.clear();
            refreshInProgress = false;
            activeRefreshGeneration = -1L;
        }
        volley.cancelPendingRequests(REFRESH_REQUEST_TAG);
        for (int i = 0; i < snapshot.size(); i++) {
            snapshot.get(i).onError(401, false, reason);
        }
    }

    private void enqueueAuthRequest(JsonObjectRequest request, Object tag) {
        request.setRetryPolicy(new DefaultRetryPolicy(
                AUTH_TIMEOUT_MS,
                0,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, tag);
    }

    private void dispatchRefreshSuccess(long completedGeneration, AuthSessionResult result) {
        ArrayList<AuthCallback> snapshot = new ArrayList<>();
        synchronized (REFRESH_LOCK) {
            if (activeRefreshGeneration == completedGeneration) {
                snapshot.addAll(pendingRefreshCallbacks);
                pendingRefreshCallbacks.clear();
                refreshInProgress = false;
                activeRefreshGeneration = -1L;
            }
        }
        for (int i = 0; i < snapshot.size(); i++) {
            snapshot.get(i).onSuccess(result);
        }
    }

    private void dispatchRefreshError(
            long completedGeneration,
            int statusCode,
            boolean isTemporaryFailure,
            String errorMessage
    ) {
        ArrayList<AuthCallback> snapshot = new ArrayList<>();
        synchronized (REFRESH_LOCK) {
            if (activeRefreshGeneration == completedGeneration) {
                snapshot.addAll(pendingRefreshCallbacks);
                pendingRefreshCallbacks.clear();
                refreshInProgress = false;
                activeRefreshGeneration = -1L;
            }
        }
        for (int i = 0; i < snapshot.size(); i++) {
            snapshot.get(i).onError(statusCode, isTemporaryFailure, errorMessage);
        }
    }

    /**
     * Phân tích kết quả từ POST /auth/v1/signup.
     * Trả về null nếu phát hiện email đã tồn tại (identities rỗng khi bật xác minh email).
     */
    public static AuthSessionResult parseSignUpResponse(
            JSONObject response,
            String fallbackEmail,
            String fallbackDisplayName,
            long nowEpochSeconds
    ) {
        if (response == null) {
            return null;
        }

        String accessToken = optCleanString(response, "access_token");
        String refreshToken = optCleanString(response, "refresh_token");
        if (accessToken != null && refreshToken != null) {
            AuthSessionResult sessionResult = parseTokenSessionResponse(
                    response, fallbackEmail, nowEpochSeconds
            );
            if (sessionResult != null && (sessionResult.user.getDisplayName() == null
                    || sessionResult.user.getDisplayName().isEmpty())) {
                sessionResult.user.setDisplayName(fallbackDisplayName);
            }
            return sessionResult;
        }

        JSONObject userObj = response.optJSONObject("user");
        if (userObj == null && response.has("id")) {
            userObj = response;
        }
        if (userObj == null) {
            return null;
        }

        JSONArray identities = userObj.optJSONArray("identities");
        if (identities != null && identities.length() == 0) {
            return null;
        }

        User pendingUser = parseAuthUser(userObj, fallbackEmail);
        if (pendingUser.getDisplayName() == null || pendingUser.getDisplayName().isEmpty()) {
            pendingUser.setDisplayName(fallbackDisplayName);
        }
        return new AuthSessionResult(
                pendingUser,
                null,
                null,
                0L,
                true,
                "Đăng ký thành công! Vui lòng kiểm tra hộp thư và xác minh email trước khi đăng nhập."
        );
    }

    /**
     * Phân tích JSON phiên trả về từ /token?grant_type=password hoặc refresh_token.
     */
    public static AuthSessionResult parseTokenSessionResponse(
            JSONObject response,
            String fallbackEmail,
            long nowEpochSeconds
    ) {
        if (response == null) {
            return null;
        }
        String accessToken = optCleanString(response, "access_token");
        String refreshToken = optCleanString(response, "refresh_token");
        if (accessToken == null || refreshToken == null) {
            return null;
        }

        long expiresAt = response.optLong("expires_at", 0L);
        if (expiresAt <= 0L) {
            long expiresIn = response.optLong("expires_in", 3600L);
            expiresAt = nowEpochSeconds + Math.max(60L, expiresIn);
        }

        JSONObject userObj = response.optJSONObject("user");
        User user = parseAuthUser(userObj, fallbackEmail);
        if (user.getId() == null) {
            return null;
        }

        return new AuthSessionResult(user, accessToken, refreshToken, expiresAt, false, null);
    }

    private static User parseAuthUser(JSONObject userObj, String fallbackEmail) {
        User user = new User();
        if (userObj == null) {
            user.setEmail(fallbackEmail);
            return user;
        }
        user.setId(optCleanString(userObj, "id"));
        String email = optCleanString(userObj, "email");
        user.setEmail(email != null ? email : fallbackEmail);
        user.setCreatedAt(optCleanString(userObj, "created_at"));

        JSONObject meta = userObj.optJSONObject("user_metadata");
        if (meta != null) {
            String displayName = optCleanString(meta, "display_name");
            if (displayName == null) {
                displayName = optCleanString(meta, "full_name");
            }
            if (displayName == null) {
                displayName = optCleanString(meta, "name");
            }
            if (displayName == null) {
                displayName = optCleanString(meta, "user_name");
            }
            user.setDisplayName(displayName);
            user.setAvatarUrl(AuthOAuthHelper.extractSafeAvatarUrl(meta));
        }
        return user;
    }

    public static AuthErrorInfo parseVolleyAuthError(VolleyError error, boolean isRefreshRequest) {
        if (error == null) {
            return new AuthErrorInfo(
                    ErrorType.UNKNOWN, 0, false, false,
                    "Đã xảy ra lỗi xác thực. Vui lòng thử lại."
            );
        }
        if (error instanceof NoConnectionError) {
            return new AuthErrorInfo(
                    ErrorType.NO_NETWORK, 0, true, true,
                    "Không có kết nối mạng. Vui lòng kiểm tra Internet và thử lại."
            );
        }
        if (error instanceof TimeoutError) {
            return new AuthErrorInfo(
                    ErrorType.TIMEOUT, 0, true, true,
                    "Kết nối tới máy chủ xác thực bị quá thời gian. Vui lòng thử lại."
            );
        }
        if (error instanceof ParseError) {
            return new AuthErrorInfo(
                    ErrorType.PARSE_ERROR, 0, false, true,
                    "Không thể đọc phản hồi từ máy chủ xác thực. Vui lòng thử lại."
            );
        }
        if (error.networkResponse == null) {
            return new AuthErrorInfo(
                    ErrorType.NO_NETWORK, 0, true, true,
                    "Không thể kết nối tới máy chủ Supabase. Vui lòng kiểm tra Internet."
            );
        }

        int status = error.networkResponse.statusCode;
        if (status >= 500 && status <= 599) {
            return new AuthErrorInfo(
                    ErrorType.SERVER_5XX, status, false, true,
                    "Máy chủ Supabase tạm thời gặp sự cố (" + status + "). Vui lòng thử lại sau."
            );
        }

        String rawBody = "";
        if (error.networkResponse.data != null) {
            rawBody = new String(error.networkResponse.data, StandardCharsets.UTF_8);
        }

        String errorCode = "";
        String errorMessage = "";
        try {
            if (!rawBody.trim().isEmpty()) {
                JSONObject errJson = new JSONObject(rawBody);
                errorCode = firstNonEmpty(
                        optCleanString(errJson, "error_code"),
                        optCleanString(errJson, "code"),
                        optCleanString(errJson, "error")
                );
                errorMessage = firstNonEmpty(
                        optCleanString(errJson, "msg"),
                        optCleanString(errJson, "message"),
                        optCleanString(errJson, "error_description")
                );
            }
        } catch (JSONException ignored) {
        }

        String codeLower = errorCode.toLowerCase(java.util.Locale.ROOT);
        String msgLower = errorMessage.toLowerCase(java.util.Locale.ROOT);

        if (status == 429
                || codeLower.contains("rate_limit")
                || msgLower.contains("rate limit")) {
            return new AuthErrorInfo(
                    ErrorType.RATE_LIMITED_429, 429, false, true,
                    "Bạn thao tác quá nhanh (HTTP 429). Vui lòng đợi ít phút rồi thử lại."
            );
        }

        if ("invalid_credentials".equals(codeLower)
                || msgLower.contains("invalid login credentials")
                || msgLower.contains("invalid email or password")) {
            return new AuthErrorInfo(
                    ErrorType.AUTH_INVALID_CREDENTIALS, status, false, false,
                    "Email hoặc mật khẩu không chính xác."
            );
        }

        if ("email_not_confirmed".equals(codeLower)
                || msgLower.contains("email not confirmed")) {
            return new AuthErrorInfo(
                    ErrorType.AUTH_EMAIL_NOT_CONFIRMED, status, false, false,
                    "Tài khoản chưa xác minh email. Vui lòng kiểm tra hộp thư trước khi đăng nhập."
            );
        }

        if ("user_already_exists".equals(codeLower)
                || "email_exists".equals(codeLower)
                || msgLower.contains("already registered")
                || msgLower.contains("already exists")) {
            return new AuthErrorInfo(
                    ErrorType.AUTH_USER_EXISTS, status, false, false,
                    "Email này đã được đăng ký. Vui lòng đăng nhập hoặc dùng email khác."
            );
        }

        if ("weak_password".equals(codeLower) || msgLower.contains("password should be at least")) {
            return new AuthErrorInfo(
                    ErrorType.AUTH_WEAK_PASSWORD, status, false, false,
                    "Mật khẩu chưa đạt yêu cầu bảo mật (tối thiểu 6 ký tự)."
            );
        }

        if ("email_address_invalid".equals(codeLower)
                || msgLower.contains("unable to validate email")
                || msgLower.contains("invalid format")) {
            return new AuthErrorInfo(
                    ErrorType.AUTH_INVALID_EMAIL, status, false, false,
                    "Địa chỉ email không đúng định dạng."
            );
        }

        if (isRefreshRequest && (status == 400 || status == 401 || status == 403
                || "refresh_token_not_found".equals(codeLower)
                || "session_not_found".equals(codeLower)
                || msgLower.contains("refresh token")
                || msgLower.contains("invalid grant"))) {
            return new AuthErrorInfo(
                    ErrorType.SESSION_REVOKED, status, false, false,
                    "Phiên đăng nhập đã hết hạn hoặc không còn hợp lệ. Vui lòng đăng nhập lại."
            );
        }

        if ("provider_disabled".equals(codeLower)
                || "unsupported_provider".equals(codeLower)
                || msgLower.contains("provider is not enabled")) {
            return new AuthErrorInfo(
                    ErrorType.OAUTH_PROVIDER_DISABLED, status, false, false,
                    "Phương thức đăng nhập mạng xã hội này chưa được bật trên Supabase."
            );
        }

        if (msgLower.contains("nonce")) {
            return new AuthErrorInfo(
                    ErrorType.OAUTH_NONCE_MISMATCH, status, false, false,
                    "Kiểm tra nonce OAuth không khớp. Vui lòng thử đăng nhập lại."
            );
        }

        if (msgLower.contains("getting user email")
                || msgLower.contains("email is required")
                || "provider_email_needs_verification".equals(codeLower)) {
            return new AuthErrorInfo(
                    ErrorType.OAUTH_EMAIL_MISSING, status, false, false,
                    "Tài khoản mạng xã hội chưa chia sẻ hoặc chưa xác minh email. Vui lòng cấp quyền email hoặc dùng phương thức khác."
            );
        }

        if ("identity_already_exists".equals(codeLower)
                || "manual_linking_disabled".equals(codeLower)
                || msgLower.contains("unverified email")
                || msgLower.contains("identity")) {
            return new AuthErrorInfo(
                    ErrorType.OAUTH_IDENTITY_CONFLICT, status, false, false,
                    "Không thể liên kết tự động với tài khoản hiện có vì email chưa đủ căn cứ xác minh hoặc bị xung đột danh tính."
            );
        }

        if (!isRefreshRequest && ("bad_code_verifier".equals(codeLower)
                || "bad_oauth_callback".equals(codeLower)
                || "invalid_grant".equals(codeLower)
                || msgLower.contains("code verifier")
                || msgLower.contains("auth code"))) {
            return new AuthErrorInfo(
                    ErrorType.OAUTH_INVALID_GRANT, status, false, false,
                    "Mã xác thực PKCE không hợp lệ hoặc đã hết hạn. Vui lòng thử đăng nhập lại."
            );
        }

        if (!errorMessage.isEmpty()) {
            return new AuthErrorInfo(
                    ErrorType.UNKNOWN, status, false, false,
                    "Lỗi xác thực (" + status + "): " + errorMessage
            );
        }
        return new AuthErrorInfo(
                ErrorType.UNKNOWN, status, false, false,
                "Yêu cầu xác thực thất bại (HTTP " + status + ")."
        );
    }

    private static String optCleanString(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        String value = obj.optString(key, null);
        if (value == null || "null".equalsIgnoreCase(value) || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    private static String firstNonEmpty(String a, String b, String c) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        if (b != null && !b.isEmpty()) {
            return b;
        }
        return c != null ? c : "";
    }
}

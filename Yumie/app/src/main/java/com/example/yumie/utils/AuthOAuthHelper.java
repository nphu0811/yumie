package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Hỗ trợ chuẩn hóa và kiểm tra bảo mật cho OAuth 2.0:
 * - Tạo cặp rawNonce / SHA-256 hex hashedNonce cho Google Credential Manager + Supabase id_token.
 * - Tạo cặp PKCE code_verifier / S256 code_challenge cho OAuth trình duyệt (Facebook).
 * - Phân tích và xác thực chặt chẽ Deep Link callback (chống replay, forgery, missing PKCE code).
 * - Không lưu bất kỳ Client Secret, App Secret, mật khẩu hay token vào mã nguồn.
 */
public final class AuthOAuthHelper {

    public static final String PREF_OAUTH_PENDING = "yumie_oauth_pending";
    public static final long PENDING_FLOW_TTL_MS = 10L * 60L * 1000L;

    private static final String KEY_PROVIDER = "pending_provider";
    private static final String KEY_CODE_VERIFIER = "pending_code_verifier";
    private static final String KEY_CREATED_AT_MS = "pending_created_at_ms";
    private static final String KEY_SESSION_GENERATION = "pending_session_generation";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern GOOGLE_WEB_CLIENT_ID_PATTERN = Pattern.compile(
            "^[0-9]{6,}-[A-Za-z0-9_-]{8,}\\.apps\\.googleusercontent\\.com$"
    );

    private AuthOAuthHelper() {
    }

    public static final class NoncePair {
        public final String rawNonce;
        public final String hashedNonce;

        public NoncePair(String rawNonce, String hashedNonce) {
            this.rawNonce = rawNonce;
            this.hashedNonce = hashedNonce;
        }
    }

    public static final class PkcePair {
        public final String codeVerifier;
        public final String codeChallenge;
        public final String method;

        public PkcePair(String codeVerifier, String codeChallenge, String method) {
            this.codeVerifier = codeVerifier;
            this.codeChallenge = codeChallenge;
            this.method = method;
        }
    }

    public static final class PendingOAuthFlow {
        public final String provider;
        public final String codeVerifier;
        public final long createdAtMs;
        public final long sessionGeneration;

        public PendingOAuthFlow(
                String provider,
                String codeVerifier,
                long createdAtMs,
                long sessionGeneration
        ) {
            this.provider = provider;
            this.codeVerifier = codeVerifier;
            this.createdAtMs = createdAtMs;
            this.sessionGeneration = sessionGeneration;
        }
    }

    public enum CallbackStatus {
        VALID_PKCE_CODE,
        CANCELED,
        PROVIDER_NO_EMAIL,
        PROVIDER_DISABLED,
        IDENTITY_CONFLICT,
        SERVER_ERROR,
        INVALID_CALLBACK
    }

    public static final class OAuthCallbackValidationResult {
        public final CallbackStatus status;
        public final String authCode;
        public final String codeVerifier;
        public final String userMessage;

        private OAuthCallbackValidationResult(
                CallbackStatus status,
                String authCode,
                String codeVerifier,
                String userMessage
        ) {
            this.status = status;
            this.authCode = authCode;
            this.codeVerifier = codeVerifier;
            this.userMessage = userMessage;
        }

        public static OAuthCallbackValidationResult valid(String authCode, String codeVerifier) {
            return new OAuthCallbackValidationResult(
                    CallbackStatus.VALID_PKCE_CODE, authCode, codeVerifier, null
            );
        }

        public static OAuthCallbackValidationResult error(CallbackStatus status, String message) {
            return new OAuthCallbackValidationResult(status, null, null, message);
        }
    }

    /**
     * Lưu trạng thái PKCE tạm thời trong SharedPreferences riêng (đã loại trừ khỏi backup)
     * để sống sót qua quá trình chuyển sang Custom Tabs hoặc Activity bị hệ điều hành thu hồi.
     */
    public static final class PendingOAuthStore {

        private final SharedPreferences prefs;

        public PendingOAuthStore(Context context) {
            this(context.getApplicationContext().getSharedPreferences(PREF_OAUTH_PENDING, Context.MODE_PRIVATE));
        }

        public PendingOAuthStore(SharedPreferences prefs) {
            this.prefs = prefs;
        }

        public void savePending(PendingOAuthFlow flow) {
            if (prefs == null || flow == null
                    || isBlank(flow.provider) || isBlank(flow.codeVerifier)) {
                return;
            }
            prefs.edit()
                    .putString(KEY_PROVIDER, flow.provider.trim())
                    .putString(KEY_CODE_VERIFIER, flow.codeVerifier.trim())
                    .putLong(KEY_CREATED_AT_MS, flow.createdAtMs)
                    .putLong(KEY_SESSION_GENERATION, flow.sessionGeneration)
                    .commit();
        }

        public PendingOAuthFlow consumePending() {
            if (prefs == null) {
                return null;
            }
            String provider = prefs.getString(KEY_PROVIDER, null);
            String verifier = prefs.getString(KEY_CODE_VERIFIER, null);
            long createdAtMs = prefs.getLong(KEY_CREATED_AT_MS, 0L);
            long generation = prefs.getLong(KEY_SESSION_GENERATION, -1L);
            clear();
            if (isBlank(provider) || isBlank(verifier) || createdAtMs <= 0L) {
                return null;
            }
            return new PendingOAuthFlow(provider.trim(), verifier.trim(), createdAtMs, generation);
        }

        public boolean hasPending() {
            if (prefs == null) {
                return false;
            }
            return !isBlank(prefs.getString(KEY_CODE_VERIFIER, null));
        }

        public void clear() {
            if (prefs != null) {
                prefs.edit().clear().commit();
            }
        }
    }

    /**
     * Sinh rawNonce ngẫu nhiên mật mã (64 ký tự hex) và bản băm SHA-256 hex chữ thường
     * đúng chuẩn kiểm tra nonce của Supabase GoTrue (/token?grant_type=id_token).
     */
    public static NoncePair generateNoncePair() {
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawNonce = toLowerHex(randomBytes);
        String hashedNonce = sha256LowerHex(rawNonce);
        return new NoncePair(rawNonce, hashedNonce);
    }

    /**
     * Sinh cặp PKCE RFC 7636: code_verifier (86 ký tự base64url) và S256 code_challenge (43 ký tự).
     */
    public static PkcePair generatePkcePair() {
        byte[] verifierBytes = new byte[64];
        SECURE_RANDOM.nextBytes(verifierBytes);
        String codeVerifier = base64UrlNoPad(verifierBytes);
        String codeChallenge = sha256Base64UrlNoPad(codeVerifier);
        return new PkcePair(codeVerifier, codeChallenge, "s256");
    }

    public static String sha256LowerHex(String input) {
        if (input == null) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return toLowerHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String sha256Base64UrlNoPad(String asciiInput) {
        if (asciiInput == null) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(asciiInput.getBytes(StandardCharsets.US_ASCII));
            return base64UrlNoPad(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean isValidGoogleWebClientId(String clientId) {
        if (isBlank(clientId)) {
            return false;
        }
        String trimmed = clientId.trim();
        if (trimmed.contains("YOUR_") || trimmed.contains("PLACEHOLDER")) {
            return false;
        }
        return GOOGLE_WEB_CLIENT_ID_PATTERN.matcher(trimmed).matches();
    }

    public static String buildOAuthAuthorizeUrl(
            String authBaseUrl,
            String provider,
            String redirectUri,
            String codeChallenge,
            String scopes
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(authBaseUrl)
                .append("/authorize?provider=").append(urlEncode(provider))
                .append("&redirect_to=").append(urlEncode(redirectUri))
                .append("&code_challenge=").append(urlEncode(codeChallenge))
                .append("&code_challenge_method=s256");
        if (!isBlank(scopes)) {
            sb.append("&scopes=").append(urlEncode(scopes.trim()));
        }
        return sb.toString();
    }

    /**
     * Xác thực toàn diện Deep Link callback trả về từ trình duyệt OAuth.
     * Bắt buộc khớp scheme/host/path, có PKCE pending flow còn hạn và trùng sessionGeneration,
     * đồng thời từ chối mọi callback thiếu code hoặc chèn token thô (#access_token=...).
     */
    public static OAuthCallbackValidationResult validateOAuthCallback(
            String uriString,
            String expectedScheme,
            String expectedHost,
            String expectedPath,
            String expectedProvider,
            PendingOAuthFlow pendingFlow,
            long currentGeneration,
            long nowMs
    ) {
        if (isBlank(uriString)) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Không nhận được đường dẫn phản hồi OAuth."
            );
        }

        URI uri;
        try {
            uri = URI.create(uriString.trim());
        } catch (IllegalArgumentException e) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Đường dẫn phản hồi OAuth không đúng định dạng."
            );
        }

        String actualScheme = uri.getScheme() != null ? uri.getScheme() : "";
        String actualHost = uri.getHost() != null ? uri.getHost() : "";
        String actualPath = uri.getPath() != null ? uri.getPath() : "";
        if (!expectedScheme.equalsIgnoreCase(actualScheme)
                || !expectedHost.equalsIgnoreCase(actualHost)
                || !expectedPath.equals(actualPath)) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Đường dẫn callback OAuth không khớp ứng dụng Yumie."
            );
        }

        Map<String, String> queryParams = parseEncodedParams(uri.getRawQuery());
        Map<String, String> fragmentParams = parseEncodedParams(uri.getRawFragment());

        String error = firstNonEmpty(queryParams.get("error"), fragmentParams.get("error"));
        String errorCode = firstNonEmpty(queryParams.get("error_code"), fragmentParams.get("error_code"));
        String errorDesc = firstNonEmpty(
                queryParams.get("error_description"),
                fragmentParams.get("error_description")
        );

        if (!isBlank(error) || !isBlank(errorCode) || !isBlank(errorDesc)) {
            String errLower = error != null ? error.toLowerCase(Locale.ROOT) : "";
            String codeLower = errorCode != null ? errorCode.toLowerCase(Locale.ROOT) : "";
            String descLower = errorDesc != null ? errorDesc.toLowerCase(Locale.ROOT) : "";

            if ("access_denied".equals(errLower) || "access_denied".equals(codeLower)
                    || descLower.contains("user denied") || descLower.contains("cancelled")
                    || descLower.contains("canceled")) {
                return OAuthCallbackValidationResult.error(
                        CallbackStatus.CANCELED,
                        "Bạn đã hủy xác thực đăng nhập."
                );
            }
            if (descLower.contains("getting user email") || codeLower.contains("email")) {
                return OAuthCallbackValidationResult.error(
                        CallbackStatus.PROVIDER_NO_EMAIL,
                        "Tài khoản mạng xã hội chưa chia sẻ hoặc chưa có email hợp lệ. Vui lòng kiểm tra quyền truy cập email hoặc đăng nhập bằng email/Google."
                );
            }
            if (descLower.contains("provider is not enabled") || "unsupported_provider".equals(codeLower)) {
                return OAuthCallbackValidationResult.error(
                        CallbackStatus.PROVIDER_DISABLED,
                        "Đăng nhập " + (isBlank(expectedProvider) ? "mạng xã hội" : expectedProvider)
                                + " hiện chưa được bật trên Supabase."
                );
            }
            if (descLower.contains("identity") || descLower.contains("already exists")
                    || descLower.contains("manual linking") || descLower.contains("unverified")) {
                return OAuthCallbackValidationResult.error(
                        CallbackStatus.IDENTITY_CONFLICT,
                        "Không thể liên kết danh tính tự động với tài khoản hiện có (email chưa xác minh hoặc xung đột tài khoản)."
                );
            }
            String detail = !isBlank(errorDesc) ? errorDesc : (!isBlank(errorCode) ? errorCode : error);
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.SERVER_ERROR,
                    "Xác thực OAuth thất bại: " + detail
            );
        }

        String code = queryParams.get("code");
        if (isBlank(code)) {
            String injectedToken = firstNonEmpty(
                    fragmentParams.get("access_token"),
                    queryParams.get("access_token")
            );
            if (!isBlank(injectedToken)) {
                return OAuthCallbackValidationResult.error(
                        CallbackStatus.INVALID_CALLBACK,
                        "Phản hồi OAuth không dùng mã PKCE hợp lệ và đã bị từ chối."
                );
            }
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Callback OAuth thiếu mã xác thực PKCE."
            );
        }

        if (pendingFlow == null || isBlank(pendingFlow.codeVerifier)) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Không tìm thấy phiên PKCE đang chờ hoặc callback đã hết hiệu lực."
            );
        }

        if (!isBlank(expectedProvider) && !expectedProvider.equalsIgnoreCase(pendingFlow.provider)) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Nhà cung cấp OAuth trong callback không khớp phiên đang chờ."
            );
        }

        if (pendingFlow.sessionGeneration != currentGeneration) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Phiên người dùng đã thay đổi trước khi hoàn tất đăng nhập OAuth."
            );
        }

        long ageMs = nowMs - pendingFlow.createdAtMs;
        if (ageMs < -60_000L || ageMs > PENDING_FLOW_TTL_MS) {
            return OAuthCallbackValidationResult.error(
                    CallbackStatus.INVALID_CALLBACK,
                    "Phiên xác thực OAuth đã quá hạn. Vui lòng thử đăng nhập lại."
            );
        }

        return OAuthCallbackValidationResult.valid(code.trim(), pendingFlow.codeVerifier.trim());
    }

    /**
     * Trích xuất URL avatar HTTPS an toàn từ user_metadata của Google / Facebook.
     */
    public static String extractSafeAvatarUrl(JSONObject meta) {
        if (meta == null) {
            return null;
        }
        String candidate = optCleanHttpsUrl(meta, "avatar_url");
        if (candidate != null) {
            return candidate;
        }
        candidate = optCleanHttpsUrl(meta, "picture");
        if (candidate != null) {
            return candidate;
        }
        JSONObject pictureObj = meta.optJSONObject("picture");
        if (pictureObj != null) {
            JSONObject dataObj = pictureObj.optJSONObject("data");
            if (dataObj != null) {
                return optCleanHttpsUrl(dataObj, "url");
            }
        }
        return null;
    }

    public static Map<String, String> parseEncodedParams(String rawParams) {
        Map<String, String> result = new HashMap<>();
        if (isBlank(rawParams)) {
            return result;
        }
        String[] pairs = rawParams.split("&");
        for (String pair : pairs) {
            if (pair == null || pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawVal = eq >= 0 ? pair.substring(eq + 1) : "";
            String key = urlDecode(rawKey).trim();
            String val = urlDecode(rawVal).trim();
            if (!key.isEmpty()) {
                result.put(key, val);
            }
        }
        return result;
    }

    private static String optCleanHttpsUrl(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        Object raw = obj.opt(key);
        if (!(raw instanceof String)) {
            return null;
        }
        String trimmed = ((String) raw).trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed) || trimmed.length() > 2048) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://")) {
            return null;
        }
        return trimmed;
    }

    private static String toLowerHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            int v = b & 0xff;
            if (v < 16) {
                sb.append('0');
            }
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    private static final char[] BASE64_URL_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();

    private static String base64UrlNoPad(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(((bytes.length + 2) / 3) * 4);
        int i = 0;
        while (i < bytes.length) {
            int b0 = bytes[i++] & 0xff;
            out.append(BASE64_URL_ALPHABET[b0 >>> 2]);
            if (i < bytes.length) {
                int b1 = bytes[i++] & 0xff;
                out.append(BASE64_URL_ALPHABET[((b0 & 0x03) << 4) | (b1 >>> 4)]);
                if (i < bytes.length) {
                    int b2 = bytes[i++] & 0xff;
                    out.append(BASE64_URL_ALPHABET[((b1 & 0x0f) << 2) | (b2 >>> 6)]);
                    out.append(BASE64_URL_ALPHABET[b2 & 0x3f]);
                } else {
                    out.append(BASE64_URL_ALPHABET[(b1 & 0x0f) << 2]);
                }
            } else {
                out.append(BASE64_URL_ALPHABET[(b0 & 0x03) << 4]);
            }
        }
        return out.toString();
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value != null ? value : "", "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 unavailable", e);
        }
    }

    private static String urlDecode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            return java.net.URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return value;
        }
    }

    private static String firstNonEmpty(String a, String b) {
        if (!isBlank(a)) {
            return a.trim();
        }
        return !isBlank(b) ? b.trim() : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}

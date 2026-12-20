package com.example.yumie.utils;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Hỗ trợ chuẩn hóa và kiểm tra bảo mật cho Google Sign-In:
 * - Tạo cặp rawNonce / SHA-256 hex hashedNonce cho Google Credential Manager + Supabase id_token.
 * - Kiểm tra định dạng Google Web Client ID và trích xuất URL avatar HTTPS an toàn.
 * - Không lưu bất kỳ Client Secret, mật khẩu hay token vào mã nguồn.
 */
public final class AuthOAuthHelper {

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

    /**
     * Trích xuất URL avatar HTTPS an toàn từ user_metadata của Google.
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

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}

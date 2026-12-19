package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import com.example.yumie.models.User;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Quản lý phiên đăng nhập cục bộ của Yumie với khóa đồng bộ dùng chung giữa mọi instance:
 * - Trạng thái đăng nhập và dữ liệu hồ sơ không nhạy cảm lưu trong SharedPreferences thường.
 * - Access token và refresh token được mã hóa AES-GCM bằng khóa AndroidKeyStore.
 * - Dùng session_generation để chặn callback phiên cũ ghi đè sau khi logout hoặc đổi tài khoản.
 * - Tuyệt đối không lưu mật khẩu và không ghi token vào Logcat.
 */
public class SessionHelper {

    public interface TokenCipher {
        String encrypt(String plainText);

        String decrypt(String cipherText);
    }

    private static final String TAG = "YumieSessionHelper";
    private static final Object SESSION_LOCK = new Object();
    private static final java.util.concurrent.atomic.AtomicLong AVATAR_SYNC_VERSION =
            new java.util.concurrent.atomic.AtomicLong(0L);

    public static long getAvatarSyncVersion() {
        return AVATAR_SYNC_VERSION.get();
    }

    public static long bumpAvatarSyncVersion() {
        return AVATAR_SYNC_VERSION.incrementAndGet();
    }

    public static final String PREF_SESSION = "yumie_session_prefs";
    public static final String PREF_TOKENS = "yumie_secure_tokens";

    private static final String KEY_IS_LOGGED_IN = "is_logged_in";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_DISPLAY_NAME = "display_name";
    private static final String KEY_AVATAR_URL = "avatar_url";
    private static final String KEY_CREATED_AT = "created_at";
    private static final String KEY_EXPIRES_AT_SEC = "expires_at_sec";
    private static final String KEY_SESSION_GENERATION = "session_generation";

    private static final String KEY_ACCESS_TOKEN_ENC = "access_token_enc";
    private static final String KEY_REFRESH_TOKEN_ENC = "refresh_token_enc";
    private static final String KEY_TOKEN_GENERATION = "token_generation";
    private static final String KEY_TOKEN_USER_ID = "token_user_id";

    private static final long EXPIRY_SAFETY_WINDOW_SEC = 60L;

    private final SharedPreferences sessionPrefs;
    private final SharedPreferences tokenPrefs;
    private final TokenCipher tokenCipher;

    public SessionHelper(Context context) {
        this(
                context.getApplicationContext().getSharedPreferences(PREF_SESSION, Context.MODE_PRIVATE),
                context.getApplicationContext().getSharedPreferences(PREF_TOKENS, Context.MODE_PRIVATE),
                new AndroidKeystoreTokenCipher()
        );
    }

    public SessionHelper(
            SharedPreferences sessionPrefs,
            SharedPreferences tokenPrefs,
            TokenCipher tokenCipher
    ) {
        this.sessionPrefs = sessionPrefs;
        this.tokenPrefs = tokenPrefs;
        this.tokenCipher = tokenCipher;
    }

    /**
     * Trả về thế hệ phiên hiện tại để phát hiện logout hoặc đổi tài khoản trong lúc request đang chạy.
     */
    public long getSessionGeneration() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L);
        }
    }

    /**
     * Lưu phiên mới (login / signup) và tăng session_generation.
     * Trả về true chỉ khi cả hai token được mã hóa và ghi toàn vẹn xuống lưu trữ cục bộ.
     */
    public boolean saveSession(
            String accessToken,
            String refreshToken,
            long expiresAtSeconds,
            User user
    ) {
        return persistSessionInternal(false, -1L, accessToken, refreshToken, expiresAtSeconds, user);
    }

    /**
     * Lưu phiên sau khi refresh token; từ chối ghi nếu thế hệ phiên đã thay đổi (ví dụ đã logout/đổi tài khoản).
     */
    public boolean saveRefreshedSession(
            long expectedGeneration,
            String accessToken,
            String refreshToken,
            long expiresAtSeconds,
            User user
    ) {
        return persistSessionInternal(true, expectedGeneration, accessToken, refreshToken, expiresAtSeconds, user);
    }

    private boolean persistSessionInternal(
            boolean requireMatchingGeneration,
            long expectedGeneration,
            String accessToken,
            String refreshToken,
            long expiresAtSeconds,
            User user
    ) {
        if (user == null || isBlank(user.getId()) || isBlank(accessToken) || isBlank(refreshToken)) {
            return false;
        }

        String encryptedAccess = tokenCipher.encrypt(accessToken.trim());
        String encryptedRefresh = tokenCipher.encrypt(refreshToken.trim());
        if (isBlank(encryptedAccess) || isBlank(encryptedRefresh)) {
            return false;
        }

        synchronized (SESSION_LOCK) {
            long currentGen = sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L);
            if (requireMatchingGeneration && currentGen != expectedGeneration) {
                return false;
            }
            if (requireMatchingGeneration && !sessionPrefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
                return false;
            }

            long nextGen = requireMatchingGeneration ? currentGen : (currentGen + 1L);
            String cleanUserId = user.getId().trim();

            if (!requireMatchingGeneration) {
                // Pha 1 (đăng nhập mới): vô hiệu hóa cờ logged_in cũ trước khi ghi token mới,
                // ngăn trạng thái pha trộn User A + Token B nếu ứng dụng chết giữa hai lần commit.
                boolean preCleared = sessionPrefs.edit()
                        .putBoolean(KEY_IS_LOGGED_IN, false)
                        .putLong(KEY_SESSION_GENERATION, nextGen)
                        .commit();
                if (!preCleared) {
                    return false;
                }
            }

            SharedPreferences.Editor tokenEditor = tokenPrefs.edit();
            tokenEditor.putString(KEY_ACCESS_TOKEN_ENC, encryptedAccess);
            tokenEditor.putString(KEY_REFRESH_TOKEN_ENC, encryptedRefresh);
            tokenEditor.putLong(KEY_TOKEN_GENERATION, nextGen);
            tokenEditor.putString(KEY_TOKEN_USER_ID, cleanUserId);
            boolean tokensSaved = tokenEditor.commit();
            if (!tokensSaved) {
                tokenPrefs.edit().clear().commit();
                if (!requireMatchingGeneration) {
                    sessionPrefs.edit().clear().putLong(KEY_SESSION_GENERATION, nextGen + 1L).commit();
                }
                return false;
            }

            SharedPreferences.Editor sessionEditor = sessionPrefs.edit();
            sessionEditor.putBoolean(KEY_IS_LOGGED_IN, true);
            sessionEditor.putLong(KEY_SESSION_GENERATION, nextGen);
            sessionEditor.putString(KEY_USER_ID, cleanUserId);
            putOrRemoveString(sessionEditor, KEY_EMAIL, user.getEmail());
            if (requireMatchingGeneration) {
                // Làm mới token không bao giờ được ghi đè tên/ảnh đại diện đã tùy chỉnh hoặc đã xóa từ profiles
                if (!sessionPrefs.contains(KEY_DISPLAY_NAME)) {
                    putOrRemoveString(sessionEditor, KEY_DISPLAY_NAME, user.getDisplayName());
                }
            } else {
                putOrRemoveString(sessionEditor, KEY_DISPLAY_NAME, user.getDisplayName());
                putOrRemoveString(sessionEditor, KEY_AVATAR_URL, user.getAvatarUrl());
            }
            putOrRemoveString(sessionEditor, KEY_CREATED_AT, user.getCreatedAt());
            sessionEditor.putLong(KEY_EXPIRES_AT_SEC, expiresAtSeconds);
            boolean sessionSaved = sessionEditor.commit();

            if (!sessionSaved) {
                // Tránh trạng thái chỉ lưu một phần token mà thiếu metadata phiên.
                tokenPrefs.edit().clear().commit();
                sessionPrefs.edit().clear().putLong(KEY_SESSION_GENERATION, nextGen + 1L).commit();
                return false;
            }
            return true;
        }
    }

    /**
     * Cập nhật thông tin hồ sơ chỉ khi phiên vẫn thuộc đúng thế hệ và đúng user_id.
     */
    public boolean updateProfileInfo(User user, long expectedGeneration) {
        if (user == null || isBlank(user.getId())) {
            return false;
        }
        synchronized (SESSION_LOCK) {
            long currentGen = sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L);
            if (currentGen != expectedGeneration || !sessionPrefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
                return false;
            }
            String currentUserId = sessionPrefs.getString(KEY_USER_ID, null);
            if (currentUserId == null || !currentUserId.equals(user.getId().trim())) {
                return false;
            }

            SharedPreferences.Editor editor = sessionPrefs.edit();
            if (!isBlank(user.getEmail())) {
                editor.putString(KEY_EMAIL, user.getEmail().trim());
            }
            putOrRemoveString(editor, KEY_DISPLAY_NAME, user.getDisplayName());
            putOrRemoveString(editor, KEY_AVATAR_URL, user.getAvatarUrl());
            putOrRemoveString(editor, KEY_CREATED_AT, user.getCreatedAt());
            return editor.commit();
        }
    }

    /**
     * Giữ overload tương thích cũ nếu chỉ cập nhật hồ sơ của phiên hiện hành.
     */
    public boolean updateProfileInfo(User user) {
        return updateProfileInfo(user, getSessionGeneration());
    }

    /**
     * Xóa sạch token và thông tin phiên, đồng thời tăng session_generation để vô hiệu hóa các callback cũ.
     */
    public long clearSession() {
        synchronized (SESSION_LOCK) {
            long nextGen = sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L) + 1L;
            tokenPrefs.edit().clear().commit();
            sessionPrefs.edit()
                    .clear()
                    .putLong(KEY_SESSION_GENERATION, nextGen)
                    .commit();
            FavoriteSessionCache.clear();
            return nextGen;
        }
    }

    /**
     * Xóa phiên chỉ khi thế hệ hiện tại khớp với thế hệ đã gửi request lỗi (tránh request cũ xóa phiên mới).
     */
    public boolean clearSessionIfGenerationMatches(long expectedGeneration) {
        synchronized (SESSION_LOCK) {
            long currentGen = sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L);
            if (currentGen != expectedGeneration) {
                return false;
            }
            clearSession();
            return true;
        }
    }

    private boolean isTokenBindingConsistentLocked() {
        boolean loggedInFlag = sessionPrefs.getBoolean(KEY_IS_LOGGED_IN, false);
        String userId = sessionPrefs.getString(KEY_USER_ID, null);
        if (!loggedInFlag || isBlank(userId)) {
            return false;
        }
        long sessionGen = sessionPrefs.getLong(KEY_SESSION_GENERATION, 0L);
        long tokenGen = tokenPrefs.getLong(KEY_TOKEN_GENERATION, -1L);
        String tokenUid = tokenPrefs.getString(KEY_TOKEN_USER_ID, null);
        return sessionGen > 0L
                && tokenGen == sessionGen
                && tokenUid != null
                && tokenUid.equals(userId.trim());
    }

    /**
     * Kiểm tra cục bộ xem thiết bị có phiên hợp lệ đầy đủ (cả access_token và refresh_token) hay không.
     * Lưu ý: đây KHÔNG phải bằng chứng xác thực phía server hay phân quyền.
     */
    public boolean hasSavedSession() {
        synchronized (SESSION_LOCK) {
            if (!isTokenBindingConsistentLocked()) {
                return false;
            }
            return !isBlank(getAccessTokenInternal()) && !isBlank(getRefreshTokenInternal());
        }
    }

    public boolean isLoggedInFlag() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getBoolean(KEY_IS_LOGGED_IN, false);
        }
    }

    public String getUserId() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getString(KEY_USER_ID, null);
        }
    }

    public String getEmail() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getString(KEY_EMAIL, null);
        }
    }

    public String getDisplayName() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getString(KEY_DISPLAY_NAME, null);
        }
    }

    public String getAvatarUrl() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getString(KEY_AVATAR_URL, null);
        }
    }

    public String getCreatedAt() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getString(KEY_CREATED_AT, null);
        }
    }

    public long getExpiresAtSeconds() {
        synchronized (SESSION_LOCK) {
            return sessionPrefs.getLong(KEY_EXPIRES_AT_SEC, 0L);
        }
    }

    public String getAccessToken() {
        synchronized (SESSION_LOCK) {
            if (!isTokenBindingConsistentLocked()) {
                return null;
            }
            return getAccessTokenInternal();
        }
    }

    public String getRefreshToken() {
        synchronized (SESSION_LOCK) {
            if (!isTokenBindingConsistentLocked()) {
                return null;
            }
            return getRefreshTokenInternal();
        }
    }

    private String getAccessTokenInternal() {
        String encrypted = tokenPrefs.getString(KEY_ACCESS_TOKEN_ENC, null);
        if (isBlank(encrypted)) {
            return null;
        }
        return tokenCipher.decrypt(encrypted);
    }

    private String getRefreshTokenInternal() {
        String encrypted = tokenPrefs.getString(KEY_REFRESH_TOKEN_ENC, null);
        if (isBlank(encrypted)) {
            return null;
        }
        return tokenCipher.decrypt(encrypted);
    }

    public boolean isAccessTokenValid() {
        return isAccessTokenValid(System.currentTimeMillis() / 1000L);
    }

    public boolean isAccessTokenValid(long nowEpochSeconds) {
        synchronized (SESSION_LOCK) {
            if (!isTokenBindingConsistentLocked()) {
                return false;
            }
            String accessToken = getAccessTokenInternal();
            long expiresAt = sessionPrefs.getLong(KEY_EXPIRES_AT_SEC, 0L);
            if (isBlank(accessToken) || expiresAt <= 0L) {
                return false;
            }
            return nowEpochSeconds < (expiresAt - EXPIRY_SAFETY_WINDOW_SEC);
        }
    }

    public boolean canRefreshSession() {
        synchronized (SESSION_LOCK) {
            return isTokenBindingConsistentLocked()
                    && !isBlank(getRefreshTokenInternal());
        }
    }

    public User getCurrentUser() {
        synchronized (SESSION_LOCK) {
            if (!isTokenBindingConsistentLocked()) {
                return null;
            }
            String userId = sessionPrefs.getString(KEY_USER_ID, null);
            if (isBlank(userId)) {
                return null;
            }
            return new User(
                    userId,
                    sessionPrefs.getString(KEY_EMAIL, null),
                    sessionPrefs.getString(KEY_DISPLAY_NAME, null),
                    sessionPrefs.getString(KEY_AVATAR_URL, null),
                    sessionPrefs.getString(KEY_CREATED_AT, null)
            );
        }
    }

    private static void putOrRemoveString(SharedPreferences.Editor editor, String key, String value) {
        if (!isBlank(value)) {
            editor.putString(key, value.trim());
        } else {
            editor.remove(key);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Mã hóa & giải mã token bằng khóa bí mật AES-256-GCM lưu trong AndroidKeyStore.
     */
    public static class AndroidKeystoreTokenCipher implements TokenCipher {

        private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
        private static final String KEY_ALIAS = "yumie_auth_token_key";
        private static final String TRANSFORMATION = "AES/GCM/NoPadding";
        private static final int GCM_TAG_LENGTH_BITS = 128;

        @Override
        public String encrypt(String plainText) {
            if (isBlank(plainText)) {
                return null;
            }
            try {
                SecretKey key = getOrCreateSecretKey();
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.ENCRYPT_MODE, key);
                byte[] iv = cipher.getIV();
                byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
                String ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP);
                String dataBase64 = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP);
                return ivBase64 + ":" + dataBase64;
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public String decrypt(String cipherText) {
            if (isBlank(cipherText)) {
                return null;
            }
            try {
                String[] parts = cipherText.split(":", 2);
                if (parts.length != 2) {
                    return null;
                }
                byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
                byte[] encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP);

                SecretKey key = getOrCreateSecretKey();
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
                cipher.init(Cipher.DECRYPT_MODE, key, spec);
                byte[] plainBytes = cipher.doFinal(encryptedBytes);
                return new String(plainBytes, StandardCharsets.UTF_8);
            } catch (Exception e) {
                return null;
            }
        }

        private SecretKey getOrCreateSecretKey() throws Exception {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
                if (entry instanceof KeyStore.SecretKeyEntry) {
                    return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
                }
            }

            KeyGenerator keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER
            );
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
            )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build();
            keyGenerator.init(spec);
            return keyGenerator.generateKey();
        }
    }
}

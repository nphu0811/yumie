package com.example.yumie;

import android.content.SharedPreferences;

import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.utils.SessionHelper;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests Phase 9.2.3 cho quản lý ảnh đại diện:
 * - Xác thực URL bucket riêng user-avatars & chống giả mạo host/path.
 * - Cô lập quyền sở hữu trước khi dọn Storage (bỏ qua ảnh Google / tài khoản khác / bucket khác).
 * - Giới hạn dung lượng 2 MB cho avatar.
 * - Giữ nguyên avatar tùy chỉnh / đã xóa khi làm mới access_token.
 */
public class AvatarManagementTest {

    private static final String BASE = SupabaseConfig.SUPABASE_URL;
    private static final String UID_A = "aaaaaaaa-1111-4111-8111-111111111111";
    private static final String UID_B = "bbbbbbbb-2222-4222-8222-222222222222";
    private static final String IMG_UUID = "12345678-1234-4123-8123-1234567890ab";

    @Test
    public void picassoHelper_authenticatesStrictUserAvatarUrlsAndRejectsSpoofs() {
        String validAvatar = BASE + "/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/" + IMG_UUID + ".jpg";
        assertTrue(PicassoHelper.isPrivateStorageImageUrl(validAvatar, BASE));

        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "http://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/" + IMG_UUID + ".jpg",
                BASE
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://piwsivlnxrmxltcdihch.supabase.co.evil.com/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/" + IMG_UUID + ".jpg",
                BASE
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://user@piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/" + IMG_UUID + ".jpg",
                BASE
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                BASE + "/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/../" + IMG_UUID + ".jpg",
                BASE
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                BASE + "/storage/v1/object/authenticated/user-avatars/users/" + UID_A + "/%2e%2e/" + IMG_UUID + ".jpg",
                BASE
        ));
    }

    @Test
    public void storageHelper_extractOwnedAvatarPathEnforcesOwnershipAndBucket() {
        String ownAvatarUrl = StorageHelper.buildPrivateUserAvatarUrl("users/" + UID_A + "/" + IMG_UUID + ".jpg");
        assertEquals("users/" + UID_A + "/" + IMG_UUID + ".jpg", StorageHelper.extractOwnedUserAvatarPath(UID_A, ownAvatarUrl));

        // Tài khoản B không được nhận quyền dọn avatar của A
        assertNull(StorageHelper.extractOwnedUserAvatarPath(UID_B, ownAvatarUrl));

        // Ảnh Google, ảnh công thức, hoặc ảnh hệ thống không bao giờ bị hiểu nhầm là avatar owned
        assertNull(StorageHelper.extractOwnedUserAvatarPath(UID_A, "https://lh3.googleusercontent.com/a/avatar=s96-c"));
        assertNull(StorageHelper.extractOwnedUserAvatarPath(
                UID_A,
                StorageHelper.buildPrivateUserImageUrl("users/" + UID_A + "/" + IMG_UUID + ".jpg")
        ));
        assertNull(StorageHelper.extractOwnedUserAvatarPath(
                UID_A,
                BASE + "/storage/v1/object/public/recipe-images/system/" + IMG_UUID + ".jpg"
        ));
    }

    @Test
    public void avatarSizeBounds_enforce2MbLimit() {
        assertFalse(StorageHelper.isAllowedAvatarSize(0L));
        assertFalse(StorageHelper.isAllowedAvatarSize(-10L));
        assertTrue(StorageHelper.isAllowedAvatarSize(180 * 1024L));
        assertTrue(StorageHelper.isAllowedAvatarSize(StorageHelper.MAX_AVATAR_SIZE_BYTES));
        assertFalse(StorageHelper.isAllowedAvatarSize(StorageHelper.MAX_AVATAR_SIZE_BYTES + 1L));
    }

    @Test
    public void sessionRefresh_preservesCustomAndDeletedAvatarAgainstOAuthMetadataOverwrite() {
        InMemoryPrefs sessionPrefs = new InMemoryPrefs();
        InMemoryPrefs tokenPrefs = new InMemoryPrefs();
        SessionHelper helper = new SessionHelper(
                sessionPrefs,
                tokenPrefs,
                new SessionHelper.TokenCipher() {
                    @Override
                    public String encrypt(String plain) {
                        return "enc:" + plain;
                    }

                    @Override
                    public String decrypt(String cipher) {
                        return cipher != null && cipher.startsWith("enc:") ? cipher.substring(4) : null;
                    }
                }
        );

        String customAvatar = StorageHelper.buildPrivateUserAvatarUrl("users/" + UID_A + "/" + IMG_UUID + ".jpg");
        User initial = new User(UID_A, "google@example.com", "Chef Tùy Chỉnh", customAvatar, null);
        assertTrue(helper.saveSession("jwt-1", "ref-1", 5000L, initial));
        long gen = helper.getSessionGeneration();

        // Khi token refresh trả về Google avatar mặc định, SessionHelper phải giữ nguyên customAvatar
        User oauthMetaPayload = new User(UID_A, "google@example.com", "Google Name", "https://lh3.googleusercontent.com/stale", null);
        assertTrue(helper.saveRefreshedSession(gen, "jwt-2", "ref-2", 6000L, oauthMetaPayload));
        assertEquals(customAvatar, helper.getAvatarUrl());
        assertEquals("Chef Tùy Chỉnh", helper.getCurrentUser().getDisplayName());

        // Khi người dùng chủ động xóa avatar (null) rồi refresh token, vẫn phải giữ null
        User deletedAvatarUser = new User(UID_A, "google@example.com", "Chef Tùy Chỉnh", null, null);
        assertTrue(helper.updateProfileInfo(deletedAvatarUser, gen));
        assertNull(helper.getAvatarUrl());
        assertTrue(helper.saveRefreshedSession(gen, "jwt-3", "ref-3", 7000L, oauthMetaPayload));
        assertNull(helper.getAvatarUrl());
    }

    private static class InMemoryPrefs implements SharedPreferences {
        private final Map<String, Object> map = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(map); }
        @Override public String getString(String k, String def) { return map.get(k) instanceof String ? (String) map.get(k) : def; }
        @Override @SuppressWarnings("unchecked") public Set<String> getStringSet(String k, Set<String> def) { return map.get(k) instanceof Set ? (Set<String>) map.get(k) : def; }
        @Override public int getInt(String k, int def) { return map.get(k) instanceof Integer ? (Integer) map.get(k) : def; }
        @Override public long getLong(String k, long def) { return map.get(k) instanceof Long ? (Long) map.get(k) : def; }
        @Override public float getFloat(String k, float def) { return map.get(k) instanceof Float ? (Float) map.get(k) : def; }
        @Override public boolean getBoolean(String k, boolean def) { return map.get(k) instanceof Boolean ? (Boolean) map.get(k) : def; }
        @Override public boolean contains(String k) { return map.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> adds = new HashMap<>();
                private final Set<String> dels = new HashSet<>();
                private boolean wipe = false;

                @Override public Editor putString(String k, String v) { if (v == null) dels.add(k); else adds.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { if (v == null) dels.add(k); else adds.put(k, new HashSet<>(v)); return this; }
                @Override public Editor putInt(String k, int v) { adds.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { adds.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { adds.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { adds.put(k, v); return this; }
                @Override public Editor remove(String k) { dels.add(k); adds.remove(k); return this; }
                @Override public Editor clear() { wipe = true; adds.clear(); dels.clear(); return this; }
                @Override public boolean commit() {
                    if (wipe) map.clear();
                    for (String k : dels) map.remove(k);
                    map.putAll(adds);
                    return true;
                }
                @Override public void apply() { commit(); }
            };
        }
    }
}

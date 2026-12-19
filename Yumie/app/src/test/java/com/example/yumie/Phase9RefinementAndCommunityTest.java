package com.example.yumie;

import android.content.SharedPreferences;

import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.utils.AccountInputValidator;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.ThemeHelper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị cho Phase 8.4 + 9.1 + 9.2:
 * - AccountInputValidator (so sánh baseline, định dạng SĐT/ngày sinh, bật/tắt Cập nhật).
 * - ThemeHelper (lưu/đọc trạng thái Light/Dark từ SharedPreferences).
 * - RecipeDAO.appendUniqueById (chống trùng lặp phân trang/cuộn vô hạn).
 * - RecipeDisplayHelper (8 danh mục mới, nhãn Công khai/Riêng tư/Nháp/Đã gỡ, tên tác giả).
 * - StorageHelper private bucket user-recipe-images vs legacy recipe-images.
 */
public class Phase9RefinementAndCommunityTest {

    @Test
    public void accountInputValidator_enablesUpdateOnlyOnValidMeaningfulChanges() {
        AccountInputValidator.AccountBaseline baseline =
                new AccountInputValidator.AccountBaseline("Minh Anh", "0901234567", "1999-05-20");

        // Không thay đổi hoặc chỉ thừa khoảng trắng -> không bật nút Cập nhật
        assertFalse(AccountInputValidator.canEnableUpdateButton(
                baseline, "  Minh   Anh ", "0901234567 ", "1999-05-20"
        ));

        // Tên rỗng hoặc SĐT / ngày sinh sai định dạng -> luôn tắt nút
        assertFalse(AccountInputValidator.canEnableUpdateButton(baseline, "  ", "0901234567", "1999-05-20"));
        assertFalse(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh 2", "abc", "1999-05-20"));
        assertFalse(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh", "0901234567", "2099-01-01"));
        assertFalse(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh", "0901234567", "2000-02-30"));
        assertFalse(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh", "0901234567", "1899-12-31"));

        // Thay đổi hợp lệ (hoặc xóa trống trường tùy chọn) -> bật nút Cập nhật
        assertTrue(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh Mới", "0901234567", "1999-05-20"));
        assertTrue(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh", "", "1999-05-20"));
        assertTrue(AccountInputValidator.canEnableUpdateButton(baseline, "Minh Anh", "0901234567", ""));
    }

    @Test
    public void themeHelper_persistsDarkModeFlagInSharedPreferences() {
        Map<String, Object> store = new HashMap<>();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("putBoolean".equals(name)) {
                        store.put((String) args[0], args[1]);
                        return proxy;
                    }
                    if ("commit".equals(name)) {
                        return true;
                    }
                    return null;
                }
        );
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getBoolean".equals(name)) {
                        Object val = store.get((String) args[0]);
                        return val instanceof Boolean ? val : args[1];
                    }
                    if ("edit".equals(name)) {
                        return editor;
                    }
                    return null;
                }
        );

        assertFalse(ThemeHelper.isDarkModeSavedInPrefs(prefs));
        ThemeHelper.saveDarkModeToPrefs(prefs, true);
        assertTrue(ThemeHelper.isDarkModeSavedInPrefs(prefs));
        ThemeHelper.saveDarkModeToPrefs(prefs, false);
        assertFalse(ThemeHelper.isDarkModeSavedInPrefs(prefs));
    }

    @Test
    public void recipeDaoAppendUniqueById_deduplicatesWithoutBreakingOrder() {
        Recipe r1 = new Recipe();
        r1.setId("11111111-1111-4111-8111-111111111111");
        r1.setTitle("Phở bò");
        Recipe r2 = new Recipe();
        r2.setId("22222222-2222-4222-8222-222222222222");
        r2.setTitle("Bún chả");
        Recipe dup1 = new Recipe();
        dup1.setId("11111111-1111-4111-8111-111111111111");
        dup1.setTitle("Phở bò trùng");
        Recipe r3 = new Recipe();
        r3.setId("33333333-3333-4333-8333-333333333333");
        r3.setTitle("Cơm tấm");

        ArrayList<Recipe> target = new ArrayList<>();
        target.add(r1);
        int added = RecipeDAO.appendUniqueById(target, Arrays.asList(dup1, r2, r3, dup1));
        assertEquals(2, added);
        assertEquals(3, target.size());
        assertEquals("Phở bò", target.get(0).getTitle());
        assertEquals("Bún chả", target.get(1).getTitle());
        assertEquals("Cơm tấm", target.get(2).getTitle());
    }

    @Test
    public void displayHelper_formatsCategoriesAndPrivacyStatuses() {
        assertEquals("Thức ăn nhanh", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_FAST_FOOD));
        assertEquals("Ăn vặt", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_SNACK));
        assertEquals("Bún/Phở/Mì/Cháo", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE));
        assertEquals("Cơm", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_RICE));
        assertEquals("Món chay", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_VEGAN));
        assertEquals("Món dinh dưỡng", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_NUTRITIOUS));
        assertEquals("Tráng miệng", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_DESSERT));
        assertEquals("Món chính", RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_MAIN));

        assertEquals("Riêng tư", RecipeDisplayHelper.getPrivacyStatusLabel("published", "private"));
        assertEquals("Công khai", RecipeDisplayHelper.getPrivacyStatusLabel("published", "public"));
        assertEquals("Nháp", RecipeDisplayHelper.getPrivacyStatusLabel("draft", "private"));
        assertEquals("Đã gỡ", RecipeDisplayHelper.getPrivacyStatusLabel("removed", "private"));
        assertEquals("08/12/2026", RecipeDisplayHelper.formatPublishedDateShort("2026-12-08T01:23:45Z"));
        assertEquals("Đầu bếp Yumie", RecipeDisplayHelper.formatAuthorDisplayName("  "));
    }

    @Test
    public void storageHelper_handlesPrivateUserRecipeImagesBucketAndLegacyBucket() {
        String userId = "20000000-0000-4000-8000-000000000002";
        String path = StorageHelper.buildUserStoragePath(userId, "40000000-0000-4000-8000-000000000004", "webp");
        String privateUrl = StorageHelper.buildPrivateUserImageUrl(path);
        assertTrue(privateUrl.contains("/storage/v1/object/authenticated/user-recipe-images/"));
        assertEquals("user-recipe-images", StorageHelper.resolveBucketForImageUrl(privateUrl));
        assertEquals(path, StorageHelper.extractStoragePathFromPublicUrl(privateUrl));

        String legacyUrl = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/" + path;
        assertEquals("recipe-images", StorageHelper.resolveBucketForImageUrl(legacyUrl));
        assertEquals(path, StorageHelper.extractStoragePathFromPublicUrl(legacyUrl));
    }

    @Test
    public void picassoHelper_rejectsSpoofedHostsRedirectsTraversalAndNonHttpsPrivateUrls() {
        String base = SupabaseConfig.SUPABASE_URL;
        String validAuth = base + "/storage/v1/object/authenticated/"
                + SupabaseConfig.USER_RECIPE_IMAGES_BUCKET
                + "/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.webp";
        assertTrue(PicassoHelper.isPrivateStorageImageUrl(validAuth, base));

        // Domain prefix / userinfo / port / HTTP spoofing phải bị chặn tuyệt đối
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://piwsivlnxrmxltcdihch.supabase.co.evil.com/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://piwsivlnxrmxltcdihch.supabase.co@evil.com/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "http://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://piwsivlnxrmxltcdihch.supabase.co:8443/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                "https://evil.com/?next=" + validAuth,
                base
        ));

        // Path traversal hoặc bucket công khai cũ không được gắn Bearer token
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                base + "/storage/v1/object/authenticated/user-recipe-images/users/u/../other.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                base + "/storage/v1/object/authenticated/user-recipe-images/users/u/%2e%2e/other.jpg",
                base
        ));
        assertFalse(PicassoHelper.isPrivateStorageImageUrl(
                base + "/storage/v1/object/public/recipe-images/users/u/a.jpg",
                base
        ));
    }

    @Test
    public void authDaoReauthPayloadAndParsers_neverSendClientUserIdAndMapServerCodes() throws Exception {
        JSONObject pwdReq = AuthDAO.ReauthPayload.forPassword("secret-pass").toRequestJson();
        assertFalse(pwdReq.has("user_id"));
        assertEquals("password", pwdReq.getJSONObject("reauth").getString("method"));
        assertEquals("secret-pass", pwdReq.getJSONObject("reauth").getString("password"));

        JSONObject googleReq = AuthDAO.ReauthPayload.forGoogle("id-tok", "raw-nonce").toRequestJson();
        assertFalse(googleReq.has("user_id"));
        assertEquals("google", googleReq.getJSONObject("reauth").getString("method"));
        assertEquals("id-tok", googleReq.getJSONObject("reauth").getString("id_token"));
        assertEquals("raw-nonce", googleReq.getJSONObject("reauth").getString("nonce"));

        JSONObject retryReq = AuthDAO.ReauthPayload.forRetryOnly().toRequestJson();
        assertEquals(0, retryReq.length());

        JSONObject userJson = new JSONObject();
        userJson.put("email", "chef@example.com");
        JSONObject appMeta = new JSONObject();
        appMeta.put("providers", new JSONArray(Arrays.asList("email", "google")));
        userJson.put("app_metadata", appMeta);
        AuthDAO.AuthAccountProviders providers = AuthDAO.parseAuthUserProviders(userJson, null);
        assertTrue(providers.hasPasswordProvider);
        assertTrue(providers.hasGoogleProvider);
        assertEquals("chef@example.com", providers.email);

        AuthDAO.DeleteAccountErrorInfo reauthErr = AuthDAO.parseDeleteAccountErrorResponse(
                403, "{\"code\":\"REAUTH_MISMATCH\",\"error\":\"Google mismatch\",\"retryable\":false}"
        );
        assertTrue(reauthErr.reauthRequired);
        assertFalse(reauthErr.retryable);
        assertEquals("Google mismatch", reauthErr.message);

        AuthDAO.DeleteAccountErrorInfo retryErr = AuthDAO.parseDeleteAccountErrorResponse(
                500, "{\"code\":\"CLEANUP_INCOMPLETE\",\"error\":\"Storage partial failure\",\"retryable\":true}"
        );
        assertFalse(retryErr.reauthRequired);
        assertTrue(retryErr.retryable);

        AuthDAO.DeleteAccountErrorInfo doneErr = AuthDAO.parseDeleteAccountErrorResponse(
                409, "{\"code\":\"ALREADY_COMPLETED\",\"error\":\"Done\"}"
        );
        assertTrue(doneErr.alreadyCompleted);
        assertNotNull(doneErr.message);
    }
}

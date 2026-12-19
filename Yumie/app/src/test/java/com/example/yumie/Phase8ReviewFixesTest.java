package com.example.yumie;

import android.content.SharedPreferences;

import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.ImageValidationHelper;
import com.example.yumie.utils.RecipeFormValidator;
import com.example.yumie.utils.UserMediaJournal;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị Phase 8 cho:
 * - Idempotency + optimistic concurrency RPC payload & parser (RecipeDAO).
 * - Kiểm đếm hàng xóa thực tế qua Prefer: return=representation.
 * - Nhật ký ảnh & thao tác lưu cô lập theo người dùng (UserMediaJournal).
 * - Kiểm tra chữ ký magic bytes & giới hạn kích thước ảnh (ImageValidationHelper).
 */
public class Phase8ReviewFixesTest {

    @Test
    public void buildUserSaveRpcBody_includesPreGeneratedIdAndExpectedUpdatedAt() throws Exception {
        RecipeFormValidator.RecipeFormInput createInput = new RecipeFormValidator.RecipeFormInput();
        createInput.recipeId = "550e8400-e29b-41d4-a716-446655440000";
        createInput.expectedUpdatedAt = null;
        createInput.title = "Canh chua cá lóc";
        createInput.difficulty = "de";
        createInput.dishType = "mon_nuoc";
        createInput.mealTypes = new ArrayList<>(Collections.singletonList("trua"));
        createInput.targetStatus = "draft";

        JSONObject createBody = RecipeDAO.buildUserSaveRpcBody(createInput);
        assertEquals("550e8400-e29b-41d4-a716-446655440000", createBody.getString("p_recipe_id"));
        assertTrue(createBody.isNull("p_expected_updated_at"));

        createInput.expectedUpdatedAt = "2026-12-03T15:20:00.123456+00:00";
        JSONObject editBody = RecipeDAO.buildUserSaveRpcBody(createInput);
        assertEquals("2026-12-03T15:20:00.123456+00:00", editBody.getString("p_expected_updated_at"));
    }

    @Test
    public void parseSaveRecipeResponse_parsesJsonbAndRejectsEmptyOrMalformed() {
        String validJson = "{\"id\":\"550e8400-e29b-41d4-a716-446655440000\","
                + "\"updated_at\":\"2026-12-03T16:00:00Z\",\"status\":\"pending\"}";
        RecipeDAO.SaveRecipeResult parsed = RecipeDAO.parseSaveRecipeResponse(validJson);
        assertNotNull(parsed);
        assertEquals("550e8400-e29b-41d4-a716-446655440000", parsed.recipeId);
        assertEquals("2026-12-03T16:00:00Z", parsed.updatedAt);
        assertEquals("pending", parsed.status);

        assertNull(RecipeDAO.parseSaveRecipeResponse(""));
        assertNull(RecipeDAO.parseSaveRecipeResponse("null"));
        assertNull(RecipeDAO.parseSaveRecipeResponse("{invalid-json"));
        assertNull(RecipeDAO.parseSaveRecipeResponse("{\"updated_at\":\"2026-12-03T16:00:00Z\"}"));

        String communityJson = "{\"id\":\"550e8400-e29b-41d4-a716-446655440000\","
                + "\"updated_at\":\"2026-12-08T01:00:00Z\",\"status\":\"published\","
                + "\"visibility\":\"public\",\"category\":\"com\",\"published_at\":\"2026-12-08T01:00:00Z\"}";
        RecipeDAO.SaveRecipeResult parsedCommunity = RecipeDAO.parseSaveRecipeResponse(communityJson);
        assertNotNull(parsedCommunity);
        assertEquals("published", parsedCommunity.status);
        assertEquals("public", parsedCommunity.visibility);
        assertEquals("com", parsedCommunity.category);
    }

    @Test
    public void parseDeletedRecipeCount_neverReportsSuccessOnZeroRows() {
        assertEquals(0, RecipeDAO.parseDeletedRecipeCount("[]"));
        assertEquals(0, RecipeDAO.parseDeletedRecipeCount(""));
        assertEquals(0, RecipeDAO.parseDeletedRecipeCount("not-json"));
        assertEquals(1, RecipeDAO.parseDeletedRecipeCount("[{\"id\":\"550e8400-e29b-41d4-a716-446655440000\"}]"));
    }

    @Test
    public void imageValidationHelper_enforcesMagicBytesSizeAndDimensions() {
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        byte[] webpBytes = new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        byte[] spoofedText = "not actually a jpg".getBytes(StandardCharsets.UTF_8);

        assertTrue(ImageValidationHelper.matchesMagicBytes("image/jpeg", jpegBytes));
        assertTrue(ImageValidationHelper.matchesMagicBytes("image/jpg", jpegBytes));
        assertTrue(ImageValidationHelper.matchesMagicBytes("image/png", pngBytes));
        assertTrue(ImageValidationHelper.matchesMagicBytes("image/webp", webpBytes));

        assertFalse(ImageValidationHelper.matchesMagicBytes("image/jpeg", spoofedText));
        assertFalse(ImageValidationHelper.matchesMagicBytes("image/png", jpegBytes));
        assertFalse(ImageValidationHelper.matchesMagicBytes("application/pdf", jpegBytes));

        assertTrue(ImageValidationHelper.isAllowedDimensions(1920, 1080));
        assertTrue(ImageValidationHelper.isAllowedDimensions(8192, 8192));
        assertFalse(ImageValidationHelper.isAllowedDimensions(0, 100));
        assertFalse(ImageValidationHelper.isAllowedDimensions(8193, 100));
    }

    @Test
    public void userMediaJournal_isolatesUsersAndTracksUploadAndPendingSaveWithoutTokens() {
        InMemorySharedPreferences journalPrefs = new InMemorySharedPreferences();
        UserMediaJournal journal = new UserMediaJournal(journalPrefs);

        String userA = "20000000-0000-4000-8000-000000000002";
        String userB = "30000000-0000-4000-8000-000000000003";
        String pathA = "users/" + userA + "/40000000-0000-4000-8000-000000000004.jpg";
        String pathB = "users/" + userB + "/50000000-0000-4000-8000-000000000005.png";

        assertFalse(journal.rememberUpload(userA, new UserMediaJournal.UploadEntry(
                pathB, "https://example.supabase.co/storage/v1/object/public/recipe-images/" + pathB,
                UserMediaJournal.STATE_UPLOADING, 1000L
        )));

        assertTrue(journal.rememberUpload(userA, new UserMediaJournal.UploadEntry(
                pathA, "https://example.supabase.co/storage/v1/object/public/recipe-images/" + pathA,
                UserMediaJournal.STATE_UPLOADING, 1000L
        )));
        assertEquals(1, journal.getUploadsForUser(userA).size());
        assertEquals(0, journal.getUploadsForUser(userB).size());

        journal.rememberPendingSave(userA, new UserMediaJournal.PendingSaveOp(
                "550e8400-e29b-41d4-a716-446655440000",
                true,
                null,
                "pending",
                pathA,
                UserMediaJournal.SAVE_STATE_AMBIGUOUS,
                2000L
        ));
        UserMediaJournal.PendingSaveOp op = journal.getPendingSave(userA);
        assertNotNull(op);
        assertEquals(UserMediaJournal.SAVE_STATE_AMBIGUOUS, op.state);
        assertNull(journal.getPendingSave(userB));

        // Đảm bảo journal không bao giờ chứa access/refresh token
        String serialized = journalPrefs.getAll().toString();
        assertFalse(serialized.contains("access_token"));
        assertFalse(serialized.contains("refresh_token"));

        assertTrue(journal.forgetUpload(userA, pathA));
        assertTrue(journal.getUploadsForUser(userA).isEmpty());
        assertTrue(journal.clearPendingSave(userA));
        assertNull(journal.getPendingSave(userA));
    }

    @Test
    public void storageHelper_parsesUrlQueriesAndListDeleteVerification() {
        String urlWithQuery = "https://bovqptujxrcjqvfbqpxf.supabase.co/storage/v1/object/public/recipe-images/"
                + "users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg?t=123#frag";
        assertEquals(
                "users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg",
                StorageHelper.extractStoragePathFromPublicUrl(urlWithQuery)
        );

        String fileName = "40000000-0000-4000-8000-000000000004.jpg";
        assertTrue(StorageHelper.isObjectAbsentInListResponse("[]", fileName));
        assertTrue(StorageHelper.isObjectAbsentInListResponse("[{\"name\":\"other.jpg\"}]", fileName));
        assertFalse(StorageHelper.isObjectAbsentInListResponse("[{\"name\":\"" + fileName + "\"}]", fileName));
        assertFalse(StorageHelper.isObjectAbsentInListResponse("malformed-json", fileName));
    }

    @Test
    public void classifySaveRpcError_distinguishesPt409FromGeneric409AndP0002() {
        RecipeDAO.SaveRpcErrorClassification staleUpdate = RecipeDAO.classifySaveRpcError(
                409,
                "{\"code\":\"PT409\",\"message\":\"Công thức đã thay đổi kể từ lúc bạn mở biểu mẫu.\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.CONFLICT, staleUpdate.kind);
        assertTrue(staleUpdate.message.contains("đã thay đổi"));

        RecipeDAO.SaveRpcErrorClassification duplicateCreate = RecipeDAO.classifySaveRpcError(
                409,
                "{\"code\":\"PT409\",\"message\":\"Công thức với mã thao tác này đã tồn tại trên máy chủ.\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.CONFLICT, duplicateCreate.kind);
        assertTrue(duplicateCreate.message.contains("đã tồn tại"));
        assertFalse(duplicateCreate.message.contains("updated_at"));

        RecipeDAO.SaveRpcErrorClassification legacy40001 = RecipeDAO.classifySaveRpcError(
                400,
                "{\"code\":\"40001\",\"message\":\"old server\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.CONFLICT, legacy40001.kind);

        // HTTP 409 do lỗi unique constraint (23505) không được mặc định gán lỗi updated_at
        RecipeDAO.SaveRpcErrorClassification unique23505 = RecipeDAO.classifySaveRpcError(
                409,
                "{\"code\":\"23505\",\"message\":\"duplicate key value violates unique constraint\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.DEFINITE_ERROR, unique23505.kind);
        assertTrue(unique23505.message.contains("23505"));
        assertFalse(unique23505.message.contains("thay đổi ở phiên khác"));

        // P0002 không bị nhầm là thiếu migration 005 kể cả khi PostgREST trả HTTP 404
        RecipeDAO.SaveRpcErrorClassification notFoundP0002 = RecipeDAO.classifySaveRpcError(
                404,
                "{\"code\":\"P0002\",\"message\":\"Không tìm thấy công thức cần chỉnh sửa\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.DELEGATE_AUTH_OR_GENERIC, notFoundP0002.kind);

        RecipeDAO.SaveRpcErrorClassification missingRpc = RecipeDAO.classifySaveRpcError(
                404,
                "{\"code\":\"PGRST202\",\"message\":\"Could not find the function public.user_save_recipe\"}"
        );
        assertEquals(RecipeDAO.SaveRpcErrorKind.MISSING_RPC, missingRpc.kind);

        RecipeDAO.SaveRpcErrorClassification serverTimeout504 = RecipeDAO.classifySaveRpcError(504, "");
        assertEquals(RecipeDAO.SaveRpcErrorKind.AMBIGUOUS, serverTimeout504.kind);
    }

    @Test
    public void resolveReplacedUserImagePathForCleanup_handlesReplacementClearSameAndProtectedUrls() {
        String userA = "20000000-0000-4000-8000-000000000002";
        String userB = "30000000-0000-4000-8000-000000000003";
        String oldPathA = "users/" + userA + "/40000000-0000-4000-8000-000000000001.jpg";
        String newPathA = "users/" + userA + "/40000000-0000-4000-8000-000000000002.png";
        String oldUrlA = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/" + oldPathA;
        String newUrlA = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/" + newPathA;

        // 1. Thay ảnh mới -> trả về path cũ cần dọn sau khi commit
        assertEquals(oldPathA, StorageHelper.resolveReplacedUserImagePathForCleanup(userA, oldUrlA, newUrlA));

        // 2. Xóa ảnh khỏi công thức và lưu thành công (null) -> cũng dọn path cũ
        assertEquals(oldPathA, StorageHelper.resolveReplacedUserImagePathForCleanup(userA, oldUrlA, null));

        // 3. Giữ nguyên cùng một ảnh (kể cả khác query string) -> không xóa
        assertNull(StorageHelper.resolveReplacedUserImagePathForCleanup(userA, oldUrlA, oldUrlA + "?v=2"));

        // 4. Không bao giờ chạm ảnh system / wiki / URL ngoài / user khác
        String systemUrl = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/"
                + "system/70000000-0000-4000-8000-000000000007.jpg";
        String externalUrl = "https://upload.wikimedia.org/wikipedia/commons/sample.jpg";
        String userBUrl = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/"
                + "users/" + userB + "/50000000-0000-4000-8000-000000000005.jpg";

        assertNull(StorageHelper.resolveReplacedUserImagePathForCleanup(userA, systemUrl, newUrlA));
        assertNull(StorageHelper.resolveReplacedUserImagePathForCleanup(userA, externalUrl, newUrlA));
        assertNull(StorageHelper.resolveReplacedUserImagePathForCleanup(userA, userBUrl, newUrlA));
        assertNull(StorageHelper.resolveReplacedUserImagePathForCleanup(null, oldUrlA, newUrlA));
    }

    @Test
    public void userMediaJournalAndReconcile_trackReplacedOldImageSafelyWithoutPrematureDelete() {
        InMemorySharedPreferences journalPrefs = new InMemorySharedPreferences();
        UserMediaJournal journal = new UserMediaJournal(journalPrefs);

        String userA = "20000000-0000-4000-8000-000000000002";
        String userB = "30000000-0000-4000-8000-000000000003";
        String oldPathA = "users/" + userA + "/40000000-0000-4000-8000-000000000001.jpg";
        String newPathA = "users/" + userA + "/40000000-0000-4000-8000-000000000002.png";
        String oldUrlA = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/" + oldPathA;
        String newUrlA = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/" + newPathA;

        // PendingSaveOp mơ hồ giữ replacedImagePath cô lập theo userA
        journal.rememberPendingSave(userA, new UserMediaJournal.PendingSaveOp(
                "550e8400-e29b-41d4-a716-446655440000",
                false,
                "2026-12-07T10:00:00Z",
                "draft",
                newPathA,
                oldPathA,
                UserMediaJournal.SAVE_STATE_AMBIGUOUS,
                5000L
        ));

        UserMediaJournal.PendingSaveOp loadedA = journal.getPendingSave(userA);
        assertNotNull(loadedA);
        assertEquals(oldPathA, loadedA.replacedImagePath);
        assertNull(journal.getPendingSave(userB));

        // Khi đối chiếu: nếu server vẫn giữ ảnh cũ -> KHÔNG được xóa
        assertFalse(StorageHelper.shouldCleanupRetiredPathAfterReconcile(userA, oldPathA, oldUrlA));
        // Nếu server đã commit ảnh mới -> ĐƯỢC phép dọn ảnh cũ
        assertTrue(StorageHelper.shouldCleanupRetiredPathAfterReconcile(userA, oldPathA, newUrlA));
        // Nhưng userB không bao giờ được dọn path của userA
        assertFalse(StorageHelper.shouldCleanupRetiredPathAfterReconcile(userB, oldPathA, newUrlA));

        // Lưu STATE_RETIRED khi dọn lỗi để thử lại sau cho đúng userA; tuyệt đối không lộ token
        journal.rememberUpload(userA, new UserMediaJournal.UploadEntry(
                oldPathA, oldUrlA, UserMediaJournal.STATE_RETIRED, 6000L
        ));
        assertEquals(UserMediaJournal.STATE_RETIRED, journal.findUpload(userA, oldPathA).state);
        assertTrue(journal.getUploadsForUser(userB).isEmpty());
    }

    @Test
    public void buildStorageDeleteHeaders_omitsContentTypeAndKeepsBearerAuth() {
        Map<String, String> headers = StorageHelper.buildStorageDeleteHeaders("sample-access-token");
        assertFalse(headers.containsKey("Content-Type"));
        assertEquals("Bearer sample-access-token", headers.get("Authorization"));
        assertNotNull(headers.get("apikey"));
    }

    private static class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> store = new HashMap<>();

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

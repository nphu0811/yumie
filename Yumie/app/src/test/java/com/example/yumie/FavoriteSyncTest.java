package com.example.yumie;

import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị cho đồng bộ trạng thái Yêu thích theo session_generation
 * và xử lý JSON public.favorites (bao gồm món bị ẩn hoặc không còn khả dụng).
 */
public class FavoriteSyncTest {

    @Before
    public void setUp() {
        FavoriteSessionCache.clear();
    }

    @After
    public void tearDown() {
        FavoriteSessionCache.clear();
    }

    @Test
    public void favoriteSessionCache_isolatesSessionsByGeneration() {
        FavoriteSessionCache.replaceAll(1L, Arrays.asList("r-1", "r-2"));
        assertTrue(FavoriteSessionCache.isLoadedForGeneration(1L));
        assertTrue(FavoriteSessionCache.isFavorite(1L, "r-1"));
        assertTrue(FavoriteSessionCache.isFavorite(1L, "r-2"));

        // Khi đổi sang tài khoản mới (session_generation = 2), cache cũ phải được cô lập
        assertFalse(FavoriteSessionCache.isLoadedForGeneration(2L));
        assertFalse(FavoriteSessionCache.isFavorite(2L, "r-1"));
        assertTrue(FavoriteSessionCache.getSnapshot(2L).isEmpty());
    }

    @Test
    public void favoriteSessionCache_doubleTapLockPreventsDuplicateMutation() {
        assertTrue(FavoriteSessionCache.tryLockToggle(10L, "r-100"));
        assertTrue(FavoriteSessionCache.isInFlight(10L, "r-100"));
        assertFalse(FavoriteSessionCache.tryLockToggle(10L, "r-100"));

        FavoriteSessionCache.unlockToggle(10L, "r-100");
        assertFalse(FavoriteSessionCache.isInFlight(10L, "r-100"));
        assertTrue(FavoriteSessionCache.tryLockToggle(10L, "r-100"));
    }

    @Test
    public void parseFavoritesArray_handlesUnavailableOrUnpublishedRecipesSafely() throws Exception {
        JSONArray array = new JSONArray();

        JSONObject availableRow = new JSONObject();
        availableRow.put("user_id", "u-1");
        availableRow.put("recipe_id", "r-pub");
        availableRow.put("created_at", "2026-12-03T10:00:00Z");
        JSONObject recipeObj = new JSONObject();
        recipeObj.put("id", "r-pub");
        recipeObj.put("title", "Phở bò");
        recipeObj.put("difficulty", "trung_binh");
        recipeObj.put("dish_type", "mon_nuoc");
        recipeObj.put("is_soup", true);
        recipeObj.put("cost_level", "vua");
        recipeObj.put("source_type", "wiki");
        recipeObj.put("status", "published");
        availableRow.put("recipe", recipeObj);
        array.put(availableRow);

        JSONObject unpublishedRow = new JSONObject();
        unpublishedRow.put("user_id", "u-1");
        unpublishedRow.put("recipe_id", "r-hidden");
        unpublishedRow.put("created_at", "2026-12-03T10:05:00Z");
        unpublishedRow.put("recipe", JSONObject.NULL);
        array.put(unpublishedRow);

        FavoriteDAO.FavoritesParseResult parsed = FavoriteDAO.parseFavoritesArray(array);
        assertEquals(2, parsed.allRecipeIds.size());
        assertEquals(1, parsed.availableFavorites.size());
        assertEquals(1, parsed.unavailableCount);
        assertEquals("r-pub", parsed.availableFavorites.get(0).getRecipe().getId());
    }

    @Test
    public void favoriteUpsertPreferHeader_usesIgnoreDuplicatesAndMinimal() {
        assertEquals("resolution=ignore-duplicates,return=minimal", FavoriteDAO.PREFER_INSERT_IGNORE_DUPLICATES);
        assertFalse(FavoriteDAO.PREFER_INSERT_IGNORE_DUPLICATES.contains("merge-duplicates"));
    }

    @Test
    public void handleAuthAwareErrorPolicy_preservesSessionOn403_429_5xx_AndTimeout() {
        assertEquals(
                FavoriteDAO.ApiErrorAction.RETRY_AFTER_REFRESH,
                FavoriteDAO.classifyApiErrorAction(401, false, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.SESSION_EXPIRED,
                FavoriteDAO.classifyApiErrorAction(401, true, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.SESSION_EXPIRED,
                FavoriteDAO.classifyApiErrorAction(401, false, false)
        );

        // HTTP 403 RLS / thiếu quyền không được refresh vô nghĩa hoặc đăng xuất người dùng
        assertEquals(
                FavoriteDAO.ApiErrorAction.KEEP_SESSION_ERROR,
                FavoriteDAO.classifyApiErrorAction(403, false, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.KEEP_SESSION_ERROR,
                FavoriteDAO.classifyApiErrorAction(403, true, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.KEEP_SESSION_ERROR,
                FavoriteDAO.classifyApiErrorAction(429, false, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.KEEP_SESSION_ERROR,
                FavoriteDAO.classifyApiErrorAction(503, false, true)
        );
        assertEquals(
                FavoriteDAO.ApiErrorAction.KEEP_SESSION_ERROR,
                FavoriteDAO.classifyApiErrorAction(0, false, true)
        );

        assertFalse(FavoriteDAO.isUnrecoverableSessionError(401, true));
        assertFalse(FavoriteDAO.isUnrecoverableSessionError(429, false));
        assertFalse(FavoriteDAO.isUnrecoverableSessionError(500, false));
        assertTrue(FavoriteDAO.isUnrecoverableSessionError(401, false));
        assertTrue(FavoriteDAO.isUnrecoverableSessionError(400, false));

        VolleyError err403 = new VolleyError(new NetworkResponse(
                403,
                "{\"code\":\"42501\",\"message\":\"permission denied for table favorites\"}".getBytes(StandardCharsets.UTF_8),
                Collections.emptyMap(),
                false,
                0L
        ));
        String msg403 = FavoriteDAO.buildReadableError(err403);
        assertTrue(msg403.contains("HTTP 403"));
        assertTrue(msg403.contains("42501"));

        assertTrue(FavoriteDAO.buildReadableError(new NoConnectionError()).contains("kết nối mạng"));
        assertTrue(FavoriteDAO.buildReadableError(new TimeoutError()).contains("quá thời gian"));
    }

    @Test
    public void favoriteSessionCache_resolvesOptimisticAndServerFavoriteCounts() {
        Recipe recipe = new Recipe();
        recipe.setId("r-count-1");
        recipe.setFavoriteCount(12);

        FavoriteSessionCache.ensureGeneration(1L);
        assertEquals(12, FavoriteSessionCache.resolveFavoriteCount(recipe));

        FavoriteSessionCache.setFavoriteCountOverride(1L, "r-count-1", 13);
        assertEquals(13, FavoriteSessionCache.resolveFavoriteCount(recipe));

        // Đổi sang generation mới phải reset cache đếm
        FavoriteSessionCache.ensureGeneration(2L);
        assertEquals(12, FavoriteSessionCache.resolveFavoriteCount(recipe));
    }
}

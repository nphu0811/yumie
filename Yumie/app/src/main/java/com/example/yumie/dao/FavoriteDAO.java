package com.example.yumie.dao;

import android.content.Context;
import android.net.Uri;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.StringRequest;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.network.VolleySingleton;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.SessionHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * DAO thao tác bảng public.favorites trên Supabase PostgREST theo RLS
 * (mỗi người dùng chỉ đọc/thêm/xóa bản ghi có user_id = auth.uid()),
 * kết hợp làm mới access_token tự động và bảo vệ session_generation.
 */
public class FavoriteDAO {

    private static final int REQUEST_TIMEOUT_MS = 15000;
    private static final int PAGE_SIZE = 200;
    public static final String PREFER_INSERT_IGNORE_DUPLICATES = "resolution=ignore-duplicates,return=minimal";

    public enum ApiErrorAction {
        RETRY_AFTER_REFRESH,
        SESSION_EXPIRED,
        KEEP_SESSION_ERROR
    }

    public static class FavoritesFetchResult {
        public final ArrayList<Favorite> availableFavorites;
        public final int unavailableCount;

        public FavoritesFetchResult(ArrayList<Favorite> availableFavorites, int unavailableCount) {
            this.availableFavorites = availableFavorites != null ? availableFavorites : new ArrayList<>();
            this.unavailableCount = unavailableCount;
        }
    }

    public interface FavoriteIdsCallback {
        void onSuccess(Set<String> favoriteIds);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public interface FavoritesListCallback {
        void onSuccess(FavoritesFetchResult result);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public interface ToggleFavoriteCallback {
        void onSuccess(boolean isFavorited);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    private final VolleySingleton volley;
    private final AuthDAO authDAO;

    public FavoriteDAO(Context context) {
        this.volley = VolleySingleton.getInstance(context);
        this.authDAO = new AuthDAO(context);
    }

    public void cancelRequests(Object tag) {
        volley.cancelPendingRequests(tag);
    }

    /**
     * Tải danh sách recipe_id đã yêu thích của tài khoản hiện tại và cập nhật FavoriteSessionCache.
     */
    public void loadMyFavoriteIds(
            SessionHelper sessionHelper,
            Object requestTag,
            FavoriteIdsCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                LinkedHashSet<String> collectedIds = new LinkedHashSet<>();
                fetchFavoriteIdsPage(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        0,
                        collectedIds,
                        false,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (!isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchFavoriteIdsPage(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            int offset,
            LinkedHashSet<String> collectedIds,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            FavoriteIdsCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String userId = sessionHelper.getUserId();
        if (isBlank(userId) || isBlank(accessToken)) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            FavoriteSessionCache.clear();
            callback.onSessionExpired("Thông tin phiên không hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/favorites"
                + "?select=recipe_id"
                + "&user_id=eq." + Uri.encode(userId.trim())
                + "&order=created_at.desc"
                + "&limit=" + PAGE_SIZE
                + "&offset=" + offset;

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    try {
                        ArrayList<String> pageIds = parseFavoriteIdsArray(response);
                        collectedIds.addAll(pageIds);
                        if (pageIds.size() >= PAGE_SIZE) {
                            fetchFavoriteIdsPage(
                                    sessionHelper,
                                    expectedGeneration,
                                    accessToken,
                                    offset + pageIds.size(),
                                    collectedIds,
                                    alreadyRetriedAfterRefresh,
                                    requestTag,
                                    callback
                            );
                        } else {
                            FavoriteSessionCache.replaceAll(expectedGeneration, collectedIds);
                            callback.onSuccess(FavoriteSessionCache.getSnapshot(expectedGeneration));
                        }
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu yêu thích từ máy chủ không đúng định dạng.");
                    }
                },
                error -> handleAuthAwareError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetriedAfterRefresh,
                        newToken -> fetchFavoriteIdsPage(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                offset,
                                collectedIds,
                                true,
                                requestTag,
                                callback
                        ),
                        callback::onSessionExpired,
                        callback::onError
                )
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };

        enqueueRequest(request, requestTag);
    }

    /**
     * Tải tối đa limit món yêu thích gần nhất cho HomeFragment (không ghi đè cache đầy đủ).
     */
    public void loadMyFavoritesPreview(
            SessionHelper sessionHelper,
            int limit,
            Object requestTag,
            FavoritesListCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        final int safeLimit = Math.max(1, Math.min(limit, 10));
        final long startGeneration = sessionHelper.getSessionGeneration();
        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                fetchFavoritesPreviewInternal(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        safeLimit,
                        false,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (!isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchFavoritesPreviewInternal(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            int safeLimit,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            FavoritesListCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String userId = sessionHelper.getUserId();
        if (isBlank(userId) || isBlank(accessToken)) {
            callback.onSessionExpired("Thông tin phiên không hợp lệ.");
            return;
        }
        String selectParam = "user_id,recipe_id,created_at,recipe:recipes(*)";
        String url = SupabaseConfig.REST_BASE_URL + "/favorites"
                + "?select=" + Uri.encode(selectParam, ",():*")
                + "&user_id=eq." + Uri.encode(userId.trim())
                + "&order=created_at.desc"
                + "&limit=" + safeLimit;

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    try {
                        FavoritesParseResult parsed = parseFavoritesArray(response);
                        callback.onSuccess(new FavoritesFetchResult(parsed.availableFavorites, parsed.unavailableCount));
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu món yêu thích từ máy chủ không đúng định dạng.");
                    }
                },
                error -> handleAuthAwareError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetriedAfterRefresh,
                        newToken -> fetchFavoritesPreviewInternal(
                                sessionHelper, expectedGeneration, newToken, safeLimit, true, requestTag, callback
                        ),
                        callback::onSessionExpired,
                        callback::onError
                )
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };
        enqueueRequest(request, requestTag);
    }

    /**
     * Tải đầy đủ danh sách món ăn yêu thích (kèm bản ghi recipes qua PostgREST embedding).
     */
    public void loadMyFavorites(
            SessionHelper sessionHelper,
            Object requestTag,
            FavoritesListCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                ArrayList<Favorite> available = new ArrayList<>();
                LinkedHashSet<String> allIds = new LinkedHashSet<>();
                fetchFavoritesPage(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        0,
                        available,
                        0,
                        allIds,
                        false,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (!isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchFavoritesPage(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            int offset,
            ArrayList<Favorite> collectedAvailable,
            int accumulatedUnavailable,
            LinkedHashSet<String> allIds,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            FavoritesListCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String userId = sessionHelper.getUserId();
        if (isBlank(userId) || isBlank(accessToken)) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            FavoriteSessionCache.clear();
            callback.onSessionExpired("Thông tin phiên không hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        String selectParam = "user_id,recipe_id,created_at,recipe:recipes("
                + RecipeDAO.RECIPE_LIST_COLUMNS + ")";
        String url = SupabaseConfig.REST_BASE_URL + "/favorites"
                + "?select=" + Uri.encode(selectParam, ",():")
                + "&user_id=eq." + Uri.encode(userId.trim())
                + "&order=created_at.desc"
                + "&limit=" + PAGE_SIZE
                + "&offset=" + offset;

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    try {
                        FavoritesParseResult parsed = parseFavoritesArray(response);
                        collectedAvailable.addAll(parsed.availableFavorites);
                        allIds.addAll(parsed.allRecipeIds);
                        int nextUnavailable = accumulatedUnavailable + parsed.unavailableCount;

                        if (response.length() >= PAGE_SIZE) {
                            fetchFavoritesPage(
                                    sessionHelper,
                                    expectedGeneration,
                                    accessToken,
                                    offset + response.length(),
                                    collectedAvailable,
                                    nextUnavailable,
                                    allIds,
                                    alreadyRetriedAfterRefresh,
                                    requestTag,
                                    callback
                            );
                        } else {
                            FavoriteSessionCache.replaceAll(expectedGeneration, allIds);
                            callback.onSuccess(new FavoritesFetchResult(collectedAvailable, nextUnavailable));
                        }
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu món yêu thích từ máy chủ không đúng định dạng.");
                    }
                },
                error -> handleAuthAwareError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetriedAfterRefresh,
                        newToken -> fetchFavoritesPage(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                offset,
                                collectedAvailable,
                                accumulatedUnavailable,
                                allIds,
                                true,
                                requestTag,
                                callback
                        ),
                        callback::onSessionExpired,
                        callback::onError
                )
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };

        enqueueRequest(request, requestTag);
    }

    /**
     * Thêm hoặc bỏ yêu thích trên Supabase (chống nhấn đúp bằng FavoriteSessionCache lock).
     */
    public void setFavorite(
            SessionHelper sessionHelper,
            String recipeId,
            boolean targetFavorited,
            Object requestTag,
            ToggleFavoriteCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        if (isBlank(recipeId)) {
            callback.onError("Mã công thức không hợp lệ.");
            return;
        }

        final String cleanRecipeId = recipeId.trim();
        final long startGeneration = sessionHelper.getSessionGeneration();
        if (!FavoriteSessionCache.tryLockToggle(startGeneration, cleanRecipeId)) {
            callback.onError("Đang cập nhật, vui lòng chờ giây lát...");
            return;
        }

        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    FavoriteSessionCache.unlockToggle(startGeneration, cleanRecipeId);
                    return;
                }
                executeFavoriteMutation(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        cleanRecipeId,
                        targetFavorited,
                        false,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                FavoriteSessionCache.unlockToggle(startGeneration, cleanRecipeId);
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                if (!isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void executeFavoriteMutation(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String recipeId,
            boolean targetFavorited,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            ToggleFavoriteCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
            return;
        }
        String userId = sessionHelper.getUserId();
        if (isBlank(userId) || isBlank(accessToken)) {
            FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            FavoriteSessionCache.clear();
            callback.onSessionExpired("Thông tin phiên không hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        int method = targetFavorited ? Request.Method.POST : Request.Method.DELETE;
        String url;
        final byte[] bodyBytes;

        if (targetFavorited) {
            url = SupabaseConfig.REST_BASE_URL + "/favorites?on_conflict=user_id,recipe_id";
            JSONObject payload = new JSONObject();
            try {
                payload.put("user_id", userId.trim());
                payload.put("recipe_id", recipeId);
            } catch (JSONException e) {
                FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
                callback.onError("Không thể tạo yêu cầu lưu yêu thích.");
                return;
            }
            bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        } else {
            url = SupabaseConfig.REST_BASE_URL + "/favorites"
                    + "?user_id=eq." + Uri.encode(userId.trim())
                    + "&recipe_id=eq." + Uri.encode(recipeId);
            bodyBytes = null;
        }

        StringRequest request = new StringRequest(
                method,
                url,
                response -> {
                    FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    FavoriteSessionCache.setFavorite(expectedGeneration, recipeId, targetFavorited);
                    callback.onSuccess(targetFavorited);
                },
                error -> handleAuthAwareError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetriedAfterRefresh,
                        newToken -> executeFavoriteMutation(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                recipeId,
                                targetFavorited,
                                true,
                                requestTag,
                                callback
                        ),
                        expiredMsg -> {
                            FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
                            callback.onSessionExpired(expiredMsg);
                        },
                        errMsg -> {
                            FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
                            callback.onError(errMsg);
                        }
                )
        ) {
            @Override
            public void cancel() {
                super.cancel();
                FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId);
            }

            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> headers = new HashMap<>(SupabaseConfig.buildUserHeaders(accessToken));
                if (targetFavorited) {
                    // Chỉ INSERT bỏ qua bản ghi trùng lặp; bảng favorites không cấp quyền UPDATE.
                    headers.put("Prefer", PREFER_INSERT_IGNORE_DUPLICATES);
                }
                return headers;
            }

            @Override
            public byte[] getBody() {
                return bodyBytes;
            }

            @Override
            public String getBodyContentType() {
                return "application/json; charset=utf-8";
            }
        };

        enqueueRequest(request, requestTag);
    }

    private interface TokenRetryAction {
        void retry(String newAccessToken);
    }

    private interface ErrorConsumer {
        void accept(String message);
    }

    public static ApiErrorAction classifyApiErrorAction(
            int statusCode,
            boolean alreadyRetriedAfterRefresh,
            boolean canRefresh
    ) {
        if (statusCode == 401) {
            if (!alreadyRetriedAfterRefresh && canRefresh) {
                return ApiErrorAction.RETRY_AFTER_REFRESH;
            }
            return ApiErrorAction.SESSION_EXPIRED;
        }
        // HTTP 403 (RLS/thiếu quyền), 429, 5xx và lỗi mạng phải giữ phiên đăng nhập.
        return ApiErrorAction.KEEP_SESSION_ERROR;
    }

    public static boolean isUnrecoverableSessionError(int authStatus, boolean isTemporaryFailure) {
        return !isTemporaryFailure
                && (authStatus == 401 || authStatus == 400 || authStatus == 403);
    }

    private void handleAuthAwareError(
            SessionHelper sessionHelper,
            long expectedGeneration,
            VolleyError error,
            boolean alreadyRetriedAfterRefresh,
            TokenRetryAction retryAction,
            ErrorConsumer onSessionExpired,
            ErrorConsumer onError
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        int statusCode = (error != null && error.networkResponse != null)
                ? error.networkResponse.statusCode
                : 0;

        ApiErrorAction action = classifyApiErrorAction(
                statusCode,
                alreadyRetriedAfterRefresh,
                sessionHelper.canRefreshSession()
        );

        if (action == ApiErrorAction.RETRY_AFTER_REFRESH) {
            authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
                @Override
                public void onSuccess(AuthDAO.AuthSessionResult result) {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    retryAction.retry(result.accessToken);
                }

                @Override
                public void onError(int refreshStatus, boolean isTemp, String refreshError) {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (isUnrecoverableSessionError(refreshStatus, isTemp)) {
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        FavoriteSessionCache.clear();
                        onSessionExpired.accept(refreshError);
                    } else {
                        onError.accept(refreshError);
                    }
                }
            });
            return;
        }

        if (action == ApiErrorAction.SESSION_EXPIRED) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            FavoriteSessionCache.clear();
            onSessionExpired.accept("Phiên đăng nhập đã hết hạn hoặc không còn hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        onError.accept(buildReadableError(error));
    }

    private void enqueueRequest(Request<?> request, Object requestTag) {
        request.setRetryPolicy(new DefaultRetryPolicy(
                REQUEST_TIMEOUT_MS,
                1,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, requestTag);
    }

    public static class FavoritesParseResult {
        public final ArrayList<Favorite> availableFavorites = new ArrayList<>();
        public final ArrayList<String> allRecipeIds = new ArrayList<>();
        public int unavailableCount = 0;
    }

    public static ArrayList<String> parseFavoriteIdsArray(JSONArray array) throws JSONException {
        ArrayList<String> ids = new ArrayList<>();
        if (array == null) {
            return ids;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            String recipeId = optCleanString(obj, "recipe_id");
            if (recipeId != null) {
                ids.add(recipeId);
            }
        }
        return ids;
    }

    public static FavoritesParseResult parseFavoritesArray(JSONArray array) throws JSONException {
        FavoritesParseResult result = new FavoritesParseResult();
        if (array == null) {
            return result;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            String recipeId = optCleanString(obj, "recipe_id");
            if (recipeId == null) {
                continue;
            }
            result.allRecipeIds.add(recipeId);

            Favorite favorite = new Favorite();
            favorite.setUserId(optCleanString(obj, "user_id"));
            favorite.setRecipeId(recipeId);
            favorite.setCreatedAt(optCleanString(obj, "created_at"));

            JSONObject recipeObj = obj.optJSONObject("recipe");
            if (recipeObj != null) {
                Recipe recipe = RecipeDAO.parseRecipe(recipeObj);
                if (recipe != null && !isBlank(recipe.getId())) {
                    favorite.setRecipe(recipe);
                    result.availableFavorites.add(favorite);
                } else {
                    result.unavailableCount++;
                }
            } else {
                result.unavailableCount++;
            }
        }
        return result;
    }

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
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

    public static String buildReadableError(VolleyError error) {
        if (error instanceof NoConnectionError) {
            return "Không có kết nối mạng. Vui lòng kiểm tra Internet rồi thử lại.";
        }
        if (error instanceof TimeoutError) {
            return "Kết nối tới Supabase bị quá thời gian chờ. Vui lòng thử lại.";
        }
        if (error != null && error.networkResponse != null) {
            int code = error.networkResponse.statusCode;
            if (code == 429) {
                return "Bạn thao tác quá nhanh. Vui lòng đợi vài giây rồi thử lại.";
            }
            if (code >= 500) {
                return "Máy chủ Supabase đang gặp sự cố tạm thời (HTTP " + code + ").";
            }
            String body = "";
            if (error.networkResponse.data != null) {
                body = new String(error.networkResponse.data, StandardCharsets.UTF_8);
            }
            if (code == 403) {
                return "Thao tác yêu thích bị từ chối do thiếu quyền hoặc chính sách RLS (HTTP 403)"
                        + (body.isEmpty() ? "." : ": " + body);
            }
            if (!body.isEmpty()) {
                return "Không thể cập nhật yêu thích (HTTP " + code + "): " + body;
            }
            return "Không thể cập nhật yêu thích (HTTP " + code + ").";
        }
        return "Không thể kết nối dữ liệu yêu thích. Vui lòng thử lại.";
    }
}

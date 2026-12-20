package com.example.yumie.dao;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.StringRequest;
import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;
import com.example.yumie.models.RecipeStep;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.network.VolleySingleton;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.RecipeFormValidator;
import com.example.yumie.utils.SessionHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;

/**
 * Data Access Object gọi Supabase PostgREST API bằng Volley và chuyển JSON thành Model Java.
 */
public class RecipeDAO {

    private static final int REQUEST_TIMEOUT_MS = 15000;
    private static final int PAGE_SIZE = 200;

    public static final String RECIPE_LIST_COLUMNS = "*";

    public interface RecipeListCallback {
        void onSuccess(ArrayList<Recipe> recipes);

        void onError(String errorMessage);
    }

    public interface RecipeDetailCallback {
        void onSuccess(Recipe recipe);

        void onError(String errorMessage);
    }

    public interface RecipeIngredientsCallback {
        void onSuccess(ArrayList<RecipeIngredient> ingredients);

        void onError(String errorMessage);
    }

    public interface RecipeStepsCallback {
        void onSuccess(ArrayList<RecipeStep> steps);

        void onError(String errorMessage);
    }

    public interface UserRecipesCallback {
        void onSuccess(ArrayList<Recipe> recipes);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public static class SaveRecipeResult {
        public final String recipeId;
        public final String updatedAt;
        public final String status;
        public final String visibility;
        public final String publishedAt;
        public final String category;

        public SaveRecipeResult(String recipeId, String updatedAt, String status) {
            this(recipeId, updatedAt, status, null, null, null);
        }

        public SaveRecipeResult(
                String recipeId,
                String updatedAt,
                String status,
                String visibility,
                String publishedAt,
                String category
        ) {
            this.recipeId = recipeId;
            this.updatedAt = updatedAt;
            this.status = status;
            this.visibility = visibility;
            this.publishedAt = publishedAt;
            this.category = category;
        }
    }

    public static class FeedPageResult {
        public final ArrayList<Recipe> recipes;
        public final String nextCursorPublishedAt;
        public final String nextCursorId;
        public final boolean hasMore;
        public final String fallbackNotice;

        public FeedPageResult(
                ArrayList<Recipe> recipes,
                String nextCursorPublishedAt,
                String nextCursorId,
                boolean hasMore,
                String fallbackNotice
        ) {
            this.recipes = recipes != null ? recipes : new ArrayList<>();
            this.nextCursorPublishedAt = nextCursorPublishedAt;
            this.nextCursorId = nextCursorId;
            this.hasMore = hasMore;
            this.fallbackNotice = fallbackNotice;
        }
    }

    public interface FeedPageCallback {
        void onSuccess(FeedPageResult result);

        void onError(String errorMessage);
    }

    public static class SearchSuggestion {
        public final String text;
        public final String type;

        public SearchSuggestion(String text, String type) {
            this.text = text;
            this.type = type;
        }
    }

    public interface SuggestionsCallback {
        void onSuccess(ArrayList<SearchSuggestion> suggestions);

        void onError(String errorMessage);
    }

    public static class SearchPageResult {
        public final ArrayList<Recipe> recipes;
        public final boolean hasMore;
        public final String fallbackNotice;

        public SearchPageResult(ArrayList<Recipe> recipes, boolean hasMore, String fallbackNotice) {
            this.recipes = recipes != null ? recipes : new ArrayList<>();
            this.hasMore = hasMore;
            this.fallbackNotice = fallbackNotice;
        }
    }

    public interface SearchPageCallback {
        void onSuccess(SearchPageResult result);

        void onError(String errorMessage);
    }

    public interface AuthorCallback {
        void onSuccess(String displayName, String avatarUrl);

        void onNotAvailable();
    }

    public interface UserRecipeDetailCallback {
        void onSuccess(Recipe recipe);

        void onNotFound();

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public interface SaveRecipeCallback {
        void onSuccess(SaveRecipeResult result);

        void onConflict(String errorMessage);

        void onAmbiguousOutcome(String pendingRecipeId, String errorMessage);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public interface DeleteRecipeCallback {
        void onSuccess();

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    private final VolleySingleton volley;
    private final AuthDAO authDAO;

    public RecipeDAO(Context context) {
        this.volley = VolleySingleton.getInstance(context);
        this.authDAO = new AuthDAO(context);
    }

    public void cancelRequests(Object tag) {
        volley.cancelPendingRequests(tag);
    }

    /**
     * Lấy toàn bộ danh sách công thức đã xuất bản (status = 'published').
     */
    public void getPublishedRecipes(RecipeListCallback callback) {
        getPublishedRecipes(null, callback);
    }

    /**
     * Lấy toàn bộ danh sách công thức đã xuất bản (status = 'published').
     * Đọc theo trang (limit/offset) để không âm thầm bỏ sót dữ liệu khi kho công thức tăng vượt giới hạn PostgREST.
     */
    public void getPublishedRecipes(Object requestTag, RecipeListCallback callback) {
        if (callback == null) {
            return;
        }
        ArrayList<Recipe> accumulated = new ArrayList<>();
        fetchPublishedPage(RECIPE_LIST_COLUMNS, 0, accumulated, requestTag, callback);
    }

    private void fetchPublishedPage(
            String selectColumns,
            int offset,
            ArrayList<Recipe> accumulated,
            Object requestTag,
            RecipeListCallback callback
    ) {
        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=" + Uri.encode(selectColumns, ",()*")
                + "&status=eq.published"
                + "&order=created_at.desc,title.asc"
                + "&limit=" + PAGE_SIZE
                + "&offset=" + Math.max(0, offset);

        executeRecipeListRequest(url, requestTag, new RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> pageRecipes) {
                if (pageRecipes != null && !pageRecipes.isEmpty()) {
                    accumulated.addAll(pageRecipes);
                }
                if (pageRecipes != null && pageRecipes.size() >= PAGE_SIZE) {
                    fetchPublishedPage(selectColumns, offset + pageRecipes.size(), accumulated, requestTag, callback);
                } else {
                    callback.onSuccess(accumulated);
                }
            }

            @Override
            public void onError(String errorMessage) {
                callback.onError(errorMessage);
            }
        });
    }

    /**
     * Tải toàn bộ danh sách công thức đã xuất bản Công khai (published + public)
     * phục vụ Vòng quay Yumie bằng phân trang thực tế qua PostgREST.
     */
    public void getAllPublicRecipesForWheel(Object requestTag, RecipeListCallback callback) {
        if (callback == null) {
            return;
        }
        ArrayList<Recipe> accumulated = new ArrayList<>();
        fetchWheelPublicPage(true, 0, accumulated, requestTag, callback);
    }

    private void fetchWheelPublicPage(
            boolean includeVisibilityFilter,
            int offset,
            ArrayList<Recipe> accumulated,
            Object requestTag,
            RecipeListCallback callback
    ) {
        StringBuilder sb = new StringBuilder(SupabaseConfig.REST_BASE_URL + "/recipes");
        sb.append("?select=").append(Uri.encode(RECIPE_LIST_COLUMNS, ",()*"));
        sb.append("&status=eq.published");
        if (includeVisibilityFilter) {
            sb.append("&visibility=eq.public");
        }
        sb.append("&order=created_at.desc,id.desc");
        sb.append("&limit=").append(PAGE_SIZE);
        sb.append("&offset=").append(Math.max(0, offset));

        String url = sb.toString();
        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        ArrayList<Recipe> pageRecipes = parseRecipeArray(response);
                        accumulated.addAll(pageRecipes);
                        if (pageRecipes.size() >= PAGE_SIZE) {
                            fetchWheelPublicPage(
                                    includeVisibilityFilter,
                                    offset + pageRecipes.size(),
                                    accumulated,
                                    requestTag,
                                    callback
                            );
                        } else {
                            callback.onSuccess(com.example.yumie.utils.RecipeWheelHelper.dedupeEligiblePublicRecipes(accumulated));
                        }
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc dữ liệu công thức từ máy chủ.");
                    }
                },
                error -> {
                    int code = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode : 0;
                    if (includeVisibilityFilter && offset == 0 && code == 400) {
                        fetchWheelPublicPage(false, 0, accumulated, requestTag, callback);
                        return;
                    }
                    callback.onError(parseVolleyError(error));
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };
        enqueueWithPolicy(request, requestTag);
    }

    /**
     * Lấy danh sách công thức mới xuất bản giới hạn theo số lượng.
     */
    public void getNewRecipes(int limit, RecipeListCallback callback) {
        int safeLimit = Math.max(1, limit);
        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=" + Uri.encode(RECIPE_LIST_COLUMNS, ",()*")
                + "&status=eq.published"
                + "&order=created_at.desc,title.asc"
                + "&limit=" + safeLimit;

        executeRecipeListRequest(url, null, callback);
    }

    /**
     * Lấy chi tiết công thức theo ID, kèm nguyên liệu và các bước nấu theo đúng thứ tự.
     */
    public void getRecipeById(String recipeId, RecipeDetailCallback callback) {
        if (callback == null) {
            return;
        }
        if (TextUtils.isEmpty(recipeId) || recipeId.trim().isEmpty()) {
            callback.onError("Mã công thức không hợp lệ.");
            return;
        }

        String selectEmbedded = "*,"
                + "recipe_ingredients(id,recipe_id,ingredient_id,quantity_text,note,is_optional,position,"
                + "ingredients(id,name,ingredient_group)),"
                + "recipe_steps(id,recipe_id,step_number,title,instruction)";

        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=" + Uri.encode(selectEmbedded, ",()*")
                + "&id=eq." + Uri.encode(recipeId.trim())
                + "&status=eq.published";

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        if (response.length() == 0) {
                            callback.onError("Không tìm thấy công thức hoặc công thức chưa được xuất bản.");
                            return;
                        }
                        JSONObject recipeJson = response.getJSONObject(0);
                        Recipe recipe = parseRecipe(recipeJson);
                        callback.onSuccess(recipe);
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc dữ liệu chi tiết công thức từ máy chủ.");
                    }
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };

        enqueueWithPolicy(request);
    }

    /**
     * Lấy danh sách nguyên liệu của một công thức theo thứ tự position tăng dần.
     */
    public void getRecipeIngredients(String recipeId, RecipeIngredientsCallback callback) {
        if (callback == null) {
            return;
        }
        if (TextUtils.isEmpty(recipeId) || recipeId.trim().isEmpty()) {
            callback.onError("Mã công thức không hợp lệ.");
            return;
        }

        String selectCols = "id,recipe_id,ingredient_id,quantity_text,note,is_optional,position,"
                + "ingredients(id,name,ingredient_group)";
        String url = SupabaseConfig.REST_BASE_URL + "/recipe_ingredients"
                + "?select=" + Uri.encode(selectCols, ",()*")
                + "&recipe_id=eq." + Uri.encode(recipeId.trim())
                + "&order=position.asc";

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        ArrayList<RecipeIngredient> list = parseRecipeIngredients(response);
                        callback.onSuccess(list);
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc danh sách nguyên liệu từ máy chủ.");
                    }
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };

        enqueueWithPolicy(request);
    }

    /**
     * Lấy danh sách bước chế biến của một công thức theo thứ tự step_number tăng dần.
     */
    public void getRecipeSteps(String recipeId, RecipeStepsCallback callback) {
        if (callback == null) {
            return;
        }
        if (TextUtils.isEmpty(recipeId) || recipeId.trim().isEmpty()) {
            callback.onError("Mã công thức không hợp lệ.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/recipe_steps"
                + "?select=" + Uri.encode("id,recipe_id,step_number,title,instruction", ",()*")
                + "&recipe_id=eq." + Uri.encode(recipeId.trim())
                + "&order=step_number.asc";

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        ArrayList<RecipeStep> list = parseRecipeSteps(response);
                        callback.onSuccess(list);
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc danh sách bước nấu từ máy chủ.");
                    }
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };

        enqueueWithPolicy(request);
    }

    private void executeRecipeListRequest(String url, Object requestTag, RecipeListCallback callback) {
        if (callback == null) {
            return;
        }

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        callback.onSuccess(parseRecipeArray(response));
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc danh sách công thức từ máy chủ.");
                    }
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };

        enqueueWithPolicy(request, requestTag);
    }

    private void enqueueWithPolicy(JsonArrayRequest request) {
        enqueueWithPolicy(request, null);
    }

    private void enqueueWithPolicy(JsonArrayRequest request, Object requestTag) {
        request.setRetryPolicy(new DefaultRetryPolicy(
                REQUEST_TIMEOUT_MS,
                1,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, requestTag);
    }

    /**
     * Chuyển JSONArray của bảng recipes thành ArrayList<Recipe>.
     */
    public static ArrayList<Recipe> parseRecipeArray(JSONArray array) throws JSONException {
        ArrayList<Recipe> recipes = new ArrayList<>();
        if (array == null) {
            return recipes;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null) {
                recipes.add(parseRecipe(item));
            }
        }
        return recipes;
    }

    /**
     * Chuyển JSONObject của bảng recipes thành đối tượng Recipe, giữ nguyên NULL cho cột số tùy chọn.
     */
    public static Recipe parseRecipe(JSONObject obj) throws JSONException {
        Recipe recipe = new Recipe();
        recipe.setId(optNullableString(obj, "id"));
        recipe.setOwnerId(optNullableString(obj, "owner_id"));
        recipe.setTitle(optNullableString(obj, "title"));
        recipe.setDescription(optNullableString(obj, "description"));
        recipe.setImageUrl(optNullableString(obj, "image_url"));

        recipe.setPrepMinutes(optNullableInteger(obj, "prep_minutes"));
        recipe.setCookMinutes(optNullableInteger(obj, "cook_minutes"));
        recipe.setTotalMinutes(optNullableInteger(obj, "total_minutes"));
        recipe.setServings(optNullableInteger(obj, "servings"));

        recipe.setDifficulty(optNullableString(obj, "difficulty"));
        recipe.setMealTypes(parseStringArray(obj.optJSONArray("meal_types")));
        recipe.setDishType(optNullableString(obj, "dish_type"));
        recipe.setSoup(obj.optBoolean("is_soup", false));
        recipe.setCostLevel(optNullableString(obj, "cost_level"));
        recipe.setTips(optNullableString(obj, "tips"));
        recipe.setTimeIsEstimate(obj.optBoolean("time_is_estimate", false));
        recipe.setSourceType(optNullableString(obj, "source_type"));
        recipe.setStatus(optNullableString(obj, "status"));
        recipe.setCategory(optNullableString(obj, "category"));
        recipe.setVisibility(optNullableString(obj, "visibility"));
        recipe.setPublishedAt(optNullableString(obj, "published_at"));
        recipe.setModerationNote(optNullableString(obj, "moderation_note"));
        recipe.setRemovedAt(optNullableString(obj, "removed_at"));
        recipe.setAuthorDisplayName(optNullableString(obj, "author_display_name"));
        recipe.setAuthorAvatarUrl(optNullableString(obj, "author_avatar_url"));

        recipe.setSourceUrl(optNullableString(obj, "source_url"));
        recipe.setSourceAuthor(optNullableString(obj, "source_author"));
        recipe.setSourceLicense(optNullableString(obj, "source_license"));
        recipe.setSourceChanges(optNullableString(obj, "source_changes"));
        recipe.setImageSourceUrl(optNullableString(obj, "image_source_url"));
        recipe.setImageAuthor(optNullableString(obj, "image_author"));
        recipe.setImageLicense(optNullableString(obj, "image_license"));
        recipe.setCreatedAt(optNullableString(obj, "created_at"));
        recipe.setUpdatedAt(optNullableString(obj, "updated_at"));
        int favCount = Math.max(0, obj.optInt("favorite_count", 0));
        recipe.setFavoriteCount(favCount);
        FavoriteSessionCache.recordServerFavoriteCount(recipe.getId(), favCount);

        JSONArray ingredientsJson = obj.optJSONArray("recipe_ingredients");
        if (ingredientsJson != null) {
            recipe.setIngredients(parseRecipeIngredients(ingredientsJson));
        }

        JSONArray stepsJson = obj.optJSONArray("recipe_steps");
        if (stepsJson != null) {
            recipe.setSteps(parseRecipeSteps(stepsJson));
        }

        return recipe;
    }

    public static ArrayList<RecipeIngredient> parseRecipeIngredients(JSONArray array) throws JSONException {
        ArrayList<RecipeIngredient> list = new ArrayList<>();
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            RecipeIngredient ri = new RecipeIngredient();
            ri.setId(optNullableString(item, "id"));
            ri.setRecipeId(optNullableString(item, "recipe_id"));
            ri.setIngredientId(optNullableString(item, "ingredient_id"));
            ri.setQuantityText(optNullableString(item, "quantity_text"));
            ri.setNote(optNullableString(item, "note"));
            ri.setOptional(item.optBoolean("is_optional", false));
            ri.setPosition(item.optInt("position", i + 1));

            JSONObject ingObj = item.optJSONObject("ingredients");
            if (ingObj != null) {
                Ingredient ing = new Ingredient();
                ing.setId(optNullableString(ingObj, "id"));
                ing.setName(optNullableString(ingObj, "name"));
                ing.setIngredientGroup(optNullableString(ingObj, "ingredient_group"));
                ing.setCreatedBy(optNullableString(ingObj, "created_by"));
                ri.setIngredient(ing);
            }
            list.add(ri);
        }

        Collections.sort(list, new Comparator<RecipeIngredient>() {
            @Override
            public int compare(RecipeIngredient a, RecipeIngredient b) {
                return Integer.compare(a.getPosition(), b.getPosition());
            }
        });
        return list;
    }

    public static ArrayList<RecipeStep> parseRecipeSteps(JSONArray array) throws JSONException {
        ArrayList<RecipeStep> list = new ArrayList<>();
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            RecipeStep step = new RecipeStep();
            step.setId(optNullableString(item, "id"));
            step.setRecipeId(optNullableString(item, "recipe_id"));
            step.setStepNumber(item.optInt("step_number", i + 1));
            step.setTitle(optNullableString(item, "title"));
            step.setInstruction(optNullableString(item, "instruction"));
            list.add(step);
        }

        Collections.sort(list, new Comparator<RecipeStep>() {
            @Override
            public int compare(RecipeStep a, RecipeStep b) {
                return Integer.compare(a.getStepNumber(), b.getStepNumber());
            }
        });
        return list;
    }

    private static ArrayList<String> parseStringArray(JSONArray array) {
        ArrayList<String> result = new ArrayList<>();
        if (array == null) {
            return result;
        }
        for (int i = 0; i < array.length(); i++) {
            if (!array.isNull(i)) {
                String value = array.optString(i, null);
                if (value != null && !value.trim().isEmpty()) {
                    result.add(value.trim());
                }
            }
        }
        return result;
    }

    private static String optNullableString(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        String value = obj.optString(key, null);
        if (value == null || "null".equalsIgnoreCase(value)) {
            return null;
        }
        return value;
    }

    private static Integer optNullableInteger(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        Object raw = obj.opt(key);
        if (raw instanceof Number) {
            return ((Number) raw).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(raw));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String parseVolleyError(VolleyError error) {
        if (error == null) {
            return "Không thể kết nối tới máy chủ. Vui lòng thử lại.";
        }
        if (error instanceof NoConnectionError) {
            return "Không có kết nối mạng. Vui lòng kiểm tra Internet và bấm Tải lại.";
        }
        if (error instanceof TimeoutError) {
            return "Kết nối tới Supabase bị quá thời gian. Vui lòng thử lại.";
        }
        if (error.networkResponse != null) {
            int statusCode = error.networkResponse.statusCode;
            String body = "";
            if (error.networkResponse.data != null) {
                body = new String(error.networkResponse.data, StandardCharsets.UTF_8);
            }
            if (statusCode == 401 || statusCode == 403) {
                return "Không có quyền truy cập dữ liệu Supabase (" + statusCode + ").";
            }
            if (statusCode == 404) {
                return "Không tìm thấy dữ liệu công thức yêu cầu.";
            }
            return "Lỗi máy chủ Supabase (" + statusCode + ")"
                    + (body.isEmpty() ? "" : ": " + body);
        }
        return "Lỗi kết nối mạng khi tải công thức. Vui lòng thử lại.";
    }

    /**
     * Tải danh sách công thức cá nhân do chính người dùng hiện tại tạo (mọi trạng thái theo RLS).
     */
    public void getMyRecipes(
            SessionHelper sessionHelper,
            Object requestTag,
            UserRecipesCallback callback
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
                fetchMyRecipesPage(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        0,
                        new ArrayList<>(),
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
                if (!FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchMyRecipesPage(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            int offset,
            ArrayList<Recipe> accumulated,
            boolean alreadyRetried,
            Object requestTag,
            UserRecipesCallback callback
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

        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=" + Uri.encode(RECIPE_LIST_COLUMNS, ",()*")
                + "&owner_id=eq." + Uri.encode(userId.trim())
                + "&source_type=eq.user"
                + "&order=updated_at.desc,created_at.desc"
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
                        ArrayList<Recipe> page = parseRecipeArray(response);
                        accumulated.addAll(page);
                        if (page.size() >= PAGE_SIZE) {
                            fetchMyRecipesPage(
                                    sessionHelper,
                                    expectedGeneration,
                                    accessToken,
                                    offset + page.size(),
                                    accumulated,
                                    alreadyRetried,
                                    requestTag,
                                    callback
                            );
                        } else {
                            callback.onSuccess(accumulated);
                        }
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu công thức cá nhân không đúng định dạng.");
                    }
                },
                error -> handleAuthAwareUserError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetried,
                        newToken -> fetchMyRecipesPage(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                offset,
                                accumulated,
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

        enqueueWithPolicy(request, requestTag);
    }

    /**
     * Tải chi tiết đầy đủ công thức cá nhân (bao gồm draft/pending/rejected/published) theo RLS.
     */
    public void getMyRecipeById(
            SessionHelper sessionHelper,
            String recipeId,
            Object requestTag,
            UserRecipeDetailCallback callback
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
        final long startGeneration = sessionHelper.getSessionGeneration();
        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                fetchMyRecipeByIdInternal(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        recipeId.trim(),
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
                if (!FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchMyRecipeByIdInternal(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String recipeId,
            boolean alreadyRetried,
            Object requestTag,
            UserRecipeDetailCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String selectEmbedded = "*,"
                + "recipe_ingredients(id,recipe_id,ingredient_id,quantity_text,note,is_optional,position,"
                + "ingredients(id,name,ingredient_group,created_by)),"
                + "recipe_steps(id,recipe_id,step_number,title,instruction)";

        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=" + Uri.encode(selectEmbedded, ",()*")
                + "&id=eq." + Uri.encode(recipeId);

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    try {
                        if (response.length() == 0) {
                            callback.onNotFound();
                            return;
                        }
                        callback.onSuccess(parseRecipe(response.getJSONObject(0)));
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc dữ liệu chi tiết công thức.");
                    }
                },
                error -> handleAuthAwareUserError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetried,
                        newToken -> fetchMyRecipeByIdInternal(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                recipeId,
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

        enqueueWithPolicy(request, requestTag);
    }

    /**
     * Lưu công thức cá nhân trọn gói qua RPC public.user_save_recipe(...) (migration 005).
     */
    public void saveUserRecipe(
            SessionHelper sessionHelper,
            RecipeFormValidator.RecipeFormInput input,
            Object requestTag,
            SaveRecipeCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }

        RecipeFormValidator.ValidationResult validation = RecipeFormValidator.validate(input);
        if (!validation.valid) {
            callback.onError(validation.errorMessage);
            return;
        }

        final JSONObject rpcBody;
        try {
            rpcBody = buildUserSaveRpcBody(input);
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói dữ liệu công thức để gửi.");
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
                executeSaveUserRecipeRpc(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        rpcBody,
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
                if (!FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onAmbiguousOutcome(
                            input.recipeId,
                            errorMessage + " Chưa xác định kết quả lưu; hãy đối chiếu trạng thái trước khi lưu lại."
                    );
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void executeSaveUserRecipeRpc(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            JSONObject rpcBody,
            boolean alreadyRetried,
            Object requestTag,
            SaveRecipeCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/rpc/user_save_recipe";
        final byte[] bodyBytes = rpcBody.toString().getBytes(StandardCharsets.UTF_8);
        final String submittedRecipeId = rpcBody.optString("p_recipe_id", null);

        StringRequest request = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    SaveRecipeResult parsed = parseSaveRecipeResponse(response);
                    if (parsed == null) {
                        callback.onAmbiguousOutcome(
                                submittedRecipeId,
                                "Phản hồi từ máy chủ sau khi lưu không đọc được định dạng. Vui lòng đối chiếu trước khi lưu lại."
                        );
                        return;
                    }
                    callback.onSuccess(parsed);
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (error instanceof TimeoutError || error instanceof NoConnectionError) {
                        callback.onAmbiguousOutcome(
                                submittedRecipeId,
                                "Quá thời gian chờ hoặc mất kết nối khi lưu. Máy chủ có thể đã ghi nhận công thức; hãy bấm Đối chiếu để kiểm tra."
                        );
                        return;
                    }
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode
                            : 0;
                    String rawBody = (error != null && error.networkResponse != null
                            && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                            : "";

                    SaveRpcErrorClassification classified = classifySaveRpcError(statusCode, rawBody);
                    if (classified.kind == SaveRpcErrorKind.AMBIGUOUS) {
                        callback.onAmbiguousOutcome(submittedRecipeId, classified.message);
                        return;
                    }
                    if (classified.kind == SaveRpcErrorKind.MISSING_RPC
                            || classified.kind == SaveRpcErrorKind.DEFINITE_ERROR) {
                        callback.onError(classified.message);
                        return;
                    }
                    if (classified.kind == SaveRpcErrorKind.CONFLICT) {
                        callback.onConflict(classified.message);
                        return;
                    }
                    handleAuthAwareUserError(
                            sessionHelper,
                            expectedGeneration,
                            error,
                            alreadyRetried,
                            newToken -> executeSaveUserRecipeRpc(
                                    sessionHelper,
                                    expectedGeneration,
                                    newToken,
                                    rpcBody,
                                    true,
                                    requestTag,
                                    callback
                            ),
                            callback::onSessionExpired,
                            callback::onError
                    );
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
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

        request.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, requestTag);
    }

    /**
     * Xóa công thức cá nhân thuộc sở hữu của chính người dùng (hỗ trợ cả Bản nháp/Riêng tư/Công khai/Đã gỡ theo RLS).
     */
    public void deleteMyRecipe(
            SessionHelper sessionHelper,
            String recipeId,
            Object requestTag,
            DeleteRecipeCallback callback
    ) {
        deleteMyDraftRecipe(sessionHelper, recipeId, requestTag, callback);
    }

    /**
     * Xóa công thức của chính người dùng theo RLS (giữ tên cũ để tương thích ngược).
     */
    public void deleteMyDraftRecipe(
            SessionHelper sessionHelper,
            String recipeId,
            Object requestTag,
            DeleteRecipeCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        if (isBlank(recipeId)) {
            callback.onError("Mã công thức cần xóa không hợp lệ.");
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
                executeDeleteMyDraft(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        recipeId.trim(),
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
                if (!FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    callback.onError(errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    FavoriteSessionCache.clear();
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void executeDeleteMyDraft(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String recipeId,
            boolean alreadyRetried,
            Object requestTag,
            DeleteRecipeCallback callback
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

        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?id=eq." + Uri.encode(recipeId)
                + "&owner_id=eq." + Uri.encode(userId.trim());

        StringRequest request = new StringRequest(
                Request.Method.DELETE,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    int deletedCount = parseDeletedRecipeCount(response);
                    if (deletedCount > 0) {
                        callback.onSuccess();
                    } else {
                        callback.onError(
                                "Không xóa được công thức. Công thức có thể đã chuyển Chờ duyệt, đã bị xóa trên thiết bị khác hoặc không thuộc tài khoản của bạn."
                        );
                    }
                },
                error -> handleAuthAwareUserError(
                        sessionHelper,
                        expectedGeneration,
                        error,
                        alreadyRetried,
                        newToken -> executeDeleteMyDraft(
                                sessionHelper,
                                expectedGeneration,
                                newToken,
                                recipeId,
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
                Map<String, String> headers = new java.util.HashMap<>(SupabaseConfig.buildUserHeaders(accessToken));
                headers.put("Prefer", "return=representation");
                return headers;
            }
        };

        request.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, requestTag);
    }

    private interface TokenRetryAction {
        void retry(String newAccessToken);
    }

    private interface ErrorConsumer {
        void accept(String message);
    }

    private void handleAuthAwareUserError(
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

        if (statusCode == 401 && !alreadyRetriedAfterRefresh && sessionHelper.canRefreshSession()) {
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
                    if (FavoriteDAO.isUnrecoverableSessionError(refreshStatus, isTemp)) {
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

        if (statusCode == 401) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            FavoriteSessionCache.clear();
            onSessionExpired.accept("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
            return;
        }

        onError.accept(parseVolleyError(error));
    }

    public enum SaveRpcErrorKind {
        AMBIGUOUS,
        MISSING_RPC,
        CONFLICT,
        DEFINITE_ERROR,
        DELEGATE_AUTH_OR_GENERIC
    }

    public static class SaveRpcErrorClassification {
        public final SaveRpcErrorKind kind;
        public final String message;

        public SaveRpcErrorClassification(SaveRpcErrorKind kind, String message) {
            this.kind = kind;
            this.message = message;
        }
    }

    /**
     * Phân loại phản hồi lỗi từ RPC user_save_recipe:
     * phân biệt xung đột PT409 / 40001 / concurrency với lỗi HTTP 409 ràng buộc duy nhất khác (vd: 23505)
     * hoặc lỗi P0002 không tìm thấy công thức.
     */
    public static SaveRpcErrorClassification classifySaveRpcError(int statusCode, String rawBody) {
        if (statusCode == 0 || statusCode == 502 || statusCode == 503 || statusCode == 504) {
            return new SaveRpcErrorClassification(
                    SaveRpcErrorKind.AMBIGUOUS,
                    "Máy chủ gián đoạn khi phản hồi (HTTP " + statusCode
                            + "). Chưa xác định đã ghi hay chưa; vui lòng đối chiếu trước khi thử lại."
            );
        }

        String safeBody = rawBody != null ? rawBody.trim() : "";
        String errCode = "";
        String errMessage = "";
        if (safeBody.startsWith("{")) {
            try {
                JSONObject json = new JSONObject(safeBody);
                String parsedCode = optNullableString(json, "code");
                String parsedMessage = optNullableString(json, "message");
                errCode = parsedCode != null ? parsedCode.trim().toUpperCase(Locale.ROOT) : "";
                errMessage = parsedMessage != null ? parsedMessage.trim() : "";
            } catch (JSONException ignored) {
            }
        }

        String bodyLower = safeBody.toLowerCase(Locale.ROOT);
        String msgLower = errMessage.toLowerCase(Locale.ROOT);

        if ("PGRST202".equals(errCode)
                || (bodyLower.contains("could not find the function") && bodyLower.contains("user_save_recipe"))
                || (statusCode == 404 && errCode.isEmpty() && !"P0002".equals(errCode))) {
            return new SaveRpcErrorClassification(
                    SaveRpcErrorKind.MISSING_RPC,
                    "Máy chủ Supabase chưa cập nhật hàm user_save_recipe (migration 005/010)."
            );
        }

        boolean isPt409OrLegacy = "PT409".equals(errCode) || "40001".equals(errCode)
                || (errCode.isEmpty() && (safeBody.contains("\"PT409\"") || safeBody.contains("\"40001\"")));
        boolean isKnownConcurrencyText = msgLower.contains("đã thay đổi")
                || msgLower.contains("đã tồn tại")
                || (errCode.isEmpty() && (safeBody.contains("đã thay đổi") || safeBody.contains("đã tồn tại")));

        if (isPt409OrLegacy || isKnownConcurrencyText) {
            String conflictMsg;
            if (msgLower.contains("đã tồn tại") || msgLower.contains("mã thao tác") || safeBody.contains("đã tồn tại")) {
                conflictMsg = "Thao tác tạo công thức trước đó đã tồn tại trên máy chủ. Hãy đối chiếu để tải lại dữ liệu hiện có.";
            } else if (msgLower.contains("đã thay đổi") || safeBody.contains("đã thay đổi")) {
                conflictMsg = "Công thức đã thay đổi trên máy chủ kể từ lúc mở biểu mẫu. Hãy tải lại dữ liệu mới nhất trước khi lưu.";
            } else {
                conflictMsg = !errMessage.isEmpty()
                        ? errMessage
                        : "Dữ liệu công thức xung đột trên máy chủ (" + (errCode.isEmpty() ? "PT409" : errCode) + "). Hãy tải lại trước khi lưu.";
            }
            return new SaveRpcErrorClassification(SaveRpcErrorKind.CONFLICT, conflictMsg);
        }

        if (statusCode == 409) {
            String detail = !errMessage.isEmpty() ? errMessage : safeBody;
            if ("23505".equals(errCode)) {
                return new SaveRpcErrorClassification(
                        SaveRpcErrorKind.DEFINITE_ERROR,
                        "Dữ liệu bị trùng ràng buộc duy nhất trên máy chủ (HTTP 409 / 23505)"
                                + (detail.isEmpty() ? "." : ": " + detail)
                );
            }
            return new SaveRpcErrorClassification(
                    SaveRpcErrorKind.DEFINITE_ERROR,
                    "Máy chủ từ chối lưu do xung đột dữ liệu (HTTP 409"
                            + (errCode.isEmpty() ? "" : " / " + errCode) + ")"
                            + (detail.isEmpty() ? "." : ": " + detail)
            );
        }

        return new SaveRpcErrorClassification(SaveRpcErrorKind.DELEGATE_AUTH_OR_GENERIC, null);
    }

    public static SaveRecipeResult parseSaveRecipeResponse(String responseBody) {
        if (isBlank(responseBody)) {
            return null;
        }
        String trimmed = responseBody.trim();
        try {
            if (trimmed.startsWith("{")) {
                JSONObject obj = new JSONObject(trimmed);
                String id = optNullableString(obj, "id");
                String updatedAt = optNullableString(obj, "updated_at");
                String status = optNullableString(obj, "status");
                String visibility = optNullableString(obj, "visibility");
                String publishedAt = optNullableString(obj, "published_at");
                String category = optNullableString(obj, "category");
                if (isBlank(id)) {
                    return null;
                }
                return new SaveRecipeResult(id.trim(), updatedAt, status, visibility, publishedAt, category);
            }
            String scalar = trimmed.replace("\"", "").trim();
            if (scalar.isEmpty() || "null".equalsIgnoreCase(scalar)) {
                return null;
            }
            return new SaveRecipeResult(scalar, null, null);
        } catch (JSONException e) {
            return null;
        }
    }

    public static int parseDeletedRecipeCount(String responseBody) {
        if (isBlank(responseBody)) {
            return 0;
        }
        try {
            JSONArray array = new JSONArray(responseBody.trim());
            int count = 0;
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj != null && !isBlank(optNullableString(obj, "id"))) {
                    count++;
                }
            }
            return count;
        } catch (JSONException e) {
            return 0;
        }
    }

    public static JSONObject buildUserSaveRpcBody(RecipeFormValidator.RecipeFormInput input) throws JSONException {
        JSONObject body = new JSONObject();
        body.put("p_recipe_id", isBlank(input.recipeId) ? JSONObject.NULL : input.recipeId.trim());
        body.put(
                "p_expected_updated_at",
                isBlank(input.expectedUpdatedAt) ? JSONObject.NULL : input.expectedUpdatedAt.trim()
        );
        body.put("p_title", input.title != null ? input.title.trim() : "");
        body.put("p_description", isBlank(input.description) ? JSONObject.NULL : input.description.trim());
        body.put("p_image_url", isBlank(input.imageUrl) ? JSONObject.NULL : input.imageUrl.trim());
        body.put("p_prep_minutes", input.prepMinutes != null ? input.prepMinutes : JSONObject.NULL);
        body.put("p_cook_minutes", input.cookMinutes != null ? input.cookMinutes : JSONObject.NULL);
        body.put("p_servings", input.servings != null ? input.servings : JSONObject.NULL);
        body.put("p_difficulty", isBlank(input.difficulty) ? JSONObject.NULL : input.difficulty.trim());

        JSONArray mealArray = new JSONArray();
        if (input.mealTypes != null) {
            for (int i = 0; i < input.mealTypes.size(); i++) {
                mealArray.put(input.mealTypes.get(i));
            }
        }
        body.put("p_meal_types", mealArray);
        body.put("p_dish_type", isBlank(input.dishType) ? "mon_man" : input.dishType.trim());
        body.put("p_category", isBlank(input.category) ? RecipeFilterHelper.CATEGORY_MAIN : input.category.trim());
        body.put("p_is_soup", input.isSoup);
        body.put("p_cost_level", isBlank(input.costLevel) ? JSONObject.NULL : input.costLevel.trim());
        body.put("p_tips", isBlank(input.tips) ? JSONObject.NULL : input.tips.trim());
        body.put("p_time_is_estimate", input.timeIsEstimate);
        String resolvedStatus = isBlank(input.targetStatus) ? "published" : input.targetStatus.trim();
        if ("pending".equals(resolvedStatus)) {
            resolvedStatus = "published";
        }
        String resolvedVisibility = "draft".equals(resolvedStatus)
                ? "private"
                : (isBlank(input.visibility) ? "private" : input.visibility.trim());
        body.put("p_status", resolvedStatus);
        body.put("p_visibility", resolvedVisibility);

        JSONArray ingArray = new JSONArray();
        ArrayList<RecipeFormValidator.IngredientInput> activeIngs =
                RecipeFormValidator.filterActiveIngredients(input.ingredients);
        for (int i = 0; i < activeIngs.size(); i++) {
            RecipeFormValidator.IngredientInput ing = activeIngs.get(i);
            JSONObject obj = new JSONObject();
            obj.put("ingredient_id", ing.ingredientId.isEmpty() ? JSONObject.NULL : ing.ingredientId);
            obj.put("ingredient_name", ing.ingredientName);
            obj.put("ingredient_group", ing.ingredientGroup);
            obj.put("quantity_text", ing.quantityText);
            obj.put("note", ing.note);
            obj.put("is_optional", ing.optional);
            ingArray.put(obj);
        }
        body.put("p_ingredients", ingArray);

        JSONArray stepArray = new JSONArray();
        ArrayList<RecipeFormValidator.StepInput> activeSteps =
                RecipeFormValidator.filterActiveSteps(input.steps);
        for (int i = 0; i < activeSteps.size(); i++) {
            RecipeFormValidator.StepInput step = activeSteps.get(i);
            JSONObject obj = new JSONObject();
            obj.put("title", step.title);
            obj.put("instruction", step.instruction);
            stepArray.put(obj);
        }
        body.put("p_steps", stepArray);
        return body;
    }

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }

    /**
     * Nối thêm trang kết quả phân trang đồng thời chống trùng UUID. Trả về số phần tử mới thực sự thêm.
     */
    public static int appendUniqueById(java.util.List<Recipe> target, java.util.List<Recipe> incoming) {
        if (target == null || incoming == null || incoming.isEmpty()) {
            return 0;
        }
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < target.size(); i++) {
            Recipe existing = target.get(i);
            if (existing != null && !isBlank(existing.getId())) {
                seen.add(existing.getId().trim());
            }
        }
        int added = 0;
        for (int i = 0; i < incoming.size(); i++) {
            Recipe candidate = incoming.get(i);
            if (candidate == null || isBlank(candidate.getId())) {
                continue;
            }
            String id = candidate.getId().trim();
            if (seen.add(id)) {
                target.add(candidate);
                added++;
            }
        }
        return added;
    }

    /**
     * Tải tối đa limit (3) món cho mỗi section trên HomeFragment qua API nhẹ phía server,
     * ưu tiên món có ảnh hợp lệ và chỉ bổ sung placeholder khi không đủ món có ảnh.
     */
    public void getHomeSectionRecipes(
            String sectionKey,
            int limit,
            Object requestTag,
            RecipeListCallback callback
    ) {
        if (callback == null) {
            return;
        }
        final int safeLimit = Math.max(1, Math.min(limit, 10));
        final int candidateLimit = 30;
        RecipeFilterHelper.FilterState filter = new RecipeFilterHelper.FilterState();
        switch (sectionKey != null ? sectionKey : "") {
            case "under_30":
                filter.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
                break;
            case "meat":
                filter.ingredientGroup = "thit";
                break;
            case "soup":
                filter.category = RecipeFilterHelper.CATEGORY_SOUP;
                filter.isSoupOnly = true;
                break;
            case RecipeFilterHelper.CATEGORY_VEGAN:
                filter.category = RecipeFilterHelper.CATEGORY_VEGAN;
                break;
            case RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE:
                filter.category = RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE;
                break;
            default:
                break;
        }

        searchPublicRecipes(filter, 0, candidateLimit, requestTag, new SearchPageCallback() {
            @Override
            public void onSuccess(SearchPageResult result) {
                callback.onSuccess(RecipeDisplayHelper.prioritizeRecipesWithImages(result.recipes, safeLimit));
            }

            @Override
            public void onError(String errorMessage) {
                callback.onError(errorMessage);
            }
        });
    }

    /**
     * Tải News Feed mặc định của ExploreFragment: chỉ công thức Public do cộng đồng đăng tải,
     * phân trang cursor (published_at, id) mới nhất trước, không bao gồm 100 món Wiki.
     */
    public void getPublicCommunityFeed(
            String cursorPublishedAt,
            String cursorId,
            int limit,
            Object requestTag,
            FeedPageCallback callback
    ) {
        if (callback == null) {
            return;
        }
        int safeLimit = Math.max(1, Math.min(limit, 20));
        JSONObject payload = new JSONObject();
        try {
            payload.put("p_cursor_published_at", isBlank(cursorPublishedAt) ? JSONObject.NULL : cursorPublishedAt.trim());
            payload.put("p_cursor_id", isBlank(cursorId) ? JSONObject.NULL : cursorId.trim());
            payload.put("p_limit", safeLimit);
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói tham số tải Bảng tin.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/rpc/get_public_community_feed";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    try {
                        JSONArray arr = new JSONArray(response);
                        ArrayList<Recipe> list = parseRecipeArray(arr);
                        String nextPub = null;
                        String nextId = null;
                        if (!list.isEmpty()) {
                            Recipe last = list.get(list.size() - 1);
                            nextPub = last.getPublishedAt();
                            nextId = last.getId();
                        }
                        callback.onSuccess(new FeedPageResult(
                                list, nextPub, nextId, list.size() >= safeLimit, null
                        ));
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu bảng tin cộng đồng không đúng định dạng.");
                    }
                },
                error -> {
                    int code = (error != null && error.networkResponse != null) ? error.networkResponse.statusCode : 0;
                    String raw = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8) : "";
                    if (code == 404 || raw.contains("PGRST202")) {
                        // Pre-migration 010: vẫn thử đọc user recipes published trực tiếp nếu có, kèm ghi chú rõ ràng
                        fallbackFetchLegacyCommunityFeed(safeLimit, cursorPublishedAt == null, requestTag, callback);
                        return;
                    }
                    callback.onError(parseVolleyError(error));
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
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

        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 1, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    private void fallbackFetchLegacyCommunityFeed(
            int limit,
            boolean isFirstPage,
            Object requestTag,
            FeedPageCallback callback
    ) {
        if (!isFirstPage) {
            callback.onSuccess(new FeedPageResult(new ArrayList<>(), null, null, false, null));
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=*"
                + "&source_type=eq.user"
                + "&status=eq.published"
                + "&order=created_at.desc,id.desc"
                + "&limit=" + limit;
        executeRecipeListRequest(url, requestTag, new RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                callback.onSuccess(new FeedPageResult(
                        recipes,
                        null,
                        null,
                        false,
                        "Máy chủ chưa triển khai migration 010 (Public/Private). Sau khi cập nhật, các món cộng đồng Công khai sẽ hiển thị đầy đủ tác giả và phân trang."
                ));
            }

            @Override
            public void onError(String errorMessage) {
                callback.onError(errorMessage);
            }
        });
    }

    /**
     * Lấy 5–8 gợi ý từ khóa thật từ tên món & nguyên liệu công khai (hỗ trợ cả tiếng Việt có/không dấu).
     */
    public void getSearchSuggestions(
            String rawQuery,
            int limit,
            Object requestTag,
            SuggestionsCallback callback
    ) {
        if (callback == null) {
            return;
        }
        String cleanQuery = rawQuery != null ? rawQuery.trim() : "";
        if (cleanQuery.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        final int safeLimit = Math.max(1, Math.min(limit, 8));
        JSONObject payload = new JSONObject();
        try {
            payload.put("p_query", cleanQuery);
            payload.put("p_limit", safeLimit);
        } catch (JSONException e) {
            callback.onSuccess(new ArrayList<>());
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/rpc/search_recipe_suggestions";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    try {
                        JSONArray arr = new JSONArray(response);
                        ArrayList<SearchSuggestion> list = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject obj = arr.optJSONObject(i);
                            if (obj == null) continue;
                            String s = optNullableString(obj, "suggestion");
                            String t = optNullableString(obj, "suggestion_type");
                            if (!isBlank(s)) {
                                list.add(new SearchSuggestion(s.trim(), t != null ? t : "recipe"));
                            }
                        }
                        callback.onSuccess(list);
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc gợi ý tìm kiếm.");
                    }
                },
                error -> {
                    int code = (error != null && error.networkResponse != null) ? error.networkResponse.statusCode : 0;
                    String raw = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8) : "";
                    if (code == 404 || raw.contains("PGRST202")) {
                        fallbackLoadSuggestionsFromRest(cleanQuery, safeLimit, requestTag, callback);
                        return;
                    }
                    callback.onError(parseVolleyError(error));
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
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

        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, 1.0f));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    private void fallbackLoadSuggestionsFromRest(
            String cleanQuery,
            int safeLimit,
            Object requestTag,
            SuggestionsCallback callback
    ) {
        final String normalizedQuery = RecipeFilterHelper.normalizeVietnamese(cleanQuery);
        if (normalizedQuery.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=title"
                + "&status=eq.published"
                + "&order=title.asc"
                + "&limit=150";

        JsonArrayRequest req = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    ArrayList<SearchSuggestion> results = new ArrayList<>();
                    java.util.HashSet<String> seen = new java.util.HashSet<>();
                    for (int i = 0; i < response.length() && results.size() < safeLimit; i++) {
                        JSONObject o = response.optJSONObject(i);
                        String title = optNullableString(o, "title");
                        if (!isBlank(title)
                                && RecipeFilterHelper.normalizeVietnamese(title).contains(normalizedQuery)
                                && seen.add(title.toLowerCase(Locale.ROOT))) {
                            results.add(new SearchSuggestion(title, "recipe"));
                        }
                    }
                    callback.onSuccess(results);
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };
        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, 1.0f));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    /**
     * Tìm kiếm & lọc phân trang (offset/limit=10) trên toàn bộ công thức công khai (Wiki + Community Public).
     */
    public void searchPublicRecipes(
            RecipeFilterHelper.FilterState filter,
            int offset,
            int limit,
            Object requestTag,
            SearchPageCallback callback
    ) {
        if (callback == null) {
            return;
        }
        final RecipeFilterHelper.FilterState effective = filter != null
                ? filter.copy()
                : new RecipeFilterHelper.FilterState();
        final int safeLimit = Math.max(1, Math.min(limit, 30));
        final int safeOffset = Math.max(0, offset);

        String categoryForRpc = effective.category;
        String ingredientGroupForRpc = effective.ingredientGroup;
        Boolean isSoupForRpc = effective.isSoupOnly ? Boolean.TRUE : null;

        if (RecipeFilterHelper.CATEGORY_MEAT.equals(categoryForRpc)) {
            categoryForRpc = null;
            if (isBlank(ingredientGroupForRpc)) {
                ingredientGroupForRpc = "thit";
            }
        } else if (RecipeFilterHelper.CATEGORY_QUICK.equals(categoryForRpc)) {
            categoryForRpc = null;
            if (isBlank(effective.timeFilter)) {
                effective.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
            }
        }

        JSONObject payload = new JSONObject();
        try {
            payload.put("p_query", !effective.hasQuery() ? JSONObject.NULL : effective.query.trim());
            payload.put("p_category",
                    isBlank(categoryForRpc) || RecipeFilterHelper.CATEGORY_ALL.equals(categoryForRpc)
                            ? JSONObject.NULL : categoryForRpc.trim());
            payload.put("p_time_filter", isBlank(effective.timeFilter) ? JSONObject.NULL : effective.timeFilter.trim());
            payload.put("p_difficulty", isBlank(effective.difficulty) ? JSONObject.NULL : effective.difficulty.trim());
            payload.put("p_cost_level", isBlank(effective.costLevel) ? JSONObject.NULL : effective.costLevel.trim());
            payload.put("p_ingredient_group", isBlank(ingredientGroupForRpc) ? JSONObject.NULL : ingredientGroupForRpc.trim());
            payload.put("p_is_soup", isSoupForRpc != null ? isSoupForRpc : JSONObject.NULL);
            payload.put("p_limit", safeLimit);
            payload.put("p_offset", safeOffset);
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói bộ lọc tìm kiếm.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/rpc/search_public_recipes";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    try {
                        JSONArray arr = new JSONArray(response);
                        ArrayList<Recipe> page = parseRecipeArray(arr);
                        callback.onSuccess(new SearchPageResult(page, page.size() >= safeLimit, null));
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu kết quả tìm kiếm không đúng định dạng.");
                    }
                },
                error -> {
                    int code = (error != null && error.networkResponse != null) ? error.networkResponse.statusCode : 0;
                    String raw = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8) : "";
                    if (code == 404 || raw.contains("PGRST202")) {
                        fallbackSearchLegacyRest(effective, safeOffset, safeLimit, requestTag, callback);
                        return;
                    }
                    callback.onError(parseVolleyError(error));
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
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

        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 1, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    private void fallbackSearchLegacyRest(
            RecipeFilterHelper.FilterState effective,
            int offset,
            int limit,
            Object requestTag,
            SearchPageCallback callback
    ) {
        StringBuilder sb = new StringBuilder(SupabaseConfig.REST_BASE_URL + "/recipes");
        String selectExpr = !isBlank(effective.ingredientGroup)
                || RecipeFilterHelper.CATEGORY_MEAT.equals(effective.category)
                || effective.hasQuery()
                ? "*,recipe_ingredients(is_optional,ingredients(id,name,ingredient_group))"
                : "*";
        sb.append("?select=").append(Uri.encode(selectExpr, ",()*"));
        sb.append("&status=eq.published");

        if (RecipeFilterHelper.TIME_UNDER_30.equals(effective.timeFilter)) {
            sb.append("&total_minutes=not.is.null&total_minutes=lt.30");
        } else if (RecipeFilterHelper.TIME_30_60.equals(effective.timeFilter)) {
            sb.append("&total_minutes=not.is.null&total_minutes=gte.30&total_minutes=lte.60");
        } else if (RecipeFilterHelper.TIME_OVER_60.equals(effective.timeFilter)) {
            sb.append("&total_minutes=not.is.null&total_minutes=gt.60");
        }
        if (!isBlank(effective.difficulty)) {
            sb.append("&difficulty=eq.").append(Uri.encode(effective.difficulty.trim()));
        }
        if (!isBlank(effective.costLevel)) {
            sb.append("&cost_level=eq.").append(Uri.encode(effective.costLevel.trim()));
        }
        if (effective.isSoupOnly || RecipeFilterHelper.CATEGORY_SOUP.equals(effective.category)) {
            sb.append("&or=(is_soup.eq.true,dish_type.eq.mon_nuoc)");
        } else if (RecipeFilterHelper.CATEGORY_VEGAN.equals(effective.category)) {
            sb.append("&dish_type=eq.mon_chay");
        }

        // Trong chế độ fallback trước migration 009/010, khi cần lọc text/ingredient_group cục bộ thì chỉ tải trang nhẹ
        boolean needsClientFilter = effective.hasQuery()
                || !isBlank(effective.ingredientGroup)
                || (!isBlank(effective.category)
                    && !RecipeFilterHelper.CATEGORY_ALL.equals(effective.category)
                    && !RecipeFilterHelper.CATEGORY_SOUP.equals(effective.category)
                    && !RecipeFilterHelper.CATEGORY_VEGAN.equals(effective.category));

        sb.append("&order=created_at.desc,title.asc");
        if (!needsClientFilter) {
            sb.append("&limit=").append(limit).append("&offset=").append(offset);
        } else {
            sb.append("&limit=100&offset=0");
        }

        JsonArrayRequest req = new JsonArrayRequest(
                Request.Method.GET,
                sb.toString(),
                null,
                response -> {
                    try {
                        ArrayList<Recipe> rawList = parseRecipeArray(response);
                        if (!needsClientFilter) {
                            callback.onSuccess(new SearchPageResult(rawList, rawList.size() >= limit, null));
                            return;
                        }
                        ArrayList<Recipe> filtered = RecipeFilterHelper.filterByState(rawList, effective);
                        int from = Math.min(offset, filtered.size());
                        int to = Math.min(offset + limit, filtered.size());
                        ArrayList<Recipe> slice = new ArrayList<>(filtered.subList(from, to));
                        callback.onSuccess(new SearchPageResult(
                                slice,
                                to < filtered.size(),
                                "Đang tìm kiếm ở chế độ tương thích trước khi triển khai migration 009/010."
                        ));
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc dữ liệu tìm kiếm.");
                    }
                },
                error -> callback.onError(parseVolleyError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };
        enqueueWithPolicy(req, requestTag);
    }

    /**
     * Lấy tên & avatar công khai của tác giả công thức cộng đồng đang Public (chỉ chạy sau migration 010).
     */
    public void getPublicRecipeAuthor(
            String recipeId,
            Object requestTag,
            AuthorCallback callback
    ) {
        if (callback == null || isBlank(recipeId)) {
            return;
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("p_recipe_id", recipeId.trim());
        } catch (JSONException e) {
            callback.onNotAvailable();
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/rpc/get_public_recipe_author";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    try {
                        JSONArray arr = new JSONArray(response);
                        if (arr.length() == 0) {
                            callback.onNotAvailable();
                            return;
                        }
                        JSONObject row = arr.optJSONObject(0);
                        String name = optNullableString(row, "author_display_name");
                        String avatar = optNullableString(row, "author_avatar_url");
                        callback.onSuccess(name, avatar);
                    } catch (JSONException e) {
                        callback.onNotAvailable();
                    }
                },
                error -> callback.onNotAvailable()
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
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
        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, 1.0f));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    /**
     * Đổi chế độ Công khai / Riêng tư cho công thức cá nhân qua RPC user_set_recipe_visibility (có PT409 check).
     */
    public void userSetRecipeVisibility(
            SessionHelper sessionHelper,
            String recipeId,
            String targetVisibility,
            String expectedUpdatedAt,
            Object requestTag,
            SaveRecipeCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        if (isBlank(recipeId) || (!"public".equals(targetVisibility) && !"private".equals(targetVisibility))) {
            callback.onError("Tham số thay đổi chế độ hiển thị không hợp lệ.");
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
                executeSetVisibilityRpc(
                        sessionHelper, startGeneration, result.accessToken,
                        recipeId.trim(), targetVisibility, expectedUpdatedAt, false, requestTag, callback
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

    private void executeSetVisibilityRpc(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String recipeId,
            String targetVisibility,
            String expectedUpdatedAt,
            boolean alreadyRetried,
            Object requestTag,
            SaveRecipeCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("p_recipe_id", recipeId);
            payload.put("p_visibility", targetVisibility);
            payload.put("p_expected_updated_at", isBlank(expectedUpdatedAt) ? JSONObject.NULL : expectedUpdatedAt.trim());
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói yêu cầu thay đổi quyền hiển thị.");
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/rpc/user_set_recipe_visibility";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    SaveRecipeResult parsed = parseSaveRecipeResponse(response);
                    if (parsed == null) {
                        callback.onError("Không đọc được kết quả cập nhật chế độ hiển thị.");
                        return;
                    }
                    callback.onSuccess(parsed);
                },
                error -> {
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode : 0;
                    String rawBody = (error != null && error.networkResponse != null
                            && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8) : "";
                    SaveRpcErrorClassification classified = classifySaveRpcError(statusCode, rawBody);
                    if (classified.kind == SaveRpcErrorKind.CONFLICT) {
                        callback.onConflict(classified.message);
                        return;
                    }
                    if (statusCode == 404 || rawBody.contains("PGRST202")) {
                        callback.onError("Chức năng Công khai/Riêng tư cần triển khai migration 010 trên Supabase.");
                        return;
                    }
                    handleAuthAwareUserError(
                            sessionHelper,
                            expectedGeneration,
                            error,
                            alreadyRetried,
                            newToken -> executeSetVisibilityRpc(
                                    sessionHelper, expectedGeneration, newToken, recipeId,
                                    targetVisibility, expectedUpdatedAt, true, requestTag, callback
                            ),
                            callback::onSessionExpired,
                            callback::onError
                    );
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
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
        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, 1.0f));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }
}

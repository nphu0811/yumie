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

    public static final String RECIPE_LIST_COLUMNS =
            "id,owner_id,title,description,image_url,"
                    + "prep_minutes,cook_minutes,total_minutes,servings,"
                    + "difficulty,meal_types,dish_type,is_soup,cost_level,"
                    + "tips,time_is_estimate,source_type,status,"
                    + "source_url,source_author,source_license,source_changes,"
                    + "image_source_url,image_author,image_license,"
                    + "created_at,updated_at";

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

        public SaveRecipeResult(String recipeId, String updatedAt, String status) {
            this.recipeId = recipeId;
            this.updatedAt = updatedAt;
            this.status = status;
        }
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

    /**
     * Lấy danh sách công thức đã xuất bản kèm thông tin nhẹ nhóm nguyên liệu (is_optional, ingredient_group)
     * phục vụ thuật toán gợi ý "Hôm nay nấu gì?".
     */
    public void getPublishedRecipesForRecommendation(Object requestTag, RecipeListCallback callback) {
        if (callback == null) {
            return;
        }
        String selectColumns = RECIPE_LIST_COLUMNS
                + ",recipe_ingredients(is_optional,ingredients(id,ingredient_group))";
        ArrayList<Recipe> accumulated = new ArrayList<>();
        fetchPublishedPage(selectColumns, 0, accumulated, requestTag, callback);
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

        recipe.setSourceUrl(optNullableString(obj, "source_url"));
        recipe.setSourceAuthor(optNullableString(obj, "source_author"));
        recipe.setSourceLicense(optNullableString(obj, "source_license"));
        recipe.setSourceChanges(optNullableString(obj, "source_changes"));
        recipe.setImageSourceUrl(optNullableString(obj, "image_source_url"));
        recipe.setImageAuthor(optNullableString(obj, "image_author"));
        recipe.setImageLicense(optNullableString(obj, "image_license"));
        recipe.setCreatedAt(optNullableString(obj, "created_at"));
        recipe.setUpdatedAt(optNullableString(obj, "updated_at"));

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
                + "?select=" + Uri.encode(RECIPE_LIST_COLUMNS, ",()")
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
     * Xóa công thức Nháp hoặc Bị từ chối của chính người dùng (pending/published bị RLS từ chối).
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
                + "&owner_id=eq." + Uri.encode(userId.trim())
                + "&status=in.(draft,rejected)";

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
                    "Máy chủ Supabase chưa có hàm user_save_recipe. Hãy chạy migration 005_user_save_recipe_rpc.sql trước khi lưu."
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
                if (isBlank(id)) {
                    return null;
                }
                return new SaveRecipeResult(id.trim(), updatedAt, status);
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
        body.put("p_is_soup", input.isSoup);
        body.put("p_cost_level", isBlank(input.costLevel) ? JSONObject.NULL : input.costLevel.trim());
        body.put("p_tips", isBlank(input.tips) ? JSONObject.NULL : input.tips.trim());
        body.put("p_time_is_estimate", input.timeIsEstimate);
        body.put("p_status", isBlank(input.targetStatus) ? "draft" : input.targetStatus.trim());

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
}

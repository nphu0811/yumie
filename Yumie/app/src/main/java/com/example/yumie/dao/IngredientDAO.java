package com.example.yumie.dao;

import android.content.Context;
import android.net.Uri;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.example.yumie.models.Ingredient;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.network.VolleySingleton;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;

/**
 * DAO tải danh mục nguyên liệu chuẩn hóa từ bảng public.ingredients (chỉ đọc ở ứng dụng người dùng).
 */
public class IngredientDAO {

    private static final int REQUEST_TIMEOUT_MS = 15000;
    private static final int PAGE_SIZE = 500;

    public interface IngredientListCallback {
        void onSuccess(ArrayList<Ingredient> ingredients);

        void onError(String errorMessage);
    }

    private final VolleySingleton volley;

    public IngredientDAO(Context context) {
        this.volley = VolleySingleton.getInstance(context);
    }

    public void cancelRequests(Object tag) {
        volley.cancelPendingRequests(tag);
    }

    public void getAllIngredients(Object requestTag, IngredientListCallback callback) {
        if (callback == null) {
            return;
        }
        ArrayList<Ingredient> accumulated = new ArrayList<>();
        fetchPage(0, accumulated, requestTag, callback);
    }

    private void fetchPage(
            int offset,
            ArrayList<Ingredient> accumulated,
            Object requestTag,
            IngredientListCallback callback
    ) {
        String url = SupabaseConfig.REST_BASE_URL + "/ingredients"
                + "?select=" + Uri.encode("id,name,ingredient_group,created_by", ",()")
                + "&order=name.asc"
                + "&limit=" + PAGE_SIZE
                + "&offset=" + offset;

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        ArrayList<Ingredient> page = parseIngredientsArray(response);
                        accumulated.addAll(page);
                        if (page.size() >= PAGE_SIZE) {
                            fetchPage(offset + page.size(), accumulated, requestTag, callback);
                        } else {
                            callback.onSuccess(accumulated);
                        }
                    } catch (JSONException e) {
                        callback.onError("Dữ liệu nguyên liệu không đúng định dạng.");
                    }
                },
                error -> callback.onError(buildReadableError(error))
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildHeaders();
            }
        };

        request.setRetryPolicy(new DefaultRetryPolicy(
                REQUEST_TIMEOUT_MS,
                1,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));
        request.setShouldCache(false);
        volley.addToRequestQueue(request, requestTag);
    }

    public static ArrayList<Ingredient> parseIngredientsArray(JSONArray array) throws JSONException {
        ArrayList<Ingredient> list = new ArrayList<>();
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            String id = optCleanString(obj, "id");
            String name = optCleanString(obj, "name");
            if (id == null || name == null) {
                continue;
            }
            Ingredient ing = new Ingredient();
            ing.setId(id);
            ing.setName(name);
            ing.setIngredientGroup(optCleanString(obj, "ingredient_group"));
            ing.setCreatedBy(optCleanString(obj, "created_by"));
            list.add(ing);
        }
        return list;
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

    private static String buildReadableError(VolleyError error) {
        if (error instanceof NoConnectionError) {
            return "Không có kết nối mạng để tải danh sách nguyên liệu.";
        }
        if (error instanceof TimeoutError) {
            return "Tải danh sách nguyên liệu quá thời gian chờ.";
        }
        if (error != null && error.networkResponse != null) {
            int code = error.networkResponse.statusCode;
            String body = error.networkResponse.data != null
                    ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                    : "";
            if (!body.isEmpty()) {
                return "Không thể tải nguyên liệu (HTTP " + code + "): " + body;
            }
            return "Không thể tải nguyên liệu (HTTP " + code + ").";
        }
        return "Không thể tải danh sách nguyên liệu.";
    }
}

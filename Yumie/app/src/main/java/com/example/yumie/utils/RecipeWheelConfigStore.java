package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lưu cấu hình danh sách món Tùy chỉnh cho Vòng quay Yumie bằng SharedPreferences,
 * tách biệt hoàn toàn theo user_id để không dùng chung giữa hai tài khoản.
 */
public class RecipeWheelConfigStore {

    public static final String PREF_WHEEL_CONFIG = "yumie_recipe_wheel_prefs";
    private static final String KEY_PREFIX_CUSTOM_IDS = "wheel_custom_ids_";
    private static final String KEY_PREFIX_LAST_MODE = "wheel_last_mode_";
    private static final Object LOCK = new Object();

    private final SharedPreferences prefs;

    public RecipeWheelConfigStore(Context context) {
        this(context.getApplicationContext().getSharedPreferences(PREF_WHEEL_CONFIG, Context.MODE_PRIVATE));
    }

    public RecipeWheelConfigStore(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public void saveCustomIds(String userId, List<String> recipeIds) {
        if (isBlank(userId)) {
            return;
        }
        Set<String> cleanIds = new LinkedHashSet<>();
        if (recipeIds != null) {
            for (int i = 0; i < recipeIds.size() && cleanIds.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS; i++) {
                String id = recipeIds.get(i);
                if (!isBlank(id)) {
                    cleanIds.add(id.trim());
                }
            }
        }
        JSONArray arr = new JSONArray();
        for (String id : cleanIds) {
            arr.put(id);
        }
        synchronized (LOCK) {
            prefs.edit().putString(customIdsKey(userId), arr.toString()).commit();
        }
    }

    public ArrayList<String> getCustomIds(String userId) {
        ArrayList<String> result = new ArrayList<>();
        if (isBlank(userId)) {
            return result;
        }
        String raw;
        synchronized (LOCK) {
            raw = prefs.getString(customIdsKey(userId), null);
        }
        if (isBlank(raw)) {
            return result;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            Set<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < arr.length() && result.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS; i++) {
                String id = arr.optString(i, "");
                if (!isBlank(id) && seen.add(id.trim())) {
                    result.add(id.trim());
                }
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        return result;
    }

    public void clearCustomIds(String userId) {
        if (isBlank(userId)) {
            return;
        }
        synchronized (LOCK) {
            prefs.edit().remove(customIdsKey(userId)).commit();
        }
    }

    public void clearAllForUser(String userId) {
        if (isBlank(userId)) {
            return;
        }
        synchronized (LOCK) {
            prefs.edit()
                    .remove(customIdsKey(userId))
                    .remove(lastModeKey(userId))
                    .commit();
        }
    }

    private static String customIdsKey(String userId) {
        return KEY_PREFIX_CUSTOM_IDS + userId.trim().toLowerCase(Locale.ROOT);
    }

    private static String lastModeKey(String userId) {
        return KEY_PREFIX_LAST_MODE + userId.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }
}

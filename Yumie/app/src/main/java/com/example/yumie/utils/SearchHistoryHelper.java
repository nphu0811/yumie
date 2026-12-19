package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Lưu lịch sử tìm kiếm theo từng tài khoản trong SharedPreferences:
 * - Tối đa 10 từ khóa gần nhất.
 * - Không lưu rỗng, không trùng lặp (đưa từ khóa tìm lại lên đầu).
 * - Tách riêng hoàn toàn lịch sử giữa các tài khoản bằng userId.
 */
public class SearchHistoryHelper {

    public static final String PREF_SEARCH_HISTORY = "yumie_search_history_prefs";
    public static final int MAX_HISTORY_ITEMS = 10;
    private static final String KEY_PREFIX = "history_";

    private final SharedPreferences prefs;

    public SearchHistoryHelper(Context context) {
        this(context.getApplicationContext().getSharedPreferences(PREF_SEARCH_HISTORY, Context.MODE_PRIVATE));
    }

    public SearchHistoryHelper(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public static String buildAccountKey(String userId) {
        String clean = userId != null ? userId.trim().toLowerCase(Locale.ROOT) : "";
        return KEY_PREFIX + (clean.isEmpty() ? "guest" : clean);
    }

    public static String normalizeQueryInput(String rawQuery) {
        if (rawQuery == null) {
            return "";
        }
        return rawQuery.trim().replaceAll("\\s+", " ");
    }

    public synchronized ArrayList<String> getHistory(String userId) {
        ArrayList<String> out = new ArrayList<>();
        String raw = prefs.getString(buildAccountKey(userId), null);
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length() && out.size() < MAX_HISTORY_ITEMS; i++) {
                String item = normalizeQueryInput(arr.optString(i, ""));
                if (!item.isEmpty() && !containsIgnoreCase(out, item)) {
                    out.add(item);
                }
            }
        } catch (JSONException ignored) {
            // Dữ liệu lỗi định dạng cục bộ -> trả danh sách trống an toàn
        }
        return out;
    }

    public synchronized boolean addQuery(String userId, String rawQuery) {
        String clean = normalizeQueryInput(rawQuery);
        if (clean.isEmpty()) {
            return false;
        }
        ArrayList<String> current = getHistory(userId);
        removeIgnoreCase(current, clean);
        current.add(0, clean);
        while (current.size() > MAX_HISTORY_ITEMS) {
            current.remove(current.size() - 1);
        }
        return persist(userId, current);
    }

    public synchronized boolean removeQuery(String userId, String rawQuery) {
        String clean = normalizeQueryInput(rawQuery);
        if (clean.isEmpty()) {
            return false;
        }
        ArrayList<String> current = getHistory(userId);
        if (!removeIgnoreCase(current, clean)) {
            return false;
        }
        return persist(userId, current);
    }

    public synchronized boolean clearHistory(String userId) {
        return prefs.edit().remove(buildAccountKey(userId)).commit();
    }

    private boolean persist(String userId, ArrayList<String> items) {
        if (items == null || items.isEmpty()) {
            return prefs.edit().remove(buildAccountKey(userId)).commit();
        }
        JSONArray arr = new JSONArray();
        for (int i = 0; i < items.size() && i < MAX_HISTORY_ITEMS; i++) {
            arr.put(items.get(i));
        }
        return prefs.edit().putString(buildAccountKey(userId), arr.toString()).commit();
    }

    private static boolean containsIgnoreCase(ArrayList<String> list, String value) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean removeIgnoreCase(ArrayList<String> list, String value) {
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).equalsIgnoreCase(value)) {
                list.remove(i);
                removed = true;
            }
        }
        return removed;
    }
}

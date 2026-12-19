package com.example.yumie.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Lưu và áp dụng chế độ giao diện Sáng / Tối đồng nhất toàn ứng dụng Yumie bằng SharedPreferences.
 */
public final class ThemeHelper {

    public static final String PREF_UI = "yumie_ui_prefs";
    private static final String KEY_DARK_MODE = "dark_mode_enabled";

    private ThemeHelper() {
    }

    public static boolean isDarkMode(Context context) {
        if (context == null) {
            return false;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_UI, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_DARK_MODE, false);
    }

    public static void applySavedTheme(Context context) {
        boolean darkMode = isDarkMode(context);
        int targetMode = darkMode
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO;
        if (AppCompatDelegate.getDefaultNightMode() != targetMode) {
            AppCompatDelegate.setDefaultNightMode(targetMode);
        }
    }

    public static void setDarkMode(Context context, boolean darkMode) {
        if (context == null) {
            return;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_UI, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_DARK_MODE, darkMode).apply();
        int targetMode = darkMode
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO;
        AppCompatDelegate.setDefaultNightMode(targetMode);
    }

    public static boolean isDarkModeSavedInPrefs(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(KEY_DARK_MODE, false);
    }

    public static void saveDarkModeToPrefs(SharedPreferences prefs, boolean darkMode) {
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_DARK_MODE, darkMode).commit();
        }
    }
}

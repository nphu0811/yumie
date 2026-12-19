package com.example.yumie.network;

import java.util.HashMap;
import java.util.Map;

/**
 * Cấu hình kết nối Supabase REST API & Auth API cho ứng dụng Android Yumie.
 * Chỉ sử dụng URL dự án và Publishable Key công khai giống Yumie Admin Web,
 * tuyệt đối không chứa secret key hay service_role key.
 */
public final class SupabaseConfig {

    public static final String SUPABASE_URL = "https://piwsivlnxrmxltcdihch.supabase.co";
    public static final String SUPABASE_PUBLISHABLE_KEY =
            "sb_publishable_JztEeZY3z_S_5rHZSYYSug_-jmPBqBC";
    public static final String REST_BASE_URL = SUPABASE_URL + "/rest/v1";
    public static final String AUTH_BASE_URL = SUPABASE_URL + "/auth/v1";
    public static final String FUNCTIONS_BASE_URL = SUPABASE_URL + "/functions/v1";
    public static final String PUBLIC_RECIPE_IMAGES_BUCKET = "recipe-images";
    public static final String USER_RECIPE_IMAGES_BUCKET = "user-recipe-images";
    public static final String USER_AVATARS_BUCKET = "user-avatars";
    public static final String SUPABASE_OAUTH_CALLBACK_URL = AUTH_BASE_URL + "/callback";
    public static final String OAUTH_REDIRECT_SCHEME = "com.example.yumie";
    public static final String OAUTH_REDIRECT_HOST = "auth";
    public static final String OAUTH_REDIRECT_PATH = "/callback";
    public static final String OAUTH_REDIRECT_URI =
            OAUTH_REDIRECT_SCHEME + "://" + OAUTH_REDIRECT_HOST + OAUTH_REDIRECT_PATH;

    private SupabaseConfig() {
    }

    /**
     * Tạo HTTP header cho các request đọc dữ liệu công khai (anon),
     * giữ nguyên hành vi Giai đoạn 7.1.
     */
    public static Map<String, String> buildHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("apikey", SUPABASE_PUBLISHABLE_KEY);
        headers.put("Authorization", "Bearer " + SUPABASE_PUBLISHABLE_KEY);
        headers.put("Accept", "application/json");
        return headers;
    }

    /**
     * Tạo HTTP header cho các endpoint Supabase Auth không cần Bearer token phiên cũ
     * (đăng ký, đăng nhập mật khẩu, làm mới refresh_token).
     */
    public static Map<String, String> buildAuthHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("apikey", SUPABASE_PUBLISHABLE_KEY);
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        return headers;
    }

    /**
     * Tạo HTTP header cho các endpoint cần xác thực người dùng (public.profiles, auth/user, logout).
     * Bắt buộc truyền access_token thật của phiên; không dùng publishable key thay thế JWT người dùng.
     */
    public static Map<String, String> buildUserHeaders(String accessToken) {
        Map<String, String> headers = new HashMap<>();
        headers.put("apikey", SUPABASE_PUBLISHABLE_KEY);
        if (accessToken != null && !accessToken.trim().isEmpty()) {
            headers.put("Authorization", "Bearer " + accessToken.trim());
        }
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        return headers;
    }
}

package com.example.yumie.dao;

import android.content.Context;
import android.net.Uri;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.example.yumie.models.User;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.network.VolleySingleton;
import com.example.yumie.utils.SessionHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * DAO đọc hồ sơ cá nhân từ bảng public.profiles theo RLS (chỉ đọc hồ sơ của chính người dùng đang đăng nhập).
 * Kiểm tra session_generation ở mọi callback để tránh request cũ đè dữ liệu hoặc xóa phiên của tài khoản mới.
 */
public class ProfileDAO {

    private static final int REQUEST_TIMEOUT_MS = 15000;

    public interface ProfileCallback {
        void onSuccess(User profile);

        void onNetworkError(User cachedUser, String errorMessage);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    private final VolleySingleton volley;
    private final AuthDAO authDAO;

    public ProfileDAO(Context context) {
        this.volley = VolleySingleton.getInstance(context);
        this.authDAO = new AuthDAO(context);
    }

    public void cancelRequests(Object tag) {
        volley.cancelPendingRequests(tag);
    }

    public void getMyProfile(SessionHelper sessionHelper, ProfileCallback callback) {
        getMyProfile(sessionHelper, null, callback);
    }

    /**
     * Tải hồ sơ của chính tài khoản đang đăng nhập từ public.profiles bằng Bearer access_token thật.
     */
    public void getMyProfile(
            SessionHelper sessionHelper,
            Object requestTag,
            ProfileCallback callback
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
                fetchProfileFromRest(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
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
                    callback.onNetworkError(sessionHelper.getCurrentUser(), errorMessage);
                } else {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    callback.onSessionExpired(errorMessage);
                }
            }
        });
    }

    private void fetchProfileFromRest(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            ProfileCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String userId = sessionHelper.getUserId();
        if (userId == null || userId.trim().isEmpty()
                || accessToken == null || accessToken.trim().isEmpty()) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            callback.onSessionExpired("Thông tin phiên không hợp lệ. Vui lòng đăng nhập lại.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/profiles"
                + "?select=" + Uri.encode("id,display_name,avatar_url,created_at", ",()")
                + "&id=eq." + Uri.encode(userId.trim());

        JsonArrayRequest request = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    try {
                        User profile = parseMyProfileArray(response, userId, sessionHelper.getEmail());
                        if (profile == null) {
                            callback.onError("Không tìm thấy hồ sơ cá nhân tương ứng với tài khoản.");
                            return;
                        }
                        if (sessionHelper.updateProfileInfo(profile, expectedGeneration)) {
                            callback.onSuccess(profile);
                        }
                    } catch (JSONException e) {
                        callback.onError("Lỗi đọc dữ liệu hồ sơ từ máy chủ.");
                    }
                },
                error -> handleProfileVolleyError(
                        error,
                        sessionHelper,
                        expectedGeneration,
                        alreadyRetriedAfterRefresh,
                        requestTag,
                        callback
                )
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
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

    private void handleProfileVolleyError(
            VolleyError error,
            SessionHelper sessionHelper,
            long expectedGeneration,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            ProfileCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }

        if (error instanceof NoConnectionError || error instanceof TimeoutError
                || error == null || error.networkResponse == null) {
            callback.onNetworkError(
                    sessionHelper.getCurrentUser(),
                    "Mất kết nối mạng khi tải hồ sơ. Hiển thị thông tin đã lưu cục bộ."
            );
            return;
        }

        int statusCode = error.networkResponse.statusCode;
        if (statusCode == 429 || (statusCode >= 500 && statusCode <= 599)) {
            callback.onNetworkError(
                    sessionHelper.getCurrentUser(),
                    "Máy chủ Supabase tạm thời gián đoạn (" + statusCode + ")."
            );
            return;
        }

        if (statusCode == 401 && !alreadyRetriedAfterRefresh && sessionHelper.canRefreshSession()) {
            authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
                @Override
                public void onSuccess(AuthDAO.AuthSessionResult result) {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    fetchProfileFromRest(
                            sessionHelper,
                            expectedGeneration,
                            result.accessToken,
                            true,
                            requestTag,
                            callback
                    );
                }

                @Override
                public void onError(int refreshStatus, boolean isTemporaryOrNetwork, String errorMessage) {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (!FavoriteDAO.isUnrecoverableSessionError(refreshStatus, isTemporaryOrNetwork)) {
                        callback.onNetworkError(sessionHelper.getCurrentUser(), errorMessage);
                    } else {
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        callback.onSessionExpired(errorMessage);
                    }
                }
            });
            return;
        }

        if (statusCode == 401) {
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            callback.onSessionExpired("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
            return;
        }

        String body = "";
        if (error.networkResponse.data != null) {
            body = new String(error.networkResponse.data, StandardCharsets.UTF_8);
        }
        callback.onError("Không thể tải hồ sơ cá nhân (" + statusCode + ")"
                + (body.isEmpty() ? "." : ": " + body));
    }

    /**
     * Chuyển JSONArray trả về từ /rest/v1/profiles thành User, chỉ chấp nhận đúng user_id hiện tại.
     */
    public static User parseMyProfileArray(
            JSONArray response,
            String expectedUserId,
            String authEmail
    ) throws JSONException {
        if (response == null || response.length() == 0) {
            return null;
        }
        JSONObject item = response.getJSONObject(0);
        String profileId = optNullableString(item, "id");
        if (profileId == null) {
            return null;
        }
        if (expectedUserId != null && !expectedUserId.trim().equals(profileId)) {
            return null;
        }

        User user = new User();
        user.setId(profileId);
        user.setEmail(authEmail);
        user.setDisplayName(optNullableString(item, "display_name"));
        user.setAvatarUrl(optNullableString(item, "avatar_url"));
        user.setCreatedAt(optNullableString(item, "created_at"));
        return user;
    }

    private static String optNullableString(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        String value = obj.optString(key, null);
        if (value == null || "null".equalsIgnoreCase(value) || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }
}

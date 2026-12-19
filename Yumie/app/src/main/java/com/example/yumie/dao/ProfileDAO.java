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

    public interface UpdateAccountCallback {
        void onSuccess(User updatedUser, String message);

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

    /**
     * Tải cả hồ sơ công khai (profiles) và thông tin riêng tư owner-only (user_private_details).
     * Nếu Supabase chưa chạy migration 011 (thiếu user_private_details), vẫn trả hồ sơ an toàn với phone/birth_date = null.
     */
    public void loadAccountDetails(
            SessionHelper sessionHelper,
            Object requestTag,
            ProfileCallback callback
    ) {
        getMyProfile(sessionHelper, requestTag, new ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
                    callback.onSessionExpired("Phiên đăng nhập đã kết thúc.");
                    return;
                }
                final long gen = sessionHelper.getSessionGeneration();
                authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
                    @Override
                    public void onSuccess(AuthDAO.AuthSessionResult result) {
                        if (sessionHelper.getSessionGeneration() != gen) {
                            return;
                        }
                        fetchPrivateDetailsInternal(sessionHelper, gen, result.accessToken, profile, requestTag, callback);
                    }

                    @Override
                    public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                        callback.onSuccess(profile);
                    }
                });
            }

            @Override
            public void onNetworkError(User cachedUser, String errorMessage) {
                callback.onNetworkError(cachedUser, errorMessage);
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                callback.onSessionExpired(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                callback.onError(errorMessage);
            }
        });
    }

    private void fetchPrivateDetailsInternal(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            User baseProfile,
            Object requestTag,
            ProfileCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        String userId = sessionHelper.getUserId();
        if (userId == null || userId.trim().isEmpty()) {
            callback.onSuccess(baseProfile);
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/user_private_details"
                + "?select=user_id,phone,birth_date"
                + "&user_id=eq." + Uri.encode(userId.trim());

        JsonArrayRequest req = new JsonArrayRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (response != null && response.length() > 0) {
                        JSONObject row = response.optJSONObject(0);
                        if (row != null) {
                            baseProfile.setPhone(optNullableString(row, "phone"));
                            baseProfile.setBirthDate(optNullableString(row, "birth_date"));
                        }
                    }
                    callback.onSuccess(baseProfile);
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    // Pre-011 Supabase hoặc bảng chưa có -> vẫn giữ thông tin hồ sơ chính an toàn
                    callback.onSuccess(baseProfile);
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };
        req.setRetryPolicy(new DefaultRetryPolicy(REQUEST_TIMEOUT_MS, 0, 1.0f));
        req.setShouldCache(false);
        volley.addToRequestQueue(req, requestTag);
    }

    /**
     * Cập nhật tên hiển thị (profiles) cùng SĐT & ngày sinh tùy chọn (user_private_details) qua RPC update_my_account_info.
     * Không bao giờ sửa Auth email qua profiles.
     */
    public void updateMyAccountInfo(
            SessionHelper sessionHelper,
            String displayName,
            String phone,
            String birthDateIso,
            Object requestTag,
            UpdateAccountCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        final String cleanName = displayName != null ? displayName.trim().replaceAll("\\s+", " ") : "";
        final String cleanPhone = (phone != null && !phone.trim().isEmpty()) ? phone.trim() : null;
        final String cleanBirthDate = (birthDateIso != null && !birthDateIso.trim().isEmpty()) ? birthDateIso.trim() : null;

        if (cleanName.isEmpty() || cleanName.length() > 80) {
            callback.onError("Tên hiển thị phải từ 1 đến 80 ký tự.");
            return;
        }
        if (cleanPhone != null && !cleanPhone.matches("^[0-9+\\s().-]{6,20}$")) {
            callback.onError("Số điện thoại không hợp lệ (6–20 ký tự số).");
            return;
        }
        if (cleanBirthDate != null && !cleanBirthDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            callback.onError("Ngày sinh phải đúng định dạng YYYY-MM-DD (VD: 1998-05-20).");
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
                executeUpdateAccountRpc(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        cleanName,
                        cleanPhone,
                        cleanBirthDate,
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
                if (FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    callback.onSessionExpired(errorMessage);
                } else {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    private void executeUpdateAccountRpc(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String cleanName,
            String cleanPhone,
            String cleanBirthDate,
            boolean alreadyRetried,
            Object requestTag,
            UpdateAccountCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        JSONObject rpcPayload = new JSONObject();
        try {
            rpcPayload.put("p_display_name", cleanName);
            rpcPayload.put("p_phone", cleanPhone != null ? cleanPhone : JSONObject.NULL);
            rpcPayload.put("p_birth_date", cleanBirthDate != null ? cleanBirthDate : JSONObject.NULL);
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói thông tin cập nhật.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/rpc/update_my_account_info";
        final byte[] bodyBytes = rpcPayload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    User current = sessionHelper.getCurrentUser();
                    if (current == null) {
                        current = new User();
                        current.setId(sessionHelper.getUserId());
                        current.setEmail(sessionHelper.getEmail());
                    }
                    current.setDisplayName(cleanName);
                    current.setPhone(cleanPhone);
                    current.setBirthDate(cleanBirthDate);
                    sessionHelper.updateProfileInfo(current, expectedGeneration);
                    callback.onSuccess(current, "Đã cập nhật thông tin tài khoản.");
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode
                            : 0;
                    String rawBody = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                            : "";

                    if (statusCode == 401 && !alreadyRetried && sessionHelper.canRefreshSession()) {
                        authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
                            @Override
                            public void onSuccess(AuthDAO.AuthSessionResult result) {
                                executeUpdateAccountRpc(
                                        sessionHelper, expectedGeneration, result.accessToken,
                                        cleanName, cleanPhone, cleanBirthDate, true, requestTag, callback
                                );
                            }

                            @Override
                            public void onError(int rCode, boolean isTemp, String rErr) {
                                if (FavoriteDAO.isUnrecoverableSessionError(rCode, isTemp)) {
                                    sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                                    callback.onSessionExpired(rErr);
                                } else {
                                    callback.onError(rErr);
                                }
                            }
                        });
                        return;
                    }

                    if (statusCode == 401) {
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        callback.onSessionExpired("Phiên đăng nhập đã hết hạn.");
                        return;
                    }

                    // Nếu máy chủ chưa chạy migration 011 (PGRST202 / 404)
                    if (statusCode == 404 || rawBody.contains("PGRST202")) {
                        if (cleanPhone == null && cleanBirthDate == null) {
                            fallbackUpdateDisplayNameOnly(
                                    sessionHelper, expectedGeneration, accessToken, cleanName, requestTag, callback
                            );
                        } else {
                            callback.onError("Máy chủ chưa triển khai migration 011 cho SĐT và Ngày sinh. Bạn vẫn có thể cập nhật Tên hiển thị.");
                        }
                        return;
                    }

                    String detail = "";
                    try {
                        if (rawBody.trim().startsWith("{")) {
                            detail = new JSONObject(rawBody).optString("message", "");
                        }
                    } catch (JSONException ignored) {
                    }
                    callback.onError(!detail.isEmpty()
                            ? detail
                            : "Không thể cập nhật thông tin (" + statusCode + ").");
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

    private void fallbackUpdateDisplayNameOnly(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String cleanName,
            Object requestTag,
            UpdateAccountCallback callback
    ) {
        String userId = sessionHelper.getUserId();
        if (userId == null || userId.trim().isEmpty()) {
            callback.onError("Không xác định được tài khoản.");
            return;
        }
        JSONObject patch = new JSONObject();
        try {
            patch.put("display_name", cleanName);
        } catch (JSONException e) {
            callback.onError("Lỗi đóng gói dữ liệu.");
            return;
        }
        String url = SupabaseConfig.REST_BASE_URL + "/profiles?id=eq." + Uri.encode(userId.trim());
        final byte[] bodyBytes = patch.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.PATCH,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    User current = sessionHelper.getCurrentUser();
                    if (current == null) {
                        current = new User();
                        current.setId(userId);
                        current.setEmail(sessionHelper.getEmail());
                    }
                    current.setDisplayName(cleanName);
                    sessionHelper.updateProfileInfo(current, expectedGeneration);
                    callback.onSuccess(current, "Đã cập nhật tên hiển thị.");
                },
                error -> callback.onError("Không thể cập nhật tên hiển thị lúc này.")
        ) {
            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> h = new java.util.HashMap<>(SupabaseConfig.buildUserHeaders(accessToken));
                h.put("Prefer", "return=minimal");
                return h;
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

    public interface UpdateAvatarCallback {
        void onSuccess(User updatedUser, String message);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    /**
     * Cập nhật hoặc xóa ảnh đại diện của tài khoản hiện tại thông qua RPC public.update_my_avatar.
     */
    public void updateMyAvatar(
            SessionHelper sessionHelper,
            String avatarUrl,
            Object requestTag,
            UpdateAvatarCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }

        final String cleanUrl = (avatarUrl == null || avatarUrl.trim().isEmpty()) ? null : avatarUrl.trim();
        final long startGeneration = sessionHelper.getSessionGeneration();

        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                executeUpdateAvatarRpc(
                        sessionHelper,
                        startGeneration,
                        result.accessToken,
                        cleanUrl,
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
                if (FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                    sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                    callback.onSessionExpired(errorMessage);
                } else {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    private void executeUpdateAvatarRpc(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String accessToken,
            String cleanAvatarUrl,
            boolean alreadyRetried,
            Object requestTag,
            UpdateAvatarCallback callback
    ) {
        if (sessionHelper.getSessionGeneration() != expectedGeneration) {
            return;
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("p_avatar_url", cleanAvatarUrl != null ? cleanAvatarUrl : JSONObject.NULL);
        } catch (JSONException e) {
            callback.onError("Không thể đóng gói yêu cầu cập nhật ảnh đại diện.");
            return;
        }

        String url = SupabaseConfig.REST_BASE_URL + "/rpc/update_my_avatar";
        final byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    User current = sessionHelper.getCurrentUser();
                    if (current == null) {
                        current = new User();
                        current.setId(sessionHelper.getUserId());
                        current.setEmail(sessionHelper.getEmail());
                    }
                    current.setAvatarUrl(cleanAvatarUrl);
                    sessionHelper.updateProfileInfo(current, expectedGeneration);
                    SessionHelper.bumpAvatarSyncVersion();
                    callback.onSuccess(
                            current,
                            cleanAvatarUrl == null
                                    ? "Đã xóa ảnh đại diện."
                                    : "Đã cập nhật ảnh đại diện thành công."
                    );
                },
                error -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    int statusCode = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode : 0;
                    String rawBody = (error != null && error.networkResponse != null
                            && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8) : "";

                    if (statusCode == 401 && !alreadyRetried && sessionHelper.canRefreshSession()) {
                        authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
                            @Override
                            public void onSuccess(AuthDAO.AuthSessionResult result) {
                                executeUpdateAvatarRpc(
                                        sessionHelper, expectedGeneration, result.accessToken,
                                        cleanAvatarUrl, true, requestTag, callback
                                );
                            }

                            @Override
                            public void onError(int rCode, boolean isTemp, String rErr) {
                                if (FavoriteDAO.isUnrecoverableSessionError(rCode, isTemp)) {
                                    sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                                    callback.onSessionExpired(rErr);
                                } else {
                                    callback.onError(rErr);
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

                    if (statusCode == 404 || rawBody.contains("PGRST202")) {
                        callback.onError("Chức năng đổi ảnh đại diện cần triển khai migration 013 trên Supabase.");
                        return;
                    }

                    String detail = "";
                    try {
                        if (rawBody.trim().startsWith("{")) {
                            detail = new JSONObject(rawBody).optString("message", "");
                        }
                    } catch (JSONException ignored) {
                    }
                    callback.onError(!detail.isEmpty()
                            ? detail
                            : "Không thể cập nhật ảnh đại diện (" + statusCode + ").");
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

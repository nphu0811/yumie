package com.example.yumie.network;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.MimeTypeMap;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.Response;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.HttpHeaderParser;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.StringRequest;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.utils.ImageValidationHelper;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.utils.UserMediaJournal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Helper tải ảnh công thức cá nhân lên bucket Supabase Storage 'recipe-images'
 * theo đường dẫn users/<userId>/<uuid>.(jpg|png|webp):
 * - Đọc tệp, kiểm tra MIME + magic bytes + kích thước pixel trên luồng nền.
 * - Ghi UserMediaJournal trước khi upload; phân biệt lỗi xác định với mất phản hồi chưa rõ.
 * - Chỉ dọn ảnh bằng Storage API khi xác nhận chưa được công thức nào tham chiếu.
 */
public class StorageHelper {

    public static final String BUCKET_NAME = SupabaseConfig.USER_RECIPE_IMAGES_BUCKET;
    public static final String LEGACY_BUCKET_NAME = SupabaseConfig.PUBLIC_RECIPE_IMAGES_BUCKET;
    public static final String USER_AVATARS_BUCKET = SupabaseConfig.USER_AVATARS_BUCKET;
    public static final long MAX_IMAGE_SIZE_BYTES = ImageValidationHelper.MAX_IMAGE_SIZE_BYTES;
    public static final long MAX_AVATAR_SIZE_BYTES = 2L * 1024L * 1024L;
    private static final int UPLOAD_TIMEOUT_MS = 30000;

    private static final ExecutorService IO_EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Set<Object> CANCELED_TAGS = Collections.synchronizedSet(new HashSet<>());

    public interface UploadCallback {
        void onSuccess(String storagePath, String publicImageUrl);

        void onUncertainError(String storagePath, String publicImageUrl, String errorMessage);

        void onSessionExpired(String errorMessage);

        void onError(String errorMessage);
    }

    public interface DiscardCallback {
        void onResult(boolean removed, boolean retainedReferenced, String message);

        void onError(String errorMessage);
    }

    public interface LocalValidationCallback {
        void onValid();

        void onInvalid(String errorMessage);
    }

    private final Context appContext;
    private final VolleySingleton volley;
    private final AuthDAO authDAO;
    private final UserMediaJournal mediaJournal;
    private final Handler mainHandler;

    public StorageHelper(Context context) {
        this.appContext = context.getApplicationContext();
        this.volley = VolleySingleton.getInstance(context);
        this.authDAO = new AuthDAO(context);
        this.mediaJournal = new UserMediaJournal(context);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void cancelRequests(Object tag) {
        if (tag != null) {
            CANCELED_TAGS.add(tag);
        }
        volley.cancelPendingRequests(tag);
    }

    public void markTagActive(Object tag) {
        if (tag != null) {
            CANCELED_TAGS.remove(tag);
        }
    }

    private boolean isTagCanceled(Object tag) {
        return tag != null && CANCELED_TAGS.contains(tag);
    }

    public static String mapMimeToExtension(String mimeType) {
        return ImageValidationHelper.mapMimeToExtension(mimeType);
    }

    public static String normalizeMimeType(String rawMime) {
        return ImageValidationHelper.normalizeMimeType(rawMime);
    }

    public static boolean isAllowedImageSize(long byteCount) {
        return ImageValidationHelper.isAllowedImageSize(byteCount);
    }

    public static String buildUserStoragePath(String userId, String uuid, String ext) {
        if (userId == null || uuid == null || ext == null) {
            return null;
        }
        return "users/" + userId.trim().toLowerCase(Locale.ROOT)
                + "/" + uuid.trim().toLowerCase(Locale.ROOT)
                + "." + ext.trim().toLowerCase(Locale.ROOT);
    }

    public static String buildPublicUrl(String storagePath) {
        return buildPrivateUserImageUrl(storagePath);
    }

    public static String buildPrivateUserImageUrl(String storagePath) {
        return SupabaseConfig.SUPABASE_URL
                + "/storage/v1/object/authenticated/"
                + BUCKET_NAME
                + "/"
                + storagePath;
    }

    public static String buildPrivateUserAvatarUrl(String storagePath) {
        return SupabaseConfig.SUPABASE_URL
                + "/storage/v1/object/authenticated/"
                + USER_AVATARS_BUCKET
                + "/"
                + storagePath;
    }

    public static String resolveBucketForImageUrl(String url) {
        if (url == null) {
            return BUCKET_NAME;
        }
        if (url.contains("/storage/v1/object/public/" + LEGACY_BUCKET_NAME + "/")
                || url.contains("/storage/v1/object/authenticated/" + LEGACY_BUCKET_NAME + "/")) {
            return LEGACY_BUCKET_NAME;
        }
        if (url.contains("/storage/v1/object/authenticated/" + USER_AVATARS_BUCKET + "/")
                || url.contains("/storage/v1/object/public/" + USER_AVATARS_BUCKET + "/")
                || url.contains("/storage/v1/object/sign/" + USER_AVATARS_BUCKET + "/")
                || url.contains("/storage/v1/object/" + USER_AVATARS_BUCKET + "/")) {
            return USER_AVATARS_BUCKET;
        }
        return BUCKET_NAME;
    }

    public static String extractStoragePathFromPublicUrl(String publicUrl) {
        if (publicUrl == null || publicUrl.trim().isEmpty()) {
            return null;
        }
        String[] markers = new String[]{
                "/storage/v1/object/authenticated/" + BUCKET_NAME + "/",
                "/storage/v1/object/public/" + BUCKET_NAME + "/",
                "/storage/v1/object/sign/" + BUCKET_NAME + "/",
                "/storage/v1/object/" + BUCKET_NAME + "/",
                "/storage/v1/object/authenticated/" + USER_AVATARS_BUCKET + "/",
                "/storage/v1/object/public/" + USER_AVATARS_BUCKET + "/",
                "/storage/v1/object/sign/" + USER_AVATARS_BUCKET + "/",
                "/storage/v1/object/" + USER_AVATARS_BUCKET + "/",
                "/storage/v1/object/public/" + LEGACY_BUCKET_NAME + "/",
                "/storage/v1/object/authenticated/" + LEGACY_BUCKET_NAME + "/"
        };
        String path = null;
        for (String marker : markers) {
            int idx = publicUrl.indexOf(marker);
            if (idx >= 0) {
                path = publicUrl.substring(idx + marker.length());
                break;
            }
        }
        if (path == null) {
            return null;
        }
        int queryIdx = path.indexOf('?');
        if (queryIdx >= 0) {
            path = path.substring(0, queryIdx);
        }
        int fragIdx = path.indexOf('#');
        if (fragIdx >= 0) {
            path = path.substring(0, fragIdx);
        }
        return path.trim().isEmpty() ? null : path.trim();
    }

    /**
     * Chỉ trích xuất path avatar thuộc bucket 'user-avatars' của đúng userId hiện tại;
     * bỏ qua Google avatar ngoài hoặc avatar của người dùng khác.
     */
    public static String extractOwnedUserAvatarPath(String userId, String avatarUrl) {
        if (userId == null || avatarUrl == null || avatarUrl.trim().isEmpty()) {
            return null;
        }
        if (!USER_AVATARS_BUCKET.equals(resolveBucketForImageUrl(avatarUrl))) {
            return null;
        }
        String path = extractStoragePathFromPublicUrl(avatarUrl);
        return UserMediaJournal.isValidUserOwnedPath(userId, path) ? path : null;
    }

    public static boolean isAllowedAvatarSize(long byteCount) {
        return byteCount > 0L && byteCount <= MAX_AVATAR_SIZE_BYTES;
    }

    /**
     * Thu gọn & nén ảnh đại diện vuông về tối đa 512px và <= 2MB (mục tiêu <= 180KB JPEG).
     */
    public static byte[] compressSquareAvatarBitmap(Bitmap sourceSquare, int targetSizePx) {
        if (sourceSquare == null || sourceSquare.isRecycled() || targetSizePx <= 0) {
            return null;
        }
        int safeTarget = Math.min(Math.max(128, targetSizePx), 1024);
        Bitmap scaled = sourceSquare;
        boolean needRecycleScaled = false;
        if (sourceSquare.getWidth() != safeTarget || sourceSquare.getHeight() != safeTarget) {
            scaled = Bitmap.createScaledBitmap(sourceSquare, safeTarget, safeTarget, true);
            needRecycleScaled = scaled != sourceSquare;
        }
        try {
            int[] qualities = new int[]{88, 78, 68, 55};
            byte[] latest = null;
            for (int q : qualities) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, q, baos);
                latest = baos.toByteArray();
                if (latest.length <= 180 * 1024) {
                    return latest;
                }
            }
            return isAllowedAvatarSize(latest != null ? latest.length : 0L) ? latest : null;
        } finally {
            if (needRecycleScaled && !scaled.isRecycled()) {
                scaled.recycle();
            }
        }
    }

    /**
     * Xác định đường dẫn ảnh cũ thuộc sở hữu của userId cần dọn sau khi lưu công thức thành công.
     * Chỉ chấp nhận path hợp lệ trong users/<userId>/... và thực sự khác với image_url vừa commit;
     * bỏ qua ảnh wiki/system, URL ngoài hoặc ảnh của người dùng khác.
     */
    public static String resolveReplacedUserImagePathForCleanup(
            String userId,
            String previousSavedImageUrl,
            String committedImageUrl
    ) {
        if (userId == null || previousSavedImageUrl == null) {
            return null;
        }
        String oldPath = extractStoragePathFromPublicUrl(previousSavedImageUrl);
        if (!UserMediaJournal.isValidUserOwnedPath(userId, oldPath)) {
            return null;
        }
        String newPath = extractStoragePathFromPublicUrl(committedImageUrl);
        if (newPath != null && oldPath.equalsIgnoreCase(newPath)) {
            return null;
        }
        return oldPath;
    }

    /**
     * Sau khi đối chiếu lại kết quả lưu mơ hồ trên máy chủ, chỉ cho phép dọn ảnh cũ nếu:
     * 1) path hợp lệ thuộc user hiện tại, và
     * 2) bản ghi đã lưu trên máy chủ không còn tham chiếu path đó.
     */
    public static boolean shouldCleanupRetiredPathAfterReconcile(
            String userId,
            String candidateOldPath,
            String serverRecipeImageUrl
    ) {
        if (!UserMediaJournal.isValidUserOwnedPath(userId, candidateOldPath)) {
            return false;
        }
        String serverPath = extractStoragePathFromPublicUrl(serverRecipeImageUrl);
        return serverPath == null || !candidateOldPath.trim().equalsIgnoreCase(serverPath);
    }

    /**
     * Kiểm tra kết quả danh sách Storage object từ POST /storage/v1/object/list/{bucket}
     * để xác nhận tệp đã thực sự bị xóa khỏi thư mục người dùng.
     */
    public static boolean isObjectAbsentInListResponse(String listJsonBody, String fileNameOnly) {
        if (listJsonBody == null || fileNameOnly == null || fileNameOnly.trim().isEmpty()) {
            return false;
        }
        try {
            JSONArray array = new JSONArray(listJsonBody.trim());
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null && fileNameOnly.trim().equals(item.optString("name", ""))) {
                    return false;
                }
            }
            return true;
        } catch (JSONException ignored) {
            return false;
        }
    }

    public void validateSelectedImageAsync(
            Uri imageUri,
            Object requestTag,
            LocalValidationCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (imageUri == null) {
            callback.onInvalid("Không đọc được đường dẫn ảnh đã chọn.");
            return;
        }
        markTagActive(requestTag);
        IO_EXECUTOR.execute(() -> {
            PreparedImage prepared = readAndValidateOnBackground(imageUri);
            mainHandler.post(() -> {
                if (isTagCanceled(requestTag)) {
                    return;
                }
                if (prepared.errorMessage != null) {
                    callback.onInvalid(prepared.errorMessage);
                } else {
                    callback.onValid();
                }
            });
        });
    }

    public void uploadUserRecipeImage(
            SessionHelper sessionHelper,
            Uri imageUri,
            Object requestTag,
            UploadCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        if (imageUri == null) {
            callback.onError("Vui lòng chọn ảnh hợp lệ.");
            return;
        }

        markTagActive(requestTag);
        final long startGeneration = sessionHelper.getSessionGeneration();
        final String startUserId = sessionHelper.getUserId();

        IO_EXECUTOR.execute(() -> {
            PreparedImage prepared = readAndValidateOnBackground(imageUri);
            mainHandler.post(() -> {
                if (isTagCanceled(requestTag)
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                if (prepared.errorMessage != null) {
                    callback.onError(prepared.errorMessage);
                    return;
                }

                authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
                    @Override
                    public void onSuccess(AuthDAO.AuthSessionResult result) {
                        if (isTagCanceled(requestTag)
                                || sessionHelper.getSessionGeneration() != startGeneration
                                || !sessionHelper.hasSavedSession()) {
                            return;
                        }
                        String userId = sessionHelper.getUserId();
                        if (userId == null || !userId.equals(startUserId)) {
                            callback.onSessionExpired("Phiên tài khoản đã thay đổi.");
                            return;
                        }
                        String storagePath = buildUserStoragePath(
                                userId, UUID.randomUUID().toString(), prepared.extension
                        );
                        if (storagePath == null) {
                            callback.onSessionExpired("Không xác định được mã người dùng.");
                            return;
                        }
                        String publicUrl = buildPublicUrl(storagePath);
                        // Ghi journal TRƯỚC khi gửi request upload để phục hồi khi mất phản hồi.
                        boolean remembered = mediaJournal.rememberUpload(
                                userId,
                                new UserMediaJournal.UploadEntry(
                                        storagePath,
                                        publicUrl,
                                        UserMediaJournal.STATE_UPLOADING,
                                        System.currentTimeMillis()
                                )
                        );
                        if (!remembered) {
                            callback.onError("Không thể ghi nhật ký tải ảnh cục bộ trước khi gửi.");
                            return;
                        }

                        performUpload(
                                sessionHelper,
                                startGeneration,
                                userId,
                                result.accessToken,
                                storagePath,
                                publicUrl,
                                prepared.mimeType,
                                prepared.bytes,
                                false,
                                requestTag,
                                callback
                        );
                    }

                    @Override
                    public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                        if (isTagCanceled(requestTag)
                                || sessionHelper.getSessionGeneration() != startGeneration) {
                            return;
                        }
                        if (!FavoriteDAO.isUnrecoverableSessionError(statusCode, isTemporaryOrNetwork)) {
                            callback.onError(errorMessage);
                        } else {
                            sessionHelper.clearSessionIfGenerationMatches(startGeneration);
                            callback.onSessionExpired(errorMessage);
                        }
                    }
                });
            });
        });
    }

    private static class PreparedImage {
        final byte[] bytes;
        final String mimeType;
        final String extension;
        final String errorMessage;

        PreparedImage(byte[] bytes, String mimeType, String extension, String errorMessage) {
            this.bytes = bytes;
            this.mimeType = mimeType;
            this.extension = extension;
            this.errorMessage = errorMessage;
        }
    }

    private PreparedImage readAndValidateOnBackground(Uri imageUri) {
        ContentResolver resolver = appContext.getContentResolver();
        String detectedMime = normalizeMimeType(resolver.getType(imageUri));
        if (detectedMime == null) {
            String extFromUri = MimeTypeMap.getFileExtensionFromUrl(imageUri.toString());
            if (extFromUri != null) {
                detectedMime = normalizeMimeType(
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extFromUri.toLowerCase(Locale.ROOT))
                );
            }
        }
        String ext = mapMimeToExtension(detectedMime);
        if (detectedMime == null || ext == null) {
            return new PreparedImage(null, null, null, "Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.");
        }

        final byte[] imageBytes;
        try {
            imageBytes = readBoundedBytes(resolver, imageUri);
        } catch (IllegalStateException sizeEx) {
            return new PreparedImage(null, null, null, "Ảnh vượt quá giới hạn 5 MB. Vui lòng chọn ảnh nhỏ hơn.");
        } catch (SecurityException secEx) {
            return new PreparedImage(null, null, null, "Không còn quyền truy cập tệp ảnh này. Vui lòng chọn lại.");
        } catch (IOException ioEx) {
            return new PreparedImage(null, null, null, "Không thể đọc tệp ảnh đã chọn từ thiết bị.");
        } catch (OutOfMemoryError oom) {
            return new PreparedImage(null, null, null, "Ảnh quá lớn để xử lý trên thiết bị.");
        }

        if (!isAllowedImageSize(imageBytes.length)) {
            return new PreparedImage(null, null, null, "Tệp ảnh rỗng hoặc vượt quá giới hạn 5 MB.");
        }

        if (!ImageValidationHelper.matchesMagicBytes(detectedMime, imageBytes)) {
            return new PreparedImage(null, null, null, "Nội dung tệp không khớp định dạng ảnh JPEG/PNG/WebP.");
        }

        BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
        boundsOpts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, boundsOpts);
        if (!ImageValidationHelper.isAllowedDimensions(boundsOpts.outWidth, boundsOpts.outHeight)) {
            return new PreparedImage(
                    null,
                    null,
                    null,
                    "Không giải mã được kích thước ảnh hoặc ảnh vượt quá 8192×8192 pixel."
            );
        }

        // Giải mã thu nhỏ (tối đa cạnh 1024px) để kiểm tra dữ liệu ảnh thực sự giải mã hợp lệ
        int maxDim = Math.max(boundsOpts.outWidth, boundsOpts.outHeight);
        int sampleSize = 1;
        while (maxDim / sampleSize > 1024) {
            sampleSize *= 2;
        }
        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = sampleSize;
        Bitmap testBitmap = null;
        try {
            testBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, decodeOpts);
            if (testBitmap == null) {
                return new PreparedImage(null, null, null, "Dữ liệu ảnh bị hỏng, không thể giải mã.");
            }
        } catch (OutOfMemoryError oom) {
            return new PreparedImage(null, null, null, "Ảnh có độ phân giải quá cao để xử lý.");
        } finally {
            if (testBitmap != null && !testBitmap.isRecycled()) {
                testBitmap.recycle();
            }
        }

        return new PreparedImage(imageBytes, detectedMime, ext, null);
    }

    /**
     * Tải byte ảnh đại diện đã cắt vuông & nén lên bucket riêng tư 'user-avatars'
     * với đường dẫn users/<uid>/<uuid>.(jpg|png|webp).
     */
    public void uploadUserAvatarBytes(
            SessionHelper sessionHelper,
            byte[] avatarBytes,
            String contentType,
            String extension,
            Object requestTag,
            UploadCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            return;
        }
        String normalizedMime = normalizeMimeType(contentType);
        String resolvedExt = mapMimeToExtension(normalizedMime);
        if (resolvedExt == null && extension != null) {
            resolvedExt = extension.trim().toLowerCase(Locale.ROOT);
        }
        if (normalizedMime == null || resolvedExt == null
                || !isAllowedAvatarSize(avatarBytes != null ? avatarBytes.length : 0L)
                || !ImageValidationHelper.matchesMagicBytes(normalizedMime, avatarBytes)) {
            callback.onError("Dữ liệu ảnh đại diện không hợp lệ hoặc vượt quá 2 MB.");
            return;
        }

        markTagActive(requestTag);
        final long startGeneration = sessionHelper.getSessionGeneration();
        final String startUserId = safeTrim(sessionHelper.getUserId());
        final String finalExt = resolvedExt;

        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isTagCanceled(requestTag)
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                String currentUid = safeTrim(sessionHelper.getUserId());
                if (currentUid.isEmpty() || !currentUid.equals(startUserId)) {
                    callback.onSessionExpired("Phiên tài khoản đã thay đổi.");
                    return;
                }
                String storagePath = buildUserStoragePath(currentUid, UUID.randomUUID().toString(), finalExt);
                if (!UserMediaJournal.isValidUserOwnedPath(currentUid, storagePath)) {
                    callback.onSessionExpired("Không xác định được thư mục ảnh đại diện hợp lệ.");
                    return;
                }
                String avatarUrl = buildPrivateUserAvatarUrl(storagePath);
                performUploadToBucket(
                        USER_AVATARS_BUCKET,
                        false,
                        sessionHelper,
                        startGeneration,
                        currentUid,
                        result.accessToken,
                        storagePath,
                        avatarUrl,
                        normalizedMime,
                        avatarBytes,
                        false,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (isTagCanceled(requestTag) || sessionHelper.getSessionGeneration() != startGeneration) {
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

    /**
     * Dọn object avatar cũ trong bucket 'user-avatars' thuộc đúng tài khoản hiện tại
     * (khi đổi hoặc xóa avatar, hoặc dọn bản upload dở khi RPC profiles thất bại).
     */
    public void cleanupReplacedUserAvatar(
            SessionHelper sessionHelper,
            String storagePath,
            Object requestTag,
            DiscardCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onError("Phiên đăng nhập đã kết thúc; bỏ qua dọn avatar cũ.");
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        final String expectedUserId = safeTrim(sessionHelper.getUserId());
        if (!UserMediaJournal.isValidUserOwnedPath(expectedUserId, storagePath)) {
            callback.onError("Đường dẫn ảnh đại diện không thuộc tài khoản hiện tại.");
            return;
        }

        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isTagCanceled(requestTag)
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()
                        || !expectedUserId.equalsIgnoreCase(safeTrim(sessionHelper.getUserId()))) {
                    return;
                }
                executeStorageDeleteObject(
                        sessionHelper,
                        startGeneration,
                        expectedUserId,
                        result.accessToken,
                        USER_AVATARS_BUCKET,
                        storagePath,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (!isTagCanceled(requestTag) && sessionHelper.getSessionGeneration() == startGeneration) {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    private void performUpload(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            String accessToken,
            String storagePath,
            String publicUrl,
            String contentType,
            byte[] imageBytes,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            UploadCallback callback
    ) {
        performUploadToBucket(
                BUCKET_NAME,
                true,
                sessionHelper,
                expectedGeneration,
                userId,
                accessToken,
                storagePath,
                publicUrl,
                contentType,
                imageBytes,
                alreadyRetriedAfterRefresh,
                requestTag,
                callback
        );
    }

    private void performUploadToBucket(
            String bucketName,
            boolean recordMediaJournal,
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            String accessToken,
            String storagePath,
            String publicUrl,
            String contentType,
            byte[] imageBytes,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            UploadCallback callback
    ) {
        if (isTagCanceled(requestTag)
                || sessionHelper.getSessionGeneration() != expectedGeneration
                || !sessionHelper.hasSavedSession()) {
            return;
        }

        String uploadUrl = SupabaseConfig.SUPABASE_URL
                + "/storage/v1/object/"
                + bucketName
                + "/"
                + storagePath;

        Request<String> uploadRequest = new Request<String>(
                Request.Method.POST,
                uploadUrl,
                error -> handleUploadError(
                        bucketName,
                        recordMediaJournal,
                        sessionHelper,
                        expectedGeneration,
                        userId,
                        error,
                        storagePath,
                        publicUrl,
                        contentType,
                        imageBytes,
                        alreadyRetriedAfterRefresh,
                        requestTag,
                        callback
                )
        ) {
            @Override
            protected Response<String> parseNetworkResponse(NetworkResponse response) {
                return Response.success(publicUrl, HttpHeaderParser.parseCacheHeaders(response));
            }

            @Override
            protected void deliverResponse(String resolvedPublicUrl) {
                if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                    return;
                }
                if (recordMediaJournal) {
                    mediaJournal.rememberUpload(
                            userId,
                            new UserMediaJournal.UploadEntry(
                                    storagePath,
                                    resolvedPublicUrl,
                                    UserMediaJournal.STATE_UPLOADED,
                                    System.currentTimeMillis()
                            )
                    );
                }
                if (isTagCanceled(requestTag)) {
                    return;
                }
                callback.onSuccess(storagePath, resolvedPublicUrl);
            }

            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> headers = new HashMap<>();
                headers.put("apikey", SupabaseConfig.SUPABASE_PUBLISHABLE_KEY);
                headers.put("Authorization", "Bearer " + accessToken);
                headers.put("x-upsert", "false");
                headers.put("Content-Type", contentType);
                return headers;
            }

            @Override
            public byte[] getBody() {
                return imageBytes;
            }

            @Override
            public String getBodyContentType() {
                return contentType;
            }
        };

        // Không tự động retry request upload khi mất phản hồi để tránh ghi trùng hoặc xóa nhầm
        uploadRequest.setRetryPolicy(new DefaultRetryPolicy(UPLOAD_TIMEOUT_MS, 0, 1.0f));
        uploadRequest.setShouldCache(false);
        volley.addToRequestQueue(uploadRequest, requestTag);
    }

    private void handleUploadError(
            String bucketName,
            boolean recordMediaJournal,
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            VolleyError error,
            String storagePath,
            String publicUrl,
            String contentType,
            byte[] imageBytes,
            boolean alreadyRetriedAfterRefresh,
            Object requestTag,
            UploadCallback callback
    ) {
        if (isTagCanceled(requestTag)
                || sessionHelper.getSessionGeneration() != expectedGeneration
                || !sessionHelper.hasSavedSession()) {
            return;
        }
        int statusCode = (error != null && error.networkResponse != null)
                ? error.networkResponse.statusCode
                : 0;
        String body = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                : "";

        if (statusCode == 401 && !alreadyRetriedAfterRefresh) {
            authDAO.refreshSession(sessionHelper, new AuthDAO.AuthCallback() {
                @Override
                public void onSuccess(AuthDAO.AuthSessionResult result) {
                    if (isTagCanceled(requestTag)
                            || sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    performUploadToBucket(
                            bucketName,
                            recordMediaJournal,
                            sessionHelper,
                            expectedGeneration,
                            userId,
                            result.accessToken,
                            storagePath,
                            publicUrl,
                            contentType,
                            imageBytes,
                            true,
                            requestTag,
                            callback
                    );
                }

                @Override
                public void onError(int refreshStatus, boolean isTemp, String refreshError) {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (FavoriteDAO.isUnrecoverableSessionError(refreshStatus, isTemp)) {
                        if (recordMediaJournal) {
                            mediaJournal.forgetUpload(userId, storagePath);
                        }
                        sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
                        if (!isTagCanceled(requestTag)) {
                            callback.onSessionExpired(refreshError);
                        }
                    } else {
                        if (recordMediaJournal) {
                            mediaJournal.rememberUpload(
                                    userId,
                                    new UserMediaJournal.UploadEntry(
                                            storagePath,
                                            publicUrl,
                                            UserMediaJournal.STATE_UPLOAD_UNCERTAIN,
                                            System.currentTimeMillis()
                                    )
                            );
                        }
                        if (!isTagCanceled(requestTag)) {
                            callback.onUncertainError(storagePath, publicUrl, refreshError);
                        }
                    }
                }
            });
            return;
        }

        if (statusCode == 401) {
            if (recordMediaJournal) {
                mediaJournal.forgetUpload(userId, storagePath);
            }
            sessionHelper.clearSessionIfGenerationMatches(expectedGeneration);
            if (!isTagCanceled(requestTag)) {
                callback.onSessionExpired("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
            }
            return;
        }

        // Lỗi client 4xx (trừ 408 Request Timeout): server chắc chắn chưa chấp nhận tệp mới.
        if (statusCode >= 400 && statusCode < 500 && statusCode != 408) {
            if (recordMediaJournal) {
                mediaJournal.forgetUpload(userId, storagePath);
            }
            if (isTagCanceled(requestTag)) {
                return;
            }
            boolean isAvatarBucket = USER_AVATARS_BUCKET.equals(bucketName);
            if (statusCode == 404 && body.toLowerCase(Locale.ROOT).contains("bucket")) {
                callback.onError(isAvatarBucket
                        ? "Máy chủ chưa tạo kho ảnh đại diện (user-avatars). Hãy triển khai migration 013 trước."
                        : "Máy chủ chưa tạo kho ảnh riêng tư (user-recipe-images). Hãy triển khai migration 012 trước khi tải ảnh mới.");
            } else if (statusCode == 403 || body.toLowerCase(Locale.ROOT).contains("row-level security")) {
                callback.onError(isAvatarBucket
                        ? "Máy chủ Storage từ chối quyền tải ảnh đại diện. Hãy kiểm tra migration 013."
                        : "Máy chủ Storage từ chối quyền tải ảnh người dùng. Hãy chạy migration 012_private_user_recipe_images_storage.sql trên Supabase.");
            } else {
                callback.onError("Không thể tải ảnh lên Supabase (HTTP " + statusCode + ")"
                        + (body.isEmpty() ? "." : ": " + body));
            }
            return;
        }

        // Timeout / NoConnection / 5xx / 408: có thể Storage đã nhận tệp nhưng client mất phản hồi.
        if (recordMediaJournal) {
            mediaJournal.rememberUpload(
                    userId,
                    new UserMediaJournal.UploadEntry(
                            storagePath,
                            publicUrl,
                            UserMediaJournal.STATE_UPLOAD_UNCERTAIN,
                            System.currentTimeMillis()
                    )
            );
        }
        if (isTagCanceled(requestTag)) {
            return;
        }
        String msg = (error instanceof TimeoutError || error instanceof NoConnectionError)
                ? "Mất phản hồi khi tải ảnh lên Storage. Vui lòng thử lại sau."
                : "Lỗi máy chủ khi tải ảnh (HTTP " + statusCode + "). Trạng thái upload chưa xác định.";
        callback.onUncertainError(storagePath, publicUrl, msg);
    }

    /**
     * Dọn một ảnh do chính tài khoản hiện tại vừa tải lên (trong UserMediaJournal)
     * CHỈ KHI đã kiểm tra chắc chắn ảnh chưa được tham chiếu và không phải trạng thái chưa xác định.
     */
    public void discardUploadedImageIfUnused(
            SessionHelper sessionHelper,
            String storagePath,
            boolean allowUncertain,
            Object requestTag,
            DiscardCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onError("Bạn chưa đăng nhập.");
            return;
        }
        String userId = sessionHelper.getUserId();
        if (!UserMediaJournal.isValidUserOwnedPath(userId, storagePath)) {
            callback.onError("Đường dẫn ảnh không hợp lệ hoặc không thuộc tài khoản hiện tại.");
            return;
        }
        UserMediaJournal.UploadEntry tracked = mediaJournal.findUpload(userId, storagePath);
        if (tracked == null) {
            callback.onError("Chỉ được dọn ảnh do phiên người dùng này ghi nhận trong nhật ký.");
            return;
        }
        if (!allowUncertain && (UserMediaJournal.STATE_UPLOADING.equals(tracked.state)
                || UserMediaJournal.STATE_UPLOAD_UNCERTAIN.equals(tracked.state))) {
            callback.onResult(
                    false,
                    false,
                    "Yêu cầu tải ảnh/lưu công thức trước đó chưa xác định kết quả; giữ lại ảnh để đối chiếu."
            );
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isTagCanceled(requestTag)
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                checkImageReferencesAndDelete(
                        sessionHelper,
                        startGeneration,
                        userId,
                        result.accessToken,
                        tracked,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (!isTagCanceled(requestTag)) {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    /**
     * Dọn ảnh cũ của công thức đã lưu CHỈ SAU KHI RPC user_save_recipe đã commit URL mới (hoặc xóa ảnh).
     * Bảo đảm giữ nguyên ảnh nếu chưa đăng nhập, đổi phiên / logout giữa chừng, ngoài namespace users/<uid>/,
     * hoặc khi Storage/DB báo ảnh vẫn còn được tham chiếu.
     */
    public void cleanupReplacedUserRecipeImage(
            SessionHelper sessionHelper,
            String storagePath,
            Object requestTag,
            DiscardCallback callback
    ) {
        if (callback == null) {
            return;
        }
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            callback.onError("Phiên đăng nhập đã kết thúc; bỏ qua dọn ảnh cũ.");
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        final String rawUserId = sessionHelper.getUserId();
        final String expectedUserId = rawUserId != null ? rawUserId.trim() : "";
        if (!UserMediaJournal.isValidUserOwnedPath(expectedUserId, storagePath)) {
            callback.onError("Ảnh cũ không thuộc thư mục riêng của tài khoản hiện tại.");
            return;
        }

        final UserMediaJournal.UploadEntry retiredEntry = new UserMediaJournal.UploadEntry(
                storagePath,
                buildPublicUrl(storagePath),
                UserMediaJournal.STATE_RETIRED,
                System.currentTimeMillis()
        );
        mediaJournal.rememberUpload(expectedUserId, retiredEntry);

        authDAO.ensureValidSession(sessionHelper, new AuthDAO.AuthCallback() {
            @Override
            public void onSuccess(AuthDAO.AuthSessionResult result) {
                if (isTagCanceled(requestTag)
                        || sessionHelper.getSessionGeneration() != startGeneration
                        || !sessionHelper.hasSavedSession()
                        || !expectedUserId.equalsIgnoreCase(safeTrim(sessionHelper.getUserId()))) {
                    return;
                }
                checkImageReferencesAndDelete(
                        sessionHelper,
                        startGeneration,
                        expectedUserId,
                        result.accessToken,
                        retiredEntry,
                        requestTag,
                        callback
                );
            }

            @Override
            public void onError(int statusCode, boolean isTemporaryOrNetwork, String errorMessage) {
                if (!isTagCanceled(requestTag)
                        && sessionHelper.getSessionGeneration() == startGeneration) {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    /**
     * Khởi chạy dọn các ảnh đã đánh dấu RETIRED (sau khi RPC lưu đã commit ở phiên trước)
     * cho đúng tài khoản đang đăng nhập. Không bao giờ chạm tới ảnh đang upload/uncertain.
     */
    public void cleanupPendingRetiredImages(SessionHelper sessionHelper, Object requestTag) {
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            return;
        }
        String userId = safeTrim(sessionHelper.getUserId());
        if (userId.isEmpty()) {
            return;
        }
        java.util.ArrayList<UserMediaJournal.UploadEntry> entries = mediaJournal.getUploadsForUser(userId);
        for (int i = 0; i < entries.size(); i++) {
            UserMediaJournal.UploadEntry entry = entries.get(i);
            if (entry != null && UserMediaJournal.STATE_RETIRED.equals(entry.state)) {
                cleanupReplacedUserRecipeImage(sessionHelper, entry.path, requestTag, new DiscardCallback() {
                    @Override
                    public void onResult(boolean removed, boolean retainedReferenced, String message) {
                    }

                    @Override
                    public void onError(String errorMessage) {
                    }
                });
            }
        }
    }

    private static String safeTrim(String text) {
        return text == null ? "" : text.trim();
    }

    private void checkImageReferencesAndDelete(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            String accessToken,
            UserMediaJournal.UploadEntry tracked,
            Object requestTag,
            DiscardCallback callback
    ) {
        String encodedLike = Uri.encode("*/" + tracked.path + "*");
        String checkUrl = SupabaseConfig.REST_BASE_URL + "/recipes"
                + "?select=id"
                + "&image_url=like." + encodedLike
                + "&limit=1";

        JsonArrayRequest refReq = new JsonArrayRequest(
                Request.Method.GET,
                checkUrl,
                null,
                response -> {
                    if (isTagCanceled(requestTag)
                            || sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    if (response.length() > 0) {
                        mediaJournal.forgetUpload(userId, tracked.path);
                        callback.onResult(false, true, "Ảnh đang được công thức sử dụng nên được giữ lại.");
                        return;
                    }
                    executeStorageDeleteObject(
                            sessionHelper, expectedGeneration, userId, accessToken,
                            resolveBucketForImageUrl(tracked.publicUrl), tracked.path, requestTag, callback
                    );
                },
                error -> {
                    if (!isTagCanceled(requestTag)
                            && sessionHelper.getSessionGeneration() == expectedGeneration) {
                        callback.onError("Không thể đối chiếu tham chiếu ảnh trước khi dọn; giữ lại ảnh an toàn.");
                    }
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return SupabaseConfig.buildUserHeaders(accessToken);
            }
        };

        refReq.setRetryPolicy(new DefaultRetryPolicy(UPLOAD_TIMEOUT_MS, 0, 1.0f));
        refReq.setShouldCache(false);
        volley.addToRequestQueue(refReq, requestTag);
    }

    /**
     * Header cho DELETE đối tượng trên Supabase Storage API (Fastify sẽ trả HTTP 400
     * FST_ERR_CTP_EMPTY_JSON_BODY nếu gửi kèm Content-Type: application/json mà không có body).
     */
    public static Map<String, String> buildStorageDeleteHeaders(String accessToken) {
        Map<String, String> headers = new HashMap<>(SupabaseConfig.buildUserHeaders(accessToken));
        headers.remove("Content-Type");
        return headers;
    }

    private void executeStorageDeleteObject(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            String accessToken,
            String bucketName,
            String storagePath,
            Object requestTag,
            DiscardCallback callback
    ) {
        String effectiveBucket = (bucketName != null && !bucketName.isEmpty()) ? bucketName : BUCKET_NAME;
        // DELETE trên single object URL không cần body (tương thích hoàn toàn với Volley HurlStack),
        // sau đó đối chiếu lại qua POST /object/list để xác nhận không bị RLS âm thầm bỏ qua.
        String url = SupabaseConfig.SUPABASE_URL + "/storage/v1/object/" + effectiveBucket + "/" + storagePath;

        StringRequest delReq = new StringRequest(
                Request.Method.DELETE,
                url,
                response -> {
                    if (isTagCanceled(requestTag)
                            || sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    verifyObjectDeletedViaList(
                            sessionHelper,
                            expectedGeneration,
                            userId,
                            accessToken,
                            effectiveBucket,
                            storagePath,
                            requestTag,
                            callback
                    );
                },
                error -> {
                    if (isTagCanceled(requestTag)
                            || sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    int code = (error != null && error.networkResponse != null)
                            ? error.networkResponse.statusCode
                            : 0;
                    String body = (error != null && error.networkResponse != null && error.networkResponse.data != null)
                            ? new String(error.networkResponse.data, StandardCharsets.UTF_8)
                            : "";
                    if (code == 404) {
                        verifyObjectDeletedViaList(
                                sessionHelper,
                                expectedGeneration,
                                userId,
                                accessToken,
                                effectiveBucket,
                                storagePath,
                                requestTag,
                                callback
                        );
                    } else if (body.contains("23503") || body.contains("đang được công thức tham chiếu")) {
                        mediaJournal.forgetUpload(userId, storagePath);
                        callback.onResult(false, true, "Ảnh đang được công thức tham chiếu nên được giữ lại an toàn.");
                    } else {
                        callback.onError("Chưa xóa được ảnh tạm trên Storage; giữ nhật ký để kiểm tra lại.");
                    }
                }
        ) {
            @Override
            public Map<String, String> getHeaders() {
                return buildStorageDeleteHeaders(accessToken);
            }
        };

        delReq.setRetryPolicy(new DefaultRetryPolicy(UPLOAD_TIMEOUT_MS, 0, 1.0f));
        delReq.setShouldCache(false);
        volley.addToRequestQueue(delReq, requestTag);
    }

    private void verifyObjectDeletedViaList(
            SessionHelper sessionHelper,
            long expectedGeneration,
            String userId,
            String accessToken,
            String bucketName,
            String storagePath,
            Object requestTag,
            DiscardCallback callback
    ) {
        if (isTagCanceled(requestTag)
                || sessionHelper.getSessionGeneration() != expectedGeneration
                || !sessionHelper.hasSavedSession()) {
            return;
        }
        int lastSlash = storagePath.lastIndexOf('/');
        if (lastSlash <= 0 || lastSlash >= storagePath.length() - 1) {
            if (!isTagCanceled(requestTag)) {
                callback.onError("Đường dẫn ảnh không hợp lệ.");
            }
            return;
        }
        String folderPrefix = storagePath.substring(0, lastSlash);
        String fileNameOnly = storagePath.substring(lastSlash + 1);
        String effectiveBucket = (bucketName != null && !bucketName.isEmpty()) ? bucketName : BUCKET_NAME;

        String listUrl = SupabaseConfig.SUPABASE_URL + "/storage/v1/object/list/" + effectiveBucket;
        JSONObject listPayload = new JSONObject();
        try {
            listPayload.put("prefix", folderPrefix);
            listPayload.put("search", fileNameOnly);
            listPayload.put("limit", 10);
        } catch (JSONException e) {
            if (!isTagCanceled(requestTag)) {
                callback.onError("Không thể đối chiếu kết quả xóa ảnh.");
            }
            return;
        }
        final byte[] bodyBytes = listPayload.toString().getBytes(StandardCharsets.UTF_8);

        StringRequest listReq = new StringRequest(
                Request.Method.POST,
                listUrl,
                response -> {
                    if (sessionHelper.getSessionGeneration() != expectedGeneration) {
                        return;
                    }
                    if (isObjectAbsentInListResponse(response, fileNameOnly)) {
                        mediaJournal.forgetUpload(userId, storagePath);
                        if (!isTagCanceled(requestTag)) {
                            callback.onResult(true, false, "Đã dọn ảnh tạm chưa sử dụng.");
                        }
                    } else if (!isTagCanceled(requestTag)) {
                        callback.onResult(false, true, "Storage vẫn còn giữ tệp ảnh (có thể đang được tham chiếu).");
                    }
                },
                error -> {
                    if (!isTagCanceled(requestTag)) {
                        callback.onError("Không thể xác minh xóa ảnh trên Storage; giữ nhật ký.");
                    }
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

        listReq.setRetryPolicy(new DefaultRetryPolicy(UPLOAD_TIMEOUT_MS, 0, 1.0f));
        listReq.setShouldCache(false);
        volley.addToRequestQueue(listReq, requestTag);
    }

    private static byte[] readBoundedBytes(ContentResolver resolver, Uri uri) throws IOException {
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) {
                throw new IOException("Null input stream");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            long total = 0L;
            int read;
            while ((read = input.read(chunk)) != -1) {
                total += read;
                if (total > MAX_IMAGE_SIZE_BYTES) {
                    throw new IllegalStateException("File too large");
                }
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        }
    }
}

package com.example.yumie.network;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.ImageView;

import com.example.yumie.R;
import com.example.yumie.utils.SessionHelper;
import com.squareup.picasso.LruCache;
import com.squareup.picasso.MemoryPolicy;
import com.squareup.picasso.NetworkPolicy;
import com.squareup.picasso.OkHttp3Downloader;
import com.squareup.picasso.Picasso;
import com.squareup.picasso.RequestCreator;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Cấu hình Picasso dùng chung:
 * - Gắn User-Agent chuẩn cho Wikimedia Commons / Supabase Storage.
 * - Kiểm tra chặt chẽ URL bucket riêng tư theo scheme (https), host chính xác của dự án
 *   và prefix path chuẩn; tuyệt đối không gửi Bearer token hoặc API key sang host khác
 *   (tắt redirect tự động và tắt disk cache).
 * - Tắt hoàn toàn memory/disk cache cho ảnh user-recipe-images và hủy request đang chạy
 *   khi đăng xuất, đổi tài khoản hoặc chuyển Công khai -> Riêng tư.
 */
public final class PicassoHelper {

    private static final String TAG = "YumiePicasso";
    private static final String USER_AGENT = "YumieAndroid/1.0 (https://yumie.app; Student Project)";
    public static final String TAG_PRIVATE_IMAGE = "YumiePrivateStorageImage";

    private static volatile Picasso instance;
    private static volatile LruCache memoryCache;
    private static volatile OkHttpClient okHttpClient;
    private static final ExecutorService CONNECTION_EVICT_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "YumiePicassoEvict");
                t.setDaemon(true);
                return t;
            });

    private PicassoHelper() {
    }

    public static Picasso getInstance(Context context) {
        if (instance == null) {
            synchronized (PicassoHelper.class) {
                if (instance == null) {
                    final Context appContext = context.getApplicationContext();
                    memoryCache = new LruCache(appContext);
                    okHttpClient = new OkHttpClient.Builder()
                            .cache(null)
                            .followRedirects(false)
                            .followSslRedirects(false)
                            .addInterceptor(new Interceptor() {
                                @Override
                                public Response intercept(Chain chain) throws IOException {
                                    Request original = chain.request();
                                    String url = original.url().toString();
                                    Request.Builder builder = original.newBuilder()
                                            .header("User-Agent", USER_AGENT);
                                    if (isPrivateStorageImageUrl(url)) {
                                        SessionHelper sessionHelper = new SessionHelper(appContext);
                                        if (!sessionHelper.hasSavedSession()) {
                                            throw new IOException("No active session for private recipe image");
                                        }
                                        String token = sessionHelper.getAccessToken();
                                        if (token == null || token.trim().isEmpty()) {
                                            throw new IOException("Missing Bearer token for private recipe image");
                                        }
                                        builder.header("apikey", SupabaseConfig.SUPABASE_PUBLISHABLE_KEY);
                                        builder.header("Authorization", "Bearer " + token.trim());
                                        builder.header("Cache-Control", "no-store");
                                        builder.header("Pragma", "no-cache");
                                    }
                                    return chain.proceed(builder.build());
                                }
                            })
                            .build();

                    instance = new Picasso.Builder(appContext)
                            .memoryCache(memoryCache)
                            .downloader(new OkHttp3Downloader(okHttpClient))
                            .listener((picasso, uri, exception) ->
                                    Log.w(TAG, "Failed to load image: " + (uri != null ? uri.getHost() : "unknown"), exception))
                            .build();
                }
            }
        }
        return instance;
    }

    public static boolean isPrivateStorageImageUrl(String url) {
        return isPrivateStorageImageUrl(url, SupabaseConfig.SUPABASE_URL);
    }

    /**
     * Xác thực URL ảnh thuộc bucket riêng tư 'user-recipe-images' dựa trên scheme, host,
     * port (chính xác từng thành phần bằng java.net.URI) và path chuẩn; chặn URL giả mạo
     * tiền tố domain (vd: .evil.com), userinfo (@), traversal (..) hoặc scheme http://.
     */
    public static boolean isPrivateStorageImageUrl(String url, String expectedBaseUrl) {
        if (url == null || expectedBaseUrl == null) {
            return false;
        }
        String trimmedUrl = url.trim();
        String trimmedBase = expectedBaseUrl.trim();
        if (trimmedUrl.isEmpty() || trimmedBase.isEmpty() || trimmedUrl.contains("\\")) {
            return false;
        }

        URI uri;
        URI baseUri;
        try {
            uri = URI.create(trimmedUrl);
            baseUri = URI.create(trimmedBase);
        } catch (IllegalArgumentException e) {
            return false;
        }

        String scheme = uri.getScheme();
        String baseScheme = baseUri.getScheme();
        if (scheme == null || baseScheme == null
                || !"https".equalsIgnoreCase(scheme)
                || !baseScheme.equalsIgnoreCase(scheme)) {
            return false;
        }

        if (uri.getRawUserInfo() != null) {
            return false;
        }

        String host = uri.getHost();
        String baseHost = baseUri.getHost();
        if (host == null || baseHost == null || !host.equalsIgnoreCase(baseHost)) {
            return false;
        }

        int port = uri.getPort() != -1 ? uri.getPort() : 443;
        int basePort = baseUri.getPort() != -1 ? baseUri.getPort() : 443;
        if (port != basePort) {
            return false;
        }

        String rawPath = uri.getRawPath();
        if (rawPath == null || rawPath.isEmpty()) {
            return false;
        }
        String lowerRawPath = rawPath.toLowerCase(Locale.ROOT);
        if (lowerRawPath.contains("..")
                || lowerRawPath.contains("//")
                || lowerRawPath.contains("%2e")
                || lowerRawPath.contains("%5c")
                || lowerRawPath.contains("%2f")) {
            return false;
        }

        String[] privateBuckets = new String[]{
                SupabaseConfig.USER_RECIPE_IMAGES_BUCKET,
                SupabaseConfig.USER_AVATARS_BUCKET
        };
        String matchedPrefix = null;
        for (String bucket : privateBuckets) {
            String authPrefix = "/storage/v1/object/authenticated/" + bucket + "/";
            String directPrefix = "/storage/v1/object/" + bucket + "/";
            if (rawPath.startsWith(authPrefix)) {
                matchedPrefix = authPrefix;
                break;
            }
            if (rawPath.startsWith(directPrefix)) {
                matchedPrefix = directPrefix;
                break;
            }
        }
        if (matchedPrefix == null) {
            return false;
        }

        String objectPath = rawPath.substring(matchedPrefix.length());
        return !objectPath.isEmpty() && !objectPath.endsWith("/");
    }

    /**
     * Xóa bộ nhớ đệm ảnh, hủy mọi request tải ảnh riêng tư đang chạy và đóng kết nối nhàn rỗi
     * khi đăng xuất, đổi tài khoản hoặc thu hồi quyền Public -> Private.
     * Đóng connectionPool trên luồng nền để tránh NetworkOnMainThreadException khi gọi từ UI callback.
     */
    public static void clearPrivateImageCache(Context context) {
        cancelPrivateTagSafe(instance);
        if (memoryCache != null) {
            memoryCache.clear();
        }
        SessionHelper.bumpAvatarSyncVersion();
        final OkHttpClient clientToEvict = okHttpClient;
        if (clientToEvict != null) {
            CONNECTION_EVICT_EXECUTOR.execute(() -> {
                try {
                    clientToEvict.connectionPool().evictAll();
                } catch (Throwable ignored) {
                    // Tránh crash nền khi socket đã đóng
                }
            });
        }
        if (context != null) {
            getInstance(context);
        }
    }

    public static void invalidateImage(Context context, String imageUrl) {
        if (context == null || imageUrl == null || imageUrl.trim().isEmpty()) {
            return;
        }
        String cleanUrl = imageUrl.trim();
        Picasso picasso = getInstance(context);
        if (isPrivateStorageImageUrl(cleanUrl)) {
            cancelPrivateTagSafe(picasso);
        }
        picasso.invalidate(Uri.parse(cleanUrl));
        SessionHelper.bumpAvatarSyncVersion();
        if (memoryCache != null) {
            memoryCache.clear();
        }
    }

    private static void cancelPrivateTagSafe(final Picasso picasso) {
        if (picasso == null) {
            return;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            picasso.cancelTag(TAG_PRIVATE_IMAGE);
        } else {
            new Handler(Looper.getMainLooper()).post(() -> picasso.cancelTag(TAG_PRIVATE_IMAGE));
        }
    }

    /**
     * Tải ảnh món ăn vào ImageView; nếu là ảnh bucket riêng tư, bỏ qua cache đĩa/RAM cũ để luôn kiểm tra RLS mới nhất.
     */
    public static void loadRecipeImage(Context context, String imageUrl, ImageView imageView) {
        loadWithPlaceholder(context, imageUrl, imageView, R.drawable.bg_recipe_placeholder);
    }

    /**
     * Tải ảnh đại diện người dùng vào ImageView; nếu lỗi/thiếu dùng avatar mặc định img_user_avatar.
     */
    public static void loadAvatarImage(Context context, String avatarUrl, ImageView imageView) {
        loadWithPlaceholder(context, avatarUrl, imageView, R.drawable.img_user_avatar);
    }

    private static void loadWithPlaceholder(
            Context context,
            String imageUrl,
            ImageView imageView,
            int fallbackResId
    ) {
        if (context == null || imageView == null) {
            return;
        }
        Picasso picasso = getInstance(context);
        if (imageUrl != null && !imageUrl.trim().isEmpty()) {
            String trimmedUrl = imageUrl.trim();
            boolean privateStorageImg = isPrivateStorageImageUrl(trimmedUrl);
            String stateKey = trimmedUrl + "|" + SessionHelper.getAvatarSyncVersion();
            Object previousKey = imageView.getTag(R.id.tag_picasso_loaded_url);
            boolean alreadyBoundSameView = stateKey.equals(previousKey) && imageView.getDrawable() != null;

            if (privateStorageImg) {
                SessionHelper sessionHelper = new SessionHelper(context);
                if (!sessionHelper.hasSavedSession()) {
                    picasso.cancelRequest(imageView);
                    imageView.setTag(R.id.tag_picasso_loaded_url, null);
                    imageView.setImageResource(fallbackResId);
                    return;
                }
                if (alreadyBoundSameView) {
                    return;
                }
                RequestCreator creator = picasso.load(trimmedUrl)
                        .placeholder(fallbackResId)
                        .error(fallbackResId)
                        .fit()
                        .centerCrop()
                        .tag(TAG_PRIVATE_IMAGE)
                        .memoryPolicy(MemoryPolicy.NO_CACHE, MemoryPolicy.NO_STORE)
                        .networkPolicy(NetworkPolicy.NO_CACHE, NetworkPolicy.NO_STORE);
                imageView.setTag(R.id.tag_picasso_loaded_url, stateKey);
                creator.into(imageView);
                return;
            }

            if (alreadyBoundSameView) {
                return;
            }

            // Ảnh công khai không dùng .fit() để Picasso khớp LruCache đồng bộ tức thì, tránh nháy về ảnh mặc định.
            RequestCreator creator = picasso.load(trimmedUrl)
                    .error(fallbackResId);
            if (imageView.getDrawable() == null) {
                creator.placeholder(fallbackResId);
            } else {
                creator.noPlaceholder();
            }
            imageView.setTag(R.id.tag_picasso_loaded_url, stateKey);
            creator.into(imageView);
        } else {
            picasso.cancelRequest(imageView);
            imageView.setTag(R.id.tag_picasso_loaded_url, null);
            imageView.setImageResource(fallbackResId);
        }
    }
}

package com.example.yumie.network;

import android.content.Context;
import android.util.Log;
import android.widget.ImageView;

import com.example.yumie.R;
import com.squareup.picasso.OkHttp3Downloader;
import com.squareup.picasso.Picasso;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Cau hinh Picasso dung chung co kem User-Agent chuan de tai anh tu Wikimedia Commons / Supabase Storage.
 */
public final class PicassoHelper {

    private static final String TAG = "YumiePicasso";
    private static final String USER_AGENT = "YumieAndroid/1.0 (https://yumie.app; Student Project)";
    private static volatile Picasso instance;

    private PicassoHelper() {
    }

    public static Picasso getInstance(Context context) {
        if (instance == null) {
            synchronized (PicassoHelper.class) {
                if (instance == null) {
                    OkHttpClient client = new OkHttpClient.Builder()
                            .addInterceptor(new Interceptor() {
                                @Override
                                public Response intercept(Chain chain) throws IOException {
                                    Request requestWithUserAgent = chain.request().newBuilder()
                                            .header("User-Agent", USER_AGENT)
                                            .build();
                                    return chain.proceed(requestWithUserAgent);
                                }
                            })
                            .build();

                    instance = new Picasso.Builder(context.getApplicationContext())
                            .downloader(new OkHttp3Downloader(client))
                            .listener((picasso, uri, exception) ->
                                    Log.w(TAG, "Failed to load image: " + uri, exception))
                            .build();
                }
            }
        }
        return instance;
    }

    /**
     * Tai anh mon an vao ImageView bang Picasso; neu null/rong thi hien placeholder trung lap, khong dung anh mon khac.
     */
    public static void loadRecipeImage(Context context, String imageUrl, ImageView imageView) {
        loadWithPlaceholder(context, imageUrl, imageView, R.drawable.bg_recipe_placeholder);
    }

    /**
     * Tai anh dai dien nguoi dung vao ImageView; neu loi/thieu dung avatar mac dinh img_user_avatar.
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
            picasso.load(imageUrl.trim())
                    .placeholder(fallbackResId)
                    .error(fallbackResId)
                    .fit()
                    .centerCrop()
                    .into(imageView);
        } else {
            picasso.cancelRequest(imageView);
            imageView.setImageResource(fallbackResId);
        }
    }
}

package com.example.yumie.utils;

import android.content.Context;
import android.widget.Toast;

import com.example.yumie.R;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.models.Recipe;

/**
 * Helper thực hiện toggle Yêu thích kèm cập nhật lạc quan (optimistic UI),
 * khóa chống nhấn đúp và hoàn tác khi mạng lỗi.
 */
public final class FavoriteToggleHelper {

    public interface OnSyncUiCallback {
        void onCacheUpdated();

        void onSessionExpired(String errorMessage);
    }

    private FavoriteToggleHelper() {
    }

    public static void toggleRecipeFavorite(
            Context context,
            SessionHelper sessionHelper,
            FavoriteDAO favoriteDAO,
            Recipe recipe,
            Object requestTag,
            OnSyncUiCallback uiCallback
    ) {
        if (context == null || sessionHelper == null || favoriteDAO == null
                || recipe == null || recipe.getId() == null) {
            return;
        }
        if (!sessionHelper.hasSavedSession()) {
            if (uiCallback != null) {
                uiCallback.onSessionExpired("Bạn chưa đăng nhập hoặc phiên đã kết thúc.");
            }
            return;
        }

        final String recipeId = recipe.getId().trim();
        if (recipeId.isEmpty()) {
            return;
        }

        final long sessionGen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isInFlight(sessionGen, recipeId)) {
            Toast.makeText(context, R.string.favorites_toggle_busy, Toast.LENGTH_SHORT).show();
            return;
        }

        final boolean previousState = FavoriteSessionCache.isFavorite(sessionGen, recipeId);
        final boolean targetState = !previousState;
        final int previousCount = FavoriteSessionCache.resolveFavoriteCount(recipe);
        final int optimisticCount = Math.max(0, previousCount + (targetState ? 1 : -1));

        FavoriteSessionCache.setFavorite(sessionGen, recipeId, targetState);
        FavoriteSessionCache.setFavoriteCountOverride(sessionGen, recipeId, optimisticCount);
        recipe.setFavoriteCount(optimisticCount);
        if (uiCallback != null) {
            uiCallback.onCacheUpdated();
        }

        favoriteDAO.setFavorite(sessionHelper, recipeId, targetState, requestTag, new FavoriteDAO.ToggleFavoriteCallback() {
            @Override
            public void onSuccess(boolean isFavorited) {
                if (sessionHelper.getSessionGeneration() != sessionGen) {
                    return;
                }
                int confirmedCount = Math.max(0, previousCount + (isFavorited ? 1 : -1));
                FavoriteSessionCache.setFavorite(sessionGen, recipeId, isFavorited);
                FavoriteSessionCache.setFavoriteCountOverride(sessionGen, recipeId, confirmedCount);
                recipe.setFavoriteCount(confirmedCount);
                if (uiCallback != null) {
                    uiCallback.onCacheUpdated();
                }
                Toast.makeText(
                        context,
                        isFavorited ? R.string.favorites_added_toast : R.string.favorites_removed_toast,
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                FavoriteSessionCache.clear();
                if (uiCallback != null) {
                    uiCallback.onSessionExpired(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (sessionHelper.getSessionGeneration() != sessionGen) {
                    return;
                }
                FavoriteSessionCache.setFavorite(sessionGen, recipeId, previousState);
                FavoriteSessionCache.setFavoriteCountOverride(sessionGen, recipeId, previousCount);
                recipe.setFavoriteCount(previousCount);
                if (uiCallback != null) {
                    uiCallback.onCacheUpdated();
                }
                Toast.makeText(context, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }
}

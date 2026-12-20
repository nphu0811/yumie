package com.example.yumie.utils;

import com.example.yumie.models.Recipe;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Bộ nhớ đệm nhẹ danh sách recipe_id đã yêu thích theo session_generation hiện tại,
 * giúp đồng bộ trạng thái trái tim giữa Home, Explore, Favorites, RecipeDetail và Search Results.
 * Tự động xóa khi logout hoặc đổi tài khoản (session_generation thay đổi).
 */
public final class FavoriteSessionCache {

    private static final Object CACHE_LOCK = new Object();

    private static long cachedGeneration = -1L;
    private static boolean loadedForGeneration = false;
    private static final Set<String> favoriteRecipeIds = new HashSet<>();
    private static final Set<String> inFlightRecipeIds = new HashSet<>();
    private static final Map<String, Integer> knownFavoriteCounts = new HashMap<>();

    private FavoriteSessionCache() {
    }

    private static void resetIfGenerationChangedLocked(long sessionGeneration) {
        if (cachedGeneration != sessionGeneration) {
            cachedGeneration = sessionGeneration;
            loadedForGeneration = false;
            favoriteRecipeIds.clear();
            inFlightRecipeIds.clear();
            knownFavoriteCounts.clear();
        }
    }

    public static void ensureGeneration(long sessionGeneration) {
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
        }
    }

    public static boolean isLoadedForGeneration(long sessionGeneration) {
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            return loadedForGeneration;
        }
    }

    public static void replaceAll(long sessionGeneration, Collection<String> ids) {
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            favoriteRecipeIds.clear();
            if (ids != null) {
                for (String id : ids) {
                    if (id != null && !id.trim().isEmpty()) {
                        favoriteRecipeIds.add(id.trim());
                    }
                }
            }
            loadedForGeneration = true;
        }
    }

    public static Set<String> getSnapshot(long sessionGeneration) {
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            return new HashSet<>(favoriteRecipeIds);
        }
    }

    public static boolean isFavorite(long sessionGeneration, String recipeId) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return false;
        }
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            return favoriteRecipeIds.contains(recipeId.trim());
        }
    }

    public static void setFavorite(long sessionGeneration, String recipeId, boolean favorited) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return;
        }
        synchronized (CACHE_LOCK) {
            if (cachedGeneration != sessionGeneration) {
                return;
            }
            String cleanId = recipeId.trim();
            if (favorited) {
                favoriteRecipeIds.add(cleanId);
            } else {
                favoriteRecipeIds.remove(cleanId);
            }
        }
    }

    public static boolean isInFlight(long sessionGeneration, String recipeId) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return false;
        }
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            return inFlightRecipeIds.contains(recipeId.trim());
        }
    }

    /**
     * Khóa thao tác toggle đang chạy cho một recipe_id để tránh nhấn đúp liên tiếp.
     */
    public static boolean tryLockToggle(long sessionGeneration, String recipeId) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return false;
        }
        synchronized (CACHE_LOCK) {
            resetIfGenerationChangedLocked(sessionGeneration);
            String cleanId = recipeId.trim();
            if (inFlightRecipeIds.contains(cleanId)) {
                return false;
            }
            inFlightRecipeIds.add(cleanId);
            return true;
        }
    }

    public static void unlockToggle(long sessionGeneration, String recipeId) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return;
        }
        synchronized (CACHE_LOCK) {
            if (cachedGeneration == sessionGeneration) {
                inFlightRecipeIds.remove(recipeId.trim());
            }
        }
    }

    public static void recordServerFavoriteCount(String recipeId, int serverCount) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return;
        }
        String cleanId = recipeId.trim();
        synchronized (CACHE_LOCK) {
            if (inFlightRecipeIds.contains(cleanId)) {
                return;
            }
            knownFavoriteCounts.put(cleanId, Math.max(0, serverCount));
        }
    }

    public static void setFavoriteCountOverride(long sessionGeneration, String recipeId, int count) {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            return;
        }
        synchronized (CACHE_LOCK) {
            if (cachedGeneration != sessionGeneration) {
                return;
            }
            knownFavoriteCounts.put(recipeId.trim(), Math.max(0, count));
        }
    }

    public static int resolveFavoriteCount(Recipe recipe) {
        if (recipe == null) {
            return 0;
        }
        String id = recipe.getId();
        if (id == null || id.trim().isEmpty()) {
            return Math.max(0, recipe.getFavoriteCount());
        }
        String cleanId = id.trim();
        synchronized (CACHE_LOCK) {
            Integer cached = knownFavoriteCounts.get(cleanId);
            if (cached != null) {
                return Math.max(0, cached);
            }
        }
        return Math.max(0, recipe.getFavoriteCount());
    }

    public static void clear() {
        synchronized (CACHE_LOCK) {
            cachedGeneration = -1L;
            loadedForGeneration = false;
            favoriteRecipeIds.clear();
            inFlightRecipeIds.clear();
            knownFavoriteCounts.clear();
        }
    }
}

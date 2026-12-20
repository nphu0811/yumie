package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.adapters.FavoritesBaseAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/**
 * Màn hình Yêu thích (FavoritesActivity) chuyển đổi hoàn chỉnh từ FavoritesFragment:
 * sử dụng ListView + BaseAdapter (ViewHolder), tải danh sách thật từ public.favorites,
 * xử lý bỏ yêu thích lạc quan + hoàn tác khi lỗi và bảo vệ session_generation.
 */
public class FavoritesActivity extends AppCompatActivity {

    private static final String REQUEST_TAG = "FavoritesActivity";

    private View btnFavoritesBack;
    private TextView tvFavoritesCount;
    private View layoutFavoritesLoading;
    private View layoutFavoritesError;
    private TextView tvFavoritesErrorMessage;
    private MaterialButton btnFavoritesRetry;
    private TextView tvFavoritesUnavailableNotice;
    private ListView lvFavoritesRecipes;
    private View includeFavoritesEmpty;
    private MaterialButton btnFavoritesEmptyExplore;

    private SessionHelper sessionHelper;
    private FavoriteDAO favoriteDAO;
    private FavoritesBaseAdapter favoritesAdapter;
    private final ArrayList<Favorite> currentFavorites = new ArrayList<>();
    private int currentUnavailableCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        setContentView(R.layout.activity_favorites);
        favoriteDAO = new FavoriteDAO(this);

        bindViews();
        setupListView();
        setupListeners();
        loadFavorites();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        loadFavorites();
    }

    private void bindViews() {
        btnFavoritesBack = findViewById(R.id.btnFavoritesBack);
        tvFavoritesCount = findViewById(R.id.tvFavoritesCount);
        layoutFavoritesLoading = findViewById(R.id.layoutFavoritesLoading);
        layoutFavoritesError = findViewById(R.id.layoutFavoritesError);
        tvFavoritesErrorMessage = findViewById(R.id.tvFavoritesErrorMessage);
        btnFavoritesRetry = findViewById(R.id.btnFavoritesRetry);
        tvFavoritesUnavailableNotice = findViewById(R.id.tvFavoritesUnavailableNotice);
        lvFavoritesRecipes = findViewById(R.id.lvFavoritesRecipes);
        includeFavoritesEmpty = findViewById(R.id.includeFavoritesEmpty);
        btnFavoritesEmptyExplore = findViewById(R.id.btnFavoritesEmptyExplore);
    }

    private void setupListView() {
        favoritesAdapter = new FavoritesBaseAdapter(
                this,
                new ArrayList<>(),
                new FavoritesBaseAdapter.OnFavoriteClickListener() {
                    @Override
                    public void onRecipeClick(Recipe recipe) {
                        openRecipeDetail(recipe);
                    }

                    @Override
                    public void onRemoveClick(Favorite favorite) {
                        handleRemoveFavorite(favorite);
                    }
                }
        );
        lvFavoritesRecipes.setAdapter(favoritesAdapter);
    }

    private void setupListeners() {
        if (btnFavoritesBack != null) {
            btnFavoritesBack.setOnClickListener(v -> finish());
        }
        if (btnFavoritesRetry != null) {
            btnFavoritesRetry.setOnClickListener(v -> loadFavorites());
        }
        if (btnFavoritesEmptyExplore != null) {
            btnFavoritesEmptyExplore.setOnClickListener(v -> {
                Intent intent = new Intent(FavoritesActivity.this, MainActivity.class);
                intent.putExtra(MainActivity.EXTRA_OPEN_TAB, R.id.nav_explore);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
        }
    }

    private void loadFavorites() {
        if (sessionHelper == null || favoriteDAO == null || isFinishing() || isDestroyed()) {
            return;
        }
        if (currentFavorites.isEmpty()) {
            showLoadingState();
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        favoriteDAO.loadMyFavorites(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoritesListCallback() {
            @Override
            public void onSuccess(FavoriteDAO.FavoritesFetchResult result) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                currentFavorites.clear();
                currentFavorites.addAll(result.availableFavorites);
                currentUnavailableCount = result.unavailableCount;
                renderFavoritesList();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (currentFavorites.isEmpty()) {
                    showErrorState(errorMessage);
                } else {
                    Toast.makeText(FavoritesActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void handleRemoveFavorite(Favorite favorite) {
        if (favorite == null || favorite.getRecipeId() == null) {
            return;
        }
        final String targetRecipeId = favorite.getRecipeId();
        final long sessionGen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isInFlight(sessionGen, targetRecipeId)) {
            Toast.makeText(this, R.string.favorites_toggle_busy, Toast.LENGTH_SHORT).show();
            return;
        }

        int removedIndex = -1;
        for (int i = 0; i < currentFavorites.size(); i++) {
            if (targetRecipeId.equals(currentFavorites.get(i).getRecipeId())) {
                removedIndex = i;
                break;
            }
        }
        final int restoreIndex = removedIndex;
        final int previousCount = FavoriteSessionCache.resolveFavoriteCount(favorite.getRecipe());
        if (removedIndex >= 0) {
            currentFavorites.remove(removedIndex);
            FavoriteSessionCache.setFavorite(sessionGen, targetRecipeId, false);
            int optimisticCount = Math.max(0, previousCount - 1);
            FavoriteSessionCache.setFavoriteCountOverride(sessionGen, targetRecipeId, optimisticCount);
            if (favorite.getRecipe() != null) {
                favorite.getRecipe().setFavoriteCount(optimisticCount);
            }
            renderFavoritesList();
        }

        favoriteDAO.setFavorite(sessionHelper, targetRecipeId, false, REQUEST_TAG, new FavoriteDAO.ToggleFavoriteCallback() {
            @Override
            public void onSuccess(boolean isFavorited) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != sessionGen) {
                    return;
                }
                Toast.makeText(FavoritesActivity.this, R.string.favorites_removed_toast, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != sessionGen) {
                    return;
                }
                if (restoreIndex >= 0) {
                    int safeIndex = Math.min(restoreIndex, currentFavorites.size());
                    currentFavorites.add(safeIndex, favorite);
                    FavoriteSessionCache.setFavorite(sessionGen, targetRecipeId, true);
                    FavoriteSessionCache.setFavoriteCountOverride(sessionGen, targetRecipeId, previousCount);
                    if (favorite.getRecipe() != null) {
                        favorite.getRecipe().setFavoriteCount(previousCount);
                    }
                    renderFavoritesList();
                }
                Toast.makeText(FavoritesActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void renderFavoritesList() {
        layoutFavoritesLoading.setVisibility(View.GONE);
        layoutFavoritesError.setVisibility(View.GONE);

        tvFavoritesCount.setText(getString(R.string.favorites_count_format, currentFavorites.size()));
        if (currentUnavailableCount > 0) {
            tvFavoritesUnavailableNotice.setText(
                    getString(R.string.favorites_unavailable_notice, currentUnavailableCount)
            );
            tvFavoritesUnavailableNotice.setVisibility(View.VISIBLE);
        } else {
            tvFavoritesUnavailableNotice.setVisibility(View.GONE);
        }

        favoritesAdapter.updateData(currentFavorites);
        if (currentFavorites.isEmpty()) {
            lvFavoritesRecipes.setVisibility(View.GONE);
            includeFavoritesEmpty.setVisibility(View.VISIBLE);
        } else {
            lvFavoritesRecipes.setVisibility(View.VISIBLE);
            includeFavoritesEmpty.setVisibility(View.GONE);
        }
    }

    private void showLoadingState() {
        layoutFavoritesLoading.setVisibility(View.VISIBLE);
        layoutFavoritesError.setVisibility(View.GONE);
        tvFavoritesUnavailableNotice.setVisibility(View.GONE);
        lvFavoritesRecipes.setVisibility(View.GONE);
        includeFavoritesEmpty.setVisibility(View.GONE);
        tvFavoritesCount.setText(getString(R.string.favorites_count_format, 0));
    }

    private void showErrorState(String errorMessage) {
        layoutFavoritesLoading.setVisibility(View.GONE);
        layoutFavoritesError.setVisibility(View.VISIBLE);
        tvFavoritesUnavailableNotice.setVisibility(View.GONE);
        lvFavoritesRecipes.setVisibility(View.GONE);
        includeFavoritesEmpty.setVisibility(View.GONE);
        tvFavoritesErrorMessage.setText(errorMessage);
    }

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        Intent intent = new Intent(FavoritesActivity.this, RecipeDetailActivity.class);
        Bundle bundle = new Bundle();
        bundle.putString(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        intent.putExtras(bundle);
        startActivity(intent);
    }

    private void redirectToLogin(String authMessage) {
        Intent intent = new Intent(FavoritesActivity.this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, true);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

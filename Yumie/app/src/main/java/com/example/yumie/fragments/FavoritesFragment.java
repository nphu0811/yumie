package com.example.yumie.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.adapters.FavoritesAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/**
 * Màn hình Yêu thích (Favorites Tab) hiển thị danh sách món ăn thật đã lưu trong public.favorites
 * và tự đồng bộ khi người dùng thêm/bỏ yêu thích từ Home, Explore hoặc Chi tiết món ăn.
 */
public class FavoritesFragment extends Fragment {

    private static final String REQUEST_TAG = "FavoritesFragment";

    private TextView tvFavoritesCount;
    private View layoutFavoritesLoading;
    private View layoutFavoritesError;
    private TextView tvFavoritesErrorMessage;
    private MaterialButton btnFavoritesRetry;
    private TextView tvFavoritesUnavailableNotice;
    private RecyclerView rvFavoritesRecipes;
    private View includeFavoritesEmpty;
    private MaterialButton btnFavoritesEmptyExplore;

    private SessionHelper sessionHelper;
    private FavoriteDAO favoriteDAO;
    private FavoritesAdapter favoritesAdapter;
    private final ArrayList<Favorite> currentFavorites = new ArrayList<>();
    private int currentUnavailableCount = 0;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_favorites, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionHelper = new SessionHelper(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());

        bindViews(view);
        setupRecyclerView();
        setupListeners();
        loadFavorites();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            loadFavorites();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            loadFavorites();
        }
    }

    private void bindViews(@NonNull View view) {
        tvFavoritesCount = view.findViewById(R.id.tvFavoritesCount);
        layoutFavoritesLoading = view.findViewById(R.id.layoutFavoritesLoading);
        layoutFavoritesError = view.findViewById(R.id.layoutFavoritesError);
        tvFavoritesErrorMessage = view.findViewById(R.id.tvFavoritesErrorMessage);
        btnFavoritesRetry = view.findViewById(R.id.btnFavoritesRetry);
        tvFavoritesUnavailableNotice = view.findViewById(R.id.tvFavoritesUnavailableNotice);
        rvFavoritesRecipes = view.findViewById(R.id.rvFavoritesRecipes);
        includeFavoritesEmpty = view.findViewById(R.id.includeFavoritesEmpty);
        btnFavoritesEmptyExplore = view.findViewById(R.id.btnFavoritesEmptyExplore);
    }

    private void setupRecyclerView() {
        favoritesAdapter = new FavoritesAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                this::handleRemoveFavorite
        );
        rvFavoritesRecipes.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvFavoritesRecipes.setAdapter(favoritesAdapter);
    }

    private void setupListeners() {
        if (btnFavoritesRetry != null) {
            btnFavoritesRetry.setOnClickListener(v -> loadFavorites());
        }
        if (btnFavoritesEmptyExplore != null) {
            btnFavoritesEmptyExplore.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).openExploreTab("", RecipeFilterHelper.CATEGORY_ALL);
                }
            });
        }
    }

    private void loadFavorites() {
        if (!isAdded() || sessionHelper == null || favoriteDAO == null) {
            return;
        }
        if (currentFavorites.isEmpty()) {
            showLoadingState();
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        favoriteDAO.loadMyFavorites(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoritesListCallback() {
            @Override
            public void onSuccess(FavoriteDAO.FavoritesFetchResult result) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                if (sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                currentFavorites.clear();
                currentFavorites.addAll(result.availableFavorites);
                currentUnavailableCount = result.unavailableCount;
                renderFavoritesList();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                if (currentFavorites.isEmpty()) {
                    showErrorState(errorMessage);
                } else {
                    Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void handleRemoveFavorite(Favorite favorite) {
        if (!isAdded() || favorite == null || favorite.getRecipeId() == null) {
            return;
        }
        final String targetRecipeId = favorite.getRecipeId();
        final long sessionGen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isInFlight(sessionGen, targetRecipeId)) {
            Toast.makeText(requireContext(), R.string.favorites_toggle_busy, Toast.LENGTH_SHORT).show();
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
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                if (sessionHelper.getSessionGeneration() != sessionGen) {
                    return;
                }
                Toast.makeText(requireContext(), R.string.favorites_removed_toast, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                if (sessionHelper.getSessionGeneration() != sessionGen) {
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
                Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_SHORT).show();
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
            rvFavoritesRecipes.setVisibility(View.GONE);
            includeFavoritesEmpty.setVisibility(View.VISIBLE);
        } else {
            rvFavoritesRecipes.setVisibility(View.VISIBLE);
            includeFavoritesEmpty.setVisibility(View.GONE);
        }
    }

    private void showLoadingState() {
        layoutFavoritesLoading.setVisibility(View.VISIBLE);
        layoutFavoritesError.setVisibility(View.GONE);
        tvFavoritesUnavailableNotice.setVisibility(View.GONE);
        rvFavoritesRecipes.setVisibility(View.GONE);
        includeFavoritesEmpty.setVisibility(View.GONE);
        tvFavoritesCount.setText(getString(R.string.favorites_count_format, 0));
    }

    private void showErrorState(String errorMessage) {
        layoutFavoritesLoading.setVisibility(View.GONE);
        layoutFavoritesError.setVisibility(View.VISIBLE);
        tvFavoritesUnavailableNotice.setVisibility(View.GONE);
        rvFavoritesRecipes.setVisibility(View.GONE);
        includeFavoritesEmpty.setVisibility(View.GONE);
        tvFavoritesErrorMessage.setText(errorMessage);
    }

    private void redirectToLogin(String authMessage) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToLogin(authMessage, true);
        }
    }

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null || !isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), RecipeDetailActivity.class);
        Bundle bundle = new Bundle();
        bundle.putString(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        intent.putExtras(bundle);
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroyView();
    }
}

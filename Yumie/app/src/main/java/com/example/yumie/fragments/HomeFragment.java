package com.example.yumie.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.adapters.HomeQuickAdapter;
import com.example.yumie.adapters.HomeRecommendedAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * Màn hình Trang chủ (Home Tab) hiển thị danh sách công thức thật từ Supabase qua RecipeDAO.
 */
public class HomeFragment extends Fragment {

    private static final String REQUEST_TAG = "HomeFragment";
    private static final int INITIAL_RECOMMENDED_LIMIT = 15;
    private static final int QUICK_MAX_MINUTES = 30;

    private EditText etHomeSearch;
    private View btnHomeFilter;
    private View catBreakfast;
    private View catLunch;
    private View catDinner;
    private View catQuick;
    private View catVegan;
    private View catSoup;
    private View btnHeroSuggest;
    private ImageView ivHomeAvatar;
    private ImageView ivHeroDish;
    private TextView tvSeeAllRecommended;
    private TextView tvHomeCatalogStatus;
    private LinearLayout layoutHomeLoading;
    private View layoutHomeError;
    private TextView tvHomeErrorMessage;
    private MaterialButton btnHomeRetry;
    private View layoutHomeEmpty;
    private MaterialButton btnHomeEmptyRetry;
    private RecyclerView rvRecommendedRecipes;
    private LinearLayout layoutQuickHeader;
    private TextView tvQuickEmptyNotice;
    private RecyclerView rvQuickRecipes;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;
    private HomeRecommendedAdapter recommendedAdapter;
    private HomeQuickAdapter quickAdapter;

    private final ArrayList<Recipe> allPublishedRecipes = new ArrayList<>();
    private Recipe heroFeaturedRecipe;
    private boolean showingAllRecommended = false;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recipeDAO = new RecipeDAO(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());
        sessionHelper = new SessionHelper(requireContext());
        bindViews(view);
        setupRecyclerViews();
        setupListeners();
        syncHomeAvatar();
        loadPublishedRecipes();
        ensureFavoriteIdsLoaded();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null) {
            syncHomeAvatar();
            syncAdapterFavoritesFromCache();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            syncHomeAvatar();
            syncAdapterFavoritesFromCache();
        }
    }

    private void syncHomeAvatar() {
        if (ivHomeAvatar != null && sessionHelper != null && isAdded()) {
            PicassoHelper.loadAvatarImage(requireContext(), sessionHelper.getAvatarUrl(), ivHomeAvatar);
        }
    }

    private void bindViews(@NonNull View view) {
        etHomeSearch = view.findViewById(R.id.etHomeSearch);
        btnHomeFilter = view.findViewById(R.id.btnHomeFilter);
        catBreakfast = view.findViewById(R.id.catBreakfast);
        catLunch = view.findViewById(R.id.catLunch);
        catDinner = view.findViewById(R.id.catDinner);
        catQuick = view.findViewById(R.id.catQuick);
        catVegan = view.findViewById(R.id.catVegan);
        catSoup = view.findViewById(R.id.catSoup);
        btnHeroSuggest = view.findViewById(R.id.btnHeroSuggest);
        ivHomeAvatar = view.findViewById(R.id.ivHomeAvatar);
        ivHeroDish = view.findViewById(R.id.ivHeroDish);
        tvSeeAllRecommended = view.findViewById(R.id.tvSeeAllRecommended);
        tvHomeCatalogStatus = view.findViewById(R.id.tvHomeCatalogStatus);
        layoutHomeLoading = view.findViewById(R.id.layoutHomeLoading);
        layoutHomeError = view.findViewById(R.id.layoutHomeError);
        tvHomeErrorMessage = view.findViewById(R.id.tvHomeErrorMessage);
        btnHomeRetry = view.findViewById(R.id.btnHomeRetry);
        layoutHomeEmpty = view.findViewById(R.id.layoutHomeEmpty);
        btnHomeEmptyRetry = view.findViewById(R.id.btnHomeEmptyRetry);
        rvRecommendedRecipes = view.findViewById(R.id.rvRecommendedRecipes);
        layoutQuickHeader = view.findViewById(R.id.layoutQuickHeader);
        tvQuickEmptyNotice = view.findViewById(R.id.tvQuickEmptyNotice);
        rvQuickRecipes = view.findViewById(R.id.rvQuickRecipes);
    }

    private void setupRecyclerViews() {
        recommendedAdapter = new HomeRecommendedAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                this::handleFavoriteToggle
        );
        rvRecommendedRecipes.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        );
        rvRecommendedRecipes.setAdapter(recommendedAdapter);

        quickAdapter = new HomeQuickAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                this::handleFavoriteToggle
        );
        rvQuickRecipes.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
        );
        rvQuickRecipes.setAdapter(quickAdapter);
        syncAdapterFavoritesFromCache();
    }

    private void setupListeners() {
        if (etHomeSearch != null) {
            etHomeSearch.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    String query = etHomeSearch.getText() != null
                            ? etHomeSearch.getText().toString().trim()
                            : "";
                    openExploreWith(query, RecipeFilterHelper.CATEGORY_ALL);
                    return true;
                }
                return false;
            });
        }

        if (btnHomeFilter != null) {
            btnHomeFilter.setOnClickListener(v -> {
                String query = (etHomeSearch != null && etHomeSearch.getText() != null)
                        ? etHomeSearch.getText().toString().trim()
                        : "";
                openExploreWith(query, RecipeFilterHelper.CATEGORY_ALL);
            });
        }

        bindCategoryShortcut(catBreakfast, RecipeFilterHelper.CATEGORY_BREAKFAST);
        bindCategoryShortcut(catLunch, RecipeFilterHelper.CATEGORY_LUNCH);
        bindCategoryShortcut(catDinner, RecipeFilterHelper.CATEGORY_DINNER);
        bindCategoryShortcut(catQuick, RecipeFilterHelper.CATEGORY_QUICK);
        bindCategoryShortcut(catVegan, RecipeFilterHelper.CATEGORY_VEGAN);
        bindCategoryShortcut(catSoup, RecipeFilterHelper.CATEGORY_SOUP);

        if (btnHeroSuggest != null) {
            btnHeroSuggest.setOnClickListener(v -> {
                if (getParentFragmentManager().findFragmentByTag(WhatToCookBottomSheet.TAG) == null) {
                    WhatToCookBottomSheet.newInstance()
                            .show(getParentFragmentManager(), WhatToCookBottomSheet.TAG);
                }
            });
        }

        if (ivHeroDish != null) {
            ivHeroDish.setOnClickListener(v -> {
                if (heroFeaturedRecipe != null) {
                    openRecipeDetail(heroFeaturedRecipe);
                }
            });
        }

        if (btnHomeRetry != null) {
            btnHomeRetry.setOnClickListener(v -> loadPublishedRecipes());
        }

        if (btnHomeEmptyRetry != null) {
            btnHomeEmptyRetry.setOnClickListener(v -> loadPublishedRecipes());
        }

        if (tvSeeAllRecommended != null) {
            tvSeeAllRecommended.setOnClickListener(v -> {
                if (allPublishedRecipes.isEmpty()) {
                    return;
                }
                showingAllRecommended = !showingAllRecommended;
                updateRecommendedSection();
            });
        }
    }

    private void bindCategoryShortcut(View view, String categoryCode) {
        if (view != null) {
            view.setOnClickListener(v -> openExploreWith("", categoryCode));
        }
    }

    private void openExploreWith(String query, String categoryCode) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openExploreTab(query, categoryCode);
        }
    }

    private void loadPublishedRecipes() {
        showLoadingState();

        recipeDAO.getPublishedRecipes(REQUEST_TAG, new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                allPublishedRecipes.clear();
                if (recipes != null) {
                    allPublishedRecipes.addAll(recipes);
                }

                if (allPublishedRecipes.isEmpty()) {
                    showEmptyState();
                    return;
                }

                showContentState();
                bindHeroFeaturedRecipe();
                updateRecommendedSection();
                updateQuickSection();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                allPublishedRecipes.clear();
                recommendedAdapter.updateData(new ArrayList<>());
                quickAdapter.updateData(new ArrayList<>());
                showErrorState(errorMessage);
            }
        });
    }

    private void ensureFavoriteIdsLoaded() {
        if (!isAdded() || sessionHelper == null || favoriteDAO == null) {
            return;
        }
        long generation = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(generation)) {
            syncAdapterFavoritesFromCache();
            return;
        }
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(java.util.Set<String> favoriteIds) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                syncAdapterFavoritesFromCache();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToLogin(errorMessage, true);
                }
            }

            @Override
            public void onError(String errorMessage) {
                // Giữ giao diện trang chủ mượt mà ngay cả khi mạng favorites tạm lỗi.
            }
        });
    }

    private void syncAdapterFavoritesFromCache() {
        if (sessionHelper == null) {
            return;
        }
        java.util.Set<String> snapshot = FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration());
        if (recommendedAdapter != null) {
            recommendedAdapter.setFavoriteRecipeIds(snapshot);
        }
        if (quickAdapter != null) {
            quickAdapter.setFavoriteRecipeIds(snapshot);
        }
    }

    private void handleFavoriteToggle(Recipe recipe) {
        if (!isAdded() || getContext() == null) {
            return;
        }
        FavoriteToggleHelper.toggleRecipeFavorite(
                requireContext(),
                sessionHelper,
                favoriteDAO,
                recipe,
                REQUEST_TAG,
                new FavoriteToggleHelper.OnSyncUiCallback() {
                    @Override
                    public void onCacheUpdated() {
                        if (isAdded() && getView() != null) {
                            syncAdapterFavoritesFromCache();
                        }
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        if (isAdded() && getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).navigateToLogin(errorMessage, true);
                        }
                    }
                }
        );
    }

    @Override
    public void onDestroyView() {
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_TAG);
        }
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroyView();
    }

    private void bindHeroFeaturedRecipe() {
        heroFeaturedRecipe = null;
        for (int i = 0; i < allPublishedRecipes.size(); i++) {
            Recipe candidate = allPublishedRecipes.get(i);
            if (candidate.getImageUrl() != null && !candidate.getImageUrl().trim().isEmpty()) {
                heroFeaturedRecipe = candidate;
                break;
            }
        }
        if (heroFeaturedRecipe == null && !allPublishedRecipes.isEmpty()) {
            heroFeaturedRecipe = allPublishedRecipes.get(0);
        }

        if (ivHeroDish == null || heroFeaturedRecipe == null) {
            return;
        }
        ivHeroDish.setContentDescription(heroFeaturedRecipe.getTitle());
        PicassoHelper.loadRecipeImage(getContext(), heroFeaturedRecipe.getImageUrl(), ivHeroDish);
    }

    private void updateRecommendedSection() {
        ArrayList<Recipe> subset = new ArrayList<>();
        int count = showingAllRecommended
                ? allPublishedRecipes.size()
                : Math.min(INITIAL_RECOMMENDED_LIMIT, allPublishedRecipes.size());

        for (int i = 0; i < count; i++) {
            subset.add(allPublishedRecipes.get(i));
        }
        recommendedAdapter.updateData(subset);

        tvSeeAllRecommended.setText(
                showingAllRecommended ? R.string.home_action_collapse : R.string.action_see_all
        );
        tvHomeCatalogStatus.setText(
                "Mới cập nhật từ Supabase • Đang hiển thị "
                        + count + "/" + allPublishedRecipes.size() + " công thức"
        );
    }

    private void updateQuickSection() {
        ArrayList<Recipe> quickList = new ArrayList<>();
        for (int i = 0; i < allPublishedRecipes.size(); i++) {
            Recipe recipe = allPublishedRecipes.get(i);
            Integer total = recipe.getTotalMinutes();
            if (total != null && total <= QUICK_MAX_MINUTES) {
                quickList.add(recipe);
            }
        }

        Collections.sort(quickList, new Comparator<Recipe>() {
            @Override
            public int compare(Recipe a, Recipe b) {
                int timeCmp = Integer.compare(a.getTotalMinutes(), b.getTotalMinutes());
                if (timeCmp != 0) {
                    return timeCmp;
                }
                String titleA = a.getTitle() != null ? a.getTitle() : "";
                String titleB = b.getTitle() != null ? b.getTitle() : "";
                return titleA.compareToIgnoreCase(titleB);
            }
        });

        quickAdapter.updateData(quickList);
        if (quickList.isEmpty()) {
            rvQuickRecipes.setVisibility(View.GONE);
            tvQuickEmptyNotice.setVisibility(View.VISIBLE);
        } else {
            rvQuickRecipes.setVisibility(View.VISIBLE);
            tvQuickEmptyNotice.setVisibility(View.GONE);
        }
    }

    private void showLoadingState() {
        layoutHomeLoading.setVisibility(View.VISIBLE);
        layoutHomeError.setVisibility(View.GONE);
        layoutHomeEmpty.setVisibility(View.GONE);
        rvRecommendedRecipes.setVisibility(View.GONE);
        layoutQuickHeader.setVisibility(View.GONE);
        tvQuickEmptyNotice.setVisibility(View.GONE);
        rvQuickRecipes.setVisibility(View.GONE);
        tvHomeCatalogStatus.setText(R.string.home_recommended_note_loading);
    }

    private void showContentState() {
        layoutHomeLoading.setVisibility(View.GONE);
        layoutHomeError.setVisibility(View.GONE);
        layoutHomeEmpty.setVisibility(View.GONE);
        rvRecommendedRecipes.setVisibility(View.VISIBLE);
        layoutQuickHeader.setVisibility(View.VISIBLE);
    }

    private void showEmptyState() {
        layoutHomeLoading.setVisibility(View.GONE);
        layoutHomeError.setVisibility(View.GONE);
        layoutHomeEmpty.setVisibility(View.VISIBLE);
        rvRecommendedRecipes.setVisibility(View.GONE);
        layoutQuickHeader.setVisibility(View.GONE);
        tvQuickEmptyNotice.setVisibility(View.GONE);
        rvQuickRecipes.setVisibility(View.GONE);
        tvHomeCatalogStatus.setText(R.string.home_empty_recipes);
    }

    private void showErrorState(String errorMessage) {
        layoutHomeLoading.setVisibility(View.GONE);
        layoutHomeError.setVisibility(View.VISIBLE);
        layoutHomeEmpty.setVisibility(View.GONE);
        rvRecommendedRecipes.setVisibility(View.GONE);
        layoutQuickHeader.setVisibility(View.GONE);
        tvQuickEmptyNotice.setVisibility(View.GONE);
        rvQuickRecipes.setVisibility(View.GONE);
        tvHomeErrorMessage.setText(errorMessage);
        tvHomeCatalogStatus.setText(errorMessage);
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
}

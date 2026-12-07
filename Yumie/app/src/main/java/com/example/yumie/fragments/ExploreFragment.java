package com.example.yumie.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.adapters.ExploreRecipeAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;

/**
 * Màn hình Khám phá (Explore Tab) tải công thức thật từ Supabase,
 * hỗ trợ tìm kiếm tiếng Việt có/không dấu, lọc danh mục và bộ lọc kết hợp AND trong bộ nhớ.
 */
public class ExploreFragment extends Fragment {

    private static final String REQUEST_TAG = "ExploreFragment";
    private static final String KEY_SEARCH_QUERY = "explore_search_query";
    private static final String KEY_CATEGORY_CODE = "explore_category_code";
    private static final String KEY_FILTER_UNDER_30 = "explore_filter_under_30";
    private static final String KEY_FILTER_EASY = "explore_filter_easy";
    private static final String KEY_FILTER_BUDGET = "explore_filter_budget";
    private static final String KEY_FILTER_HAS_IMAGE = "explore_filter_has_image";

    private EditText etExploreSearch;
    private View btnExploreClear;
    private View btnExploreRefresh;
    private ChipGroup chipGroupPopularSearch;
    private ChipGroup chipGroupExploreCategories;
    private Chip chipExploreCatAll;
    private Chip chipExploreCatBreakfast;
    private Chip chipExploreCatLunch;
    private Chip chipExploreCatDinner;
    private Chip chipExploreCatQuick;
    private Chip chipExploreCatVegan;
    private Chip chipExploreCatSoup;

    private Chip chipExploreFilterUnder30;
    private Chip chipExploreFilterEasy;
    private Chip chipExploreFilterBudget;
    private Chip chipExploreFilterHasImage;

    private TextView tvExploreResultsCount;
    private View layoutExploreLoading;
    private View layoutExploreError;
    private TextView tvExploreErrorMessage;
    private MaterialButton btnExploreRetry;
    private View layoutExploreDbEmpty;
    private MaterialButton btnExploreDbEmptyReload;
    private RecyclerView rvExploreRecipes;
    private View includeExploreEmpty;
    private MaterialButton btnExploreEmptyClear;
    private MaterialButton btnExploreEmptySuggest;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;
    private ExploreRecipeAdapter exploreAdapter;

    private final ArrayList<Recipe> allPublishedRecipes = new ArrayList<>();
    private final ArrayList<Recipe> filteredRecipes = new ArrayList<>();
    private boolean hasLoadedOnce = false;
    private boolean suppressFilterListener = false;
    private String pendingExternalQuery = null;
    private String pendingExternalCategoryCode = null;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_explore, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        recipeDAO = new RecipeDAO(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());
        sessionHelper = new SessionHelper(requireContext());
        bindViews(view);
        setupRecyclerView();
        restoreState(savedInstanceState);
        applyPendingExternalArgsIfNeeded();
        setupListeners();
        loadPublishedRecipes();
        ensureFavoriteIdsLoaded();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null) {
            syncAdapterFavoritesFromCache();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            syncAdapterFavoritesFromCache();
        }
    }

    private void bindViews(@NonNull View view) {
        etExploreSearch = view.findViewById(R.id.etExploreSearch);
        btnExploreClear = view.findViewById(R.id.btnExploreClear);
        btnExploreRefresh = view.findViewById(R.id.btnExploreRefresh);

        chipGroupPopularSearch = view.findViewById(R.id.chipGroupPopularSearch);
        chipGroupExploreCategories = view.findViewById(R.id.chipGroupExploreCategories);
        chipExploreCatAll = view.findViewById(R.id.chipExploreCatAll);
        chipExploreCatBreakfast = view.findViewById(R.id.chipExploreCatBreakfast);
        chipExploreCatLunch = view.findViewById(R.id.chipExploreCatLunch);
        chipExploreCatDinner = view.findViewById(R.id.chipExploreCatDinner);
        chipExploreCatQuick = view.findViewById(R.id.chipExploreCatQuick);
        chipExploreCatVegan = view.findViewById(R.id.chipExploreCatVegan);
        chipExploreCatSoup = view.findViewById(R.id.chipExploreCatSoup);

        chipExploreFilterUnder30 = view.findViewById(R.id.chipExploreFilterUnder30);
        chipExploreFilterEasy = view.findViewById(R.id.chipExploreFilterEasy);
        chipExploreFilterBudget = view.findViewById(R.id.chipExploreFilterBudget);
        chipExploreFilterHasImage = view.findViewById(R.id.chipExploreFilterHasImage);

        tvExploreResultsCount = view.findViewById(R.id.tvExploreResultsCount);
        layoutExploreLoading = view.findViewById(R.id.layoutExploreLoading);
        layoutExploreError = view.findViewById(R.id.layoutExploreError);
        tvExploreErrorMessage = view.findViewById(R.id.tvExploreErrorMessage);
        btnExploreRetry = view.findViewById(R.id.btnExploreRetry);
        layoutExploreDbEmpty = view.findViewById(R.id.layoutExploreDbEmpty);
        btnExploreDbEmptyReload = view.findViewById(R.id.btnExploreDbEmptyReload);
        rvExploreRecipes = view.findViewById(R.id.rvExploreRecipes);
        includeExploreEmpty = view.findViewById(R.id.includeExploreEmpty);
        btnExploreEmptyClear = view.findViewById(R.id.btnExploreEmptyClear);
        btnExploreEmptySuggest = view.findViewById(R.id.btnExploreEmptySuggest);
    }

    private void setupRecyclerView() {
        exploreAdapter = new ExploreRecipeAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                this::handleFavoriteToggle
        );
        rvExploreRecipes.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvExploreRecipes.setAdapter(exploreAdapter);
        syncAdapterFavoritesFromCache();
    }

    private void restoreState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        suppressFilterListener = true;
        String query = savedInstanceState.getString(KEY_SEARCH_QUERY, "");
        etExploreSearch.setText(query);
        btnExploreClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);

        String categoryCode = savedInstanceState.getString(
                KEY_CATEGORY_CODE, RecipeFilterHelper.CATEGORY_ALL
        );
        selectCategoryChipByCode(categoryCode);

        chipExploreFilterUnder30.setChecked(savedInstanceState.getBoolean(KEY_FILTER_UNDER_30, false));
        chipExploreFilterEasy.setChecked(savedInstanceState.getBoolean(KEY_FILTER_EASY, false));
        chipExploreFilterBudget.setChecked(savedInstanceState.getBoolean(KEY_FILTER_BUDGET, false));
        chipExploreFilterHasImage.setChecked(savedInstanceState.getBoolean(KEY_FILTER_HAS_IMAGE, false));
        suppressFilterListener = false;
    }

    private void setupListeners() {
        etExploreSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String current = s != null ? s.toString() : "";
                btnExploreClear.setVisibility(current.trim().isEmpty() ? View.GONE : View.VISIBLE);
                if (!suppressFilterListener && hasLoadedOnce) {
                    applyFiltersAndRender();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        etExploreSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (hasLoadedOnce) {
                    applyFiltersAndRender();
                }
                return true;
            }
            return false;
        });

        btnExploreClear.setOnClickListener(v -> {
            etExploreSearch.setText("");
            etExploreSearch.requestFocus();
        });

        btnExploreRefresh.setOnClickListener(v -> loadPublishedRecipes());
        btnExploreRetry.setOnClickListener(v -> loadPublishedRecipes());
        btnExploreDbEmptyReload.setOnClickListener(v -> loadPublishedRecipes());

        for (int i = 0; i < chipGroupPopularSearch.getChildCount(); i++) {
            View child = chipGroupPopularSearch.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                chip.setOnClickListener(v -> {
                    CharSequence text = chip.getText();
                    if (text != null) {
                        etExploreSearch.setText(text.toString());
                        etExploreSearch.setSelection(etExploreSearch.getText().length());
                    }
                });
            }
        }

        chipGroupExploreCategories.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!suppressFilterListener && hasLoadedOnce) {
                applyFiltersAndRender();
            }
        });

        View.OnClickListener filterClickListener = v -> {
            if (!suppressFilterListener && hasLoadedOnce) {
                applyFiltersAndRender();
            }
        };
        chipExploreFilterUnder30.setOnClickListener(filterClickListener);
        chipExploreFilterEasy.setOnClickListener(filterClickListener);
        chipExploreFilterBudget.setOnClickListener(filterClickListener);
        chipExploreFilterHasImage.setOnClickListener(filterClickListener);

        if (btnExploreEmptyClear != null) {
            btnExploreEmptyClear.setOnClickListener(v -> resetAllFilters());
        }

        if (btnExploreEmptySuggest != null) {
            btnExploreEmptySuggest.setOnClickListener(v -> {
                if (getParentFragmentManager().findFragmentByTag(WhatToCookBottomSheet.TAG) == null) {
                    WhatToCookBottomSheet.newInstance()
                            .show(getParentFragmentManager(), WhatToCookBottomSheet.TAG);
                }
            });
        }
    }

    /**
     * Cho phép các màn hình khác (ví dụ Home) mở Explore với từ khóa hoặc danh mục định sẵn.
     */
    public void applyExternalSearchOrCategory(@Nullable String query, @Nullable String categoryCode) {
        if (getView() == null) {
            pendingExternalQuery = query;
            pendingExternalCategoryCode = categoryCode;
            return;
        }
        suppressFilterListener = true;
        if (query != null) {
            etExploreSearch.setText(query);
            btnExploreClear.setVisibility(query.trim().isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (categoryCode != null) {
            selectCategoryChipByCode(categoryCode);
        }
        suppressFilterListener = false;
        pendingExternalQuery = null;
        pendingExternalCategoryCode = null;
        if (hasLoadedOnce) {
            applyFiltersAndRender();
        }
    }

    private void applyPendingExternalArgsIfNeeded() {
        if (pendingExternalQuery != null || pendingExternalCategoryCode != null) {
            applyExternalSearchOrCategory(pendingExternalQuery, pendingExternalCategoryCode);
        }
    }

    private void resetAllFilters() {
        suppressFilterListener = true;
        etExploreSearch.setText("");
        btnExploreClear.setVisibility(View.GONE);
        chipExploreCatAll.setChecked(true);
        chipExploreFilterUnder30.setChecked(false);
        chipExploreFilterEasy.setChecked(false);
        chipExploreFilterBudget.setChecked(false);
        chipExploreFilterHasImage.setChecked(false);
        suppressFilterListener = false;

        if (hasLoadedOnce) {
            applyFiltersAndRender();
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
                hasLoadedOnce = true;
                allPublishedRecipes.clear();
                if (recipes != null) {
                    allPublishedRecipes.addAll(recipes);
                }
                if (allPublishedRecipes.isEmpty()) {
                    showDbEmptyState();
                    return;
                }
                applyFiltersAndRender();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null) {
                    return;
                }
                showErrorState(errorMessage);
            }
        });
    }

    private void applyFiltersAndRender() {
        if (allPublishedRecipes.isEmpty()) {
            showDbEmptyState();
            return;
        }

        String query = etExploreSearch.getText() != null
                ? etExploreSearch.getText().toString()
                : "";
        String categoryCode = getSelectedCategoryCode();

        ArrayList<Recipe> results = RecipeFilterHelper.filterExploreRecipes(
                allPublishedRecipes,
                query,
                categoryCode,
                chipExploreFilterUnder30.isChecked(),
                chipExploreFilterEasy.isChecked(),
                chipExploreFilterBudget.isChecked(),
                chipExploreFilterHasImage.isChecked()
        );

        filteredRecipes.clear();
        filteredRecipes.addAll(results);
        exploreAdapter.updateData(filteredRecipes);

        tvExploreResultsCount.setText(filteredRecipes.size() + " / " + allPublishedRecipes.size() + " món");
        layoutExploreLoading.setVisibility(View.GONE);
        layoutExploreError.setVisibility(View.GONE);
        layoutExploreDbEmpty.setVisibility(View.GONE);

        if (filteredRecipes.isEmpty()) {
            rvExploreRecipes.setVisibility(View.GONE);
            includeExploreEmpty.setVisibility(View.VISIBLE);
        } else {
            includeExploreEmpty.setVisibility(View.GONE);
            rvExploreRecipes.setVisibility(View.VISIBLE);
        }
    }

    private String getSelectedCategoryCode() {
        int checkedId = chipGroupExploreCategories.getCheckedChipId();
        if (checkedId == R.id.chipExploreCatBreakfast) {
            return RecipeFilterHelper.CATEGORY_BREAKFAST;
        }
        if (checkedId == R.id.chipExploreCatLunch) {
            return RecipeFilterHelper.CATEGORY_LUNCH;
        }
        if (checkedId == R.id.chipExploreCatDinner) {
            return RecipeFilterHelper.CATEGORY_DINNER;
        }
        if (checkedId == R.id.chipExploreCatQuick) {
            return RecipeFilterHelper.CATEGORY_QUICK;
        }
        if (checkedId == R.id.chipExploreCatVegan) {
            return RecipeFilterHelper.CATEGORY_VEGAN;
        }
        if (checkedId == R.id.chipExploreCatSoup) {
            return RecipeFilterHelper.CATEGORY_SOUP;
        }
        return RecipeFilterHelper.CATEGORY_ALL;
    }

    private void selectCategoryChipByCode(String categoryCode) {
        if (RecipeFilterHelper.CATEGORY_BREAKFAST.equals(categoryCode)) {
            chipExploreCatBreakfast.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_LUNCH.equals(categoryCode)) {
            chipExploreCatLunch.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_DINNER.equals(categoryCode)) {
            chipExploreCatDinner.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_QUICK.equals(categoryCode)) {
            chipExploreCatQuick.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_VEGAN.equals(categoryCode)) {
            chipExploreCatVegan.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_SOUP.equals(categoryCode)) {
            chipExploreCatSoup.setChecked(true);
        } else {
            chipExploreCatAll.setChecked(true);
        }
    }

    private void showLoadingState() {
        layoutExploreLoading.setVisibility(View.VISIBLE);
        layoutExploreError.setVisibility(View.GONE);
        layoutExploreDbEmpty.setVisibility(View.GONE);
        includeExploreEmpty.setVisibility(View.GONE);
        rvExploreRecipes.setVisibility(View.GONE);
        tvExploreResultsCount.setText(R.string.explore_results_count);
    }

    private void showDbEmptyState() {
        layoutExploreLoading.setVisibility(View.GONE);
        layoutExploreError.setVisibility(View.GONE);
        layoutExploreDbEmpty.setVisibility(View.VISIBLE);
        includeExploreEmpty.setVisibility(View.GONE);
        rvExploreRecipes.setVisibility(View.GONE);
        tvExploreResultsCount.setText("0 món");
    }

    private void showErrorState(String message) {
        layoutExploreLoading.setVisibility(View.GONE);
        layoutExploreError.setVisibility(View.VISIBLE);
        layoutExploreDbEmpty.setVisibility(View.GONE);
        includeExploreEmpty.setVisibility(View.GONE);
        rvExploreRecipes.setVisibility(View.GONE);
        tvExploreErrorMessage.setText(message);
        tvExploreResultsCount.setText("Lỗi tải dữ liệu");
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
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (etExploreSearch != null && etExploreSearch.getText() != null) {
            outState.putString(KEY_SEARCH_QUERY, etExploreSearch.getText().toString());
        }
        if (chipGroupExploreCategories != null) {
            outState.putString(KEY_CATEGORY_CODE, getSelectedCategoryCode());
        }
        if (chipExploreFilterUnder30 != null) {
            outState.putBoolean(KEY_FILTER_UNDER_30, chipExploreFilterUnder30.isChecked());
            outState.putBoolean(KEY_FILTER_EASY, chipExploreFilterEasy.isChecked());
            outState.putBoolean(KEY_FILTER_BUDGET, chipExploreFilterBudget.isChecked());
            outState.putBoolean(KEY_FILTER_HAS_IMAGE, chipExploreFilterHasImage.isChecked());
        }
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
                // Giữ danh sách khám phá hoạt động ngay cả khi tải danh sách tim tạm lỗi.
            }
        });
    }

    private void syncAdapterFavoritesFromCache() {
        if (exploreAdapter == null || sessionHelper == null) {
            return;
        }
        exploreAdapter.setFavoriteRecipeIds(
                FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration())
        );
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
}

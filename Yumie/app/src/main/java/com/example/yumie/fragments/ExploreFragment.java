package com.example.yumie.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.yumie.R;
import com.example.yumie.activities.FilterActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.activities.SearchActivity;
import com.example.yumie.adapters.ExploreSearchAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Khám phá (ExploreFragment) hiển thị toàn bộ kho công thức công khai
 * (Wiki + công thức Public hợp lệ của người dùng) bằng ListView + phân trang 10 món/lần.
 * Thanh tìm kiếm chỉ điều hướng sang SearchActivity; News Feed cộng đồng đã tách sang CommunityFragment.
 */
public class ExploreFragment extends Fragment {

    private static final String REQUEST_SEARCH_TAG = "ExploreFragment_Recipes";
    private static final String REQUEST_FAV_TAG = "ExploreFragment_Fav";
    private static final int PAGE_SIZE = 10;

    private static final String KEY_FILTER_BUNDLE = "explore_filter_bundle";

    private View layoutExploreSearch;
    private MaterialButton btnExploreFilters;
    private Chip chipExploreFilterUnder30;
    private Chip chipExploreFilterEasy;
    private Chip chipExploreFilterBudget;

    private TextView tvExploreModeHeader;
    private TextView tvExploreBannerNotice;

    private SwipeRefreshLayout swipeExploreRefresh;
    private ListView lvExploreRecipes;
    private View layoutExploreLoading;
    private View layoutExploreError;
    private TextView tvExploreErrorMessage;
    private MaterialButton btnExploreRetry;
    private View layoutExploreSearchEmptyContainer;
    private MaterialButton btnExploreEmptyClear;
    private MaterialButton btnExploreEmptySuggest;

    private View listFooterView;
    private View listFooterLoading;
    private View listFooterError;
    private MaterialButton btnListFooterRetry;
    private TextView tvListFooterEnd;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;

    private ExploreSearchAdapter recipesAdapter;
    private final ArrayList<Recipe> recipeItems = new ArrayList<>();
    private RecipeFilterHelper.FilterState currentFilter = new RecipeFilterHelper.FilterState();
    private RecipeFilterHelper.FilterState pendingExternalFilter = null;

    private int currentOffset = 0;
    private boolean hasMore = true;
    private boolean loadingInitial = false;
    private boolean loadingMore = false;
    private boolean loadMoreError = false;
    private long activeGeneration = 0L;
    private boolean suppressChipListeners = false;

    private final ActivityResultLauncher<Intent> filterActivityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    RecipeFilterHelper.FilterState updated = RecipeFilterHelper.FilterState.fromIntent(result.getData());
                    updated.query = "";
                    applyFilterAndReload(updated);
                }
            }
    );

    private final ActivityResultLauncher<Intent> recipeDetailLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && isAdded() && getView() != null) {
                    loadFirstPage();
                }
            }
    );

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
        setupAdapterAndFooter();
        restoreState(savedInstanceState);
        setupListeners();
        ensureFavoriteIdsLoaded();

        if (pendingExternalFilter != null) {
            RecipeFilterHelper.FilterState toApply = pendingExternalFilter;
            pendingExternalFilter = null;
            applyFilterAndReload(toApply);
        } else {
            syncHeaderAndFilterControls();
            loadFirstPage();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            ensureFavoriteIdsLoaded();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            ensureFavoriteIdsLoaded();
            if (recipeItems.isEmpty() && !loadingInitial) {
                loadFirstPage();
            }
        }
    }

    public void applyExternalFilterState(RecipeFilterHelper.FilterState state) {
        RecipeFilterHelper.FilterState safe = state != null ? state.copy() : new RecipeFilterHelper.FilterState();
        safe.query = "";
        if (getView() == null || !isAdded()) {
            pendingExternalFilter = safe;
            return;
        }
        applyFilterAndReload(safe);
    }

    private void bindViews(@NonNull View view) {
        layoutExploreSearch = view.findViewById(R.id.layoutExploreSearch);
        btnExploreFilters = view.findViewById(R.id.btnExploreFilters);
        chipExploreFilterUnder30 = view.findViewById(R.id.chipExploreFilterUnder30);
        chipExploreFilterEasy = view.findViewById(R.id.chipExploreFilterEasy);
        chipExploreFilterBudget = view.findViewById(R.id.chipExploreFilterBudget);

        tvExploreModeHeader = view.findViewById(R.id.tvExploreModeHeader);
        tvExploreBannerNotice = view.findViewById(R.id.tvExploreBannerNotice);

        swipeExploreRefresh = view.findViewById(R.id.swipeExploreRefresh);
        lvExploreRecipes = view.findViewById(R.id.lvExploreRecipes);
        layoutExploreLoading = view.findViewById(R.id.layoutExploreLoading);
        layoutExploreError = view.findViewById(R.id.layoutExploreError);
        tvExploreErrorMessage = view.findViewById(R.id.tvExploreErrorMessage);
        btnExploreRetry = view.findViewById(R.id.btnExploreRetry);
        layoutExploreSearchEmptyContainer = view.findViewById(R.id.layoutExploreSearchEmptyContainer);
        btnExploreEmptyClear = view.findViewById(R.id.btnExploreEmptyClear);
        btnExploreEmptySuggest = view.findViewById(R.id.btnExploreEmptySuggest);
    }

    private void setupAdapterAndFooter() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        listFooterView = inflater.inflate(R.layout.layout_explore_list_footer, lvExploreRecipes, false);
        listFooterLoading = listFooterView.findViewById(R.id.layoutFooterLoading);
        listFooterError = listFooterView.findViewById(R.id.layoutFooterError);
        btnListFooterRetry = listFooterView.findViewById(R.id.btnFooterRetry);
        tvListFooterEnd = listFooterView.findViewById(R.id.tvFooterEnd);
        lvExploreRecipes.addFooterView(listFooterView, null, false);

        recipesAdapter = new ExploreSearchAdapter(requireContext(), new ExploreSearchAdapter.OnSearchRecipeListener() {
            @Override
            public void onRecipeClick(Recipe recipe) {
                openRecipeDetail(recipe);
            }

            @Override
            public void onFavoriteClick(Recipe recipe) {
                handleFavoriteToggle(recipe);
            }
        });
        lvExploreRecipes.setAdapter(recipesAdapter);
    }

    private void restoreState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        Bundle fb = savedInstanceState.getBundle(KEY_FILTER_BUNDLE);
        if (fb != null) {
            currentFilter = RecipeFilterHelper.FilterState.fromBundle(fb);
            currentFilter.query = "";
        }
    }

    private void setupListeners() {
        if (layoutExploreSearch != null) {
            layoutExploreSearch.setOnClickListener(v -> {
                if (isAdded()) {
                    startActivity(new Intent(requireContext(), SearchActivity.class));
                }
            });
        }

        swipeExploreRefresh.setColorSchemeResources(R.color.yumie_primary);
        swipeExploreRefresh.setOnChildScrollUpCallback((parent, child) ->
                lvExploreRecipes.getVisibility() == View.VISIBLE && lvExploreRecipes.canScrollVertically(-1)
        );
        swipeExploreRefresh.setOnRefreshListener(this::loadFirstPage);

        btnExploreFilters.setOnClickListener(v -> {
            RecipeFilterHelper.FilterState toEdit = currentFilter.copy();
            toEdit.query = "";
            Intent intent = toEdit.writeToIntent(new Intent(requireContext(), FilterActivity.class));
            filterActivityLauncher.launch(intent);
        });

        chipExploreFilterUnder30.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressChipListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.timeFilter = isChecked ? RecipeFilterHelper.TIME_UNDER_30
                    : (RecipeFilterHelper.TIME_UNDER_30.equals(next.timeFilter) ? RecipeFilterHelper.TIME_ALL : next.timeFilter);
            applyFilterAndReload(next);
        });

        chipExploreFilterEasy.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressChipListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.difficulty = isChecked ? "de"
                    : ("de".equals(next.difficulty) ? "" : next.difficulty);
            applyFilterAndReload(next);
        });

        chipExploreFilterBudget.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressChipListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.costLevel = isChecked ? "thap"
                    : ("thap".equals(next.costLevel) ? "" : next.costLevel);
            applyFilterAndReload(next);
        });

        btnExploreRetry.setOnClickListener(v -> loadFirstPage());
        btnListFooterRetry.setOnClickListener(v -> loadNextPage());

        if (btnExploreEmptyClear != null) {
            btnExploreEmptyClear.setOnClickListener(v -> applyFilterAndReload(new RecipeFilterHelper.FilterState()));
        }
        if (btnExploreEmptySuggest != null) {
            btnExploreEmptySuggest.setOnClickListener(v -> {
                if (!isAdded()) {
                    return;
                }
                startActivity(new Intent(requireContext(), com.example.yumie.activities.RecipeWheelActivity.class));
            });
        }

        lvExploreRecipes.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {
                if (loadingInitial || loadingMore || !hasMore || loadMoreError || totalCount <= 0) {
                    return;
                }
                if (firstVisible + visibleCount >= totalCount - 2) {
                    loadNextPage();
                }
            }
        });
    }

    private void applyFilterAndReload(RecipeFilterHelper.FilterState state) {
        currentFilter = state != null ? state.copy() : new RecipeFilterHelper.FilterState();
        currentFilter.query = "";
        syncHeaderAndFilterControls();
        loadFirstPage();
    }

    private void syncHeaderAndFilterControls() {
        suppressChipListeners = true;
        int activeCount = currentFilter.countActiveFilters();
        if (activeCount > 0) {
            btnExploreFilters.setText(getString(R.string.explore_filter_btn) + " (" + activeCount + ")");
        } else {
            btnExploreFilters.setText(R.string.explore_filter_btn);
        }
        chipExploreFilterUnder30.setChecked(RecipeFilterHelper.TIME_UNDER_30.equals(currentFilter.timeFilter));
        chipExploreFilterEasy.setChecked("de".equals(currentFilter.difficulty));
        chipExploreFilterBudget.setChecked("thap".equals(currentFilter.costLevel));
        suppressChipListeners = false;

        if (!currentFilter.hasActiveFilters()) {
            tvExploreModeHeader.setText(R.string.explore_all_recipes_header);
        } else if (!RecipeFilterHelper.CATEGORY_ALL.equals(currentFilter.category) && activeCount == 1) {
            tvExploreModeHeader.setText(getString(
                    R.string.search_category_results_format,
                    RecipeDisplayHelper.getCategoryLabel(currentFilter.category)
            ));
        } else {
            tvExploreModeHeader.setText(R.string.explore_filtered_header);
        }
    }

    private void loadFirstPage() {
        recipeDAO.cancelRequests(REQUEST_SEARCH_TAG);
        final long gen = ++activeGeneration;
        final RecipeFilterHelper.FilterState snapshot = currentFilter.copy();

        currentOffset = 0;
        hasMore = true;
        loadingInitial = true;
        loadingMore = false;
        loadMoreError = false;
        tvExploreBannerNotice.setVisibility(View.GONE);
        if (recipeItems.isEmpty()) {
            showInitialLoading();
        }

        recipeDAO.searchPublicRecipes(snapshot, 0, PAGE_SIZE, REQUEST_SEARCH_TAG,
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingInitial = false;
                        swipeExploreRefresh.setRefreshing(false);
                        recipeItems.clear();
                        int added = RecipeDAO.appendUniqueById(recipeItems, result.recipes);
                        currentOffset = result.recipes.size();
                        hasMore = result.hasMore && added > 0;
                        recipesAdapter.replaceData(recipeItems);

                        if (result.fallbackNotice != null && !result.fallbackNotice.isEmpty()) {
                            tvExploreBannerNotice.setText(result.fallbackNotice);
                            tvExploreBannerNotice.setVisibility(View.VISIBLE);
                        } else {
                            tvExploreBannerNotice.setVisibility(View.GONE);
                        }
                        renderContentState();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingInitial = false;
                        swipeExploreRefresh.setRefreshing(false);
                        if (recipeItems.isEmpty()) {
                            showPage1Error(errorMessage);
                        }
                    }
                });
    }

    private void loadNextPage() {
        if (loadingInitial || loadingMore || !hasMore) {
            return;
        }
        final long gen = activeGeneration;
        final RecipeFilterHelper.FilterState snapshot = currentFilter.copy();
        loadingMore = true;
        loadMoreError = false;
        updateFooterState(true, false, false);

        recipeDAO.searchPublicRecipes(snapshot, currentOffset, PAGE_SIZE, REQUEST_SEARCH_TAG,
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingMore = false;
                        int added = RecipeDAO.appendUniqueById(recipeItems, result.recipes);
                        currentOffset += result.recipes.size();
                        hasMore = result.hasMore && added > 0;
                        recipesAdapter.replaceData(recipeItems);
                        updateFooterState(false, false, !hasMore && !recipeItems.isEmpty());
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingMore = false;
                        loadMoreError = true;
                        updateFooterState(false, true, false);
                    }
                });
    }

    private void renderContentState() {
        layoutExploreLoading.setVisibility(View.GONE);
        layoutExploreError.setVisibility(View.GONE);

        if (recipeItems.isEmpty()) {
            lvExploreRecipes.setVisibility(View.GONE);
            layoutExploreSearchEmptyContainer.setVisibility(View.VISIBLE);
        } else {
            layoutExploreSearchEmptyContainer.setVisibility(View.GONE);
            lvExploreRecipes.setVisibility(View.VISIBLE);
            updateFooterState(loadingMore, loadMoreError, !hasMore);
        }
    }

    private void showInitialLoading() {
        layoutExploreLoading.setVisibility(View.VISIBLE);
        layoutExploreError.setVisibility(View.GONE);
        layoutExploreSearchEmptyContainer.setVisibility(View.GONE);
        lvExploreRecipes.setVisibility(View.GONE);
    }

    private void showPage1Error(String message) {
        layoutExploreLoading.setVisibility(View.GONE);
        layoutExploreError.setVisibility(View.VISIBLE);
        layoutExploreSearchEmptyContainer.setVisibility(View.GONE);
        lvExploreRecipes.setVisibility(View.GONE);
        tvExploreErrorMessage.setText(message);
    }

    private void updateFooterState(boolean loading, boolean error, boolean reachedEnd) {
        listFooterLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        listFooterError.setVisibility(error ? View.VISIBLE : View.GONE);
        tvListFooterEnd.setVisibility(!loading && !error && reachedEnd ? View.VISIBLE : View.GONE);
    }

    private void ensureFavoriteIdsLoaded() {
        if (!isAdded() || sessionHelper == null || favoriteDAO == null) {
            return;
        }
        long gen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(gen)) {
            syncAdapterFavoritesFromCache();
            return;
        }
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_FAV_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(Set<String> favoriteIds) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                syncAdapterFavoritesFromCache();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToLogin(errorMessage, true);
                }
            }

            @Override
            public void onError(String errorMessage) {
            }
        });
    }

    private void syncAdapterFavoritesFromCache() {
        if (sessionHelper == null || recipesAdapter == null) {
            return;
        }
        Set<String> snapshot = FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration());
        recipesAdapter.setFavoriteIds(snapshot);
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
                REQUEST_FAV_TAG,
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

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null || !isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), RecipeDetailActivity.class);
        Bundle bundle = new Bundle();
        bundle.putString(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        intent.putExtras(bundle);
        recipeDetailLauncher.launch(intent);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        Bundle fb = new Bundle();
        fb.putString(RecipeFilterHelper.EXTRA_QUERY, currentFilter.query);
        fb.putString(RecipeFilterHelper.EXTRA_CATEGORY, currentFilter.category);
        fb.putString(RecipeFilterHelper.EXTRA_TIME, currentFilter.timeFilter);
        fb.putString(RecipeFilterHelper.EXTRA_DIFFICULTY, currentFilter.difficulty);
        fb.putString(RecipeFilterHelper.EXTRA_COST, currentFilter.costLevel);
        fb.putString(RecipeFilterHelper.EXTRA_INGREDIENT_GROUP, currentFilter.ingredientGroup);
        fb.putBoolean(RecipeFilterHelper.EXTRA_IS_SOUP_ONLY, currentFilter.isSoupOnly);
        outState.putBundle(KEY_FILTER_BUNDLE, fb);
    }

    @Override
    public void onDestroyView() {
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_SEARCH_TAG);
        }
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_FAV_TAG);
        }
        super.onDestroyView();
    }
}

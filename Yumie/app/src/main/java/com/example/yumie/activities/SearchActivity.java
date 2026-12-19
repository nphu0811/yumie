package com.example.yumie.activities;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.yumie.R;
import com.example.yumie.adapters.CategoryGridAdapter;
import com.example.yumie.adapters.ExploreSearchAdapter;
import com.example.yumie.adapters.SearchHistoryAdapter;
import com.example.yumie.adapters.SearchSuggestionAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.activities.RecipeWheelActivity;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.ListViewHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SearchHistoryHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Tìm kiếm độc lập (SearchActivity):
 * - DEFAULT: Lịch sử tìm kiếm theo tài khoản (tối đa 10) + GridView 2 cột đủ 8 danh mục DB (không có hàng bộ lọc).
 * - SUGGESTIONS: Gợi ý động từ dữ liệu thật với debounce 350ms, hủy response cũ nếu từ khóa đổi.
 * - RESULTS: Kết quả phân trang 10 món qua search_public_recipes + Bộ lọc + Quick Filter chips.
 */
public class SearchActivity extends AppCompatActivity {

    public enum SearchMode {
        DEFAULT,
        SUGGESTIONS,
        RESULTS
    }

    private static final String REQUEST_SUGG_TAG = "SearchActivity_Suggestions";
    private static final String REQUEST_SEARCH_TAG = "SearchActivity_Search";
    private static final String REQUEST_FAV_TAG = "SearchActivity_Fav";
    private static final int PAGE_SIZE = 10;
    private static final int SUGGESTION_LIMIT = 8;
    private static final long DEBOUNCE_DELAY_MS = 350L;

    private static final String KEY_MODE = "search_activity_mode";
    private static final String KEY_FILTER_BUNDLE = "search_activity_filter_bundle";

    private View btnSearchBack;
    private EditText etSearchQuery;
    private View btnSearchClear;

    private View layoutSearchFilterRow;
    private MaterialButton btnSearchFilters;
    private Chip chipSearchFilterUnder30;
    private Chip chipSearchFilterEasy;
    private Chip chipSearchFilterBudget;

    private View scrollSearchDefault;
    private View layoutSearchHistorySection;
    private View btnSearchHistoryClearAll;
    private ListView lvSearchHistory;
    private GridView gvSearchCategories;

    private View layoutSearchSuggestionsContainer;
    private ProgressBar pbSearchSuggestions;
    private TextView tvSearchSuggestionsEmpty;
    private ListView lvSearchSuggestions;

    private View layoutSearchModeBanner;
    private TextView tvSearchModeHeader;
    private TextView tvSearchBannerNotice;
    private SwipeRefreshLayout swipeSearchResults;
    private ListView lvSearchResults;
    private View layoutSearchLoading;
    private View layoutSearchError;
    private TextView tvSearchErrorMessage;
    private MaterialButton btnSearchRetry;
    private View layoutSearchEmptyContainer;
    private MaterialButton btnSearchEmptyClear;
    private MaterialButton btnSearchEmptySuggest;

    private View footerView;
    private View footerLoading;
    private View footerError;
    private MaterialButton btnFooterRetry;
    private TextView tvFooterEnd;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;
    private SearchHistoryHelper searchHistoryHelper;

    private SearchHistoryAdapter historyAdapter;
    private CategoryGridAdapter categoryAdapter;
    private SearchSuggestionAdapter suggestionAdapter;
    private ExploreSearchAdapter searchAdapter;

    private final ArrayList<Recipe> searchItems = new ArrayList<>();
    private SearchMode currentMode = SearchMode.DEFAULT;
    private RecipeFilterHelper.FilterState currentFilter = new RecipeFilterHelper.FilterState();

    private int searchOffset = 0;
    private boolean searchHasMore = true;
    private boolean searchLoadingInitial = false;
    private boolean searchLoadingMore = false;
    private boolean searchLoadMoreError = false;
    private long activeSearchGeneration = 0L;

    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSuggestionRunnable = null;
    private long activeSuggestionGeneration = 0L;
    private boolean suppressUiListeners = false;

    private final ActivityResultLauncher<Intent> filterActivityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    RecipeFilterHelper.FilterState updated = RecipeFilterHelper.FilterState.fromIntent(result.getData());
                    if (etSearchQuery != null && etSearchQuery.getText() != null) {
                        updated.query = etSearchQuery.getText().toString().trim();
                    }
                    applyFilterAndLoadResults(updated);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }

        setContentView(R.layout.activity_search);
        recipeDAO = new RecipeDAO(this);
        favoriteDAO = new FavoriteDAO(this);
        searchHistoryHelper = new SearchHistoryHelper(this);

        bindViews();
        setupAdaptersAndFooters();
        restoreState(savedInstanceState);
        setupListeners();
        ensureFavoriteIdsLoaded();
        refreshHistorySection();

        if (currentMode == SearchMode.RESULTS && currentFilter.isSearchOrFilterActive()) {
            applyFilterAndLoadResults(currentFilter);
        } else {
            enterDefaultState();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        ensureFavoriteIdsLoaded();
        if (currentMode == SearchMode.DEFAULT) {
            refreshHistorySection();
        }
    }

    private void bindViews() {
        btnSearchBack = findViewById(R.id.btnSearchBack);
        etSearchQuery = findViewById(R.id.etSearchQuery);
        btnSearchClear = findViewById(R.id.btnSearchClear);

        layoutSearchFilterRow = findViewById(R.id.layoutSearchFilterRow);
        btnSearchFilters = findViewById(R.id.btnSearchFilters);
        chipSearchFilterUnder30 = findViewById(R.id.chipSearchFilterUnder30);
        chipSearchFilterEasy = findViewById(R.id.chipSearchFilterEasy);
        chipSearchFilterBudget = findViewById(R.id.chipSearchFilterBudget);

        scrollSearchDefault = findViewById(R.id.scrollSearchDefault);
        layoutSearchHistorySection = findViewById(R.id.layoutSearchHistorySection);
        btnSearchHistoryClearAll = findViewById(R.id.btnSearchHistoryClearAll);
        lvSearchHistory = findViewById(R.id.lvSearchHistory);
        gvSearchCategories = findViewById(R.id.gvSearchCategories);

        layoutSearchSuggestionsContainer = findViewById(R.id.layoutSearchSuggestionsContainer);
        pbSearchSuggestions = findViewById(R.id.pbSearchSuggestions);
        tvSearchSuggestionsEmpty = findViewById(R.id.tvSearchSuggestionsEmpty);
        lvSearchSuggestions = findViewById(R.id.lvSearchSuggestions);

        layoutSearchModeBanner = findViewById(R.id.layoutSearchModeBanner);
        tvSearchModeHeader = findViewById(R.id.tvSearchModeHeader);
        tvSearchBannerNotice = findViewById(R.id.tvSearchBannerNotice);
        swipeSearchResults = findViewById(R.id.swipeSearchResults);
        lvSearchResults = findViewById(R.id.lvSearchResults);
        layoutSearchLoading = findViewById(R.id.layoutSearchLoading);
        layoutSearchError = findViewById(R.id.layoutSearchError);
        tvSearchErrorMessage = findViewById(R.id.tvSearchErrorMessage);
        btnSearchRetry = findViewById(R.id.btnSearchRetry);
        layoutSearchEmptyContainer = findViewById(R.id.layoutSearchEmptyContainer);
        btnSearchEmptyClear = findViewById(R.id.btnExploreEmptyClear);
        btnSearchEmptySuggest = findViewById(R.id.btnExploreEmptySuggest);
    }

    private void setupAdaptersAndFooters() {
        historyAdapter = new SearchHistoryAdapter(this, new SearchHistoryAdapter.OnHistoryActionListener() {
            @Override
            public void onHistorySelected(String keyword) {
                submitTextSearch(keyword);
            }

            @Override
            public void onHistoryDelete(String keyword) {
                searchHistoryHelper.removeQuery(getCurrentAccountId(), keyword);
                refreshHistorySection();
            }
        });
        lvSearchHistory.setAdapter(historyAdapter);

        categoryAdapter = new CategoryGridAdapter(this, item -> {
            if (item == null) {
                return;
            }
            submitCategoryFilter(item.categoryCode);
        });
        gvSearchCategories.setAdapter(categoryAdapter);
        gvSearchCategories.post(() -> ListViewHelper.setMeasuredHeightForGridView(gvSearchCategories, 2));

        suggestionAdapter = new SearchSuggestionAdapter(this, suggestion -> {
            if (suggestion == null || suggestion.text == null) {
                return;
            }
            submitTextSearch(suggestion.text);
        });
        lvSearchSuggestions.setAdapter(suggestionAdapter);

        footerView = getLayoutInflater().inflate(R.layout.layout_explore_list_footer, lvSearchResults, false);
        footerLoading = footerView.findViewById(R.id.layoutFooterLoading);
        footerError = footerView.findViewById(R.id.layoutFooterError);
        btnFooterRetry = footerView.findViewById(R.id.btnFooterRetry);
        tvFooterEnd = footerView.findViewById(R.id.tvFooterEnd);
        lvSearchResults.addFooterView(footerView, null, false);

        searchAdapter = new ExploreSearchAdapter(this, new ExploreSearchAdapter.OnSearchRecipeListener() {
            @Override
            public void onRecipeClick(Recipe recipe) {
                openRecipeDetail(recipe);
            }

            @Override
            public void onFavoriteClick(Recipe recipe) {
                handleFavoriteToggle(recipe);
            }
        });
        lvSearchResults.setAdapter(searchAdapter);
    }

    private void restoreState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        String modeName = savedInstanceState.getString(KEY_MODE, SearchMode.DEFAULT.name());
        try {
            currentMode = SearchMode.valueOf(modeName);
        } catch (IllegalArgumentException ignored) {
            currentMode = SearchMode.DEFAULT;
        }
        Bundle fb = savedInstanceState.getBundle(KEY_FILTER_BUNDLE);
        if (fb != null) {
            currentFilter = RecipeFilterHelper.FilterState.fromBundle(fb);
        }
        suppressUiListeners = true;
        etSearchQuery.setText(currentFilter.query != null ? currentFilter.query : "");
        btnSearchClear.setVisibility(currentFilter.hasQuery() ? View.VISIBLE : View.GONE);
        syncFilterButtonAndQuickChips();
        suppressUiListeners = false;
    }

    private void setupListeners() {
        btnSearchBack.setOnClickListener(v -> handleNavigateBack());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleNavigateBack();
            }
        });

        btnSearchHistoryClearAll.setOnClickListener(v -> {
            searchHistoryHelper.clearHistory(getCurrentAccountId());
            refreshHistorySection();
        });

        swipeSearchResults.setColorSchemeResources(R.color.yumie_primary);
        swipeSearchResults.setOnChildScrollUpCallback((parent, child) ->
                lvSearchResults.getVisibility() == View.VISIBLE && lvSearchResults.canScrollVertically(-1)
        );
        swipeSearchResults.setOnRefreshListener(this::loadSearchFirstPage);

        etSearchQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String text = s != null ? s.toString() : "";
                btnSearchClear.setVisibility(text.trim().isEmpty() ? View.GONE : View.VISIBLE);
                if (suppressUiListeners) {
                    return;
                }
                String trimmed = text.trim();
                if (trimmed.isEmpty()) {
                    cancelPendingSuggestion();
                    currentFilter.query = "";
                    if (currentFilter.hasActiveFilters()) {
                        applyFilterAndLoadResults(currentFilter);
                    } else {
                        enterDefaultState();
                    }
                } else {
                    enterSuggestionState(trimmed);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        etSearchQuery.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                String query = etSearchQuery.getText() != null
                        ? etSearchQuery.getText().toString().trim()
                        : "";
                if (query.isEmpty()) {
                    hideKeyboard();
                    Toast.makeText(this, R.string.home_search_hint, Toast.LENGTH_SHORT).show();
                    return true;
                }
                submitTextSearch(query);
                return true;
            }
            return false;
        });

        btnSearchClear.setOnClickListener(v -> resetSearchToDefaultState());

        btnSearchFilters.setOnClickListener(v -> {
            RecipeFilterHelper.FilterState toEdit = currentFilter.copy();
            if (etSearchQuery.getText() != null) {
                toEdit.query = etSearchQuery.getText().toString().trim();
            }
            Intent intent = toEdit.writeToIntent(new Intent(SearchActivity.this, FilterActivity.class));
            filterActivityLauncher.launch(intent);
        });

        chipSearchFilterUnder30.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressUiListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.timeFilter = isChecked ? RecipeFilterHelper.TIME_UNDER_30
                    : (RecipeFilterHelper.TIME_UNDER_30.equals(next.timeFilter) ? RecipeFilterHelper.TIME_ALL : next.timeFilter);
            applyFilterAndLoadResults(next);
        });

        chipSearchFilterEasy.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressUiListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.difficulty = isChecked ? "de"
                    : ("de".equals(next.difficulty) ? "" : next.difficulty);
            applyFilterAndLoadResults(next);
        });

        chipSearchFilterBudget.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressUiListeners) return;
            RecipeFilterHelper.FilterState next = currentFilter.copy();
            next.costLevel = isChecked ? "thap"
                    : ("thap".equals(next.costLevel) ? "" : next.costLevel);
            applyFilterAndLoadResults(next);
        });

        btnSearchRetry.setOnClickListener(v -> loadSearchFirstPage());
        btnFooterRetry.setOnClickListener(v -> loadSearchNextPage());

        if (btnSearchEmptyClear != null) {
            btnSearchEmptyClear.setOnClickListener(v -> resetSearchToDefaultState());
        }
        if (btnSearchEmptySuggest != null) {
            btnSearchEmptySuggest.setOnClickListener(v ->
                    startActivity(new Intent(SearchActivity.this, RecipeWheelActivity.class))
            );
        }

        lvSearchResults.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {
                if (currentMode != SearchMode.RESULTS || searchLoadingInitial || searchLoadingMore
                        || !searchHasMore || searchLoadMoreError || totalCount <= 0) {
                    return;
                }
                if (firstVisible + visibleCount >= totalCount - 2) {
                    loadSearchNextPage();
                }
            }
        });
    }

    private void handleNavigateBack() {
        if (currentMode == SearchMode.RESULTS || currentMode == SearchMode.SUGGESTIONS) {
            resetSearchToDefaultState();
            return;
        }
        hideKeyboard();
        finish();
    }

    private void enterDefaultState() {
        currentMode = SearchMode.DEFAULT;
        cancelPendingSuggestion();
        cancelActiveSearchRequests();

        // QUAN TRỌNG: trạng thái mặc định KHÔNG hiển thị hàng Bộ lọc hoặc quick filter
        layoutSearchFilterRow.setVisibility(View.GONE);
        layoutSearchSuggestionsContainer.setVisibility(View.GONE);
        layoutSearchModeBanner.setVisibility(View.GONE);
        swipeSearchResults.setVisibility(View.GONE);
        scrollSearchDefault.setVisibility(View.VISIBLE);

        refreshHistorySection();
        gvSearchCategories.post(() -> ListViewHelper.setMeasuredHeightForGridView(gvSearchCategories, 2));
    }

    private void resetSearchToDefaultState() {
        cancelPendingSuggestion();
        cancelActiveSearchRequests();
        hideKeyboard();

        currentFilter = new RecipeFilterHelper.FilterState();
        searchItems.clear();
        searchAdapter.replaceData(searchItems);

        suppressUiListeners = true;
        etSearchQuery.setText("");
        btnSearchClear.setVisibility(View.GONE);
        syncFilterButtonAndQuickChips();
        suppressUiListeners = false;

        enterDefaultState();
    }

    private void enterSuggestionState(String rawQuery) {
        currentMode = SearchMode.SUGGESTIONS;
        cancelPendingSuggestion();
        cancelActiveSearchRequests();

        layoutSearchFilterRow.setVisibility(View.GONE);
        scrollSearchDefault.setVisibility(View.GONE);
        layoutSearchModeBanner.setVisibility(View.GONE);
        swipeSearchResults.setVisibility(View.GONE);
        layoutSearchSuggestionsContainer.setVisibility(View.VISIBLE);

        final long gen = ++activeSuggestionGeneration;
        pbSearchSuggestions.setVisibility(View.VISIBLE);
        tvSearchSuggestionsEmpty.setVisibility(View.GONE);

        pendingSuggestionRunnable = () -> {
            if (isFinishing() || isDestroyed() || currentMode != SearchMode.SUGGESTIONS
                    || gen != activeSuggestionGeneration) {
                return;
            }
            recipeDAO.cancelRequests(REQUEST_SUGG_TAG);
            recipeDAO.getSearchSuggestions(rawQuery, SUGGESTION_LIMIT, REQUEST_SUGG_TAG,
                    new RecipeDAO.SuggestionsCallback() {
                        @Override
                        public void onSuccess(ArrayList<RecipeDAO.SearchSuggestion> suggestions) {
                            if (isFinishing() || isDestroyed() || currentMode != SearchMode.SUGGESTIONS
                                    || gen != activeSuggestionGeneration) {
                                return;
                            }
                            pbSearchSuggestions.setVisibility(View.GONE);
                            suggestionAdapter.updateData(suggestions);
                            tvSearchSuggestionsEmpty.setVisibility(
                                    suggestions == null || suggestions.isEmpty() ? View.VISIBLE : View.GONE
                            );
                        }

                        @Override
                        public void onError(String errorMessage) {
                            if (isFinishing() || isDestroyed() || gen != activeSuggestionGeneration) {
                                return;
                            }
                            pbSearchSuggestions.setVisibility(View.GONE);
                            tvSearchSuggestionsEmpty.setVisibility(View.VISIBLE);
                        }
                    });
        };
        searchHandler.postDelayed(pendingSuggestionRunnable, DEBOUNCE_DELAY_MS);
    }

    private void submitTextSearch(String rawQuery) {
        String clean = SearchHistoryHelper.normalizeQueryInput(rawQuery);
        if (clean.isEmpty()) {
            return;
        }
        cancelPendingSuggestion();
        hideKeyboard();

        // Chỉ lưu lịch sử khi người dùng thực sự thực hiện tìm kiếm
        searchHistoryHelper.addQuery(getCurrentAccountId(), clean);
        refreshHistorySection();

        RecipeFilterHelper.FilterState next = currentFilter.copy();
        next.query = clean;
        applyFilterAndLoadResults(next);
    }

    private void submitCategoryFilter(String categoryCode) {
        cancelPendingSuggestion();
        hideKeyboard();

        RecipeFilterHelper.FilterState next = new RecipeFilterHelper.FilterState();
        next.category = categoryCode != null ? categoryCode : RecipeFilterHelper.CATEGORY_ALL;
        applyFilterAndLoadResults(next);
    }

    private void applyFilterAndLoadResults(RecipeFilterHelper.FilterState state) {
        currentFilter = state != null ? state.copy() : new RecipeFilterHelper.FilterState();
        suppressUiListeners = true;
        etSearchQuery.setText(currentFilter.query != null ? currentFilter.query : "");
        if (currentFilter.hasQuery()) {
            etSearchQuery.setSelection(currentFilter.query.length());
        }
        btnSearchClear.setVisibility(currentFilter.hasQuery() ? View.VISIBLE : View.GONE);
        syncFilterButtonAndQuickChips();
        suppressUiListeners = false;

        if (!currentFilter.isSearchOrFilterActive()) {
            enterDefaultState();
            return;
        }

        currentMode = SearchMode.RESULTS;
        scrollSearchDefault.setVisibility(View.GONE);
        layoutSearchSuggestionsContainer.setVisibility(View.GONE);
        layoutSearchFilterRow.setVisibility(View.VISIBLE);
        layoutSearchModeBanner.setVisibility(View.VISIBLE);
        swipeSearchResults.setVisibility(View.VISIBLE);

        if (!currentFilter.hasQuery()
                && !RecipeFilterHelper.CATEGORY_ALL.equals(currentFilter.category)) {
            tvSearchModeHeader.setText(getString(
                    R.string.search_category_results_format,
                    RecipeDisplayHelper.getCategoryLabel(currentFilter.category)
            ));
        } else {
            tvSearchModeHeader.setText(R.string.explore_search_results_header);
        }

        loadSearchFirstPage();
    }

    private void loadSearchFirstPage() {
        cancelActiveSearchRequests();
        final long gen = ++activeSearchGeneration;
        final RecipeFilterHelper.FilterState snapshot = currentFilter.copy();

        searchOffset = 0;
        searchHasMore = true;
        searchLoadingInitial = true;
        searchLoadingMore = false;
        searchLoadMoreError = false;
        searchItems.clear();
        searchAdapter.replaceData(searchItems);
        tvSearchBannerNotice.setVisibility(View.GONE);
        showInitialLoading();

        recipeDAO.searchPublicRecipes(snapshot, 0, PAGE_SIZE, REQUEST_SEARCH_TAG,
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        if (isFinishing() || isDestroyed() || gen != activeSearchGeneration) {
                            return;
                        }
                        searchLoadingInitial = false;
                        swipeSearchResults.setRefreshing(false);
                        int added = RecipeDAO.appendUniqueById(searchItems, result.recipes);
                        searchOffset = result.recipes.size();
                        searchHasMore = result.hasMore && added > 0;
                        searchAdapter.replaceData(searchItems);

                        if (result.fallbackNotice != null && !result.fallbackNotice.isEmpty()) {
                            tvSearchBannerNotice.setText(result.fallbackNotice);
                            tvSearchBannerNotice.setVisibility(View.VISIBLE);
                        } else {
                            tvSearchBannerNotice.setVisibility(View.GONE);
                        }

                        if (currentMode == SearchMode.RESULTS) {
                            renderResultsState();
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (isFinishing() || isDestroyed() || gen != activeSearchGeneration) {
                            return;
                        }
                        searchLoadingInitial = false;
                        swipeSearchResults.setRefreshing(false);
                        if (currentMode == SearchMode.RESULTS) {
                            showPage1Error(errorMessage);
                        }
                    }
                });
    }

    private void loadSearchNextPage() {
        if (searchLoadingInitial || searchLoadingMore || !searchHasMore) {
            return;
        }
        final long gen = activeSearchGeneration;
        final RecipeFilterHelper.FilterState snapshot = currentFilter.copy();
        searchLoadingMore = true;
        searchLoadMoreError = false;
        updateFooterState(true, false, false);

        recipeDAO.searchPublicRecipes(snapshot, searchOffset, PAGE_SIZE, REQUEST_SEARCH_TAG,
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        if (isFinishing() || isDestroyed() || gen != activeSearchGeneration) {
                            return;
                        }
                        searchLoadingMore = false;
                        int added = RecipeDAO.appendUniqueById(searchItems, result.recipes);
                        searchOffset += result.recipes.size();
                        searchHasMore = result.hasMore && added > 0;
                        searchAdapter.replaceData(searchItems);
                        updateFooterState(false, false, !searchHasMore && !searchItems.isEmpty());
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (isFinishing() || isDestroyed() || gen != activeSearchGeneration) {
                            return;
                        }
                        searchLoadingMore = false;
                        searchLoadMoreError = true;
                        updateFooterState(false, true, false);
                    }
                });
    }

    private void renderResultsState() {
        layoutSearchLoading.setVisibility(View.GONE);
        layoutSearchError.setVisibility(View.GONE);

        if (searchItems.isEmpty()) {
            lvSearchResults.setVisibility(View.GONE);
            layoutSearchEmptyContainer.setVisibility(View.VISIBLE);
        } else {
            layoutSearchEmptyContainer.setVisibility(View.GONE);
            lvSearchResults.setVisibility(View.VISIBLE);
            updateFooterState(searchLoadingMore, searchLoadMoreError, !searchHasMore);
        }
    }

    private void showInitialLoading() {
        layoutSearchLoading.setVisibility(View.VISIBLE);
        layoutSearchError.setVisibility(View.GONE);
        layoutSearchEmptyContainer.setVisibility(View.GONE);
        lvSearchResults.setVisibility(View.GONE);
    }

    private void showPage1Error(String message) {
        layoutSearchLoading.setVisibility(View.GONE);
        layoutSearchError.setVisibility(View.VISIBLE);
        layoutSearchEmptyContainer.setVisibility(View.GONE);
        lvSearchResults.setVisibility(View.GONE);
        tvSearchErrorMessage.setText(message);
    }

    private void updateFooterState(boolean loading, boolean error, boolean reachedEnd) {
        footerLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        footerError.setVisibility(error ? View.VISIBLE : View.GONE);
        tvFooterEnd.setVisibility(!loading && !error && reachedEnd ? View.VISIBLE : View.GONE);
    }

    private void syncFilterButtonAndQuickChips() {
        int activeCount = currentFilter.countActiveFilters();
        if (activeCount > 0) {
            btnSearchFilters.setText(getString(R.string.explore_filter_btn) + " (" + activeCount + ")");
        } else {
            btnSearchFilters.setText(R.string.explore_filter_btn);
        }
        chipSearchFilterUnder30.setChecked(RecipeFilterHelper.TIME_UNDER_30.equals(currentFilter.timeFilter));
        chipSearchFilterEasy.setChecked("de".equals(currentFilter.difficulty));
        chipSearchFilterBudget.setChecked("thap".equals(currentFilter.costLevel));
    }

    private void refreshHistorySection() {
        ArrayList<String> items = searchHistoryHelper.getHistory(getCurrentAccountId());
        historyAdapter.updateData(items);
        if (items.isEmpty()) {
            layoutSearchHistorySection.setVisibility(View.GONE);
        } else {
            layoutSearchHistorySection.setVisibility(View.VISIBLE);
            lvSearchHistory.post(() -> ListViewHelper.setMeasuredHeightForItems(lvSearchHistory));
        }
    }

    private String getCurrentAccountId() {
        return sessionHelper != null ? sessionHelper.getUserId() : "";
    }

    private void ensureFavoriteIdsLoaded() {
        if (sessionHelper == null || favoriteDAO == null) {
            return;
        }
        long gen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(gen)) {
            syncFavoritesFromCache();
            return;
        }
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_FAV_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(Set<String> favoriteIds) {
                if (!isFinishing() && !isDestroyed()) {
                    syncFavoritesFromCache();
                }
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
            }
        });
    }

    private void syncFavoritesFromCache() {
        if (sessionHelper == null || searchAdapter == null) {
            return;
        }
        Set<String> snapshot = FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration());
        searchAdapter.setFavoriteIds(snapshot);
    }

    private void handleFavoriteToggle(Recipe recipe) {
        FavoriteToggleHelper.toggleRecipeFavorite(
                this,
                sessionHelper,
                favoriteDAO,
                recipe,
                REQUEST_FAV_TAG,
                new FavoriteToggleHelper.OnSyncUiCallback() {
                    @Override
                    public void onCacheUpdated() {
                        if (!isFinishing() && !isDestroyed()) {
                            syncFavoritesFromCache();
                        }
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        redirectToLogin(errorMessage);
                    }
                }
        );
    }

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        Intent intent = new Intent(this, RecipeDetailActivity.class);
        Bundle bundle = new Bundle();
        bundle.putString(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        intent.putExtras(bundle);
        startActivity(intent);
    }

    private void cancelPendingSuggestion() {
        if (pendingSuggestionRunnable != null) {
            searchHandler.removeCallbacks(pendingSuggestionRunnable);
            pendingSuggestionRunnable = null;
        }
        activeSuggestionGeneration++;
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_SUGG_TAG);
        }
    }

    private void cancelActiveSearchRequests() {
        activeSearchGeneration++;
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_SEARCH_TAG);
        }
    }

    private void hideKeyboard() {
        if (etSearchQuery == null) {
            return;
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etSearchQuery.getWindowToken(), 0);
        }
        etSearchQuery.clearFocus();
    }

    private void redirectToLogin(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent intent = new Intent(this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, true);
        if (message != null && !message.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, message.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_MODE, currentMode.name());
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
    protected void onDestroy() {
        cancelPendingSuggestion();
        cancelActiveSearchRequests();
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_FAV_TAG);
        }
        super.onDestroy();
    }
}

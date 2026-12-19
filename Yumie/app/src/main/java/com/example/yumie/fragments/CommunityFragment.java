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
import com.example.yumie.activities.AddEditRecipeActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.adapters.ExploreFeedAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Cộng đồng (CommunityFragment):
 * - Header "Cộng đồng" + mô tả + nút dấu cộng mở AddEditRecipeActivity.
 * - Bảng tin chỉ hiển thị công thức Public hợp lệ của người dùng (source_type='user',
 *   status='published', visibility='public'), sắp xếp published_at giảm dần,
 *   phân trang cursor 10 bài/lần, pull-to-refresh và đồng bộ Favorites.
 */
public class CommunityFragment extends Fragment {

    private static final String REQUEST_FEED_TAG = "CommunityFragment_Feed";
    private static final String REQUEST_FAV_TAG = "CommunityFragment_Fav";
    private static final int PAGE_SIZE = 10;

    private View btnCommunityAdd;
    private TextView tvCommunityBannerNotice;
    private SwipeRefreshLayout swipeCommunityRefresh;
    private ListView lvCommunityFeed;
    private View layoutCommunityLoading;
    private View layoutCommunityError;
    private TextView tvCommunityErrorMessage;
    private MaterialButton btnCommunityRetry;
    private View layoutCommunityEmpty;
    private MaterialButton btnCommunityEmptyAdd;

    private View feedFooterView;
    private View feedFooterLoading;
    private View feedFooterError;
    private MaterialButton btnFeedFooterRetry;
    private TextView tvFeedFooterEnd;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;

    private ExploreFeedAdapter feedAdapter;
    private final ArrayList<Recipe> feedItems = new ArrayList<>();

    private String cursorPublishedAt = null;
    private String cursorId = null;
    private boolean hasMore = true;
    private boolean loadingInitial = false;
    private boolean loadingMore = false;
    private boolean loadMoreError = false;
    private long activeGeneration = 0L;
    private long lastSeenAvatarVersion = SessionHelper.getAvatarSyncVersion();

    private final ActivityResultLauncher<Intent> addEditLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && isAdded() && getView() != null) {
                    loadFeedFirstPage();
                }
            }
    );

    private final ActivityResultLauncher<Intent> detailLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && isAdded() && getView() != null) {
                    loadFeedFirstPage();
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
        return inflater.inflate(R.layout.fragment_community, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        recipeDAO = new RecipeDAO(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());
        sessionHelper = new SessionHelper(requireContext());

        bindViews(view);
        setupAdapterAndFooter();
        setupListeners();
        ensureFavoriteIdsLoaded();
        lastSeenAvatarVersion = SessionHelper.getAvatarSyncVersion();
        loadFeedFirstPage();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            ensureFavoriteIdsLoaded();
            long currentAvatarVersion = SessionHelper.getAvatarSyncVersion();
            if (currentAvatarVersion != lastSeenAvatarVersion && !loadingInitial) {
                lastSeenAvatarVersion = currentAvatarVersion;
                loadFeedFirstPage();
            }
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            ensureFavoriteIdsLoaded();
            long currentAvatarVersion = SessionHelper.getAvatarSyncVersion();
            if ((feedItems.isEmpty() || currentAvatarVersion != lastSeenAvatarVersion) && !loadingInitial) {
                lastSeenAvatarVersion = currentAvatarVersion;
                loadFeedFirstPage();
            }
        }
    }

    private void bindViews(@NonNull View view) {
        btnCommunityAdd = view.findViewById(R.id.btnCommunityAdd);
        tvCommunityBannerNotice = view.findViewById(R.id.tvCommunityBannerNotice);
        swipeCommunityRefresh = view.findViewById(R.id.swipeCommunityRefresh);
        lvCommunityFeed = view.findViewById(R.id.lvCommunityFeed);
        layoutCommunityLoading = view.findViewById(R.id.layoutCommunityLoading);
        layoutCommunityError = view.findViewById(R.id.layoutCommunityError);
        tvCommunityErrorMessage = view.findViewById(R.id.tvCommunityErrorMessage);
        btnCommunityRetry = view.findViewById(R.id.btnCommunityRetry);
        layoutCommunityEmpty = view.findViewById(R.id.layoutCommunityEmpty);
        btnCommunityEmptyAdd = view.findViewById(R.id.btnCommunityEmptyAdd);
    }

    private void setupAdapterAndFooter() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        feedFooterView = inflater.inflate(R.layout.layout_explore_list_footer, lvCommunityFeed, false);
        feedFooterLoading = feedFooterView.findViewById(R.id.layoutFooterLoading);
        feedFooterError = feedFooterView.findViewById(R.id.layoutFooterError);
        btnFeedFooterRetry = feedFooterView.findViewById(R.id.btnFooterRetry);
        tvFeedFooterEnd = feedFooterView.findViewById(R.id.tvFooterEnd);
        lvCommunityFeed.addFooterView(feedFooterView, null, false);

        feedAdapter = new ExploreFeedAdapter(requireContext(), new ExploreFeedAdapter.OnFeedRecipeListener() {
            @Override
            public void onRecipeClick(Recipe recipe) {
                openRecipeDetail(recipe);
            }

            @Override
            public void onFavoriteClick(Recipe recipe) {
                handleFavoriteToggle(recipe);
            }
        });
        lvCommunityFeed.setAdapter(feedAdapter);
    }

    private void setupListeners() {
        View.OnClickListener openAddRecipe = v -> {
            if (isAdded()) {
                addEditLauncher.launch(new Intent(requireContext(), AddEditRecipeActivity.class));
            }
        };
        if (btnCommunityAdd != null) {
            btnCommunityAdd.setOnClickListener(openAddRecipe);
        }
        if (btnCommunityEmptyAdd != null) {
            btnCommunityEmptyAdd.setOnClickListener(openAddRecipe);
        }

        swipeCommunityRefresh.setColorSchemeResources(R.color.yumie_primary);
        swipeCommunityRefresh.setOnChildScrollUpCallback((parent, child) ->
                lvCommunityFeed.getVisibility() == View.VISIBLE && lvCommunityFeed.canScrollVertically(-1)
        );
        swipeCommunityRefresh.setOnRefreshListener(this::loadFeedFirstPage);

        btnCommunityRetry.setOnClickListener(v -> loadFeedFirstPage());
        btnFeedFooterRetry.setOnClickListener(v -> loadFeedNextPage());

        lvCommunityFeed.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {
                if (loadingInitial || loadingMore || !hasMore || loadMoreError || totalCount <= 0) {
                    return;
                }
                if (firstVisible + visibleCount >= totalCount - 2) {
                    loadFeedNextPage();
                }
            }
        });
    }

    private void loadFeedFirstPage() {
        recipeDAO.cancelRequests(REQUEST_FEED_TAG);
        final long gen = ++activeGeneration;

        loadingInitial = true;
        loadingMore = false;
        loadMoreError = false;
        hasMore = true;
        cursorPublishedAt = null;
        cursorId = null;

        tvCommunityBannerNotice.setVisibility(View.GONE);
        if (feedItems.isEmpty()) {
            showInitialLoading();
        }

        recipeDAO.getPublicCommunityFeed(null, null, PAGE_SIZE, REQUEST_FEED_TAG,
                new RecipeDAO.FeedPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.FeedPageResult result) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingInitial = false;
                        swipeCommunityRefresh.setRefreshing(false);
                        feedItems.clear();
                        RecipeDAO.appendUniqueById(feedItems, result.recipes);
                        cursorPublishedAt = result.nextCursorPublishedAt;
                        cursorId = result.nextCursorId;
                        hasMore = result.hasMore;
                        feedAdapter.replaceData(feedItems);

                        if (result.fallbackNotice != null && !result.fallbackNotice.isEmpty()) {
                            tvCommunityBannerNotice.setText(result.fallbackNotice);
                            tvCommunityBannerNotice.setVisibility(View.VISIBLE);
                        } else {
                            tvCommunityBannerNotice.setVisibility(View.GONE);
                        }
                        renderFeedContentState();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingInitial = false;
                        swipeCommunityRefresh.setRefreshing(false);
                        if (feedItems.isEmpty()) {
                            showPage1Error(errorMessage);
                        }
                    }
                });
    }

    private void loadFeedNextPage() {
        if (loadingInitial || loadingMore || !hasMore) {
            return;
        }
        final long gen = activeGeneration;
        loadingMore = true;
        loadMoreError = false;
        updateFooterState(true, false, false);

        recipeDAO.getPublicCommunityFeed(cursorPublishedAt, cursorId, PAGE_SIZE, REQUEST_FEED_TAG,
                new RecipeDAO.FeedPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.FeedPageResult result) {
                        if (!isAdded() || getView() == null || gen != activeGeneration) {
                            return;
                        }
                        loadingMore = false;
                        int added = RecipeDAO.appendUniqueById(feedItems, result.recipes);
                        cursorPublishedAt = result.nextCursorPublishedAt;
                        cursorId = result.nextCursorId;
                        hasMore = result.hasMore && added > 0;
                        feedAdapter.replaceData(feedItems);
                        updateFooterState(false, false, !hasMore && !feedItems.isEmpty());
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

    private void renderFeedContentState() {
        layoutCommunityLoading.setVisibility(View.GONE);
        layoutCommunityError.setVisibility(View.GONE);

        if (feedItems.isEmpty()) {
            lvCommunityFeed.setVisibility(View.GONE);
            layoutCommunityEmpty.setVisibility(View.VISIBLE);
        } else {
            layoutCommunityEmpty.setVisibility(View.GONE);
            lvCommunityFeed.setVisibility(View.VISIBLE);
            updateFooterState(loadingMore, loadMoreError, !hasMore);
        }
    }

    private void showInitialLoading() {
        layoutCommunityLoading.setVisibility(View.VISIBLE);
        layoutCommunityError.setVisibility(View.GONE);
        layoutCommunityEmpty.setVisibility(View.GONE);
        lvCommunityFeed.setVisibility(View.GONE);
    }

    private void showPage1Error(String message) {
        layoutCommunityLoading.setVisibility(View.GONE);
        layoutCommunityError.setVisibility(View.VISIBLE);
        layoutCommunityEmpty.setVisibility(View.GONE);
        lvCommunityFeed.setVisibility(View.GONE);
        tvCommunityErrorMessage.setText(message);
    }

    private void updateFooterState(boolean loading, boolean error, boolean reachedEnd) {
        feedFooterLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        feedFooterError.setVisibility(error ? View.VISIBLE : View.GONE);
        tvFeedFooterEnd.setVisibility(!loading && !error && reachedEnd ? View.VISIBLE : View.GONE);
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
        if (sessionHelper == null || feedAdapter == null) {
            return;
        }
        Set<String> snapshot = FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration());
        feedAdapter.setFavoriteIds(snapshot);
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
        detailLauncher.launch(intent);
    }

    @Override
    public void onDestroyView() {
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_FEED_TAG);
        }
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_FAV_TAG);
        }
        super.onDestroyView();
    }
}

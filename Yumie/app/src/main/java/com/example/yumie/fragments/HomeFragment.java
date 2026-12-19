package com.example.yumie.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.yumie.R;
import com.example.yumie.activities.FavoritesActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.activities.SearchActivity;
import com.example.yumie.adapters.HomeFavoriteGridAdapter;
import com.example.yumie.adapters.HomeSectionListAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.ListViewHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Trang chủ (HomeFragment):
 * Bố cục 9 phần theo thứ tự:
 * 1. Header & avatar
 * 2. Thanh tìm kiếm
 * 3. Danh mục món ăn (7 nhóm cụ thể trên Banner)
 * 4. Banner "Không biết nấu gì? Để Yumie chọn giúp!"
 * 5. Món ăn yêu thích (tối đa 3 món từ Favorites thật)
 * 6. Món ngon dưới 30 phút (tối đa 3 món)
 * 7. Món thịt (tối đa 3 món)
 * 8. Món canh (tối đa 3 món)
 * 9. Món chay thanh đạm & Bún/Phở/Mì/Cháo (mỗi nhóm tối đa 3 món)
 * Tải nhẹ limit=3 cho mỗi section bằng ListView + BaseAdapter, KHÔNG tải toàn bộ 100 món.
 */
public class HomeFragment extends Fragment {

    private static final String REQUEST_TAG = "HomeFragment";
    private static final int SECTION_LIMIT = 3;

    private SwipeRefreshLayout swipeHomeRefresh;
    private ImageView ivHomeAvatar;
    private View btnHomeAvatar;
    private View layoutHomeSearchBar;

    private View catFastFood;
    private View catSnack;
    private View catNoodles;
    private View catRice;
    private View catVegan;
    private View catNutritious;
    private View catDessert;

    private MaterialButton btnHeroSuggest;
    private View layoutHomeLoading;
    private View layoutHomeError;
    private TextView tvHomeErrorMessage;
    private MaterialButton btnHomeRetry;

    private View layoutHomeFavHeader;
    private TextView tvSeeAllHomeFavorites;
    private TextView tvHomeFavoritesEmpty;
    private RecyclerView rvHomeFavorites;

    private View layoutHomeUnder30Header;
    private TextView tvSeeAllHomeUnder30;
    private ListView lvHomeUnder30;

    private View layoutHomeMeatHeader;
    private TextView tvSeeAllHomeMeat;
    private ListView lvHomeMeat;

    private View layoutHomeSoupHeader;
    private TextView tvSeeAllHomeSoup;
    private ListView lvHomeSoup;

    private View layoutHomeVeganHeader;
    private TextView tvSeeAllHomeVegan;
    private ListView lvHomeVegan;

    private View layoutHomeNoodlesHeader;
    private TextView tvSeeAllHomeNoodles;
    private ListView lvHomeNoodles;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;

    private HomeFavoriteGridAdapter favoritesAdapter;
    private HomeSectionListAdapter under30Adapter;
    private HomeSectionListAdapter meatAdapter;
    private HomeSectionListAdapter soupAdapter;
    private HomeSectionListAdapter veganAdapter;
    private HomeSectionListAdapter noodlesAdapter;

    private int pendingLoads = 0;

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
        setupAdapters();
        bindHeaderAvatar();
        setupListeners();
        loadAllHomeSections();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            bindHeaderAvatar();
            ensureFavoriteIdsLoaded();
            loadFavoritesPreviewSection();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            bindHeaderAvatar();
            ensureFavoriteIdsLoaded();
            loadFavoritesPreviewSection();
        }
    }

    private void bindViews(@NonNull View view) {
        swipeHomeRefresh = view.findViewById(R.id.swipeHomeRefresh);
        ivHomeAvatar = view.findViewById(R.id.ivHomeAvatar);
        btnHomeAvatar = view.findViewById(R.id.btnHomeAvatar);
        layoutHomeSearchBar = view.findViewById(R.id.layoutHomeSearchBar);

        catFastFood = view.findViewById(R.id.catFastFood);
        catSnack = view.findViewById(R.id.catSnack);
        catNoodles = view.findViewById(R.id.catNoodles);
        catRice = view.findViewById(R.id.catRice);
        catVegan = view.findViewById(R.id.catVegan);
        catNutritious = view.findViewById(R.id.catNutritious);
        catDessert = view.findViewById(R.id.catDessert);

        btnHeroSuggest = view.findViewById(R.id.btnHeroSuggest);
        layoutHomeLoading = view.findViewById(R.id.layoutHomeLoading);
        layoutHomeError = view.findViewById(R.id.layoutHomeError);
        tvHomeErrorMessage = view.findViewById(R.id.tvHomeErrorMessage);
        btnHomeRetry = view.findViewById(R.id.btnHomeRetry);

        layoutHomeFavHeader = view.findViewById(R.id.layoutHomeFavHeader);
        tvSeeAllHomeFavorites = view.findViewById(R.id.tvSeeAllHomeFavorites);
        tvHomeFavoritesEmpty = view.findViewById(R.id.tvHomeFavoritesEmpty);
        rvHomeFavorites = view.findViewById(R.id.rvHomeFavorites);

        layoutHomeUnder30Header = view.findViewById(R.id.layoutHomeUnder30Header);
        tvSeeAllHomeUnder30 = view.findViewById(R.id.tvSeeAllHomeUnder30);
        lvHomeUnder30 = view.findViewById(R.id.lvHomeUnder30);

        layoutHomeMeatHeader = view.findViewById(R.id.layoutHomeMeatHeader);
        tvSeeAllHomeMeat = view.findViewById(R.id.tvSeeAllHomeMeat);
        lvHomeMeat = view.findViewById(R.id.lvHomeMeat);

        layoutHomeSoupHeader = view.findViewById(R.id.layoutHomeSoupHeader);
        tvSeeAllHomeSoup = view.findViewById(R.id.tvSeeAllHomeSoup);
        lvHomeSoup = view.findViewById(R.id.lvHomeSoup);

        layoutHomeVeganHeader = view.findViewById(R.id.layoutHomeVeganHeader);
        tvSeeAllHomeVegan = view.findViewById(R.id.tvSeeAllHomeVegan);
        lvHomeVegan = view.findViewById(R.id.lvHomeVegan);

        layoutHomeNoodlesHeader = view.findViewById(R.id.layoutHomeNoodlesHeader);
        tvSeeAllHomeNoodles = view.findViewById(R.id.tvSeeAllHomeNoodles);
        lvHomeNoodles = view.findViewById(R.id.lvHomeNoodles);
    }

    private void setupAdapters() {
        HomeSectionListAdapter.OnHomeRecipeListener itemListener =
                new HomeSectionListAdapter.OnHomeRecipeListener() {
                    @Override
                    public void onRecipeClick(Recipe recipe) {
                        openRecipeDetail(recipe);
                    }

                    @Override
                    public void onFavoriteClick(Recipe recipe) {
                        handleFavoriteToggle(recipe);
                    }
                };

        favoritesAdapter = new HomeFavoriteGridAdapter(new HomeFavoriteGridAdapter.OnFavoriteRecipeListener() {
            @Override
            public void onRecipeClick(Recipe recipe) {
                openRecipeDetail(recipe);
            }

            @Override
            public void onFavoriteClick(Recipe recipe) {
                handleFavoriteToggle(recipe);
            }
        });
        under30Adapter = new HomeSectionListAdapter(requireContext(), itemListener);
        meatAdapter = new HomeSectionListAdapter(requireContext(), itemListener);
        soupAdapter = new HomeSectionListAdapter(requireContext(), itemListener);
        veganAdapter = new HomeSectionListAdapter(requireContext(), itemListener);
        noodlesAdapter = new HomeSectionListAdapter(requireContext(), itemListener);

        rvHomeFavorites.setLayoutManager(
                new GridLayoutManager(requireContext(), 1, RecyclerView.HORIZONTAL, false)
        );
        rvHomeFavorites.setAdapter(favoritesAdapter);
        lvHomeUnder30.setAdapter(under30Adapter);
        lvHomeMeat.setAdapter(meatAdapter);
        lvHomeSoup.setAdapter(soupAdapter);
        lvHomeVegan.setAdapter(veganAdapter);
        lvHomeNoodles.setAdapter(noodlesAdapter);
    }

    private void bindHeaderAvatar() {
        if (ivHomeAvatar == null || sessionHelper == null) {
            return;
        }
        PicassoHelper.loadAvatarImage(requireContext(), sessionHelper.getAvatarUrl(), ivHomeAvatar);
    }

    private void setupListeners() {
        if (swipeHomeRefresh != null) {
            swipeHomeRefresh.setColorSchemeResources(R.color.yumie_primary);
            swipeHomeRefresh.setOnRefreshListener(this::loadAllHomeSections);
        }

        if (btnHomeAvatar != null) {
            btnHomeAvatar.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).openProfileTab();
                }
            });
        }

        if (layoutHomeSearchBar != null) {
            layoutHomeSearchBar.setOnClickListener(v -> {
                if (isAdded()) {
                    startActivity(new Intent(requireContext(), SearchActivity.class));
                }
            });
        }

        bindCategoryShortcut(catFastFood, RecipeFilterHelper.CATEGORY_FAST_FOOD);
        bindCategoryShortcut(catSnack, RecipeFilterHelper.CATEGORY_SNACK);
        bindCategoryShortcut(catNoodles, RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE);
        bindCategoryShortcut(catRice, RecipeFilterHelper.CATEGORY_RICE);
        bindCategoryShortcut(catVegan, RecipeFilterHelper.CATEGORY_VEGAN);
        bindCategoryShortcut(catNutritious, RecipeFilterHelper.CATEGORY_NUTRITIOUS);
        bindCategoryShortcut(catDessert, RecipeFilterHelper.CATEGORY_DESSERT);

        if (btnHeroSuggest != null) {
            btnHeroSuggest.setOnClickListener(v -> {
                if (!isAdded()) {
                    return;
                }
                startActivity(new Intent(requireContext(), com.example.yumie.activities.RecipeWheelActivity.class));
            });
        }

        if (btnHomeRetry != null) {
            btnHomeRetry.setOnClickListener(v -> loadAllHomeSections());
        }

        tvSeeAllHomeFavorites.setOnClickListener(v -> {
            if (isAdded()) {
                startActivity(new Intent(requireContext(), FavoritesActivity.class));
            }
        });

        tvSeeAllHomeUnder30.setOnClickListener(v -> {
            RecipeFilterHelper.FilterState fs = new RecipeFilterHelper.FilterState();
            fs.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
            openExploreWithFilter(fs);
        });

        tvSeeAllHomeMeat.setOnClickListener(v -> {
            RecipeFilterHelper.FilterState fs = new RecipeFilterHelper.FilterState();
            fs.ingredientGroup = "thit";
            openExploreWithFilter(fs);
        });

        tvSeeAllHomeSoup.setOnClickListener(v -> {
            RecipeFilterHelper.FilterState fs = new RecipeFilterHelper.FilterState();
            fs.category = RecipeFilterHelper.CATEGORY_SOUP;
            fs.isSoupOnly = true;
            openExploreWithFilter(fs);
        });

        tvSeeAllHomeVegan.setOnClickListener(v ->
                openExploreWith("", RecipeFilterHelper.CATEGORY_VEGAN));

        tvSeeAllHomeNoodles.setOnClickListener(v ->
                openExploreWith("", RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE));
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

    private void openExploreWithFilter(RecipeFilterHelper.FilterState state) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openExploreWithFilter(state);
        }
    }

    private void loadAllHomeSections() {
        layoutHomeError.setVisibility(View.GONE);
        layoutHomeLoading.setVisibility(View.VISIBLE);
        pendingLoads = 5;

        ensureFavoriteIdsLoaded();
        loadFavoritesPreviewSection();
        loadSection("under_30", under30Adapter, layoutHomeUnder30Header, lvHomeUnder30);
        loadSection("meat", meatAdapter, layoutHomeMeatHeader, lvHomeMeat);
        loadSection("soup", soupAdapter, layoutHomeSoupHeader, lvHomeSoup);
        loadSection(RecipeFilterHelper.CATEGORY_VEGAN, veganAdapter, layoutHomeVeganHeader, lvHomeVegan);
        loadSection(RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE, noodlesAdapter, layoutHomeNoodlesHeader, lvHomeNoodles);
    }

    private void loadFavoritesPreviewSection() {
        if (!isAdded() || sessionHelper == null || favoriteDAO == null || !sessionHelper.hasSavedSession()) {
            return;
        }
        favoriteDAO.loadMyFavoritesPreview(sessionHelper, SECTION_LIMIT, REQUEST_TAG,
                new FavoriteDAO.FavoritesListCallback() {
                    @Override
                    public void onSuccess(FavoriteDAO.FavoritesFetchResult result) {
                        if (!isAdded() || getView() == null) {
                            return;
                        }
                        ArrayList<Recipe> favRecipes = new ArrayList<>();
                        for (int i = 0; i < result.availableFavorites.size() && favRecipes.size() < SECTION_LIMIT; i++) {
                            Favorite f = result.availableFavorites.get(i);
                            if (f != null && f.getRecipe() != null) {
                                favRecipes.add(f.getRecipe());
                            }
                        }
                        favoritesAdapter.updateData(favRecipes);
                        syncAdapterFavoritesFromCache();
                        if (favRecipes.isEmpty()) {
                            tvHomeFavoritesEmpty.setVisibility(View.VISIBLE);
                            rvHomeFavorites.setVisibility(View.GONE);
                        } else {
                            tvHomeFavoritesEmpty.setVisibility(View.GONE);
                            rvHomeFavorites.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        if (isAdded() && getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).navigateToLogin(errorMessage, true);
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        // Không làm sập toàn trang Home nếu Favorites preview tạm lỗi
                    }
                });
    }

    private void loadSection(
            String sectionKey,
            HomeSectionListAdapter adapter,
            View headerView,
            ListView listView
    ) {
        recipeDAO.getHomeSectionRecipes(sectionKey, SECTION_LIMIT, REQUEST_TAG, new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                ArrayList<Recipe> capped = new ArrayList<>();
                if (recipes != null) {
                    for (int i = 0; i < recipes.size() && i < SECTION_LIMIT; i++) {
                        capped.add(recipes.get(i));
                    }
                }
                adapter.updateData(capped);
                syncAdapterFavoritesFromCache();
                if (capped.isEmpty()) {
                    headerView.setVisibility(View.GONE);
                    listView.setVisibility(View.GONE);
                } else {
                    headerView.setVisibility(View.VISIBLE);
                    listView.setVisibility(View.VISIBLE);
                    listView.post(() -> ListViewHelper.setMeasuredHeightForItems(listView));
                }
                onSectionLoadFinished(null);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                onSectionLoadFinished(errorMessage);
            }
        });
    }

    private void onSectionLoadFinished(@Nullable String errorMessage) {
        pendingLoads = Math.max(0, pendingLoads - 1);
        if (pendingLoads == 0) {
            layoutHomeLoading.setVisibility(View.GONE);
            if (swipeHomeRefresh != null) {
                swipeHomeRefresh.setRefreshing(false);
            }
            if (errorMessage != null && under30Adapter.getCount() == 0 && meatAdapter.getCount() == 0) {
                tvHomeErrorMessage.setText(errorMessage);
                layoutHomeError.setVisibility(View.VISIBLE);
            }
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
                // Giữ giao diện trang chủ mượt mà
            }
        });
    }

    private void syncAdapterFavoritesFromCache() {
        if (sessionHelper == null) {
            return;
        }
        Set<String> snapshot = FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration());
        favoritesAdapter.setFavoriteIds(snapshot);
        under30Adapter.setFavoriteIds(snapshot);
        meatAdapter.setFavoriteIds(snapshot);
        soupAdapter.setFavoriteIds(snapshot);
        veganAdapter.setFavoriteIds(snapshot);
        noodlesAdapter.setFavoriteIds(snapshot);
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
                            loadFavoritesPreviewSection();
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
        startActivity(intent);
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

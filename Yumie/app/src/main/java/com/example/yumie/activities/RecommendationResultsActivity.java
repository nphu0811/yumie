package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.adapters.RecommendationResultsAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.fragments.WhatToCookBottomSheet;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecommendationFilter;
import com.example.yumie.models.RecommendationResult;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.RecommendationEngine;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình kết quả gợi ý món ăn "Hôm nay nấu gì?",
 * chạy thuật toán RecommendationEngine trên toàn bộ công thức thật từ Supabase.
 */
public class RecommendationResultsActivity extends AppCompatActivity {

    public static final String EXTRA_RECOMMENDATION_FILTER = "extra_recommendation_filter";
    private static final String REQUEST_TAG = "RecommendationResultsActivity";
    private static final String KEY_SAVED_FILTER = "saved_recommendation_filter";

    private View btnResultsBack;
    private View btnResultsShuffleTop;
    private TextView tvResultsEditCriteria;
    private ChipGroup chipGroupResultsCriteria;
    private TextView tvResultsCount;
    private TextView tvResultsChangeInline;
    private TextView tvResultsNoticeBanner;
    private View layoutResultsLoading;
    private View layoutResultsError;
    private TextView tvResultsErrorMessage;
    private MaterialButton btnResultsRetry;
    private View layoutResultsEmpty;
    private TextView tvResultsEmptyDesc;
    private MaterialButton btnResultsEditFilter;
    private MaterialButton btnResultsShowRelaxedTime;
    private RecyclerView rvRecommendationResults;
    private MaterialButton btnResultsShuffle;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;
    private RecommendationResultsAdapter resultsAdapter;

    private RecommendationFilter activeFilter = new RecommendationFilter();
    private final ArrayList<Recipe> cachedCatalog = new ArrayList<>();
    private final ArrayList<RecommendationResult> displayedResults = new ArrayList<>();
    private final ArrayList<RecommendationResult> pendingOutOfTimeResults = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recommendation_results);

        recipeDAO = new RecipeDAO(this);
        favoriteDAO = new FavoriteDAO(this);
        sessionHelper = new SessionHelper(this);

        if (savedInstanceState != null
                && savedInstanceState.getSerializable(KEY_SAVED_FILTER) instanceof RecommendationFilter) {
            activeFilter = (RecommendationFilter) savedInstanceState.getSerializable(KEY_SAVED_FILTER);
        } else if (getIntent() != null
                && getIntent().getSerializableExtra(EXTRA_RECOMMENDATION_FILTER) instanceof RecommendationFilter) {
            activeFilter = (RecommendationFilter) getIntent().getSerializableExtra(EXTRA_RECOMMENDATION_FILTER);
        }

        bindViews();
        setupRecyclerView();
        renderSelectedCriteriaChips();
        setupListeners();
        ensureFavoriteIdsLoaded();
        loadRecipesForRecommendation();
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncAdapterFavorites();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (activeFilter != null) {
            outState.putSerializable(KEY_SAVED_FILTER, activeFilter);
        }
    }

    private void bindViews() {
        btnResultsBack = findViewById(R.id.btnResultsBack);
        btnResultsShuffleTop = findViewById(R.id.btnResultsShuffleTop);
        tvResultsEditCriteria = findViewById(R.id.tvResultsEditCriteria);
        chipGroupResultsCriteria = findViewById(R.id.chipGroupResultsCriteria);
        tvResultsCount = findViewById(R.id.tvResultsCount);
        tvResultsChangeInline = findViewById(R.id.tvResultsChangeInline);
        tvResultsNoticeBanner = findViewById(R.id.tvResultsNoticeBanner);
        layoutResultsLoading = findViewById(R.id.layoutResultsLoading);
        layoutResultsError = findViewById(R.id.layoutResultsError);
        tvResultsErrorMessage = findViewById(R.id.tvResultsErrorMessage);
        btnResultsRetry = findViewById(R.id.btnResultsRetry);
        layoutResultsEmpty = findViewById(R.id.layoutResultsEmpty);
        tvResultsEmptyDesc = findViewById(R.id.tvResultsEmptyDesc);
        btnResultsEditFilter = findViewById(R.id.btnResultsEditFilter);
        btnResultsShowRelaxedTime = findViewById(R.id.btnResultsShowRelaxedTime);
        rvRecommendationResults = findViewById(R.id.rvRecommendationResults);
        btnResultsShuffle = findViewById(R.id.btnResultsShuffle);
    }

    private void setupRecyclerView() {
        resultsAdapter = new RecommendationResultsAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                this::handleFavoriteClick
        );
        rvRecommendationResults.setLayoutManager(new LinearLayoutManager(this));
        rvRecommendationResults.setAdapter(resultsAdapter);
        syncAdapterFavorites();
    }

    private void setupListeners() {
        btnResultsBack.setOnClickListener(v -> finish());
        btnResultsRetry.setOnClickListener(v -> loadRecipesForRecommendation());

        View.OnClickListener shuffleListener = v -> shuffleCurrentResults();
        btnResultsShuffleTop.setOnClickListener(shuffleListener);
        tvResultsChangeInline.setOnClickListener(shuffleListener);
        btnResultsShuffle.setOnClickListener(shuffleListener);

        View.OnClickListener editCriteriaListener = v -> openFilterEditorSheet();
        tvResultsEditCriteria.setOnClickListener(editCriteriaListener);
        btnResultsEditFilter.setOnClickListener(editCriteriaListener);
        btnResultsShowRelaxedTime.setOnClickListener(v -> showRelaxedTimeResultsByOptIn());
    }

    private void openFilterEditorSheet() {
        if (getSupportFragmentManager().findFragmentByTag(WhatToCookBottomSheet.TAG) != null) {
            return;
        }
        WhatToCookBottomSheet sheet = WhatToCookBottomSheet.newInstance(activeFilter);
        sheet.setOnFilterAppliedListener(newFilter -> {
            activeFilter = newFilter != null ? newFilter : new RecommendationFilter();
            renderSelectedCriteriaChips();
            runEngineOnCatalog();
        });
        sheet.show(getSupportFragmentManager(), WhatToCookBottomSheet.TAG);
    }

    private void loadRecipesForRecommendation() {
        showLoadingState();
        recipeDAO.getPublishedRecipesForRecommendation(REQUEST_TAG, new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                cachedCatalog.clear();
                if (recipes != null) {
                    cachedCatalog.addAll(recipes);
                }
                runEngineOnCatalog();
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showErrorState(errorMessage);
            }
        });
    }

    private void runEngineOnCatalog() {
        RecommendationEngine.RecommendationOutput output = RecommendationEngine.recommend(
                cachedCatalog,
                activeFilter
        );

        layoutResultsLoading.setVisibility(View.GONE);
        layoutResultsError.setVisibility(View.GONE);

        displayedResults.clear();
        pendingOutOfTimeResults.clear();
        if (!output.exactResults.isEmpty()) {
            displayedResults.addAll(output.exactResults);
            tvResultsCount.setText("Tìm thấy " + displayedResults.size() + " món phù hợp");
            if (!RecommendationFilter.TIME_ANY.equals(activeFilter.getTimeBand())) {
                tvResultsNoticeBanner.setText(
                        "Đã kiểm tra " + output.totalPublishedEvaluated + " công thức ("
                                + output.totalWithKnownTime + " món có dữ liệu thời gian nấu)."
                );
                tvResultsNoticeBanner.setVisibility(View.VISIBLE);
            } else {
                tvResultsNoticeBanner.setVisibility(View.GONE);
            }
            btnResultsShowRelaxedTime.setVisibility(View.GONE);
            layoutResultsEmpty.setVisibility(View.GONE);
            rvRecommendationResults.setVisibility(View.VISIBLE);
            resultsAdapter.updateData(displayedResults);
            return;
        }

        // Tuyệt đối không tự ý nới lỏng bộ lọc thời gian khi không có kết quả đạt chuẩn.
        // Chỉ hiển thị danh sách ngoài khoảng thời gian nếu người dùng chủ động bấm nút đồng ý.
        tvResultsCount.setText("0 món phù hợp");
        tvResultsNoticeBanner.setVisibility(View.GONE);
        rvRecommendationResults.setVisibility(View.GONE);
        layoutResultsEmpty.setVisibility(View.VISIBLE);
        if (!output.outOfTimeBandResults.isEmpty()) {
            pendingOutOfTimeResults.addAll(output.outOfTimeBandResults);
            tvResultsEmptyDesc.setText(
                    "Không có món nào khớp đúng khoảng thời gian đã chọn. "
                            + "Hiện có " + pendingOutOfTimeResults.size()
                            + " món khớp bữa ăn & chế độ ăn nhưng khác thời gian nấu."
            );
            btnResultsShowRelaxedTime.setText(
                    "Xem " + pendingOutOfTimeResults.size() + " món khác khoảng thời gian"
            );
            btnResultsShowRelaxedTime.setVisibility(View.VISIBLE);
        } else {
            tvResultsEmptyDesc.setText(
                    "Thử thay đổi khoảng thời gian hoặc bớt nguyên liệu để Yumie có thêm lựa chọn phù hợp nhé."
            );
            btnResultsShowRelaxedTime.setVisibility(View.GONE);
        }
    }

    private void showRelaxedTimeResultsByOptIn() {
        if (pendingOutOfTimeResults.isEmpty()) {
            return;
        }
        displayedResults.clear();
        displayedResults.addAll(pendingOutOfTimeResults);
        tvResultsCount.setText("Món khác khoảng thời gian (" + displayedResults.size() + " món)");
        tvResultsNoticeBanner.setText(
                "Đang hiển thị gợi ý nới lỏng thời gian theo lựa chọn của bạn — vẫn giữ đúng bữa ăn & chế độ ăn."
        );
        tvResultsNoticeBanner.setVisibility(View.VISIBLE);
        layoutResultsEmpty.setVisibility(View.GONE);
        rvRecommendationResults.setVisibility(View.VISIBLE);
        resultsAdapter.updateData(displayedResults);
    }

    private void shuffleCurrentResults() {
        if (displayedResults.size() <= 1) {
            return;
        }
        ArrayList<RecommendationResult> rotated = RecommendationEngine.shuffleSuggestionsPreservingOrderBand(
                displayedResults
        );
        boolean orderChanged = false;
        for (int i = 0; i < displayedResults.size(); i++) {
            String prevId = displayedResults.get(i).getRecipe().getId();
            String nextId = rotated.get(i).getRecipe().getId();
            if (prevId == null ? nextId != null : !prevId.equals(nextId)) {
                orderChanged = true;
                break;
            }
        }
        if (!orderChanged) {
            android.widget.Toast.makeText(
                    this,
                    "Các món hiện tại đã được sắp xếp theo độ phù hợp cao nhất.",
                    android.widget.Toast.LENGTH_SHORT
            ).show();
            return;
        }
        displayedResults.clear();
        displayedResults.addAll(rotated);
        resultsAdapter.updateData(displayedResults);
    }

    private void renderSelectedCriteriaChips() {
        chipGroupResultsCriteria.removeAllViews();

        if (activeFilter.getMealCode() != null) {
            String mealLabel = "sang".equals(activeFilter.getMealCode()) ? "Bữa sáng"
                    : ("trua".equals(activeFilter.getMealCode()) ? "Bữa trưa" : "Bữa tối");
            addCriteriaChip(mealLabel);
        }

        String timeBand = activeFilter.getTimeBand();
        if (RecommendationFilter.TIME_UNDER_15.equals(timeBand)) {
            addCriteriaChip("Dưới 15 phút");
        } else if (RecommendationFilter.TIME_15_TO_30.equals(timeBand)) {
            addCriteriaChip("15–30 phút");
        } else if (RecommendationFilter.TIME_OVER_30.equals(timeBand)) {
            addCriteriaChip("Trên 30 phút");
        }

        String pref = activeFilter.getPreference();
        if (RecommendationFilter.PREF_SAVORY.equals(pref)) {
            addCriteriaChip("Món mặn");
        } else if (RecommendationFilter.PREF_BROTH.equals(pref)) {
            addCriteriaChip("Có nước / Canh");
        } else if (RecommendationFilter.PREF_VEGAN.equals(pref)) {
            addCriteriaChip("Món chay");
        } else {
            addCriteriaChip("Món gì cũng được");
        }

        ArrayList<String> groups = activeFilter.getIngredientGroups();
        if (groups != null) {
            for (int i = 0; i < groups.size(); i++) {
                addCriteriaChip(RecommendationEngine.getIngredientGroupLabel(groups.get(i)));
            }
        }
    }

    private void addCriteriaChip(String text) {
        Chip chip = new Chip(this);
        chip.setText(text);
        chip.setClickable(false);
        chip.setCheckable(false);
        chip.setChipBackgroundColorResource(R.color.yumie_surface);
        chip.setChipStrokeWidth(0f);
        chip.setTextColor(ContextCompat.getColor(this, R.color.yumie_text_primary));
        chipGroupResultsCriteria.addView(chip);
    }

    private void ensureFavoriteIdsLoaded() {
        if (sessionHelper == null || !sessionHelper.hasSavedSession() || favoriteDAO == null) {
            return;
        }
        long generation = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(generation)) {
            syncAdapterFavorites();
            return;
        }
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(Set<String> favoriteIds) {
                if (!isFinishing() && !isDestroyed()) {
                    syncAdapterFavorites();
                }
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    navigateToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                // Giữ kết quả gợi ý hiển thị bình thường.
            }
        });
    }

    private void syncAdapterFavorites() {
        if (resultsAdapter == null || sessionHelper == null) {
            return;
        }
        resultsAdapter.setFavoriteRecipeIds(
                FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration())
        );
    }

    private void handleFavoriteClick(Recipe recipe) {
        FavoriteToggleHelper.toggleRecipeFavorite(
                this,
                sessionHelper,
                favoriteDAO,
                recipe,
                REQUEST_TAG,
                new FavoriteToggleHelper.OnSyncUiCallback() {
                    @Override
                    public void onCacheUpdated() {
                        if (!isFinishing() && !isDestroyed()) {
                            syncAdapterFavorites();
                        }
                    }

                    @Override
                    public void onSessionExpired(String errorMessage) {
                        if (!isFinishing() && !isDestroyed()) {
                            navigateToLogin(errorMessage);
                        }
                    }
                }
        );
    }

    private void showLoadingState() {
        layoutResultsLoading.setVisibility(View.VISIBLE);
        layoutResultsError.setVisibility(View.GONE);
        layoutResultsEmpty.setVisibility(View.GONE);
        rvRecommendationResults.setVisibility(View.GONE);
        tvResultsNoticeBanner.setVisibility(View.GONE);
        tvResultsCount.setText("Đang tìm món phù hợp...");
    }

    private void showErrorState(String errorMessage) {
        layoutResultsLoading.setVisibility(View.GONE);
        layoutResultsError.setVisibility(View.VISIBLE);
        layoutResultsEmpty.setVisibility(View.GONE);
        rvRecommendationResults.setVisibility(View.GONE);
        tvResultsNoticeBanner.setVisibility(View.GONE);
        tvResultsErrorMessage.setText(errorMessage);
        tvResultsCount.setText("Lỗi tải dữ liệu");
    }

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        Intent intent = new Intent(this, RecipeDetailActivity.class);
        intent.putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        startActivity(intent);
    }

    private void navigateToLogin(String authMessage) {
        Intent intent = new Intent(RecommendationResultsActivity.this, SplashActivity.class);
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
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_TAG);
        }
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

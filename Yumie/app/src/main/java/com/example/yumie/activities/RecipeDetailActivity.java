package com.example.yumie.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.adapters.RecipeIngredientAdapter;
import com.example.yumie.adapters.RecipeStepAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeStep;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.FavoriteToggleHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/**
 * Màn hình xem chi tiết công thức món ăn, tải dữ liệu thật từ Supabase theo recipe_id.
 */
public class RecipeDetailActivity extends AppCompatActivity {

    public static final String EXTRA_RECIPE_ID = "recipe_id";
    public static final String EXTRA_ALLOW_OWN_UNPUBLISHED = "allow_own_unpublished";

    private static final String REQUEST_TAG = "RecipeDetailActivity";

    private ImageView ivDetailHero;
    private View btnDetailBack;
    private View btnDetailFavorite;
    private ImageView ivDetailFavorite;
    private TextView tvDetailCategoryTag;
    private TextView tvDetailTitle;
    private TextView tvDetailDescription;
    private TextView tvDetailPrepCook;
    private TextView tvDetailDifficulty;
    private TextView tvDetailServings;
    private TextView tvDetailIngredientsCount;
    private RecyclerView rvDetailIngredients;
    private TextView tvDetailStepsCount;
    private RecyclerView rvDetailSteps;
    private LinearLayout cardCookingTip;
    private TextView tvDetailTipBody;

    private View cardSourceAttribution;
    private TextView tvDetailSourceType;
    private TextView tvDetailSourceAuthor;
    private TextView tvDetailSourceLicense;
    private TextView tvDetailSourceChanges;
    private MaterialButton btnOpenSourceUrl;
    private MaterialButton btnOpenSourceLicense;
    private LinearLayout layoutImageAttribution;
    private TextView tvDetailImageAuthor;
    private TextView tvDetailImageLicense;
    private MaterialButton btnOpenImageSourceUrl;
    private MaterialButton btnOpenImageLicense;

    private MaterialButton btnStartCooking;
    private LinearLayout layoutDetailLoading;
    private LinearLayout layoutDetailError;
    private TextView tvDetailErrorMessage;
    private MaterialButton btnDetailErrorBack;
    private MaterialButton btnDetailRetry;

    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private SessionHelper sessionHelper;
    private RecipeIngredientAdapter ingredientAdapter;
    private RecipeStepAdapter stepAdapter;
    private String recipeId;
    private boolean allowOwnUnpublished = false;
    private Recipe currentRecipe;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recipe_detail);

        recipeDAO = new RecipeDAO(this);
        favoriteDAO = new FavoriteDAO(this);
        sessionHelper = new SessionHelper(this);
        recipeId = extractRecipeId();
        allowOwnUnpublished = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_ALLOW_OWN_UNPUBLISHED, false);

        bindViews();
        setupRecyclerViews();
        setupBasicListeners();
        syncFavoriteIcon();
        ensureFavoriteCacheLoaded();
        loadRecipeDetail();
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncFavoriteIcon();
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

    private String extractRecipeId() {
        Intent intent = getIntent();
        if (intent == null) {
            return null;
        }
        Bundle extras = intent.getExtras();
        if (extras != null && extras.containsKey(EXTRA_RECIPE_ID)) {
            return extras.getString(EXTRA_RECIPE_ID);
        }
        return intent.getStringExtra(EXTRA_RECIPE_ID);
    }

    private void bindViews() {
        ivDetailHero = findViewById(R.id.ivDetailHero);
        btnDetailBack = findViewById(R.id.btnDetailBack);
        btnDetailFavorite = findViewById(R.id.btnDetailFavorite);
        ivDetailFavorite = findViewById(R.id.ivDetailFavorite);
        tvDetailCategoryTag = findViewById(R.id.tvDetailCategoryTag);
        tvDetailTitle = findViewById(R.id.tvDetailTitle);
        tvDetailDescription = findViewById(R.id.tvDetailDescription);
        tvDetailPrepCook = findViewById(R.id.tvDetailPrepCook);
        tvDetailDifficulty = findViewById(R.id.tvDetailDifficulty);
        tvDetailServings = findViewById(R.id.tvDetailServings);
        tvDetailIngredientsCount = findViewById(R.id.tvDetailIngredientsCount);
        rvDetailIngredients = findViewById(R.id.rvDetailIngredients);
        tvDetailStepsCount = findViewById(R.id.tvDetailStepsCount);
        rvDetailSteps = findViewById(R.id.rvDetailSteps);
        cardCookingTip = findViewById(R.id.cardCookingTip);
        tvDetailTipBody = findViewById(R.id.tvDetailTipBody);

        cardSourceAttribution = findViewById(R.id.cardSourceAttribution);
        tvDetailSourceType = findViewById(R.id.tvDetailSourceType);
        tvDetailSourceAuthor = findViewById(R.id.tvDetailSourceAuthor);
        tvDetailSourceLicense = findViewById(R.id.tvDetailSourceLicense);
        tvDetailSourceChanges = findViewById(R.id.tvDetailSourceChanges);
        btnOpenSourceUrl = findViewById(R.id.btnOpenSourceUrl);
        btnOpenSourceLicense = findViewById(R.id.btnOpenSourceLicense);
        layoutImageAttribution = findViewById(R.id.layoutImageAttribution);
        tvDetailImageAuthor = findViewById(R.id.tvDetailImageAuthor);
        tvDetailImageLicense = findViewById(R.id.tvDetailImageLicense);
        btnOpenImageSourceUrl = findViewById(R.id.btnOpenImageSourceUrl);
        btnOpenImageLicense = findViewById(R.id.btnOpenImageLicense);

        btnStartCooking = findViewById(R.id.btnStartCooking);
        layoutDetailLoading = findViewById(R.id.layoutDetailLoading);
        layoutDetailError = findViewById(R.id.layoutDetailError);
        tvDetailErrorMessage = findViewById(R.id.tvDetailErrorMessage);
        btnDetailErrorBack = findViewById(R.id.btnDetailErrorBack);
        btnDetailRetry = findViewById(R.id.btnDetailRetry);
    }

    private void setupRecyclerViews() {
        ingredientAdapter = new RecipeIngredientAdapter(new ArrayList<>());
        rvDetailIngredients.setLayoutManager(new LinearLayoutManager(this));
        rvDetailIngredients.setAdapter(ingredientAdapter);

        stepAdapter = new RecipeStepAdapter(new ArrayList<>());
        rvDetailSteps.setLayoutManager(new LinearLayoutManager(this));
        rvDetailSteps.setAdapter(stepAdapter);
    }

    private void setupBasicListeners() {
        btnDetailBack.setOnClickListener(v -> finish());
        btnDetailErrorBack.setOnClickListener(v -> finish());
        btnDetailRetry.setOnClickListener(v -> loadRecipeDetail());
        btnDetailFavorite.setOnClickListener(v -> handleFavoriteClick());
        btnStartCooking.setOnClickListener(v -> startGuidedCooking());
    }

    private void startGuidedCooking() {
        if (currentRecipe == null || currentRecipe.getSteps() == null || currentRecipe.getSteps().isEmpty()) {
            Toast.makeText(
                    this,
                    "Công thức này chưa có danh sách các bước chế biến.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        showCookingStepDialog(0);
    }

    private void showCookingStepDialog(int stepIndex) {
        ArrayList<RecipeStep> steps = currentRecipe != null ? currentRecipe.getSteps() : null;
        if (steps == null || steps.isEmpty() || isFinishing() || isDestroyed()) {
            return;
        }
        int safeIndex = Math.max(0, Math.min(stepIndex, steps.size() - 1));
        RecipeStep step = steps.get(safeIndex);
        String header = "Bước " + (safeIndex + 1) + "/" + steps.size();
        if (step.getTitle() != null && !step.getTitle().trim().isEmpty()) {
            header += " — " + step.getTitle().trim();
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(header)
                .setMessage(step.getInstruction());

        if (safeIndex > 0) {
            builder.setNeutralButton("Bước trước", (d, w) -> showCookingStepDialog(safeIndex - 1));
        }
        if (safeIndex + 1 < steps.size()) {
            builder.setNegativeButton("Đóng", null);
            builder.setPositiveButton("Bước tiếp theo", (d, w) -> showCookingStepDialog(safeIndex + 1));
        } else {
            builder.setPositiveButton("Hoàn thành", (d, w) -> Toast.makeText(
                    RecipeDetailActivity.this,
                    "Chúc bạn thực hiện món \"" + currentRecipe.getTitle() + "\" ngon miệng!",
                    Toast.LENGTH_SHORT
            ).show());
        }
        builder.show();
    }

    private void handleFavoriteClick() {
        Recipe target = currentRecipe;
        if (target == null && recipeId != null) {
            target = new Recipe();
            target.setId(recipeId);
        }
        if (target == null) {
            return;
        }
        FavoriteToggleHelper.toggleRecipeFavorite(
                this,
                sessionHelper,
                favoriteDAO,
                target,
                REQUEST_TAG,
                new FavoriteToggleHelper.OnSyncUiCallback() {
                    @Override
                    public void onCacheUpdated() {
                        if (!isFinishing() && !isDestroyed()) {
                            syncFavoriteIcon();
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

    private void ensureFavoriteCacheLoaded() {
        if (sessionHelper == null || !sessionHelper.hasSavedSession() || favoriteDAO == null) {
            return;
        }
        long generation = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(generation)) {
            syncFavoriteIcon();
            return;
        }
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(java.util.Set<String> favoriteIds) {
                if (!isFinishing() && !isDestroyed()) {
                    syncFavoriteIcon();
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
                // Giữ chi tiết món vẫn xem được bình thường.
            }
        });
    }

    private void syncFavoriteIcon() {
        if (ivDetailFavorite == null || btnDetailFavorite == null || sessionHelper == null) {
            return;
        }
        boolean isFavorited = recipeId != null
                && FavoriteSessionCache.isFavorite(sessionHelper.getSessionGeneration(), recipeId);
        if (isFavorited) {
            ivDetailFavorite.setImageResource(R.drawable.ic_heart_filled);
            ivDetailFavorite.setImageTintList(null);
            btnDetailFavorite.setContentDescription(getString(R.string.action_unfavorite));
        } else {
            ivDetailFavorite.setImageResource(R.drawable.ic_heart_outline);
            ivDetailFavorite.setImageTintList(
                    ContextCompat.getColorStateList(this, R.color.yumie_text_primary)
            );
            btnDetailFavorite.setContentDescription(getString(R.string.action_favorite));
        }
    }

    private void navigateToLogin(String authMessage) {
        Intent intent = new Intent(RecipeDetailActivity.this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, true);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadRecipeDetail() {
        if (recipeId == null || recipeId.trim().isEmpty()) {
            showErrorState("Không nhận được mã công thức hợp lệ.");
            return;
        }

        showLoadingState();
        if (allowOwnUnpublished && sessionHelper != null && sessionHelper.hasSavedSession()) {
            recipeDAO.getMyRecipeById(sessionHelper, recipeId, REQUEST_TAG, new RecipeDAO.UserRecipeDetailCallback() {
                @Override
                public void onSuccess(Recipe recipe) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    showContentState();
                    bindRecipe(recipe);
                }

                @Override
                public void onNotFound() {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    showErrorState("Công thức không còn tồn tại hoặc bạn không có quyền xem.");
                }

                @Override
                public void onSessionExpired(String errorMessage) {
                    if (!isFinishing() && !isDestroyed()) {
                        navigateToLogin(errorMessage);
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    showErrorState(errorMessage);
                }
            });
            return;
        }

        recipeDAO.getRecipeById(recipeId, new RecipeDAO.RecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showContentState();
                bindRecipe(recipe);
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

    private void bindRecipe(Recipe recipe) {
        this.currentRecipe = recipe;
        if (btnDetailFavorite != null) {
            boolean isPublished = recipe.getStatus() == null || "published".equals(recipe.getStatus());
            btnDetailFavorite.setVisibility(isPublished ? View.VISIBLE : View.GONE);
        }
        syncFavoriteIcon();
        tvDetailTitle.setText(recipe.getTitle());
        ivDetailHero.setContentDescription(recipe.getTitle());

        String dishLabel = RecipeDisplayHelper.getDishTypeLabel(
                recipe.getDishType(), recipe.isSoup()
        );
        String mealLabel = RecipeDisplayHelper.getPrimaryMealLabel(recipe.getMealTypes());
        tvDetailCategoryTag.setText(dishLabel + " • " + mealLabel);

        String desc = recipe.getDescription();
        if (desc != null && !desc.trim().isEmpty()) {
            tvDetailDescription.setText(desc.trim());
            tvDetailDescription.setVisibility(View.VISIBLE);
        } else {
            tvDetailDescription.setVisibility(View.GONE);
        }

        PicassoHelper.loadRecipeImage(this, recipe.getImageUrl(), ivDetailHero);

        tvDetailPrepCook.setText(RecipeDisplayHelper.formatPrepCookDetail(recipe));
        tvDetailDifficulty.setText(RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty()));
        tvDetailServings.setText(RecipeDisplayHelper.formatServings(recipe.getServings()));

        int ingSize = recipe.getIngredients().size();
        tvDetailIngredientsCount.setText(ingSize + " nguyên liệu");
        ingredientAdapter.updateData(recipe.getIngredients());

        int stepSize = recipe.getSteps().size();
        tvDetailStepsCount.setText(stepSize + " bước");
        stepAdapter.updateData(recipe.getSteps());

        String tips = recipe.getTips();
        if (tips != null && !tips.trim().isEmpty()) {
            tvDetailTipBody.setText(tips.trim());
            cardCookingTip.setVisibility(View.VISIBLE);
        } else {
            cardCookingTip.setVisibility(View.GONE);
        }

        bindSourceAttribution(recipe);
    }

    private void bindSourceAttribution(Recipe recipe) {
        String sourceTypeText = "wiki".equals(recipe.getSourceType())
                ? "Wikibooks (wiki)"
                : "Người dùng / Nội bộ (user)";
        tvDetailSourceType.setText("Phân loại nguồn: " + sourceTypeText);

        bindOptionalText(tvDetailSourceAuthor, "Tác giả: ", recipe.getSourceAuthor());
        bindOptionalText(tvDetailSourceLicense, "Giấy phép: ", recipe.getSourceLicense());
        bindOptionalText(tvDetailSourceChanges, "Nội dung chuyển thể: ", recipe.getSourceChanges());

        configureLinkButton(btnOpenSourceUrl, recipe.getSourceUrl());
        String sourceLicenseUrl = RecipeDisplayHelper.resolveLicenseUrl(recipe.getSourceLicense());
        configureLinkButton(btnOpenSourceLicense, sourceLicenseUrl);

        boolean hasImageAttribution = recipe.getImageUrl() != null
                && ((recipe.getImageSourceUrl() != null && !recipe.getImageSourceUrl().trim().isEmpty())
                || (recipe.getImageAuthor() != null && !recipe.getImageAuthor().trim().isEmpty())
                || (recipe.getImageLicense() != null && !recipe.getImageLicense().trim().isEmpty()));

        if (hasImageAttribution) {
            layoutImageAttribution.setVisibility(View.VISIBLE);
            bindOptionalText(tvDetailImageAuthor, "Tác giả ảnh: ", recipe.getImageAuthor());
            bindOptionalText(tvDetailImageLicense, "Giấy phép ảnh: ", recipe.getImageLicense());
            configureLinkButton(btnOpenImageSourceUrl, recipe.getImageSourceUrl());
            String imgLicenseUrl = RecipeDisplayHelper.resolveLicenseUrl(recipe.getImageLicense());
            configureLinkButton(btnOpenImageLicense, imgLicenseUrl);
        } else {
            layoutImageAttribution.setVisibility(View.GONE);
        }
        cardSourceAttribution.setVisibility(View.VISIBLE);
    }

    private void bindOptionalText(TextView view, String prefix, String value) {
        if (value != null && !value.trim().isEmpty()) {
            view.setText(prefix + value.trim());
            view.setVisibility(View.VISIBLE);
        } else {
            view.setVisibility(View.GONE);
        }
    }

    private void configureLinkButton(MaterialButton button, String url) {
        if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
            button.setVisibility(View.VISIBLE);
            button.setOnClickListener(v -> openExternalUrl(url));
        } else {
            button.setVisibility(View.GONE);
            button.setOnClickListener(null);
        }
    }

    private void openExternalUrl(String url) {
        try {
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(browserIntent);
        } catch (Exception e) {
            Toast.makeText(
                    RecipeDetailActivity.this,
                    "Không tìm thấy trình duyệt để mở liên kết.",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void showLoadingState() {
        layoutDetailLoading.setVisibility(View.VISIBLE);
        layoutDetailError.setVisibility(View.GONE);
    }

    private void showContentState() {
        layoutDetailLoading.setVisibility(View.GONE);
        layoutDetailError.setVisibility(View.GONE);
    }

    private void showErrorState(String message) {
        layoutDetailLoading.setVisibility(View.GONE);
        layoutDetailError.setVisibility(View.VISIBLE);
        tvDetailErrorMessage.setText(message);
    }
}

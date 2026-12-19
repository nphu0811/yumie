package com.example.yumie.activities;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.yumie.R;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.fragments.WheelCustomPickerBottomSheet;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeWheelConfigStore;
import com.example.yumie.utils.RecipeWheelHelper;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.views.RecipeWheelView;
import com.example.yumie.views.WheelConfettiView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Màn hình Vòng quay Yumie (Phase 9.2.2):
 * - Chế độ Tự động: ngẫu nhiên tối đa 8 món Public (ưu tiên món có ảnh), có Làm mới danh sách.
 * - Chế độ Tùy chỉnh: người dùng chọn 2–8 món, lưu riêng theo tài khoản bằng SharedPreferences.
 * - Kết quả dừng khớp tuyệt đối kim chỉ 12 giờ và hiển thị popup "Yumie đã chọn!".
 */
public class RecipeWheelActivity extends AppCompatActivity
        implements WheelCustomPickerBottomSheet.WheelPickerHost {

    private static final String REQUEST_TAG = "RecipeWheelActivity";
    private static final String STATE_CUSTOM_MODE = "state_custom_mode";
    private static final String STATE_SLICE_IDS = "state_slice_ids";
    private static final String STATE_ROTATION = "state_rotation";

    private TextView btnModeAuto;
    private TextView btnModeCustom;
    private TextView tvModeStatus;
    private LinearLayout layoutWheelStage;
    private LinearLayout layoutWheelLoading;
    private LinearLayout layoutWheelEmpty;
    private LinearLayout layoutWheelError;
    private TextView tvEmptyTitle;
    private TextView tvEmptyDesc;
    private MaterialButton btnEmptyAction;
    private TextView tvErrorMessage;
    private RecipeWheelView recipeWheelView;
    private MaterialButton btnSpin;
    private MaterialButton btnManageList;

    private RecipeDAO recipeDAO;
    private SessionHelper sessionHelper;
    private RecipeWheelConfigStore configStore;
    private final Random random = new Random();

    private final ArrayList<Recipe> fullPublicPool = new ArrayList<>();
    private final ArrayList<Recipe> activeWheelRecipes = new ArrayList<>();
    private final ArrayList<Recipe> autoWheelRecipes = new ArrayList<>();
    private final ArrayList<Recipe> customWheelRecipes = new ArrayList<>();

    private boolean isCustomMode = false;
    private boolean hasLoadedPool = false;
    private boolean isLoadingPool = false;
    private ArrayList<String> pendingRestoreSliceIds;
    private float pendingRestoreRotation = 0f;
    private Dialog activeResultDialog;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recipe_wheel);

        recipeDAO = new RecipeDAO(this);
        sessionHelper = new SessionHelper(this);
        configStore = new RecipeWheelConfigStore(this);

        if (savedInstanceState != null) {
            isCustomMode = savedInstanceState.getBoolean(STATE_CUSTOM_MODE, false);
            pendingRestoreSliceIds = savedInstanceState.getStringArrayList(STATE_SLICE_IDS);
            pendingRestoreRotation = savedInstanceState.getFloat(STATE_ROTATION, 0f);
        }

        bindViews();
        bindActions();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });

        updateModeToggleUi();
        loadPublicPool(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasLoadedPool && !recipeWheelView.isSpinning()) {
            // Đồng bộ lại danh sách tùy chỉnh khi người dùng đổi tài khoản hoặc cập nhật món ăn
            reconcileSavedCustomSelection(false);
            if (isCustomMode) {
                applyCurrentModeRecipes();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_CUSTOM_MODE, isCustomMode);
        ArrayList<String> ids = new ArrayList<>();
        for (int i = 0; i < activeWheelRecipes.size(); i++) {
            Recipe r = activeWheelRecipes.get(i);
            if (r != null && r.getId() != null) {
                ids.add(r.getId());
            }
        }
        outState.putStringArrayList(STATE_SLICE_IDS, ids);
        outState.putFloat(STATE_ROTATION, recipeWheelView.getRotationDegrees());
    }

    @Override
    protected void onDestroy() {
        if (recipeWheelView != null) {
            recipeWheelView.cancelSpin();
        }
        dismissResultDialogSafely();
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }

    private void bindViews() {
        btnModeAuto = findViewById(R.id.btnWheelModeAuto);
        btnModeCustom = findViewById(R.id.btnWheelModeCustom);
        tvModeStatus = findViewById(R.id.tvWheelModeStatus);
        layoutWheelStage = findViewById(R.id.layoutWheelStage);
        layoutWheelLoading = findViewById(R.id.layoutWheelLoading);
        layoutWheelEmpty = findViewById(R.id.layoutWheelEmpty);
        layoutWheelError = findViewById(R.id.layoutWheelError);
        tvEmptyTitle = findViewById(R.id.tvWheelEmptyTitle);
        tvEmptyDesc = findViewById(R.id.tvWheelEmptyDesc);
        btnEmptyAction = findViewById(R.id.btnWheelEmptyAction);
        tvErrorMessage = findViewById(R.id.tvWheelErrorMessage);
        recipeWheelView = findViewById(R.id.recipeWheelView);
        btnSpin = findViewById(R.id.btnWheelSpin);
        btnManageList = findViewById(R.id.btnWheelManageList);
    }

    private void bindActions() {
        findViewById(R.id.btnWheelBack).setOnClickListener(v -> handleBackNavigation());
        findViewById(R.id.btnWheelRetry).setOnClickListener(v -> loadPublicPool(true));

        btnModeAuto.setOnClickListener(v -> {
            if (isSpinningOrLoading() || !isCustomMode) {
                return;
            }
            isCustomMode = false;
            updateModeToggleUi();
            if (autoWheelRecipes.size() < RecipeWheelHelper.MIN_WHEEL_ITEMS && hasLoadedPool) {
                regenerateAutoSelection();
            }
            applyCurrentModeRecipes();
        });

        btnModeCustom.setOnClickListener(v -> {
            if (isSpinningOrLoading() || isCustomMode) {
                return;
            }
            isCustomMode = true;
            updateModeToggleUi();
            if (hasLoadedPool) {
                reconcileSavedCustomSelection(true);
            }
            applyCurrentModeRecipes();
        });

        btnSpin.setOnClickListener(v -> handleSpinClick());

        btnManageList.setOnClickListener(v -> {
            if (recipeWheelView.isSpinning()) {
                return;
            }
            if (isCustomMode) {
                openCustomPickerSheet();
            } else {
                refreshAutoList();
            }
        });

        btnEmptyAction.setOnClickListener(v -> {
            if (isCustomMode) {
                openCustomPickerSheet();
            } else {
                loadPublicPool(true);
            }
        });
    }

    private void handleBackNavigation() {
        if (recipeWheelView != null && recipeWheelView.isSpinning()) {
            recipeWheelView.cancelSpin();
        }
        finish();
    }

    private boolean isSpinningOrLoading() {
        return isLoadingPool || (recipeWheelView != null && recipeWheelView.isSpinning());
    }

    private void loadPublicPool(boolean forceReshuffleAuto) {
        if (isLoadingPool) {
            return;
        }
        isLoadingPool = true;
        showLoadingState();

        recipeDAO.getAllPublicRecipesForWheel(REQUEST_TAG, new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                isLoadingPool = false;
                hasLoadedPool = true;
                fullPublicPool.clear();
                fullPublicPool.addAll(RecipeWheelHelper.dedupeEligiblePublicRecipes(recipes));

                if (!forceReshuffleAuto && pendingRestoreSliceIds != null && !isCustomMode) {
                    ArrayList<Recipe> restored = resolveRecipesByIds(pendingRestoreSliceIds, fullPublicPool);
                    pendingRestoreSliceIds = null;
                    if (restored.size() >= RecipeWheelHelper.MIN_WHEEL_ITEMS) {
                        autoWheelRecipes.clear();
                        autoWheelRecipes.addAll(restored);
                    } else {
                        regenerateAutoSelection();
                    }
                } else {
                    regenerateAutoSelection();
                }

                reconcileSavedCustomSelection(true);
                applyCurrentModeRecipes();
                if (pendingRestoreRotation != 0f) {
                    recipeWheelView.setRotationDegrees(pendingRestoreRotation);
                    pendingRestoreRotation = 0f;
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                isLoadingPool = false;
                showErrorState(errorMessage);
            }
        });
    }

    private void regenerateAutoSelection() {
        autoWheelRecipes.clear();
        autoWheelRecipes.addAll(RecipeWheelHelper.pickAutoWheelRecipes(fullPublicPool, random));
    }

    private void reconcileSavedCustomSelection(boolean notifyIfRemoved) {
        String ownerKey = getCurrentWheelOwnerKey();
        ArrayList<String> savedIds = configStore.getCustomIds(ownerKey);
        RecipeWheelHelper.ReconcileResult result =
                RecipeWheelHelper.reconcileCustomSelection(savedIds, fullPublicPool);
        customWheelRecipes.clear();
        customWheelRecipes.addAll(result.validRecipes);

        if (result.removedCount > 0) {
            configStore.saveCustomIds(ownerKey, result.validIds);
            if (notifyIfRemoved && isCustomMode) {
                Toast.makeText(this, R.string.wheel_toast_custom_removed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void applyCurrentModeRecipes() {
        if (!hasLoadedPool) {
            return;
        }
        activeWheelRecipes.clear();
        activeWheelRecipes.addAll(isCustomMode ? customWheelRecipes : autoWheelRecipes);

        if (activeWheelRecipes.size() >= RecipeWheelHelper.MIN_WHEEL_ITEMS) {
            showWheelStage();
            recipeWheelView.setRecipes(activeWheelRecipes);
            if (isCustomMode) {
                tvModeStatus.setText(getString(R.string.wheel_info_custom_count, activeWheelRecipes.size()));
                btnManageList.setText(getString(R.string.wheel_btn_customize_list, activeWheelRecipes.size()));
            } else {
                tvModeStatus.setText(getString(R.string.wheel_info_auto_count, activeWheelRecipes.size()));
                btnManageList.setText(R.string.wheel_btn_refresh_list);
            }
            setControlsEnabledForSpin(true);
        } else {
            showEmptyState();
        }
    }

    private void refreshAutoList() {
        if (!hasLoadedPool || recipeWheelView.isSpinning()) {
            return;
        }
        regenerateAutoSelection();
        applyCurrentModeRecipes();
    }

    private void handleSpinClick() {
        if (recipeWheelView.isSpinning() || activeWheelRecipes.size() < RecipeWheelHelper.MIN_WHEEL_ITEMS) {
            return;
        }
        dismissResultDialogSafely();

        RecipeWheelHelper.SpinTarget target = RecipeWheelHelper.computeSpinTarget(
                activeWheelRecipes.size(),
                recipeWheelView.getRotationDegrees(),
                random
        );

        setControlsEnabledForSpin(false);
        boolean started = recipeWheelView.spinToTarget(target, new RecipeWheelView.SpinListener() {
            @Override
            public void onSpinFinished(int winnerIndex, Recipe winningRecipe) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setControlsEnabledForSpin(true);
                showWinnerDialog(winningRecipe);
            }

            @Override
            public void onSpinCancelled() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setControlsEnabledForSpin(true);
            }
        });
        if (!started) {
            setControlsEnabledForSpin(true);
        }
    }

    private void setControlsEnabledForSpin(boolean enabled) {
        btnSpin.setEnabled(enabled);
        btnSpin.setText(enabled ? R.string.wheel_btn_spin : R.string.wheel_btn_spinning);
        btnManageList.setEnabled(enabled);
        btnModeAuto.setEnabled(enabled);
        btnModeCustom.setEnabled(enabled);
    }

    private void showWinnerDialog(@Nullable Recipe winner) {
        if (winner == null || isFinishing() || isDestroyed()) {
            return;
        }
        dismissResultDialogSafely();

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_wheel_result, null, false);
        WheelConfettiView confettiView = dialogView.findViewById(R.id.viewWheelResultConfetti);
        ShapeableImageView ivPhoto = dialogView.findViewById(R.id.ivWheelResultPhoto);
        TextView tvTitle = dialogView.findViewById(R.id.tvWheelResultTitle);
        TextView tvTime = dialogView.findViewById(R.id.tvWheelResultTime);
        TextView tvDiff = dialogView.findViewById(R.id.tvWheelResultDifficulty);
        TextView tvDesc = dialogView.findViewById(R.id.tvWheelResultDescription);
        MaterialButton btnView = dialogView.findViewById(R.id.btnWheelResultViewRecipe);
        MaterialButton btnAgain = dialogView.findViewById(R.id.btnWheelResultSpinAgain);
        MaterialButton btnChangeList = dialogView.findViewById(R.id.btnWheelResultChangeList);

        PicassoHelper.loadRecipeImage(this, winner.getImageUrl(), ivPhoto);
        tvTitle.setText(winner.getTitle());
        tvTime.setText(RecipeDisplayHelper.formatTotalTime(winner.getTotalMinutes(), winner.isTimeIsEstimate()));
        tvDiff.setText(RecipeDisplayHelper.getDifficultyLabel(winner.getDifficulty()));

        String desc = winner.getDescription();
        if (desc == null || desc.trim().isEmpty()) {
            tvDesc.setVisibility(View.GONE);
        } else {
            tvDesc.setVisibility(View.VISIBLE);
            tvDesc.setText(desc.trim());
        }

        btnChangeList.setText(isCustomMode ? R.string.wheel_result_edit_custom : R.string.wheel_result_refresh_auto);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.setOnDismissListener(d -> confettiView.cancelBurst());

        btnView.setOnClickListener(v -> {
            dismissResultDialogSafely();
            Intent intent = new Intent(RecipeWheelActivity.this, RecipeDetailActivity.class);
            intent.putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, winner.getId());
            startActivity(intent);
        });

        btnAgain.setOnClickListener(v -> dismissResultDialogSafely());

        btnChangeList.setOnClickListener(v -> {
            dismissResultDialogSafely();
            if (isCustomMode) {
                openCustomPickerSheet();
            } else {
                refreshAutoList();
            }
        });

        activeResultDialog = dialog;
        dialog.show();
        confettiView.playBurst();
    }

    private void dismissResultDialogSafely() {
        if (activeResultDialog != null) {
            if (activeResultDialog.isShowing()) {
                activeResultDialog.dismiss();
            }
            activeResultDialog = null;
        }
    }

    private void openCustomPickerSheet() {
        if (!hasLoadedPool || isFinishing() || isDestroyed()) {
            return;
        }
        if (getSupportFragmentManager().findFragmentByTag(WheelCustomPickerBottomSheet.TAG) != null) {
            return;
        }
        ArrayList<String> selectedIds = new ArrayList<>();
        for (int i = 0; i < customWheelRecipes.size(); i++) {
            Recipe r = customWheelRecipes.get(i);
            if (r != null && r.getId() != null) {
                selectedIds.add(r.getId());
            }
        }
        WheelCustomPickerBottomSheet.newInstance(selectedIds)
                .show(getSupportFragmentManager(), WheelCustomPickerBottomSheet.TAG);
    }

    @Override
    public ArrayList<Recipe> getWheelPublicPool() {
        return new ArrayList<>(fullPublicPool);
    }

    @Override
    public void onCustomWheelSelectionConfirmed(ArrayList<Recipe> selectedRecipes) {
        ArrayList<Recipe> cleaned = RecipeWheelHelper.dedupeEligiblePublicRecipes(selectedRecipes);
        ArrayList<String> ids = new ArrayList<>();
        for (int i = 0; i < cleaned.size() && ids.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS; i++) {
            ids.add(cleaned.get(i).getId().trim());
        }
        configStore.saveCustomIds(getCurrentWheelOwnerKey(), ids);
        customWheelRecipes.clear();
        for (int i = 0; i < cleaned.size() && customWheelRecipes.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS; i++) {
            customWheelRecipes.add(cleaned.get(i));
        }
        isCustomMode = true;
        updateModeToggleUi();
        applyCurrentModeRecipes();
    }

    private String getCurrentWheelOwnerKey() {
        if (sessionHelper != null && sessionHelper.hasSavedSession()) {
            String uid = sessionHelper.getUserId();
            if (uid != null && !uid.trim().isEmpty()) {
                return uid.trim();
            }
        }
        return "guest";
    }

    private ArrayList<Recipe> resolveRecipesByIds(List<String> ids, List<Recipe> pool) {
        Map<String, Recipe> byId = new HashMap<>();
        for (int i = 0; i < pool.size(); i++) {
            Recipe r = pool.get(i);
            if (r != null && r.getId() != null) {
                byId.put(r.getId().trim(), r);
            }
        }
        ArrayList<Recipe> result = new ArrayList<>();
        for (int i = 0; i < ids.size() && result.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS; i++) {
            Recipe matched = byId.get(ids.get(i));
            if (matched != null) {
                result.add(matched);
            }
        }
        return result;
    }

    private void updateModeToggleUi() {
        if (isCustomMode) {
            btnModeAuto.setBackgroundResource(R.drawable.bg_category_inactive);
            btnModeAuto.setTextColor(ContextCompat.getColor(this, R.color.yumie_text_primary));
            btnModeCustom.setBackgroundResource(R.drawable.bg_category_active);
            btnModeCustom.setTextColor(ContextCompat.getColor(this, R.color.yumie_text_on_primary));
        } else {
            btnModeAuto.setBackgroundResource(R.drawable.bg_category_active);
            btnModeAuto.setTextColor(ContextCompat.getColor(this, R.color.yumie_text_on_primary));
            btnModeCustom.setBackgroundResource(R.drawable.bg_category_inactive);
            btnModeCustom.setTextColor(ContextCompat.getColor(this, R.color.yumie_text_primary));
        }
    }

    private void showLoadingState() {
        tvModeStatus.setVisibility(View.GONE);
        layoutWheelStage.setVisibility(View.GONE);
        layoutWheelEmpty.setVisibility(View.GONE);
        layoutWheelError.setVisibility(View.GONE);
        layoutWheelLoading.setVisibility(View.VISIBLE);
    }

    private void showWheelStage() {
        layoutWheelLoading.setVisibility(View.GONE);
        layoutWheelEmpty.setVisibility(View.GONE);
        layoutWheelError.setVisibility(View.GONE);
        tvModeStatus.setVisibility(View.VISIBLE);
        layoutWheelStage.setVisibility(View.VISIBLE);
    }

    private void showEmptyState() {
        layoutWheelLoading.setVisibility(View.GONE);
        layoutWheelStage.setVisibility(View.GONE);
        layoutWheelError.setVisibility(View.GONE);
        layoutWheelEmpty.setVisibility(View.VISIBLE);
        if (isCustomMode) {
            tvModeStatus.setVisibility(View.VISIBLE);
            tvModeStatus.setText(R.string.wheel_info_custom_need_more);
            tvEmptyTitle.setText(R.string.wheel_custom_empty_title);
            tvEmptyDesc.setText(R.string.wheel_custom_empty_desc);
            btnEmptyAction.setText(R.string.wheel_btn_pick_custom_empty);
            btnEmptyAction.setEnabled(fullPublicPool.size() >= RecipeWheelHelper.MIN_WHEEL_ITEMS);
        } else {
            tvModeStatus.setVisibility(View.GONE);
            tvEmptyTitle.setText(R.string.wheel_empty_title);
            tvEmptyDesc.setText(R.string.wheel_empty_desc);
            btnEmptyAction.setText(R.string.wheel_retry);
            btnEmptyAction.setEnabled(true);
        }
    }

    private void showErrorState(@Nullable String message) {
        tvModeStatus.setVisibility(View.GONE);
        layoutWheelLoading.setVisibility(View.GONE);
        layoutWheelStage.setVisibility(View.GONE);
        layoutWheelEmpty.setVisibility(View.GONE);
        layoutWheelError.setVisibility(View.VISIBLE);
        tvErrorMessage.setText(message != null && !message.trim().isEmpty()
                ? message
                : getString(R.string.wheel_error_title));
    }
}

package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.utils.RecipeFilterHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;

/**
 * Màn hình Bộ lọc nâng cao (FilterActivity):
 * - Chọn Danh mục, Thời gian nấu, Độ khó, Chi phí và Nhóm nguyên liệu (tổ hợp AND).
 * - Đặt lại xóa sạch lựa chọn lọc; Back hủy thay đổi; Xác nhận trả FilterState về cho Explore/Home.
 */
public class FilterActivity extends AppCompatActivity {

    private ChipGroup chipGroupCategory;
    private ChipGroup chipGroupTime;
    private ChipGroup chipGroupDiff;
    private ChipGroup chipGroupCost;
    private ChipGroup chipGroupIngredient;

    private RecipeFilterHelper.FilterState workingState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_filter);

        workingState = RecipeFilterHelper.FilterState.fromIntent(getIntent());

        bindViews();
        applyStateToUi(workingState);
        setupListeners();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
    }

    private void bindViews() {
        chipGroupCategory = findViewById(R.id.chipGroupFilterCategory);
        chipGroupTime = findViewById(R.id.chipGroupFilterTime);
        chipGroupDiff = findViewById(R.id.chipGroupFilterDiff);
        chipGroupCost = findViewById(R.id.chipGroupFilterCost);
        chipGroupIngredient = findViewById(R.id.chipGroupFilterIngredient);
    }

    private void setupListeners() {
        View btnBack = findViewById(R.id.btnFilterBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                setResult(RESULT_CANCELED);
                finish();
            });
        }

        MaterialButton btnReset = findViewById(R.id.btnFilterReset);
        if (btnReset != null) {
            btnReset.setOnClickListener(v -> {
                workingState.resetFiltersKeepQuery();
                applyStateToUi(workingState);
            });
        }

        MaterialButton btnConfirm = findViewById(R.id.btnFilterConfirm);
        if (btnConfirm != null) {
            btnConfirm.setOnClickListener(v -> {
                RecipeFilterHelper.FilterState selected = readStateFromUi();
                Intent result = selected.writeToIntent(new Intent());
                setResult(RESULT_OK, result);
                finish();
            });
        }
    }

    private void applyStateToUi(RecipeFilterHelper.FilterState state) {
        String cat = state.category != null ? state.category : RecipeFilterHelper.CATEGORY_ALL;
        if (RecipeFilterHelper.CATEGORY_FAST_FOOD.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatFastFood);
        } else if (RecipeFilterHelper.CATEGORY_SNACK.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatSnack);
        } else if (RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatNoodles);
        } else if (RecipeFilterHelper.CATEGORY_RICE.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatRice);
        } else if (RecipeFilterHelper.CATEGORY_VEGAN.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatVegan);
        } else if (RecipeFilterHelper.CATEGORY_NUTRITIOUS.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatNutritious);
        } else if (RecipeFilterHelper.CATEGORY_DESSERT.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatDessert);
        } else if (RecipeFilterHelper.CATEGORY_MAIN.equals(cat)) {
            chipGroupCategory.check(R.id.chipFilterCatMain);
        } else if (RecipeFilterHelper.CATEGORY_SOUP.equals(cat) || state.isSoupOnly) {
            chipGroupCategory.check(R.id.chipFilterCatSoup);
        } else {
            chipGroupCategory.check(R.id.chipFilterCatAll);
        }

        String time = state.timeFilter != null ? state.timeFilter : RecipeFilterHelper.TIME_ALL;
        if (RecipeFilterHelper.TIME_UNDER_30.equals(time)) {
            chipGroupTime.check(R.id.chipFilterTimeUnder30);
        } else if (RecipeFilterHelper.TIME_30_60.equals(time)) {
            chipGroupTime.check(R.id.chipFilterTime30to60);
        } else if (RecipeFilterHelper.TIME_OVER_60.equals(time)) {
            chipGroupTime.check(R.id.chipFilterTimeOver60);
        } else {
            chipGroupTime.check(R.id.chipFilterTimeAll);
        }

        String diff = state.difficulty != null ? state.difficulty : "";
        if ("de".equals(diff)) {
            chipGroupDiff.check(R.id.chipFilterDiffEasy);
        } else if ("trung_binh".equals(diff)) {
            chipGroupDiff.check(R.id.chipFilterDiffMedium);
        } else if ("kho".equals(diff)) {
            chipGroupDiff.check(R.id.chipFilterDiffHard);
        } else {
            chipGroupDiff.check(R.id.chipFilterDiffAll);
        }

        String cost = state.costLevel != null ? state.costLevel : "";
        if ("thap".equals(cost)) {
            chipGroupCost.check(R.id.chipFilterCostLow);
        } else if ("vua".equals(cost)) {
            chipGroupCost.check(R.id.chipFilterCostMedium);
        } else if ("cao".equals(cost)) {
            chipGroupCost.check(R.id.chipFilterCostHigh);
        } else {
            chipGroupCost.check(R.id.chipFilterCostAll);
        }

        String ing = state.ingredientGroup != null ? state.ingredientGroup : "";
        if ("thit".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngMeat);
        } else if ("ga".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngChicken);
        } else if ("ca".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngFish);
        } else if ("trung".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngEgg);
        } else if ("rau".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngVeggie);
        } else if ("dau_hu".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngTofu);
        } else if ("ca_chua".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngTomato);
        } else if ("mi_bun".equals(ing)) {
            chipGroupIngredient.check(R.id.chipFilterIngNoodle);
        } else {
            chipGroupIngredient.check(R.id.chipFilterIngAll);
        }
    }

    private RecipeFilterHelper.FilterState readStateFromUi() {
        RecipeFilterHelper.FilterState out = workingState.copy();
        int catId = chipGroupCategory.getCheckedChipId();
        out.isSoupOnly = false;
        if (catId == R.id.chipFilterCatFastFood) {
            out.category = RecipeFilterHelper.CATEGORY_FAST_FOOD;
        } else if (catId == R.id.chipFilterCatSnack) {
            out.category = RecipeFilterHelper.CATEGORY_SNACK;
        } else if (catId == R.id.chipFilterCatNoodles) {
            out.category = RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE;
        } else if (catId == R.id.chipFilterCatRice) {
            out.category = RecipeFilterHelper.CATEGORY_RICE;
        } else if (catId == R.id.chipFilterCatVegan) {
            out.category = RecipeFilterHelper.CATEGORY_VEGAN;
        } else if (catId == R.id.chipFilterCatNutritious) {
            out.category = RecipeFilterHelper.CATEGORY_NUTRITIOUS;
        } else if (catId == R.id.chipFilterCatDessert) {
            out.category = RecipeFilterHelper.CATEGORY_DESSERT;
        } else if (catId == R.id.chipFilterCatMain) {
            out.category = RecipeFilterHelper.CATEGORY_MAIN;
        } else if (catId == R.id.chipFilterCatSoup) {
            out.category = RecipeFilterHelper.CATEGORY_SOUP;
            out.isSoupOnly = true;
        } else {
            out.category = RecipeFilterHelper.CATEGORY_ALL;
        }

        int timeId = chipGroupTime.getCheckedChipId();
        if (timeId == R.id.chipFilterTimeUnder30) {
            out.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
        } else if (timeId == R.id.chipFilterTime30to60) {
            out.timeFilter = RecipeFilterHelper.TIME_30_60;
        } else if (timeId == R.id.chipFilterTimeOver60) {
            out.timeFilter = RecipeFilterHelper.TIME_OVER_60;
        } else {
            out.timeFilter = RecipeFilterHelper.TIME_ALL;
        }

        int diffId = chipGroupDiff.getCheckedChipId();
        if (diffId == R.id.chipFilterDiffEasy) {
            out.difficulty = "de";
        } else if (diffId == R.id.chipFilterDiffMedium) {
            out.difficulty = "trung_binh";
        } else if (diffId == R.id.chipFilterDiffHard) {
            out.difficulty = "kho";
        } else {
            out.difficulty = "";
        }

        int costId = chipGroupCost.getCheckedChipId();
        if (costId == R.id.chipFilterCostLow) {
            out.costLevel = "thap";
        } else if (costId == R.id.chipFilterCostMedium) {
            out.costLevel = "vua";
        } else if (costId == R.id.chipFilterCostHigh) {
            out.costLevel = "cao";
        } else {
            out.costLevel = "";
        }

        int ingId = chipGroupIngredient.getCheckedChipId();
        if (ingId == R.id.chipFilterIngMeat) {
            out.ingredientGroup = "thit";
        } else if (ingId == R.id.chipFilterIngChicken) {
            out.ingredientGroup = "ga";
        } else if (ingId == R.id.chipFilterIngFish) {
            out.ingredientGroup = "ca";
        } else if (ingId == R.id.chipFilterIngEgg) {
            out.ingredientGroup = "trung";
        } else if (ingId == R.id.chipFilterIngVeggie) {
            out.ingredientGroup = "rau";
        } else if (ingId == R.id.chipFilterIngTofu) {
            out.ingredientGroup = "dau_hu";
        } else if (ingId == R.id.chipFilterIngTomato) {
            out.ingredientGroup = "ca_chua";
        } else if (ingId == R.id.chipFilterIngNoodle) {
            out.ingredientGroup = "mi_bun";
        } else {
            out.ingredientGroup = "";
        }

        return out;
    }
}

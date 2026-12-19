package com.example.yumie.utils;

import android.content.Intent;
import android.os.Bundle;

import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Helper chuẩn hóa tìm kiếm tiếng Việt (có/không dấu) và lọc công thức đa nhóm điều kiện (AND)
 * cho ExploreFragment, FilterActivity và HomeFragment.
 */
public final class RecipeFilterHelper {

    public static final String CATEGORY_ALL = "all";
    public static final String CATEGORY_FAST_FOOD = "thuc_an_nhanh";
    public static final String CATEGORY_SNACK = "an_vat";
    public static final String CATEGORY_NOODLES_PORRIDGE = "bun_pho_mi_chao";
    public static final String CATEGORY_RICE = "com";
    public static final String CATEGORY_VEGAN = "mon_chay";
    public static final String CATEGORY_NUTRITIOUS = "mon_dinh_duong";
    public static final String CATEGORY_DESSERT = "trang_mieng";
    public static final String CATEGORY_MAIN = "mon_chinh";

    // Bộ lọc nhanh / Home section shortcuts (không phải 7 danh mục cơ sở)
    public static final String CATEGORY_SOUP = "canh";
    public static final String CATEGORY_MEAT = "mon_thit";
    public static final String CATEGORY_QUICK = "nhanh";

    // Hằng số tương thích cũ cho Recommendation / unit test
    public static final String CATEGORY_BREAKFAST = "sang";
    public static final String CATEGORY_LUNCH = "trua";
    public static final String CATEGORY_DINNER = "toi";

    public static final String TIME_ALL = "";
    public static final String TIME_UNDER_30 = "under_30";
    public static final String TIME_30_60 = "30_60";
    public static final String TIME_OVER_60 = "over_60";

    public static final String EXTRA_QUERY = "extra_filter_query";
    public static final String EXTRA_CATEGORY = "extra_filter_category";
    public static final String EXTRA_TIME = "extra_filter_time";
    public static final String EXTRA_DIFFICULTY = "extra_filter_difficulty";
    public static final String EXTRA_COST = "extra_filter_cost";
    public static final String EXTRA_INGREDIENT_GROUP = "extra_filter_ingredient_group";
    public static final String EXTRA_IS_SOUP_ONLY = "extra_filter_is_soup_only";

    public static final List<String> ASSIGNABLE_CATEGORIES = Arrays.asList(
            CATEGORY_FAST_FOOD,
            CATEGORY_SNACK,
            CATEGORY_NOODLES_PORRIDGE,
            CATEGORY_RICE,
            CATEGORY_VEGAN,
            CATEGORY_NUTRITIOUS,
            CATEGORY_DESSERT,
            CATEGORY_MAIN
    );

    public static class FilterState {
        public String query = "";
        public String category = CATEGORY_ALL;
        public String timeFilter = TIME_ALL;
        public String difficulty = "";
        public String costLevel = "";
        public String ingredientGroup = "";
        public boolean isSoupOnly = false;

        public FilterState() {
        }

        public FilterState copy() {
            FilterState copy = new FilterState();
            copy.query = query != null ? query : "";
            copy.category = category != null && !category.isEmpty() ? category : CATEGORY_ALL;
            copy.timeFilter = timeFilter != null ? timeFilter : TIME_ALL;
            copy.difficulty = difficulty != null ? difficulty : "";
            copy.costLevel = costLevel != null ? costLevel : "";
            copy.ingredientGroup = ingredientGroup != null ? ingredientGroup : "";
            copy.isSoupOnly = isSoupOnly;
            return copy;
        }

        public void resetFiltersKeepQuery() {
            category = CATEGORY_ALL;
            timeFilter = TIME_ALL;
            difficulty = "";
            costLevel = "";
            ingredientGroup = "";
            isSoupOnly = false;
        }

        public boolean hasQuery() {
            return query != null && !query.trim().isEmpty();
        }

        public boolean hasActiveFilters() {
            return countActiveFilters() > 0;
        }

        public boolean isSearchOrFilterActive() {
            return hasQuery() || hasActiveFilters();
        }

        public int countActiveFilters() {
            int count = 0;
            if (category != null && !category.isEmpty() && !CATEGORY_ALL.equals(category)) {
                count++;
            }
            if (timeFilter != null && !timeFilter.isEmpty()) {
                count++;
            }
            if (difficulty != null && !difficulty.isEmpty()) {
                count++;
            }
            if (costLevel != null && !costLevel.isEmpty()) {
                count++;
            }
            if (ingredientGroup != null && !ingredientGroup.isEmpty()) {
                count++;
            }
            if (isSoupOnly && !CATEGORY_SOUP.equals(category)) {
                count++;
            }
            return count;
        }

        public Intent writeToIntent(Intent intent) {
            intent.putExtra(EXTRA_QUERY, query != null ? query : "");
            intent.putExtra(EXTRA_CATEGORY, category != null ? category : CATEGORY_ALL);
            intent.putExtra(EXTRA_TIME, timeFilter != null ? timeFilter : TIME_ALL);
            intent.putExtra(EXTRA_DIFFICULTY, difficulty != null ? difficulty : "");
            intent.putExtra(EXTRA_COST, costLevel != null ? costLevel : "");
            intent.putExtra(EXTRA_INGREDIENT_GROUP, ingredientGroup != null ? ingredientGroup : "");
            intent.putExtra(EXTRA_IS_SOUP_ONLY, isSoupOnly);
            return intent;
        }

        public static FilterState fromIntent(Intent intent) {
            FilterState state = new FilterState();
            if (intent == null) {
                return state;
            }
            Bundle extras = intent.getExtras();
            return fromBundle(extras);
        }

        public static FilterState fromBundle(Bundle bundle) {
            FilterState state = new FilterState();
            if (bundle == null) {
                return state;
            }
            state.query = bundle.getString(EXTRA_QUERY, "");
            String cat = bundle.getString(EXTRA_CATEGORY, CATEGORY_ALL);
            state.category = (cat == null || cat.trim().isEmpty()) ? CATEGORY_ALL : cat.trim();
            state.timeFilter = safeStr(bundle.getString(EXTRA_TIME, TIME_ALL));
            state.difficulty = safeStr(bundle.getString(EXTRA_DIFFICULTY, ""));
            state.costLevel = safeStr(bundle.getString(EXTRA_COST, ""));
            state.ingredientGroup = safeStr(bundle.getString(EXTRA_INGREDIENT_GROUP, ""));
            state.isSoupOnly = bundle.getBoolean(EXTRA_IS_SOUP_ONLY, false);
            return state;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FilterState)) return false;
            FilterState other = (FilterState) o;
            return isSoupOnly == other.isSoupOnly
                    && Objects.equals(safeStr(query), safeStr(other.query))
                    && Objects.equals(
                            category == null || category.isEmpty() ? CATEGORY_ALL : category,
                            other.category == null || other.category.isEmpty() ? CATEGORY_ALL : other.category
                    )
                    && Objects.equals(safeStr(timeFilter), safeStr(other.timeFilter))
                    && Objects.equals(safeStr(difficulty), safeStr(other.difficulty))
                    && Objects.equals(safeStr(costLevel), safeStr(other.costLevel))
                    && Objects.equals(safeStr(ingredientGroup), safeStr(other.ingredientGroup));
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    safeStr(query),
                    category,
                    safeStr(timeFilter),
                    safeStr(difficulty),
                    safeStr(costLevel),
                    safeStr(ingredientGroup),
                    isSoupOnly
            );
        }

        private static String safeStr(String s) {
            return s == null ? "" : s.trim();
        }
    }

    private RecipeFilterHelper() {
    }

    /**
     * Chuẩn hóa chuỗi tiếng Việt về chữ thường không dấu (kể cả đ -> d) và gộp khoảng trắng.
     */
    public static String normalizeVietnamese(String input) {
        if (input == null) {
            return "";
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String replaced = trimmed
                .replace('đ', 'd')
                .replace('Đ', 'd');
        String decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String stripped = decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return stripped.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    public static ArrayList<Recipe> filterByState(List<Recipe> sourceRecipes, FilterState state) {
        ArrayList<Recipe> results = new ArrayList<>();
        if (sourceRecipes == null || sourceRecipes.isEmpty()) {
            return results;
        }
        FilterState effective = state != null ? state : new FilterState();
        String normalizedQuery = normalizeVietnamese(effective.query);
        for (int i = 0; i < sourceRecipes.size(); i++) {
            Recipe recipe = sourceRecipes.get(i);
            if (recipe == null) {
                continue;
            }
            if (!matchesSearchQuery(recipe, normalizedQuery)) {
                continue;
            }
            if (!matchesCategory(recipe, effective.category)) {
                continue;
            }
            if (!matchesTimeFilter(recipe, effective.timeFilter)) {
                continue;
            }
            if (effective.difficulty != null && !effective.difficulty.isEmpty()
                    && !effective.difficulty.equals(recipe.getDifficulty())) {
                continue;
            }
            if (effective.costLevel != null && !effective.costLevel.isEmpty()
                    && !effective.costLevel.equals(recipe.getCostLevel())) {
                continue;
            }
            if (effective.isSoupOnly && !recipe.isSoup() && !"mon_nuoc".equals(recipe.getDishType())) {
                continue;
            }
            if (effective.ingredientGroup != null && !effective.ingredientGroup.isEmpty()
                    && !containsIngredientGroup(recipe, effective.ingredientGroup)) {
                continue;
            }
            results.add(recipe);
        }
        return results;
    }

    /**
     * Giữ overload tương thích với bộ unit test Explore cũ (không còn lọc hasImage trên UI).
     */
    public static ArrayList<Recipe> filterExploreRecipes(
            List<Recipe> sourceRecipes,
            String rawQuery,
            String categoryCode,
            boolean filterUnder30Minutes,
            boolean filterEasyDifficulty,
            boolean filterBudgetCost,
            boolean filterHasImage
    ) {
        ArrayList<Recipe> results = new ArrayList<>();
        if (sourceRecipes == null || sourceRecipes.isEmpty()) {
            return results;
        }
        String normalizedQuery = normalizeVietnamese(rawQuery);
        for (int i = 0; i < sourceRecipes.size(); i++) {
            Recipe recipe = sourceRecipes.get(i);
            if (recipe == null) {
                continue;
            }
            if (!matchesSearchQuery(recipe, normalizedQuery)) {
                continue;
            }
            if (!matchesCategory(recipe, categoryCode)) {
                continue;
            }
            if (!matchesQuickFilters(
                    recipe,
                    filterUnder30Minutes,
                    filterEasyDifficulty,
                    filterBudgetCost,
                    filterHasImage
            )) {
                continue;
            }
            results.add(recipe);
        }
        return results;
    }

    public static boolean matchesSearchQuery(Recipe recipe, String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isEmpty()) {
            return true;
        }
        String normalizedTitle = normalizeVietnamese(recipe.getTitle());
        if (normalizedTitle.contains(normalizedQuery)) {
            return true;
        }
        ArrayList<RecipeIngredient> ings = recipe.getIngredients();
        if (ings != null) {
            for (int i = 0; i < ings.size(); i++) {
                RecipeIngredient ri = ings.get(i);
                Ingredient ing = ri != null ? ri.getIngredient() : null;
                if (ing != null && normalizeVietnamese(ing.getName()).contains(normalizedQuery)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean matchesCategory(Recipe recipe, String categoryCode) {
        if (recipe == null) {
            return false;
        }
        if (categoryCode == null || categoryCode.trim().isEmpty() || CATEGORY_ALL.equals(categoryCode)) {
            return true;
        }
        switch (categoryCode.trim()) {
            case CATEGORY_BREAKFAST:
                return containsMealType(recipe, "sang");
            case CATEGORY_LUNCH:
                return containsMealType(recipe, "trua");
            case CATEGORY_DINNER:
                return containsMealType(recipe, "toi");
            case CATEGORY_QUICK:
                return recipe.getTotalMinutes() != null && recipe.getTotalMinutes() <= 30;
            case CATEGORY_VEGAN:
                return CATEGORY_VEGAN.equals(recipe.getCategory())
                        || "mon_chay".equals(recipe.getDishType());
            case CATEGORY_SOUP:
                return recipe.isSoup() || "mon_nuoc".equals(recipe.getDishType());
            case CATEGORY_MEAT:
                return containsIngredientGroup(recipe, "thit")
                        || containsIngredientGroup(recipe, "ga");
            case CATEGORY_FAST_FOOD:
            case CATEGORY_SNACK:
            case CATEGORY_NOODLES_PORRIDGE:
            case CATEGORY_RICE:
            case CATEGORY_NUTRITIOUS:
            case CATEGORY_DESSERT:
            case CATEGORY_MAIN:
                return categoryCode.trim().equals(recipe.getCategory());
            default:
                return true;
        }
    }

    public static boolean matchesTimeFilter(Recipe recipe, String timeFilter) {
        if (timeFilter == null || timeFilter.trim().isEmpty()) {
            return true;
        }
        Integer total = recipe != null ? recipe.getTotalMinutes() : null;
        if (total == null) {
            // Thời gian NULL không bao giờ bị coi là 0 phút
            return false;
        }
        switch (timeFilter.trim()) {
            case TIME_UNDER_30:
                return total < 30;
            case TIME_30_60:
                return total >= 30 && total <= 60;
            case TIME_OVER_60:
                return total > 60;
            default:
                return true;
        }
    }

    public static boolean matchesQuickFilters(
            Recipe recipe,
            boolean filterUnder30Minutes,
            boolean filterEasyDifficulty,
            boolean filterBudgetCost,
            boolean filterHasImage
    ) {
        if (filterUnder30Minutes && !matchesTimeFilter(recipe, TIME_UNDER_30)) {
            return false;
        }
        if (filterEasyDifficulty && !"de".equals(recipe.getDifficulty())) {
            return false;
        }
        if (filterBudgetCost && !"thap".equals(recipe.getCostLevel())) {
            return false;
        }
        if (filterHasImage) {
            String imageUrl = recipe.getImageUrl();
            if (imageUrl == null || imageUrl.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsIngredientGroup(Recipe recipe, String group) {
        ArrayList<RecipeIngredient> list = recipe.getIngredients();
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            RecipeIngredient ri = list.get(i);
            Ingredient ing = ri != null ? ri.getIngredient() : null;
            if (ing != null && group.equals(ing.getIngredientGroup())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsMealType(Recipe recipe, String mealCode) {
        ArrayList<String> meals = recipe.getMealTypes();
        if (meals == null || meals.isEmpty()) {
            return false;
        }
        for (int i = 0; i < meals.size(); i++) {
            if (mealCode.equals(meals.get(i))) {
                return true;
            }
        }
        return false;
    }
}

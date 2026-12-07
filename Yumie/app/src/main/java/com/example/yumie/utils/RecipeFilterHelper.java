package com.example.yumie.utils;

import com.example.yumie.models.Recipe;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Helper chuẩn hóa tìm kiếm tiếng Việt (có dấu/không dấu, xử lý đ/Đ, khoảng trắng)
 * và lọc công thức trong bộ nhớ cho màn hình Explore theo dữ liệu thật của Schema V2.
 */
public final class RecipeFilterHelper {

    public static final String CATEGORY_ALL = "all";
    public static final String CATEGORY_BREAKFAST = "breakfast";
    public static final String CATEGORY_LUNCH = "lunch";
    public static final String CATEGORY_DINNER = "dinner";
    public static final String CATEGORY_QUICK = "quick";
    public static final String CATEGORY_VEGAN = "vegan";
    public static final String CATEGORY_SOUP = "soup";

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");

    private RecipeFilterHelper() {
    }

    /**
     * Chuẩn hóa chuỗi tiếng Việt thành chữ thường không dấu, rút gọn khoảng trắng.
     */
    public static String normalizeVietnamese(String input) {
        if (input == null) {
            return "";
        }
        String trimmed = MULTI_WHITESPACE.matcher(input.trim()).replaceAll(" ");
        if (trimmed.isEmpty()) {
            return "";
        }
        String replacedD = trimmed.replace('đ', 'd').replace('Đ', 'D');
        String decomposed = Normalizer.normalize(replacedD, Normalizer.Form.NFD);
        String stripped = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        return stripped.toLowerCase(Locale.ROOT);
    }

    /**
     * Lọc danh sách gốc sang danh sách kết quả mới bằng phép kết hợp AND; không sửa danh sách gốc.
     */
    public static ArrayList<Recipe> filterExploreRecipes(
            ArrayList<Recipe> sourceList,
            String searchQuery,
            String categoryCode,
            boolean filterUnder30Minutes,
            boolean filterEasyDifficulty,
            boolean filterBudgetCost,
            boolean filterHasImage
    ) {
        ArrayList<Recipe> results = new ArrayList<>();
        if (sourceList == null || sourceList.isEmpty()) {
            return results;
        }

        String normalizedQuery = normalizeVietnamese(searchQuery);
        for (int i = 0; i < sourceList.size(); i++) {
            Recipe recipe = sourceList.get(i);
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
        return normalizedTitle.contains(normalizedQuery);
    }

    public static boolean matchesCategory(Recipe recipe, String categoryCode) {
        if (categoryCode == null || CATEGORY_ALL.equals(categoryCode)) {
            return true;
        }
        switch (categoryCode) {
            case CATEGORY_BREAKFAST:
                return containsMealType(recipe, "sang");
            case CATEGORY_LUNCH:
                return containsMealType(recipe, "trua");
            case CATEGORY_DINNER:
                return containsMealType(recipe, "toi");
            case CATEGORY_QUICK:
                return recipe.getTotalMinutes() != null && recipe.getTotalMinutes() <= 30;
            case CATEGORY_VEGAN:
                return "mon_chay".equals(recipe.getDishType());
            case CATEGORY_SOUP:
                return recipe.isSoup() || "mon_nuoc".equals(recipe.getDishType());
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
        if (filterUnder30Minutes) {
            Integer total = recipe.getTotalMinutes();
            if (total == null || total >= 30) {
                return false;
            }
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

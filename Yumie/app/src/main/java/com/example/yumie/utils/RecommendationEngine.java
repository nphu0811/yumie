package com.example.yumie.utils;

import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;
import com.example.yumie.models.RecommendationFilter;
import com.example.yumie.models.RecommendationResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Thuật toán gợi ý món ăn quyết định (rule-based + weighted scoring) chạy cục bộ trên Android Java,
 * tuân thủ ràng buộc bắt buộc (bữa ăn, khoảng thời gian loại NULL, món chay/nước/mặn)
 * và chấm điểm theo nhóm nguyên liệu chuẩn hóa (không tính trùng nhiều nguyên liệu cùng nhóm).
 */
public final class RecommendationEngine {

    private static final int WEIGHT_MEAL = 20;
    private static final int WEIGHT_TIME = 20;
    private static final int WEIGHT_PREFERENCE = 20;
    private static final int WEIGHT_INGREDIENTS = 40;

    private static final Map<String, String> GROUP_LABELS = new HashMap<>();

    static {
        GROUP_LABELS.put("trung", "Trứng");
        GROUP_LABELS.put("thit", "Thịt heo / bò");
        GROUP_LABELS.put("ga", "Thịt gà");
        GROUP_LABELS.put("ca", "Cá / Hải sản");
        GROUP_LABELS.put("rau", "Rau xanh");
        GROUP_LABELS.put("dau_hu", "Đậu hũ");
        GROUP_LABELS.put("ca_chua", "Cà chua");
        GROUP_LABELS.put("mi_bun", "Mì / Bún");
        GROUP_LABELS.put("khac", "Gia vị / Khác");
    }

    public static class RecommendationOutput {
        public final ArrayList<RecommendationResult> exactResults;
        public final ArrayList<RecommendationResult> outOfTimeBandResults;
        public final ArrayList<RecommendationResult> fallbackResults;
        public final int totalPublishedEvaluated;
        public final int totalWithKnownTime;

        public RecommendationOutput(
                ArrayList<RecommendationResult> exactResults,
                ArrayList<RecommendationResult> outOfTimeBandResults,
                int totalPublishedEvaluated,
                int totalWithKnownTime
        ) {
            this.exactResults = exactResults != null ? exactResults : new ArrayList<>();
            ArrayList<RecommendationResult> safeOutOfTime =
                    outOfTimeBandResults != null ? outOfTimeBandResults : new ArrayList<>();
            this.outOfTimeBandResults = safeOutOfTime;
            this.fallbackResults = safeOutOfTime;
            this.totalPublishedEvaluated = totalPublishedEvaluated;
            this.totalWithKnownTime = totalWithKnownTime;
        }
    }

    private RecommendationEngine() {
    }

    public static String getIngredientGroupLabel(String groupCode) {
        if (groupCode == null) {
            return "";
        }
        String label = GROUP_LABELS.get(groupCode);
        return label != null ? label : groupCode;
    }

    public static RecommendationOutput recommend(
            ArrayList<Recipe> publishedRecipes,
            RecommendationFilter rawFilter
    ) {
        RecommendationFilter filter = rawFilter != null ? rawFilter : new RecommendationFilter();
        ArrayList<String> selectedGroups = deduplicateNonEmpty(filter.getIngredientGroups());

        if (publishedRecipes == null || publishedRecipes.isEmpty()) {
            return new RecommendationOutput(new ArrayList<>(), new ArrayList<>(), 0, 0);
        }

        int totalKnownTime = 0;
        ArrayList<RecommendationResult> exactMatches = new ArrayList<>();
        ArrayList<RecommendationResult> outOfTimeBandMatches = new ArrayList<>();

        for (int i = 0; i < publishedRecipes.size(); i++) {
            Recipe recipe = publishedRecipes.get(i);
            if (recipe == null) {
                continue;
            }
            if (recipe.getTotalMinutes() != null) {
                totalKnownTime++;
            }

            Set<String> requiredGroups = extractRequiredIngredientGroups(recipe);
            ArrayList<String> matchedGroups = new ArrayList<>();
            for (int g = 0; g < selectedGroups.size(); g++) {
                String code = selectedGroups.get(g);
                if (requiredGroups.contains(code)) {
                    matchedGroups.add(code);
                }
            }

            boolean mealOk = matchesMeal(recipe, filter.getMealCode());
            boolean timeOk = matchesTimeBand(recipe, filter.getTimeBand());
            boolean prefOk = matchesPreference(recipe, filter.getPreference());

            if (mealOk && timeOk && prefOk) {
                exactMatches.add(buildResult(recipe, filter, selectedGroups, matchedGroups, false));
            } else if (mealOk && prefOk && !RecommendationFilter.TIME_ANY.equals(filter.getTimeBand())) {
                // Chỉ thu thập ứng viên khác khoảng thời gian để người dùng tự quyết định xem thêm;
                // TUYỆT ĐỐI giữ nguyên ràng buộc bữa ăn và chế độ ăn (chay/món nước/mặn).
                outOfTimeBandMatches.add(
                        buildResult(recipe, filter, selectedGroups, matchedGroups, true)
                );
            }
        }

        sortResults(exactMatches);
        sortResults(outOfTimeBandMatches);

        return new RecommendationOutput(
                exactMatches,
                outOfTimeBandMatches,
                publishedRecipes.size(),
                totalKnownTime
        );
    }

    /**
     * Đổi thứ tự trong từng nhóm đồng hạng (cùng trạng thái fallback, có chấm điểm và cùng matchScore),
     * đảm bảo không bao giờ phá vỡ thứ tự giảm dần theo điểm phù hợp.
     */
    public static ArrayList<RecommendationResult> shuffleSuggestionsPreservingOrderBand(
            ArrayList<RecommendationResult> currentResults
    ) {
        if (currentResults == null || currentResults.size() <= 1) {
            return currentResults != null ? new ArrayList<>(currentResults) : new ArrayList<>();
        }
        ArrayList<RecommendationResult> rotated = new ArrayList<>(currentResults);
        int start = 0;
        while (start < rotated.size()) {
            RecommendationResult anchor = rotated.get(start);
            int end = start + 1;
            while (end < rotated.size() && sameOrderBand(anchor, rotated.get(end))) {
                end++;
            }
            if (end - start >= 2) {
                Collections.rotate(rotated.subList(start, end), -1);
            }
            start = end;
        }
        return rotated;
    }

    private static boolean sameOrderBand(RecommendationResult a, RecommendationResult b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.isFallback() == b.isFallback()
                && a.hasScoredMatch() == b.hasScoredMatch()
                && a.getMatchScore() == b.getMatchScore()
                && a.getMatchedIngredientGroupsCount() == b.getMatchedIngredientGroupsCount();
    }

    public static Set<String> extractRequiredIngredientGroups(Recipe recipe) {
        Set<String> groups = new HashSet<>();
        if (recipe == null || recipe.getIngredients() == null) {
            return groups;
        }
        ArrayList<RecipeIngredient> links = recipe.getIngredients();
        for (int i = 0; i < links.size(); i++) {
            RecipeIngredient link = links.get(i);
            if (link == null || link.isOptional()) {
                continue;
            }
            Ingredient ing = link.getIngredient();
            if (ing != null && ing.getIngredientGroup() != null) {
                String code = ing.getIngredientGroup().trim();
                if (!code.isEmpty()) {
                    groups.add(code);
                }
            }
        }
        return groups;
    }

    public static boolean matchesMeal(Recipe recipe, String mealCode) {
        if (mealCode == null || mealCode.trim().isEmpty()) {
            return true;
        }
        ArrayList<String> meals = recipe.getMealTypes();
        if (meals == null || meals.isEmpty()) {
            return false;
        }
        return meals.contains(mealCode.trim());
    }

    public static boolean matchesTimeBand(Recipe recipe, String timeBand) {
        if (timeBand == null || RecommendationFilter.TIME_ANY.equals(timeBand)) {
            return true;
        }
        Integer total = recipe.getTotalMinutes();
        if (total == null) {
            return false;
        }
        switch (timeBand) {
            case RecommendationFilter.TIME_UNDER_15:
                return total < 15;
            case RecommendationFilter.TIME_15_TO_30:
                return total >= 15 && total <= 30;
            case RecommendationFilter.TIME_OVER_30:
                return total > 30;
            default:
                return true;
        }
    }

    public static boolean matchesPreference(Recipe recipe, String preference) {
        if (preference == null || RecommendationFilter.PREF_ANY.equals(preference)) {
            return true;
        }
        switch (preference) {
            case RecommendationFilter.PREF_VEGAN:
                return "mon_chay".equals(recipe.getDishType());
            case RecommendationFilter.PREF_BROTH:
                return recipe.isSoup() || "mon_nuoc".equals(recipe.getDishType());
            case RecommendationFilter.PREF_SAVORY:
                return "mon_man".equals(recipe.getDishType());
            default:
                return true;
        }
    }

    private static RecommendationResult buildResult(
            Recipe recipe,
            RecommendationFilter filter,
            ArrayList<String> selectedGroups,
            ArrayList<String> matchedGroups,
            boolean isFallback
    ) {
        double weightedSum = 0.0;
        double totalWeight = 0.0;

        ArrayList<String> reasons = new ArrayList<>();

        if (filter.getMealCode() != null && !filter.getMealCode().trim().isEmpty()) {
            totalWeight += WEIGHT_MEAL;
            if (matchesMeal(recipe, filter.getMealCode())) {
                weightedSum += WEIGHT_MEAL;
                reasons.add("Hợp " + formatMealLabel(filter.getMealCode()));
            }
        }

        if (!RecommendationFilter.TIME_ANY.equals(filter.getTimeBand())) {
            totalWeight += WEIGHT_TIME;
            if (matchesTimeBand(recipe, filter.getTimeBand())) {
                weightedSum += WEIGHT_TIME;
                reasons.add(RecipeDisplayHelper.formatTotalTime(
                        recipe.getTotalMinutes(), recipe.isTimeIsEstimate()
                ));
            } else {
                reasons.add(buildTimeMismatchReason(recipe.getTotalMinutes(), filter.getTimeBand()));
            }
        } else if (recipe.getTotalMinutes() != null) {
            reasons.add(RecipeDisplayHelper.formatTotalTime(
                    recipe.getTotalMinutes(), recipe.isTimeIsEstimate()
            ));
        }

        if (!RecommendationFilter.PREF_ANY.equals(filter.getPreference())) {
            totalWeight += WEIGHT_PREFERENCE;
            if (matchesPreference(recipe, filter.getPreference())) {
                weightedSum += WEIGHT_PREFERENCE;
                reasons.add(RecipeDisplayHelper.getDishTypeLabel(
                        recipe.getDishType(), recipe.isSoup()
                ));
            }
        }

        ArrayList<String> matchedLabels = new ArrayList<>();
        for (int i = 0; i < matchedGroups.size(); i++) {
            matchedLabels.add(getIngredientGroupLabel(matchedGroups.get(i)));
        }

        if (!selectedGroups.isEmpty()) {
            totalWeight += WEIGHT_INGREDIENTS;
            double ingRatio = (double) matchedGroups.size() / (double) selectedGroups.size();
            weightedSum += WEIGHT_INGREDIENTS * ingRatio;
            if (!matchedLabels.isEmpty()) {
                reasons.add("Có " + joinLabels(matchedLabels));
            } else {
                reasons.add("Chưa khớp nguyên liệu đã chọn");
            }
        }

        int finalScore;
        boolean hasScoredMatch;
        if (totalWeight <= 0.0) {
            // Chế độ khám phá mở: không bịa điểm phần trăm khi người dùng chưa chọn tiêu chí nào.
            hasScoredMatch = false;
            finalScore = 0;
            if (reasons.isEmpty()) {
                reasons.add(RecipeDisplayHelper.getDishTypeLabel(
                        recipe.getDishType(), recipe.isSoup()
                ));
            }
        } else {
            hasScoredMatch = true;
            finalScore = (int) Math.round((weightedSum / totalWeight) * 100.0);
            finalScore = Math.max(0, Math.min(100, finalScore));
        }

        return new RecommendationResult(
                recipe,
                finalScore,
                hasScoredMatch,
                matchedGroups.size(),
                selectedGroups.size(),
                isFallback,
                matchedLabels,
                reasons
        );
    }

    private static String buildTimeMismatchReason(Integer totalMinutes, String requestedBand) {
        if (totalMinutes == null) {
            return "Chưa rõ thời gian nấu";
        }
        if (RecommendationFilter.TIME_UNDER_15.equals(requestedBand)) {
            return "Thời gian nấu (" + totalMinutes + " phút) dài hơn mức Dưới 15 phút";
        }
        if (RecommendationFilter.TIME_15_TO_30.equals(requestedBand)) {
            if (totalMinutes < 15) {
                return "Thời gian nấu (" + totalMinutes + " phút) nhanh hơn mức 15–30 phút";
            }
            return "Thời gian nấu (" + totalMinutes + " phút) dài hơn mức 15–30 phút";
        }
        if (RecommendationFilter.TIME_OVER_30.equals(requestedBand)) {
            return "Thời gian nấu (" + totalMinutes + " phút) ngắn hơn mức Trên 30 phút";
        }
        return "Thời gian nấu (" + totalMinutes + " phút) khác mức đã chọn";
    }

    private static void sortResults(ArrayList<RecommendationResult> list) {
        Collections.sort(list, new Comparator<RecommendationResult>() {
            @Override
            public int compare(RecommendationResult a, RecommendationResult b) {
                int scoreCmp = Integer.compare(b.getMatchScore(), a.getMatchScore());
                if (scoreCmp != 0) {
                    return scoreCmp;
                }
                int ingCmp = Integer.compare(
                        b.getMatchedIngredientGroupsCount(),
                        a.getMatchedIngredientGroupsCount()
                );
                if (ingCmp != 0) {
                    return ingCmp;
                }
                boolean aImg = hasText(a.getRecipe().getImageUrl());
                boolean bImg = hasText(b.getRecipe().getImageUrl());
                if (aImg != bImg) {
                    return bImg ? 1 : -1;
                }
                Integer aMin = a.getRecipe().getTotalMinutes();
                Integer bMin = b.getRecipe().getTotalMinutes();
                if (aMin != null && bMin != null) {
                    int tCmp = Integer.compare(aMin, bMin);
                    if (tCmp != 0) {
                        return tCmp;
                    }
                } else if (aMin != null || bMin != null) {
                    return aMin != null ? -1 : 1;
                }
                String aTitle = a.getRecipe().getTitle() != null ? a.getRecipe().getTitle() : "";
                String bTitle = b.getRecipe().getTitle() != null ? b.getRecipe().getTitle() : "";
                return aTitle.compareToIgnoreCase(bTitle);
            }
        });
    }

    private static ArrayList<String> deduplicateNonEmpty(ArrayList<String> source) {
        ArrayList<String> out = new ArrayList<>();
        if (source == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < source.size(); i++) {
            String item = source.get(i);
            if (item != null && !item.trim().isEmpty()) {
                seen.add(item.trim());
            }
        }
        out.addAll(seen);
        return out;
    }

    private static String formatMealLabel(String mealCode) {
        if ("sang".equals(mealCode)) {
            return "bữa sáng";
        }
        if ("trua".equals(mealCode)) {
            return "bữa trưa";
        }
        if ("toi".equals(mealCode)) {
            return "bữa tối";
        }
        return mealCode;
    }

    private static String joinLabels(ArrayList<String> labels) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < labels.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(labels.get(i));
        }
        return sb.toString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}

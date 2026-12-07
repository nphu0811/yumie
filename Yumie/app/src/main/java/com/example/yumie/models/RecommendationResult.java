package com.example.yumie.models;

import java.util.ArrayList;

/**
 * Kết quả chấm điểm gợi ý cho một công thức kèm lý do giải thích minh bạch.
 */
public class RecommendationResult {

    private final Recipe recipe;
    private final int matchScore;
    private final boolean hasScoredMatch;
    private final int matchedIngredientGroupsCount;
    private final int selectedIngredientGroupsCount;
    private final boolean fallback;
    private final ArrayList<String> matchedGroupLabels;
    private final ArrayList<String> matchReasons;

    public RecommendationResult(
            Recipe recipe,
            int matchScore,
            int matchedIngredientGroupsCount,
            int selectedIngredientGroupsCount,
            boolean fallback,
            ArrayList<String> matchedGroupLabels,
            ArrayList<String> matchReasons
    ) {
        this(
                recipe,
                matchScore,
                true,
                matchedIngredientGroupsCount,
                selectedIngredientGroupsCount,
                fallback,
                matchedGroupLabels,
                matchReasons
        );
    }

    public RecommendationResult(
            Recipe recipe,
            int matchScore,
            boolean hasScoredMatch,
            int matchedIngredientGroupsCount,
            int selectedIngredientGroupsCount,
            boolean fallback,
            ArrayList<String> matchedGroupLabels,
            ArrayList<String> matchReasons
    ) {
        this.recipe = recipe;
        this.hasScoredMatch = hasScoredMatch;
        this.matchScore = hasScoredMatch ? Math.max(0, Math.min(100, matchScore)) : 0;
        this.matchedIngredientGroupsCount = matchedIngredientGroupsCount;
        this.selectedIngredientGroupsCount = selectedIngredientGroupsCount;
        this.fallback = fallback;
        this.matchedGroupLabels = matchedGroupLabels != null ? matchedGroupLabels : new ArrayList<>();
        this.matchReasons = matchReasons != null ? matchReasons : new ArrayList<>();
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public int getMatchScore() {
        return matchScore;
    }

    public boolean hasScoredMatch() {
        return hasScoredMatch;
    }

    public int getMatchedIngredientGroupsCount() {
        return matchedIngredientGroupsCount;
    }

    public int getSelectedIngredientGroupsCount() {
        return selectedIngredientGroupsCount;
    }

    public boolean isFallback() {
        return fallback;
    }

    public ArrayList<String> getMatchedGroupLabels() {
        return matchedGroupLabels;
    }

    public ArrayList<String> getMatchReasons() {
        return matchReasons;
    }
}

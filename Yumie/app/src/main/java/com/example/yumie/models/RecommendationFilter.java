package com.example.yumie.models;

import java.io.Serializable;
import java.util.ArrayList;

/**
 * Bộ tiêu chí khảo sát "Hôm nay nấu gì?" của người dùng.
 */
public class RecommendationFilter implements Serializable {

    public static final String TIME_ANY = "any";
    public static final String TIME_UNDER_15 = "under_15";
    public static final String TIME_15_TO_30 = "15_to_30";
    public static final String TIME_OVER_30 = "over_30";

    public static final String PREF_ANY = "any";
    public static final String PREF_SAVORY = "savory";
    public static final String PREF_BROTH = "broth";
    public static final String PREF_VEGAN = "vegan";

    private String mealCode;
    private String timeBand = TIME_ANY;
    private String preference = PREF_ANY;
    private ArrayList<String> ingredientGroups = new ArrayList<>();

    public String getMealCode() {
        return mealCode;
    }

    public void setMealCode(String mealCode) {
        this.mealCode = mealCode;
    }

    public String getTimeBand() {
        return timeBand != null ? timeBand : TIME_ANY;
    }

    public void setTimeBand(String timeBand) {
        this.timeBand = timeBand != null ? timeBand : TIME_ANY;
    }

    public String getPreference() {
        return preference != null ? preference : PREF_ANY;
    }

    public void setPreference(String preference) {
        this.preference = preference != null ? preference : PREF_ANY;
    }

    public ArrayList<String> getIngredientGroups() {
        return ingredientGroups;
    }

    public void setIngredientGroups(ArrayList<String> ingredientGroups) {
        this.ingredientGroups = ingredientGroups != null ? ingredientGroups : new ArrayList<>();
    }

    public RecommendationFilter copy() {
        RecommendationFilter copy = new RecommendationFilter();
        copy.mealCode = this.mealCode;
        copy.timeBand = this.timeBand;
        copy.preference = this.preference;
        copy.ingredientGroups = new ArrayList<>(this.ingredientGroups);
        return copy;
    }
}

package com.example.yumie;

import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;
import com.example.yumie.models.RecommendationFilter;
import com.example.yumie.models.RecommendationResult;
import com.example.yumie.utils.RecommendationEngine;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị toàn diện cho thuật toán gợi ý "Hôm nay nấu gì?".
 */
public class RecommendationEngineTest {

    private Recipe makeRecipe(
            String id,
            String title,
            Integer totalMinutes,
            String difficulty,
            String dishType,
            boolean isSoup,
            String imageUrl,
            String[] mealTypes,
            RecipeIngredient... links
    ) {
        Recipe r = new Recipe();
        r.setId(id);
        r.setTitle(title);
        r.setTotalMinutes(totalMinutes);
        r.setDifficulty(difficulty);
        r.setDishType(dishType);
        r.setSoup(isSoup);
        r.setImageUrl(imageUrl);
        if (mealTypes != null) {
            r.setMealTypes(new ArrayList<>(Arrays.asList(mealTypes)));
        }
        if (links != null) {
            r.setIngredients(new ArrayList<>(Arrays.asList(links)));
        }
        return r;
    }

    private RecipeIngredient makeIngLink(String group, boolean optional) {
        Ingredient ing = new Ingredient();
        ing.setId("ing-" + group);
        ing.setName(group);
        ing.setIngredientGroup(group);

        RecipeIngredient link = new RecipeIngredient();
        link.setIngredient(ing);
        link.setOptional(optional);
        link.setQuantityText("100g");
        return link;
    }

    @Test
    public void timeBandBoundaries_excludeExactBoundariesAndNullTimes() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(makeRecipe("t14", "14 phút", 14, "de", "mon_man", false, "https://img/1", new String[]{"trua"}));
        catalog.add(makeRecipe("t15", "15 phút", 15, "de", "mon_man", false, "https://img/2", new String[]{"trua"}));
        catalog.add(makeRecipe("t30", "30 phút", 30, "de", "mon_man", false, "https://img/3", new String[]{"trua"}));
        catalog.add(makeRecipe("t31", "31 phút", 31, "de", "mon_man", false, "https://img/4", new String[]{"trua"}));
        catalog.add(makeRecipe("tnull", "Null time", null, "de", "mon_man", false, "https://img/5", new String[]{"trua"}));

        RecommendationFilter under15 = new RecommendationFilter();
        under15.setTimeBand(RecommendationFilter.TIME_UNDER_15);
        RecommendationEngine.RecommendationOutput outUnder15 = RecommendationEngine.recommend(catalog, under15);
        assertEquals(1, outUnder15.exactResults.size());
        assertEquals("t14", outUnder15.exactResults.get(0).getRecipe().getId());

        RecommendationFilter range15to30 = new RecommendationFilter();
        range15to30.setTimeBand(RecommendationFilter.TIME_15_TO_30);
        RecommendationEngine.RecommendationOutput outRange = RecommendationEngine.recommend(catalog, range15to30);
        assertEquals(2, outRange.exactResults.size());

        RecommendationFilter over30 = new RecommendationFilter();
        over30.setTimeBand(RecommendationFilter.TIME_OVER_30);
        RecommendationEngine.RecommendationOutput outOver30 = RecommendationEngine.recommend(catalog, over30);
        assertEquals(1, outOver30.exactResults.size());
        assertEquals("t31", outOver30.exactResults.get(0).getRecipe().getId());
    }

    @Test
    public void ingredientScoring_deduplicatesSameGroupAndExcludesOptionalIngredients() {
        Recipe duplicateRauAndOptionalEgg = makeRecipe(
                "r1",
                "Canh rau nhiều loại",
                20,
                "de",
                "mon_chay",
                true,
                "https://img/1",
                new String[]{"trua", "toi"},
                makeIngLink("rau", false),
                makeIngLink("rau", false),
                makeIngLink("rau", false),
                makeIngLink("trung", true)
        );
        Set<String> extracted = RecommendationEngine.extractRequiredIngredientGroups(duplicateRauAndOptionalEgg);
        assertEquals(1, extracted.size());
        assertTrue(extracted.contains("rau"));
        assertFalse(extracted.contains("trung"));

        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(duplicateRauAndOptionalEgg);

        RecommendationFilter filter = new RecommendationFilter();
        filter.setIngredientGroups(new ArrayList<>(Arrays.asList("rau", "trung")));

        RecommendationEngine.RecommendationOutput out = RecommendationEngine.recommend(catalog, filter);
        assertEquals(1, out.exactResults.size());
        RecommendationResult res = out.exactResults.get(0);
        assertEquals(1, res.getMatchedIngredientGroupsCount());
        assertEquals(2, res.getSelectedIngredientGroupsCount());
        assertEquals(50, res.getMatchScore());
    }

    @Test
    public void veganConstraint_neverRelaxesIntoMeatFallback() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(makeRecipe("meat", "Thịt kho", 20, "de", "mon_man", false, "https://img/1", new String[]{"trua"}, makeIngLink("thit", false)));

        RecommendationFilter veganFilter = new RecommendationFilter();
        veganFilter.setPreference(RecommendationFilter.PREF_VEGAN);
        veganFilter.setTimeBand(RecommendationFilter.TIME_UNDER_15);

        RecommendationEngine.RecommendationOutput out = RecommendationEngine.recommend(catalog, veganFilter);
        assertTrue(out.exactResults.isEmpty());
        assertTrue(out.fallbackResults.isEmpty());
    }

    @Test
    public void brothPreference_matchesEitherIsSoupOrMonNuoc() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(makeRecipe("soupFlag", "Canh bí đỏ", 25, "de", "mon_chay", true, null, new String[]{"toi"}));
        catalog.add(makeRecipe("monNuoc", "Phở bò", 120, "trung_binh", "mon_nuoc", false, null, new String[]{"sang"}));
        catalog.add(makeRecipe("dry", "Cơm chiên", 15, "de", "mon_man", false, null, new String[]{"trua"}));

        RecommendationFilter brothFilter = new RecommendationFilter();
        brothFilter.setPreference(RecommendationFilter.PREF_BROTH);

        RecommendationEngine.RecommendationOutput out = RecommendationEngine.recommend(catalog, brothFilter);
        assertEquals(2, out.exactResults.size());
    }

    @Test
    public void noCriteriaSelected_handlesEmptyWeightsWithoutDivisionByZeroAndBoundsScore() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(makeRecipe("best", "Món đầy đủ", 20, "de", "mon_man", false, "https://img/best", new String[]{"trua"}));
        catalog.add(makeRecipe("min", "Món thiếu info", null, "kho", "khac", false, "", new String[]{"trua"}));

        RecommendationFilter emptyFilter = new RecommendationFilter();
        RecommendationEngine.RecommendationOutput out = RecommendationEngine.recommend(catalog, emptyFilter);
        assertEquals(2, out.exactResults.size());
        for (int i = 0; i < out.exactResults.size(); i++) {
            assertFalse(out.exactResults.get(i).hasScoredMatch());
            assertEquals(0, out.exactResults.get(i).getMatchScore());
        }
        assertTrue(out.outOfTimeBandResults.isEmpty());
    }

    @Test
    public void shuffleSuggestionsPreservingOrderBand_neverBreaksDescendingScoreOrder() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        // Chọn meal=trua, time=15_30, ing=[trung, rau]:
        // A khớp tất cả (100%), B1 khớp 1/2 nhóm (80%), B2 khớp 1/2 nhóm (80%), C chỉ khớp meal+time (60%).
        catalog.add(makeRecipe("A", "Món A", 20, "de", "mon_man", false, null, new String[]{"trua"},
                makeIngLink("trung", false), makeIngLink("rau", false)));
        catalog.add(makeRecipe("B1", "Món B1", 20, "de", "mon_man", false, null, new String[]{"trua"},
                makeIngLink("trung", false)));
        catalog.add(makeRecipe("B2", "Món B2", 20, "de", "mon_man", false, null, new String[]{"trua"},
                makeIngLink("trung", false)));
        catalog.add(makeRecipe("C", "Món C", 20, "de", "mon_man", false, null, new String[]{"trua"}));

        RecommendationFilter filter = new RecommendationFilter();
        filter.setMealCode("trua");
        filter.setTimeBand(RecommendationFilter.TIME_15_TO_30);
        filter.setIngredientGroups(new ArrayList<>(Arrays.asList("trung", "rau")));

        RecommendationEngine.RecommendationOutput out = RecommendationEngine.recommend(catalog, filter);
        assertEquals(4, out.exactResults.size());
        assertEquals("A", out.exactResults.get(0).getRecipe().getId());
        assertEquals("B1", out.exactResults.get(1).getRecipe().getId());
        assertEquals("B2", out.exactResults.get(2).getRecipe().getId());
        assertEquals("C", out.exactResults.get(3).getRecipe().getId());

        ArrayList<RecommendationResult> shuffled =
                RecommendationEngine.shuffleSuggestionsPreservingOrderBand(out.exactResults);
        // Món A (100%) đứng đầu, B1 & B2 đồng hạng (80%) đổi vòng cho nhau, Món C (60%) vẫn đứng cuối
        assertEquals("A", shuffled.get(0).getRecipe().getId());
        assertEquals("B2", shuffled.get(1).getRecipe().getId());
        assertEquals("B1", shuffled.get(2).getRecipe().getId());
        assertEquals("C", shuffled.get(3).getRecipe().getId());

        for (int i = 0; i < shuffled.size() - 1; i++) {
            assertTrue(shuffled.get(i).getMatchScore() >= shuffled.get(i + 1).getMatchScore());
        }

        // Trường hợp điểm khác biệt hoàn toàn (chỉ còn A, B1, C): giữ nguyên thứ tự giảm dần nghiêm ngặt
        ArrayList<RecommendationResult> distinctOnly = new ArrayList<>(Arrays.asList(
                out.exactResults.get(0),
                out.exactResults.get(1),
                out.exactResults.get(3)
        ));
        ArrayList<RecommendationResult> unchanged =
                RecommendationEngine.shuffleSuggestionsPreservingOrderBand(distinctOnly);
        assertEquals("A", unchanged.get(0).getRecipe().getId());
        assertEquals("B1", unchanged.get(1).getRecipe().getId());
        assertEquals("C", unchanged.get(2).getRecipe().getId());
    }

    @Test
    public void timeMismatchFallback_usesAccurateDirectionExplanationAndRequiresOptIn() {
        ArrayList<Recipe> catalog = new ArrayList<>();
        catalog.add(makeRecipe("fast10", "Trứng ốp la 10 phút", 10, "de", "mon_man", false, null, new String[]{"sang"}));

        RecommendationFilter over30Filter = new RecommendationFilter();
        over30Filter.setMealCode("sang");
        over30Filter.setTimeBand(RecommendationFilter.TIME_OVER_30);

        RecommendationEngine.RecommendationOutput over30Out =
                RecommendationEngine.recommend(catalog, over30Filter);
        assertTrue(over30Out.exactResults.isEmpty());
        assertEquals(1, over30Out.outOfTimeBandResults.size());
        RecommendationResult over30Candidate = over30Out.outOfTimeBandResults.get(0);
        assertTrue(over30Candidate.isFallback());
        String joinedReasons = String.join(" | ", over30Candidate.getMatchReasons());
        assertTrue("Expected accurate shorter time explanation, got: " + joinedReasons,
                joinedReasons.contains("ngắn hơn mức Trên 30 phút"));
        assertFalse(joinedReasons.contains("dài hơn"));

        catalog.add(makeRecipe("slow45", "Phở hầm 45 phút", 45, "trung_binh", "mon_nuoc", true, null, new String[]{"sang"}));
        RecommendationFilter under15Filter = new RecommendationFilter();
        under15Filter.setMealCode("sang");
        under15Filter.setTimeBand(RecommendationFilter.TIME_UNDER_15);

        RecommendationEngine.RecommendationOutput under15Out =
                RecommendationEngine.recommend(catalog, under15Filter);
        assertEquals(1, under15Out.exactResults.size());
        assertEquals("fast10", under15Out.exactResults.get(0).getRecipe().getId());
        assertEquals(1, under15Out.outOfTimeBandResults.size());
        String slowReasons = String.join(" | ", under15Out.outOfTimeBandResults.get(0).getMatchReasons());
        assertTrue("Expected accurate longer time explanation, got: " + slowReasons,
                slowReasons.contains("dài hơn mức Dưới 15 phút"));
    }
}

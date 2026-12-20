package com.example.yumie;

import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.RecipeDisplayHelper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit test cho logic parse JSON tu Supabase va dinh dang hien thi thoi gian/nhan trong Yumie.
 */
public class RecipeParserAndFormatterTest {

    @Test
    public void parseRecipe_preservesNullNumericAndImageFields() throws Exception {
        String json = "{"
                + "\"id\":\"11111111-1111-1111-1111-111111111111\","
                + "\"title\":\"Bún ốc\","
                + "\"description\":null,"
                + "\"image_url\":null,"
                + "\"prep_minutes\":null,"
                + "\"cook_minutes\":null,"
                + "\"total_minutes\":null,"
                + "\"servings\":null,"
                + "\"difficulty\":\"trung_binh\","
                + "\"meal_types\":[\"sang\",\"trua\"],"
                + "\"dish_type\":\"mon_nuoc\","
                + "\"is_soup\":true,"
                + "\"time_is_estimate\":false,"
                + "\"status\":\"published\""
                + "}";

        Recipe recipe = RecipeDAO.parseRecipe(new JSONObject(json));

        assertEquals("11111111-1111-1111-1111-111111111111", recipe.getId());
        assertEquals("Bún ốc", recipe.getTitle());
        assertNull(recipe.getDescription());
        assertNull(recipe.getImageUrl());
        assertNull(recipe.getPrepMinutes());
        assertNull(recipe.getCookMinutes());
        assertNull(recipe.getTotalMinutes());
        assertNull(recipe.getServings());
        assertEquals("trung_binh", recipe.getDifficulty());
        assertTrue(recipe.isSoup());
        assertFalse(recipe.isTimeIsEstimate());
        assertEquals(2, recipe.getMealTypes().size());
        assertEquals("sang", recipe.getMealTypes().get(0));
        assertEquals("Chưa rõ thời gian", RecipeDisplayHelper.formatTotalTime(
                recipe.getTotalMinutes(), recipe.isTimeIsEstimate()));
    }

    @Test
    public void parseRecipe_sortsEmbeddedIngredientsAndStepsAscending() throws Exception {
        String json = "{"
                + "\"id\":\"22222222-2222-2222-2222-222222222222\","
                + "\"title\":\"Phở bò\","
                + "\"prep_minutes\":25,"
                + "\"cook_minutes\":420,"
                + "\"total_minutes\":445,"
                + "\"servings\":4,"
                + "\"time_is_estimate\":true,"
                + "\"source_license\":\"CC BY-SA 4.0\","
                + "\"recipe_ingredients\":["
                + "{\"id\":\"ri-2\",\"position\":2,\"quantity_text\":\"500g\",\"is_optional\":false,\"ingredients\":{\"id\":\"i-2\",\"name\":\"Bánh phở\",\"ingredient_group\":\"khac\"}},"
                + "{\"id\":\"ri-1\",\"position\":1,\"quantity_text\":\"1kg\",\"is_optional\":false,\"ingredients\":{\"id\":\"i-1\",\"name\":\"Xương bò\",\"ingredient_group\":\"thit_hai_san\"}}"
                + "],"
                + "\"recipe_steps\":["
                + "{\"id\":\"st-2\",\"step_number\":2,\"title\":\"Trần bánh\",\"instruction\":\"Trần bánh phở và chan nước dùng.\"},"
                + "{\"id\":\"st-1\",\"step_number\":1,\"title\":\"Hầm xương\",\"instruction\":\"Hầm xương bò lấy nước ngọt.\"}"
                + "]"
                + "}";

        Recipe recipe = RecipeDAO.parseRecipe(new JSONObject(json));

        assertEquals(Integer.valueOf(25), recipe.getPrepMinutes());
        assertEquals(Integer.valueOf(420), recipe.getCookMinutes());
        assertEquals(Integer.valueOf(445), recipe.getTotalMinutes());
        assertEquals(Integer.valueOf(4), recipe.getServings());
        assertTrue(recipe.isTimeIsEstimate());

        assertNotNull(recipe.getIngredients());
        assertEquals(2, recipe.getIngredients().size());
        assertEquals(1, recipe.getIngredients().get(0).getPosition());
        assertEquals("Xương bò", recipe.getIngredients().get(0).getIngredient().getName());
        assertEquals(2, recipe.getIngredients().get(1).getPosition());
        assertEquals("Bánh phở", recipe.getIngredients().get(1).getIngredient().getName());

        assertNotNull(recipe.getSteps());
        assertEquals(2, recipe.getSteps().size());
        assertEquals(1, recipe.getSteps().get(0).getStepNumber());
        assertEquals("Hầm xương", recipe.getSteps().get(0).getTitle());
        assertEquals(2, recipe.getSteps().get(1).getStepNumber());
        assertEquals("Trần bánh", recipe.getSteps().get(1).getTitle());
    }

    @Test
    public void parseRecipeIngredients_handlesNullArraySafely() throws Exception {
        assertEquals(0, RecipeDAO.parseRecipeIngredients((JSONArray) null).size());
        assertEquals(0, RecipeDAO.parseRecipeSteps((JSONArray) null).size());
    }

    @Test
    public void displayHelper_formatsLabelsAndLicensesAccurately() {
        assertEquals("Chưa rõ thời gian", RecipeDisplayHelper.formatTotalTime(null, false));
        assertEquals("Chưa rõ thời gian", RecipeDisplayHelper.formatTotalTime(null, true));
        assertEquals("Khoảng 20 phút", RecipeDisplayHelper.formatTotalTime(20, true));
        assertEquals("20 phút", RecipeDisplayHelper.formatTotalTime(20, false));

        assertEquals("Chưa rõ", RecipeDisplayHelper.formatServings(null));
        assertEquals("Chưa rõ", RecipeDisplayHelper.formatServings(0));
        assertEquals("4 người", RecipeDisplayHelper.formatServings(4));

        assertEquals("Dễ", RecipeDisplayHelper.getDifficultyLabel("de"));
        assertEquals("Trung bình", RecipeDisplayHelper.getDifficultyLabel("trung_binh"));
        assertEquals("Khó", RecipeDisplayHelper.getDifficultyLabel("kho"));

        assertEquals("Món nước chay", RecipeDisplayHelper.getDishTypeLabel("mon_chay", true));
        assertEquals("Món chay", RecipeDisplayHelper.getDishTypeLabel("mon_chay", false));
        assertEquals("Món mặn", RecipeDisplayHelper.getDishTypeLabel("mon_man", false));

        ArrayList<String> meals = new ArrayList<>();
        meals.add("toi");
        assertEquals("Bữa tối", RecipeDisplayHelper.getPrimaryMealLabel(meals));
        assertEquals("Mọi bữa", RecipeDisplayHelper.getPrimaryMealLabel(null));

        assertEquals("https://creativecommons.org/licenses/by-sa/4.0/",
                RecipeDisplayHelper.resolveLicenseUrl("CC BY-SA 4.0"));
        assertEquals("https://creativecommons.org/licenses/by-sa/3.0/",
                RecipeDisplayHelper.resolveLicenseUrl("cc-by-sa-3.0"));
        assertEquals("https://creativecommons.org/licenses/by-sa/2.0/",
                RecipeDisplayHelper.resolveLicenseUrl("CC BY-SA 2.0"));
        assertEquals("https://creativecommons.org/licenses/by/3.0/",
                RecipeDisplayHelper.resolveLicenseUrl("CC BY 3.0"));
        assertEquals("https://creativecommons.org/licenses/by/2.0/",
                RecipeDisplayHelper.resolveLicenseUrl("CC BY 2.0"));
        assertEquals("https://creativecommons.org/publicdomain/zero/1.0/",
                RecipeDisplayHelper.resolveLicenseUrl("CC0"));
        assertEquals("https://creativecommons.org/publicdomain/mark/1.0/",
                RecipeDisplayHelper.resolveLicenseUrl("Public domain"));
        assertNull(RecipeDisplayHelper.resolveLicenseUrl("Custom License"));
    }

    @Test
    public void prioritizeRecipesWithImages_prefersValidImagesAndFallsBackCleanly() {
        ArrayList<Recipe> pool = new ArrayList<>();
        Recipe noImg1 = makeBasicRecipe("no-1", null);
        Recipe withImg1 = makeBasicRecipe("img-1", "https://cdn.yumie/1.webp");
        Recipe noImg2 = makeBasicRecipe("no-2", "");
        Recipe withImg2 = makeBasicRecipe("img-2", "https://cdn.yumie/2.webp");
        Recipe withImgDup = makeBasicRecipe("img-1", "https://cdn.yumie/dup.webp");
        Recipe withImg3 = makeBasicRecipe("img-3", "http://cdn.yumie/3.webp");
        pool.add(noImg1);
        pool.add(withImg1);
        pool.add(noImg2);
        pool.add(withImg2);
        pool.add(withImgDup);
        pool.add(withImg3);

        ArrayList<Recipe> topThree = RecipeDisplayHelper.prioritizeRecipesWithImages(pool, 3);
        assertEquals(3, topThree.size());
        assertEquals("img-1", topThree.get(0).getId());
        assertEquals("img-2", topThree.get(1).getId());
        assertEquals("img-3", topThree.get(2).getId());

        ArrayList<Recipe> partialPool = new ArrayList<>();
        partialPool.add(noImg1);
        partialPool.add(withImg1);
        partialPool.add(noImg2);
        ArrayList<Recipe> fallbackThree = RecipeDisplayHelper.prioritizeRecipesWithImages(partialPool, 3);
        assertEquals(3, fallbackThree.size());
        assertEquals("img-1", fallbackThree.get(0).getId());
        assertEquals("no-1", fallbackThree.get(1).getId());
        assertEquals("no-2", fallbackThree.get(2).getId());

        assertEquals(0, RecipeDisplayHelper.prioritizeRecipesWithImages(null, 3).size());
        assertEquals(0, RecipeDisplayHelper.prioritizeRecipesWithImages(pool, 0).size());
    }

    @Test
    public void formatFavoriteCount_formatsCompactVietnameseUnits() {
        assertEquals("0", RecipeDisplayHelper.formatFavoriteCount(-5));
        assertEquals("0", RecipeDisplayHelper.formatFavoriteCount(0));
        assertEquals("42", RecipeDisplayHelper.formatFavoriteCount(42));
        assertEquals("999", RecipeDisplayHelper.formatFavoriteCount(999));
        assertEquals("1N", RecipeDisplayHelper.formatFavoriteCount(1000));
        assertEquals("1,2N", RecipeDisplayHelper.formatFavoriteCount(1200));
        assertEquals("1,2N", RecipeDisplayHelper.formatFavoriteCount(1250));
        assertEquals("15N", RecipeDisplayHelper.formatFavoriteCount(15000));
        assertEquals("999,9N", RecipeDisplayHelper.formatFavoriteCount(999999));
        assertEquals("1 tr", RecipeDisplayHelper.formatFavoriteCount(1_000_000));
        assertEquals("1,2 tr", RecipeDisplayHelper.formatFavoriteCount(1_200_000));
        assertEquals("12 tr", RecipeDisplayHelper.formatFavoriteCount(12_000_000));
        assertEquals("1,2 tỷ", RecipeDisplayHelper.formatFavoriteCount(1_200_000_000));
    }

    @Test
    public void parseRecipe_parsesFavoriteCountSafely() throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("id", "r-fav-count");
        obj.put("title", "Bò lúc lắc");
        obj.put("favorite_count", 1250);
        Recipe parsed = RecipeDAO.parseRecipe(obj);
        assertEquals(1250, parsed.getFavoriteCount());

        JSONObject negativeObj = new JSONObject();
        negativeObj.put("id", "r-fav-neg");
        negativeObj.put("title", "Món âm");
        negativeObj.put("favorite_count", -3);
        Recipe parsedNeg = RecipeDAO.parseRecipe(negativeObj);
        assertEquals(0, parsedNeg.getFavoriteCount());
    }

    private Recipe makeBasicRecipe(String id, String imageUrl) {
        Recipe r = new Recipe();
        r.setId(id);
        r.setTitle("Món " + id);
        r.setImageUrl(imageUrl);
        return r;
    }
}

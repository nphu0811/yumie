package com.example.yumie;

import com.example.yumie.models.Recipe;
import com.example.yumie.utils.RecipeFilterHelper;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị cho chuẩn hóa tìm kiếm tiếng Việt và bộ lọc màn hình Explore.
 */
public class ExploreFilterTest {

    private Recipe buildRecipe(
            String id,
            String title,
            Integer totalMinutes,
            String difficulty,
            String dishType,
            boolean isSoup,
            String costLevel,
            String imageUrl,
            String... mealTypes
    ) {
        Recipe recipe = new Recipe();
        recipe.setId(id);
        recipe.setTitle(title);
        recipe.setTotalMinutes(totalMinutes);
        recipe.setDifficulty(difficulty);
        recipe.setDishType(dishType);
        recipe.setSoup(isSoup);
        recipe.setCostLevel(costLevel);
        recipe.setImageUrl(imageUrl);
        if (mealTypes != null && mealTypes.length > 0) {
            recipe.setMealTypes(new ArrayList<>(Arrays.asList(mealTypes)));
        }
        return recipe;
    }

    @Test
    public void normalizeVietnamese_handlesDiacriticsDStrokeAndWhitespace() {
        assertEquals("pho bo", RecipeFilterHelper.normalizeVietnamese("  Phở   Bò  "));
        assertEquals("dau hu sot ca", RecipeFilterHelper.normalizeVietnamese("Đậu hũ sốt cà"));
        assertEquals("canh chua ca", RecipeFilterHelper.normalizeVietnamese("CANH CHUA CÁ"));
        assertEquals("", RecipeFilterHelper.normalizeVietnamese("   "));
        assertEquals("", RecipeFilterHelper.normalizeVietnamese(null));
    }

    @Test
    public void filterExploreRecipes_searchSupportsSignedAndUnsignedVietnamese() {
        ArrayList<Recipe> source = new ArrayList<>();
        source.add(buildRecipe("1", "Phở bò tái chín", 120, "trung_binh", "mon_nuoc", true, "vua", "https://img/1.jpg", "sang", "trua"));
        source.add(buildRecipe("2", "Đậu hũ chiên giòn", 20, "de", "mon_chay", false, "thap", "", "trua", "toi"));
        source.add(buildRecipe("3", "Trứng chiên hành", 10, "de", "mon_man", false, "thap", "https://img/3.jpg", "sang"));

        ArrayList<Recipe> byUnsigned = RecipeFilterHelper.filterExploreRecipes(
                source, "pho bo", RecipeFilterHelper.CATEGORY_ALL, false, false, false, false
        );
        assertEquals(1, byUnsigned.size());
        assertEquals("1", byUnsigned.get(0).getId());

        ArrayList<Recipe> byDauHu = RecipeFilterHelper.filterExploreRecipes(
                source, "dau hu", RecipeFilterHelper.CATEGORY_ALL, false, false, false, false
        );
        assertEquals(1, byDauHu.size());
        assertEquals("2", byDauHu.get(0).getId());

        ArrayList<Recipe> byUpper = RecipeFilterHelper.filterExploreRecipes(
                source, "TRUNG", RecipeFilterHelper.CATEGORY_ALL, false, false, false, false
        );
        assertEquals(1, byUpper.size());
        assertEquals("3", byUpper.get(0).getId());
    }

    @Test
    public void filterExploreRecipes_under30ExcludesExact30AndNullWhenActive() {
        ArrayList<Recipe> source = new ArrayList<>();
        source.add(buildRecipe("under", "Món 29 phút", 29, "de", "mon_man", false, "thap", null, "trua"));
        source.add(buildRecipe("exact30", "Món 30 phút", 30, "de", "mon_man", false, "thap", null, "trua"));
        source.add(buildRecipe("nullTime", "Món chưa rõ thời gian", null, "de", "mon_man", false, "thap", null, "trua"));

        ArrayList<Recipe> quickFiltered = RecipeFilterHelper.filterExploreRecipes(
                source, "", RecipeFilterHelper.CATEGORY_ALL, true, false, false, false
        );
        assertEquals(1, quickFiltered.size());
        assertEquals("under", quickFiltered.get(0).getId());

        ArrayList<Recipe> allIncluded = RecipeFilterHelper.filterExploreRecipes(
                source, "", RecipeFilterHelper.CATEGORY_ALL, false, false, false, false
        );
        assertEquals(3, allIncluded.size());
    }

    @Test
    public void filterExploreRecipes_combinesCategoryAndQuickFiltersWithAndSemantics() {
        ArrayList<Recipe> source = new ArrayList<>();
        source.add(buildRecipe("match", "Canh rau ngót nấu nhanh", 20, "de", "mon_chay", true, "thap", "https://img/match.jpg", "trua", "toi"));
        source.add(buildRecipe("noImg", "Canh cải ngọt chay", 15, "de", "mon_chay", true, "thap", "  ", "trua"));
        source.add(buildRecipe("costVua", "Canh nấm chay", 25, "de", "mon_chay", true, "vua", "https://img/vua.jpg", "toi"));
        source.add(buildRecipe("notVegan", "Canh chua cá", 25, "de", "mon_nuoc", true, "thap", "https://img/fish.jpg", "toi"));

        ArrayList<Recipe> results = RecipeFilterHelper.filterExploreRecipes(
                source,
                "canh",
                RecipeFilterHelper.CATEGORY_VEGAN,
                true,
                true,
                true,
                true
        );

        assertEquals(1, results.size());
        assertEquals("match", results.get(0).getId());
        assertTrue(RecipeFilterHelper.matchesCategory(source.get(3), RecipeFilterHelper.CATEGORY_SOUP));
        assertFalse(RecipeFilterHelper.matchesCategory(source.get(3), RecipeFilterHelper.CATEGORY_VEGAN));
    }

    @Test
    public void filterExploreRecipes_doesNotMutateSourceList() {
        ArrayList<Recipe> source = new ArrayList<>();
        source.add(buildRecipe("1", "Phở bò", 120, "kho", "mon_nuoc", true, "cao", "https://img/1.jpg", "sang"));
        source.add(buildRecipe("2", "Rau muống xào tỏi", 15, "de", "mon_chay", false, "thap", null, "trua"));

        ArrayList<Recipe> filtered = RecipeFilterHelper.filterExploreRecipes(
                source, "rau", RecipeFilterHelper.CATEGORY_VEGAN, false, false, false, false
        );
        assertEquals(1, filtered.size());
        assertEquals(2, source.size());
    }

    @Test
    public void filterByState_supportsNewCategoriesAndStrictTimeAndSemantics() {
        ArrayList<Recipe> source = new ArrayList<>();
        Recipe fastFood25 = buildRecipe("ff", "Bánh mì kẹp", 25, "de", "mon_man", false, "thap", null, "sang");
        fastFood25.setCategory(RecipeFilterHelper.CATEGORY_FAST_FOOD);
        source.add(fastFood25);

        Recipe exact30Rice = buildRecipe("c30", "Cơm tấm", 30, "de", "mon_man", false, "vua", null, "trua");
        exact30Rice.setCategory(RecipeFilterHelper.CATEGORY_RICE);
        source.add(exact30Rice);

        Recipe nullTimeNoodle = buildRecipe("nNull", "Phở hầm đặc biệt", null, "de", "mon_nuoc", true, "vua", null, "sang");
        nullTimeNoodle.setCategory(RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE);
        source.add(nullTimeNoodle);

        RecipeFilterHelper.FilterState under30 = new RecipeFilterHelper.FilterState();
        under30.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
        ArrayList<Recipe> quick = RecipeFilterHelper.filterByState(source, under30);
        assertEquals(1, quick.size());
        assertEquals("ff", quick.get(0).getId());

        RecipeFilterHelper.FilterState mid = new RecipeFilterHelper.FilterState();
        mid.category = RecipeFilterHelper.CATEGORY_RICE;
        mid.timeFilter = RecipeFilterHelper.TIME_30_60;
        ArrayList<Recipe> riceMid = RecipeFilterHelper.filterByState(source, mid);
        assertEquals(1, riceMid.size());
        assertEquals("c30", riceMid.get(0).getId());

        RecipeFilterHelper.FilterState soupOnly = new RecipeFilterHelper.FilterState();
        soupOnly.isSoupOnly = true;
        ArrayList<Recipe> soups = RecipeFilterHelper.filterByState(source, soupOnly);
        assertEquals(1, soups.size());
        assertEquals("nNull", soups.get(0).getId());
    }
}

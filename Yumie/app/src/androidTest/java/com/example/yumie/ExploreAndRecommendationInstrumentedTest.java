package com.example.yumie;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.yumie.activities.RecommendationResultsActivity;
import com.example.yumie.dao.IngredientDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecommendationFilter;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.RecommendationEngine;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumentation tests kiểm thử dữ liệu thật từ Supabase (100 công thức + 207 nguyên liệu)
 * cho bộ lọc Explore, IngredientDAO và thuật toán gợi ý "Hôm nay nấu gì?".
 */
@RunWith(AndroidJUnit4.class)
public class ExploreAndRecommendationInstrumentedTest {

    @Test
    public void liveSupabase_recommendationQueryAndEngine_filtersRealRecipesAccurately()
            throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> dataRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getPublishedRecipesForRecommendation("InstrTest", new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                dataRef.set(recipes);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout fetching recommendation recipes", latch.await(30, TimeUnit.SECONDS));
        assertNull("Unexpected error: " + errorRef.get(), errorRef.get());

        ArrayList<Recipe> recipes = dataRef.get();
        assertNotNull(recipes);
        assertEquals(100, recipes.size());

        // Kiểm tra nhúng được recipe_ingredients -> ingredient_group thật trên Supabase
        int recipesWithLinks = 0;
        for (int i = 0; i < recipes.size(); i++) {
            if (recipes.get(i).getIngredients() != null && !recipes.get(i).getIngredients().isEmpty()) {
                recipesWithLinks++;
            }
        }
        assertTrue("Expected most live recipes to embed ingredient links", recipesWithLinks >= 90);

        // Chạy lọc Món chay
        RecommendationFilter veganFilter = new RecommendationFilter();
        veganFilter.setPreference(RecommendationFilter.PREF_VEGAN);
        RecommendationEngine.RecommendationOutput veganOut =
                RecommendationEngine.recommend(recipes, veganFilter);
        assertFalse("Expected vegan recipes in live dataset", veganOut.exactResults.isEmpty());
        for (int i = 0; i < veganOut.exactResults.size(); i++) {
            assertEquals("mon_chay", veganOut.exactResults.get(i).getRecipe().getDishType());
        }

        // Chạy lọc Dưới 15 phút: toàn bộ kết quả exact phải có total_minutes != null && < 15
        RecommendationFilter quickFilter = new RecommendationFilter();
        quickFilter.setTimeBand(RecommendationFilter.TIME_UNDER_15);
        quickFilter.setIngredientGroups(new ArrayList<>(Arrays.asList("trung", "rau")));
        RecommendationEngine.RecommendationOutput quickOut =
                RecommendationEngine.recommend(recipes, quickFilter);
        for (int i = 0; i < quickOut.exactResults.size(); i++) {
            Integer mins = quickOut.exactResults.get(i).getRecipe().getTotalMinutes();
            assertNotNull(mins);
            assertTrue("Expected < 15 minutes, got " + mins, mins < 15);
        }
    }

    @Test
    public void liveSupabase_exploreFilter_supportsUnsignedVietnameseAndAndCombination()
            throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> dataRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getPublishedRecipes("InstrExplore", new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                dataRef.set(recipes);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout fetching published recipes", latch.await(25, TimeUnit.SECONDS));
        assertNull(errorRef.get());

        ArrayList<Recipe> all = dataRef.get();
        assertNotNull(all);
        assertEquals(100, all.size());

        ArrayList<Recipe> phoMatches = RecipeFilterHelper.filterExploreRecipes(
                all, "pho", RecipeFilterHelper.CATEGORY_ALL, false, false, false, false
        );
        assertFalse("Expected unsigned query 'pho' to match Phở recipes", phoMatches.isEmpty());

        ArrayList<Recipe> easyBudgetWithImage = RecipeFilterHelper.filterExploreRecipes(
                all, "", RecipeFilterHelper.CATEGORY_ALL, false, true, true, true
        );
        for (int i = 0; i < easyBudgetWithImage.size(); i++) {
            Recipe r = easyBudgetWithImage.get(i);
            assertEquals("de", r.getDifficulty());
            assertEquals("thap", r.getCostLevel());
            assertNotNull(r.getImageUrl());
            assertFalse(r.getImageUrl().trim().isEmpty());
        }
    }

    @Test
    public void liveSupabase_ingredientDirectory_returnsAllIngredients() throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        IngredientDAO dao = new IngredientDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Ingredient>> ingRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getAllIngredients("InstrIng", new IngredientDAO.IngredientListCallback() {
            @Override
            public void onSuccess(ArrayList<Ingredient> ingredients) {
                ingRef.set(ingredients);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout fetching ingredients", latch.await(25, TimeUnit.SECONDS));
        assertNull(errorRef.get());
        assertNotNull(ingRef.get());
        assertTrue("Expected at least 200 ingredients, got " + ingRef.get().size(), ingRef.get().size() >= 200);
    }

    @Test
    public void recommendationResultsActivity_launchesWithFilterAndDisplaysRealMatches()
            throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecommendationFilter filter = new RecommendationFilter();
        filter.setMealCode("trua");
        filter.setPreference(RecommendationFilter.PREF_ANY);

        Intent intent = new Intent(context, RecommendationResultsActivity.class);
        intent.putExtra(RecommendationResultsActivity.EXTRA_RECOMMENDATION_FILTER, filter);

        try (ActivityScenario<RecommendationResultsActivity> scenario = ActivityScenario.launch(intent)) {
            long deadline = System.currentTimeMillis() + 20000L;
            final boolean[] loaded = {false};
            while (System.currentTimeMillis() < deadline && !loaded[0]) {
                scenario.onActivity(activity -> {
                    RecyclerView rv = activity.findViewById(R.id.rvRecommendationResults);
                    View loading = activity.findViewById(R.id.layoutResultsLoading);
                    TextView tvCount = activity.findViewById(R.id.tvResultsCount);
                    if (loading.getVisibility() == View.GONE
                            && rv.getVisibility() == View.VISIBLE
                            && rv.getAdapter() != null
                            && rv.getAdapter().getItemCount() > 0
                            && tvCount.getText() != null) {
                        loaded[0] = true;
                    }
                });
                if (!loaded[0]) {
                    Thread.sleep(350);
                }
            }
            assertTrue("Expected RecommendationResultsActivity to load real results from Supabase", loaded[0]);
        }
    }
}

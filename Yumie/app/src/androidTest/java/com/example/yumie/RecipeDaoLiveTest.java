package com.example.yumie;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;
import com.example.yumie.models.RecipeStep;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumentation test goi Supabase REST API that qua Volley de kiem tra doc du lieu cong thuc.
 */
@RunWith(AndroidJUnit4.class)
public class RecipeDaoLiveTest {

    @Test
    public void getPublishedRecipes_returnsLiveSupabaseRecipesWithExpectedNullHandling() throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> resultRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getPublishedRecipes(new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                resultRef.set(recipes);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout waiting for Supabase getPublishedRecipes", latch.await(25, TimeUnit.SECONDS));
        assertNull("Expected no error but got: " + errorRef.get(), errorRef.get());

        ArrayList<Recipe> recipes = resultRef.get();
        assertNotNull(recipes);
        assertEquals(100, recipes.size());

        Recipe bunOc = findByTitle(recipes, "Bún ốc");
        assertNotNull("Missing Bún ốc in live recipes", bunOc);
        assertNull(bunOc.getPrepMinutes());
        assertNull(bunOc.getCookMinutes());
        assertNull(bunOc.getTotalMinutes());

        Recipe bunBung = findByTitle(recipes, "Bún bung");
        assertNotNull("Missing Bún bung in live recipes", bunBung);
        assertNull(bunBung.getImageUrl());

        Recipe phoBo = findByTitle(recipes, "Phở bò");
        assertNotNull("Missing Phở bò in live recipes", phoBo);
        assertEquals(Integer.valueOf(445), phoBo.getTotalMinutes());
        assertTrue(phoBo.isTimeIsEstimate());
    }

    @Test
    public void getRecipeById_loadsOrderedIngredientsAndStepsForPhoBo() throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        ArrayList<Recipe> all = fetchAllSync(dao);
        Recipe phoBoSummary = findByTitle(all, "Phở bò");
        assertNotNull(phoBoSummary);

        CountDownLatch detailLatch = new CountDownLatch(1);
        AtomicReference<Recipe> detailRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getRecipeById(phoBoSummary.getId(), new RecipeDAO.RecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                detailRef.set(recipe);
                detailLatch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                detailLatch.countDown();
            }
        });

        assertTrue("Timeout waiting for Supabase getRecipeById", detailLatch.await(25, TimeUnit.SECONDS));
        assertNull("Expected no error but got: " + errorRef.get(), errorRef.get());

        Recipe detail = detailRef.get();
        assertNotNull(detail);
        assertEquals("Phở bò", detail.getTitle());
        assertNotNull(detail.getSourceUrl());

        ArrayList<RecipeIngredient> ingredients = detail.getIngredients();
        assertNotNull(ingredients);
        assertFalse(ingredients.isEmpty());
        for (int i = 1; i < ingredients.size(); i++) {
            assertTrue(ingredients.get(i - 1).getPosition() <= ingredients.get(i).getPosition());
        }

        ArrayList<RecipeStep> steps = detail.getSteps();
        assertNotNull(steps);
        assertFalse(steps.isEmpty());
        for (int i = 1; i < steps.size(); i++) {
            assertTrue(steps.get(i - 1).getStepNumber() <= steps.get(i).getStepNumber());
        }
    }

    @Test
    public void getRecipeById_unknownUuid_returnsErrorWithoutFakeData() throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Recipe> detailRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getRecipeById("00000000-0000-0000-0000-000000000000", new RecipeDAO.RecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                detailRef.set(recipe);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout waiting for unknown recipe error", latch.await(20, TimeUnit.SECONDS));
        assertNull(detailRef.get());
        assertNotNull(errorRef.get());
        assertFalse(errorRef.get().trim().isEmpty());
    }

    private static ArrayList<Recipe> fetchAllSync(RecipeDAO dao) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> resultRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getPublishedRecipes(new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                resultRef.set(recipes);
                latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errorRef.set(errorMessage);
                latch.countDown();
            }
        });

        assertTrue("Timeout waiting for Supabase fetchAllSync", latch.await(25, TimeUnit.SECONDS));
        assertNull(errorRef.get());
        return resultRef.get();
    }

    private static Recipe findByTitle(ArrayList<Recipe> recipes, String title) {
        for (int i = 0; i < recipes.size(); i++) {
            Recipe item = recipes.get(i);
            if (title.equals(item.getTitle())) {
                return item;
            }
        }
        return null;
    }
}

package com.example.yumie;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.yumie.activities.RecipeWheelActivity;
import com.example.yumie.dao.IngredientDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.SupabaseConfig;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.RecipeWheelHelper;
import com.example.yumie.views.RecipeWheelView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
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
 * cho bộ lọc Explore, IngredientDAO và Vòng quay Yumie (Phase 9.2.2).
 */
@RunWith(AndroidJUnit4.class)
public class ExploreAndRecommendationInstrumentedTest {

    @Test
    public void liveSupabase_wheelQuery_returnsFullEligiblePublicPoolAndRandomizesAccurately()
            throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> dataRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        dao.getAllPublicRecipesForWheel("InstrWheelTest", new RecipeDAO.RecipeListCallback() {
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

        assertTrue("Timeout fetching wheel public recipes", latch.await(30, TimeUnit.SECONDS));
        assertNull("Unexpected error: " + errorRef.get(), errorRef.get());

        ArrayList<Recipe> recipes = dataRef.get();
        assertNotNull(recipes);
        assertEquals(100, recipes.size());

        Set<String> seenIds = new HashSet<>();
        for (int i = 0; i < recipes.size(); i++) {
            Recipe r = recipes.get(i);
            assertEquals("published", r.getStatus());
            assertEquals("public", r.getVisibility());
            assertTrue("Duplicate recipe ID in wheel pool", seenIds.add(r.getId()));
        }

        ArrayList<Recipe> sample1 = RecipeWheelHelper.pickAutoWheelRecipes(recipes, new Random(11L));
        ArrayList<Recipe> sample2 = RecipeWheelHelper.pickAutoWheelRecipes(recipes, new Random(99L));
        assertEquals(RecipeWheelHelper.MAX_WHEEL_ITEMS, sample1.size());
        assertEquals(RecipeWheelHelper.MAX_WHEEL_ITEMS, sample2.size());
        assertFalse("Expected different random draws from full pool",
                collectTitles(sample1).equals(collectTitles(sample2)));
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

        RecipeFilterHelper.FilterState state = new RecipeFilterHelper.FilterState();
        state.query = "bun";
        state.difficulty = "de";
        ArrayList<Recipe> byState = RecipeFilterHelper.filterByState(all, state);
        for (int i = 0; i < byState.size(); i++) {
            assertEquals("de", byState.get(i).getDifficulty());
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
    public void recipeWheelActivity_loadsAutoWheelAndSupportsRefreshAndLifecycleCancel()
            throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent intent = new Intent(context, RecipeWheelActivity.class);

        try (ActivityScenario<RecipeWheelActivity> scenario = ActivityScenario.launch(intent)) {
            long deadline = System.currentTimeMillis() + 25000L;
            final boolean[] loaded = {false};
            while (System.currentTimeMillis() < deadline && !loaded[0]) {
                scenario.onActivity(activity -> {
                    View stage = activity.findViewById(R.id.layoutWheelStage);
                    View loading = activity.findViewById(R.id.layoutWheelLoading);
                    RecipeWheelView wheel = activity.findViewById(R.id.recipeWheelView);
                    TextView tvStatus = activity.findViewById(R.id.tvWheelModeStatus);
                    if (loading.getVisibility() == View.GONE
                            && stage.getVisibility() == View.VISIBLE
                            && wheel.getRecipeCount() == RecipeWheelHelper.MAX_WHEEL_ITEMS
                            && tvStatus.getText() != null
                            && tvStatus.getText().toString().contains("8")) {
                        loaded[0] = true;
                    }
                });
                if (!loaded[0]) {
                    Thread.sleep(350);
                }
            }
            assertTrue("Expected RecipeWheelActivity to load 8 public recipes", loaded[0]);

            // Bấm Làm mới danh sách và kiểm tra quay thật (>= 400ms vẫn đang quay) + hủy lifecycle
            final float[] startRot = new float[1];
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.btnWheelManageList).performClick();
                RecipeWheelView wheel = activity.findViewById(R.id.recipeWheelView);
                assertEquals(RecipeWheelHelper.MAX_WHEEL_ITEMS, wheel.getRecipeCount());
                startRot[0] = wheel.getRotationDegrees();

                activity.findViewById(R.id.btnWheelSpin).performClick();
                assertTrue("Expected wheel to enter spinning state", wheel.isSpinning());
                assertFalse("Spin button must disable during spin", activity.findViewById(R.id.btnWheelSpin).isEnabled());
                assertFalse("Manage button must disable during spin", activity.findViewById(R.id.btnWheelManageList).isEnabled());
            });

            Thread.sleep(450);

            scenario.onActivity(activity -> {
                RecipeWheelView wheel = activity.findViewById(R.id.recipeWheelView);
                assertTrue("Expected wheel to still be spinning after 450ms (must not snap instantly)", wheel.isSpinning());
                assertTrue("Expected wheel rotation to advance while spinning", wheel.getRotationDegrees() > startRot[0]);

                wheel.cancelSpin();
                assertFalse("Expected spin cancel to stop cleanly", wheel.isSpinning());
                assertTrue("Spin button must re-enable after cancel", activity.findViewById(R.id.btnWheelSpin).isEnabled());
            });

            // Chuyển sang chế độ Tùy chỉnh và xác nhận 3 món
            scenario.onActivity(activity -> {
                ArrayList<Recipe> pool = activity.getWheelPublicPool();
                assertTrue(pool.size() >= 3);
                activity.onCustomWheelSelectionConfirmed(new ArrayList<>(pool.subList(0, 3)));
                RecipeWheelView wheel = activity.findViewById(R.id.recipeWheelView);
                TextView tvStatus = activity.findViewById(R.id.tvWheelModeStatus);
                assertEquals(3, wheel.getRecipeCount());
                assertTrue(tvStatus.getText().toString().contains("3"));
            });
        }
    }

    @Test
    public void liveSupabase_homeSections_prioritizeImagesAndWikiAttributionLoads() throws InterruptedException {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch under30Latch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> under30Ref = new AtomicReference<>();
        AtomicReference<String> errRef = new AtomicReference<>();
        dao.getHomeSectionRecipes("under_30", 3, "test-home-u30", new RecipeDAO.RecipeListCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                under30Ref.set(recipes);
                under30Latch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errRef.set(errorMessage);
                under30Latch.countDown();
            }
        });
        assertTrue("Timeout loading home under_30 section", under30Latch.await(25, TimeUnit.SECONDS));
        assertNull(errRef.get());
        ArrayList<Recipe> section = under30Ref.get();
        assertNotNull(section);
        assertFalse(section.isEmpty());
        assertTrue(section.size() <= 3);
        boolean sawPlaceholder = false;
        for (Recipe r : section) {
            boolean hasImg = RecipeWheelHelper.hasValidImageUrl(r);
            if (!hasImg) {
                sawPlaceholder = true;
            } else {
                assertFalse("Image-backed recipes must appear before placeholder recipes", sawPlaceholder);
            }
        }
        assertTrue("Expected at least 1 image-backed recipe in under_30 home section",
                RecipeWheelHelper.hasValidImageUrl(section.get(0)));

        // Kiểm tra món Phở bò dùng URL WebP ổn định trên recipe-images và đầy đủ thông tin ghi công ảnh
        CountDownLatch searchLatch = new CountDownLatch(1);
        AtomicReference<ArrayList<Recipe>> phoSearchRef = new AtomicReference<>();
        RecipeFilterHelper.FilterState phoFilter = new RecipeFilterHelper.FilterState();
        phoFilter.query = "Phở bò";
        dao.searchPublicRecipes(phoFilter, 0, 10, "test-pho-attr", new RecipeDAO.SearchPageCallback() {
            @Override
            public void onSuccess(RecipeDAO.SearchPageResult result) {
                phoSearchRef.set(result.recipes);
                searchLatch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errRef.set(errorMessage);
                searchLatch.countDown();
            }
        });
        assertTrue("Timeout searching Phở bò", searchLatch.await(25, TimeUnit.SECONDS));
        Recipe phoSummary = null;
        for (Recipe r : phoSearchRef.get()) {
            if ("Phở bò".equals(r.getTitle())) {
                phoSummary = r;
                break;
            }
        }
        assertNotNull("Expected Phở bò in search_public_recipes", phoSummary);

        CountDownLatch detailLatch = new CountDownLatch(1);
        AtomicReference<Recipe> detailRef = new AtomicReference<>();
        dao.getRecipeById(phoSummary.getId(), new RecipeDAO.RecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                detailRef.set(recipe);
                detailLatch.countDown();
            }

            @Override
            public void onError(String errorMessage) {
                errRef.set(errorMessage);
                detailLatch.countDown();
            }
        });
        assertTrue("Timeout loading Phở bò detail", detailLatch.await(25, TimeUnit.SECONDS));
        Recipe detail = detailRef.get();
        assertNotNull(detail);
        assertNotNull(detail.getImageUrl());
        String expectedPrefix = SupabaseConfig.SUPABASE_URL
                + "/storage/v1/object/public/"
                + SupabaseConfig.PUBLIC_RECIPE_IMAGES_BUCKET
                + "/system/";
        assertTrue(detail.getImageUrl().startsWith(expectedPrefix));
        assertTrue(detail.getImageUrl().endsWith(".webp"));
        assertNotNull(detail.getImageAuthor());
        assertFalse(detail.getImageAuthor().trim().isEmpty());
        assertNotNull(detail.getImageLicense());
        assertFalse(detail.getImageLicense().trim().isEmpty());
        assertNotNull(detail.getImageSourceUrl());
        assertFalse(detail.getImageSourceUrl().trim().isEmpty());
    }

    private static Set<String> collectTitles(ArrayList<Recipe> list) {
        Set<String> set = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            set.add(list.get(i).getId());
        }
        return set;
    }
}

package com.example.yumie;

import android.content.SharedPreferences;

import com.example.yumie.models.Recipe;
import com.example.yumie.utils.RecipeWheelConfigStore;
import com.example.yumie.utils.RecipeWheelHelper;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests Phase 9.2.2 cho Vòng quay Yumie:
 * - Lọc công thức published + public, loại bỏ Private / Removed / Draft / trùng lặp.
 * - Chọn ngẫu nhiên Tự động trên toàn bộ kho (> 10 món) và ưu tiên món có ảnh.
 * - Đối chiếu & chống trùng chế độ Tùy chỉnh (2–8 món).
 * - Độ chính xác tuyệt đối của góc dừng và kim chỉ 12 giờ cho 2..8 ô.
 * - Tách biệt cấu hình SharedPreferences theo từng tài khoản.
 */
public class RecipeWheelTest {

    private Recipe makeRecipe(String id, String title, String status, String visibility, String imageUrl) {
        Recipe r = new Recipe();
        r.setId(id);
        r.setTitle(title);
        r.setStatus(status);
        r.setVisibility(visibility);
        r.setImageUrl(imageUrl);
        return r;
    }

    @Test
    public void eligibilityFilter_excludesPrivateRemovedDraftAndDuplicates() {
        List<Recipe> pool = Arrays.asList(
                makeRecipe("r1", "Phở bò", "published", "public", "https://example.com/1.jpg"),
                makeRecipe("r1", "Phở bò trùng", "published", "public", "https://example.com/1b.jpg"),
                makeRecipe("r2", "Món riêng tư", "published", "private", "https://example.com/2.jpg"),
                makeRecipe("r3", "Món bị gỡ", "removed", "public", "https://example.com/3.jpg"),
                makeRecipe("r4", "Bản nháp", "draft", "private", "https://example.com/4.jpg"),
                makeRecipe("r5", "Chờ duyệt", "pending", "public", "https://example.com/5.jpg"),
                makeRecipe("", "Không ID", "published", "public", "https://example.com/6.jpg"),
                makeRecipe("r7", "   ", "published", "public", "https://example.com/7.jpg"),
                makeRecipe("r8", "Bún chả", "published", "public", null)
        );

        ArrayList<Recipe> filtered = RecipeWheelHelper.dedupeEligiblePublicRecipes(pool);
        assertEquals(2, filtered.size());
        assertEquals("r1", filtered.get(0).getId());
        assertEquals("r8", filtered.get(1).getId());
    }

    @Test
    public void autoPick_prioritizesValidImagesAndSamplesAcrossFullPoolBeyondFirst10() {
        ArrayList<Recipe> fullPool = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            // Tất cả 40 món đều Public và có ảnh hợp lệ
            fullPool.add(makeRecipe("pub-" + i, "Món " + i, "published", "public", "https://cdn.yumie/" + i + ".jpg"));
        }
        // Chèn thêm 15 món Public không có ảnh ở đầu danh sách để xác minh ưu tiên món có ảnh
        for (int i = 0; i < 15; i++) {
            fullPool.add(0, makeRecipe("noimg-" + i, "Không ảnh " + i, "published", "public", null));
        }

        Random rng = new Random(42L);
        Set<String> seenIdsAcrossRuns = new HashSet<>();
        boolean sawTailItem = false;

        for (int run = 0; run < 20; run++) {
            ArrayList<Recipe> picked = RecipeWheelHelper.pickAutoWheelRecipes(fullPool, rng);
            assertEquals(RecipeWheelHelper.MAX_WHEEL_ITEMS, picked.size());
            Set<String> uniqueRun = new HashSet<>();
            for (Recipe r : picked) {
                assertTrue("Expected image-backed item to be prioritized", RecipeWheelHelper.hasValidImageUrl(r));
                assertTrue("No duplicates allowed in wheel", uniqueRun.add(r.getId()));
                seenIdsAcrossRuns.add(r.getId());
                if (r.getId().startsWith("pub-2") || r.getId().startsWith("pub-3")) {
                    sawTailItem = true;
                }
            }
        }
        assertTrue("Expected random sampling beyond first 10 items", sawTailItem);
        assertTrue("Expected broad diversity across full pool", seenIdsAcrossRuns.size() > 16);
    }

    @Test
    public void autoPick_handlesSmallerPoolsAndFallsBackToNoImageWhenNeeded() {
        ArrayList<Recipe> tooSmall = new ArrayList<>();
        tooSmall.add(makeRecipe("one", "Một món", "published", "public", "https://img/1.jpg"));
        assertTrue(RecipeWheelHelper.pickAutoWheelRecipes(tooSmall, new Random(1L)).isEmpty());

        ArrayList<Recipe> fiveMixed = new ArrayList<>();
        fiveMixed.add(makeRecipe("a", "Có ảnh 1", "published", "public", "https://img/a.jpg"));
        fiveMixed.add(makeRecipe("b", "Có ảnh 2", "published", "public", "https://img/b.jpg"));
        fiveMixed.add(makeRecipe("c", "Không ảnh 1", "published", "public", null));
        fiveMixed.add(makeRecipe("d", "Không ảnh 2", "published", "public", ""));
        fiveMixed.add(makeRecipe("priv", "Riêng tư", "published", "private", "https://img/p.jpg"));

        ArrayList<Recipe> picked = RecipeWheelHelper.pickAutoWheelRecipes(fiveMixed, new Random(7L));
        assertEquals(4, picked.size());
    }

    @Test
    public void customReconcile_removesUnavailableOrPrivateRecipesAndDeduplicates() {
        List<Recipe> livePool = Arrays.asList(
                makeRecipe("r1", "Cơm tấm", "published", "public", "https://img/1.jpg"),
                makeRecipe("r2", "Mì Quảng", "published", "public", "https://img/2.jpg"),
                makeRecipe("r3", "Bánh xèo", "published", "private", "https://img/3.jpg")
        );
        List<String> saved = Arrays.asList("r1", "r1", "r3", "deleted-id", "r2");

        RecipeWheelHelper.ReconcileResult result = RecipeWheelHelper.reconcileCustomSelection(saved, livePool);
        assertEquals(2, result.validRecipes.size());
        assertEquals(Arrays.asList("r1", "r2"), result.validIds);
        assertEquals(2, result.removedCount);
    }

    @Test
    public void spinTarget_pointerAndWinningSliceMatchExactlyForAllSliceCounts2To8() {
        Random rng = new Random(2026L);
        float currentRot = 17.5f;

        for (int sliceCount = 2; sliceCount <= 8; sliceCount++) {
            int[] hitCounts = new int[sliceCount];
            for (int iter = 0; iter < 400; iter++) {
                RecipeWheelHelper.SpinTarget target = RecipeWheelHelper.computeSpinTarget(sliceCount, currentRot, rng);
                assertTrue(target.durationMs >= RecipeWheelHelper.SPIN_MIN_DURATION_MS);
                assertTrue(target.durationMs <= RecipeWheelHelper.SPIN_MAX_DURATION_MS);
                assertTrue(target.targetRotationDegrees > currentRot + 4 * 360f);

                int resolved = RecipeWheelHelper.resolveWinningIndex(target.targetRotationDegrees, sliceCount);
                assertEquals(
                        "Mismatch for sliceCount=" + sliceCount + " rot=" + target.targetRotationDegrees,
                        target.winnerIndex,
                        resolved
                );
                hitCounts[target.winnerIndex]++;
                currentRot = RecipeWheelHelper.normalizeDegrees(target.targetRotationDegrees);
            }
            for (int i = 0; i < sliceCount; i++) {
                assertTrue("Slice " + i + " should be reachable for sliceCount=" + sliceCount, hitCounts[i] > 15);
            }
        }
    }

    @Test
    public void wheelConfigStore_isolatesPerAccountAndClearsCleanly() {
        InMemorySharedPreferences prefs = new InMemorySharedPreferences();
        RecipeWheelConfigStore store = new RecipeWheelConfigStore(prefs);

        store.saveCustomIds("user-a", Arrays.asList("r1", "r2", "r1", "r3"));
        store.saveCustomIds("user-b", Arrays.asList("r9", "r10"));

        assertEquals(Arrays.asList("r1", "r2", "r3"), store.getCustomIds("user-a"));
        assertEquals(Arrays.asList("r9", "r10"), store.getCustomIds("user-b"));
        assertTrue(store.getCustomIds("user-c").isEmpty());

        store.clearAllForUser("user-a");
        assertTrue(store.getCustomIds("user-a").isEmpty());
        assertEquals(Arrays.asList("r9", "r10"), store.getCustomIds("user-b"));
    }

    private static class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> values = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object v = values.get(key);
            return v instanceof String ? (String) v : defValue;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Set<String> getStringSet(String key, Set<String> defValues) {
            Object v = values.get(key);
            return v instanceof Set ? (Set<String>) v : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object v = values.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object v = values.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object v = values.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object v = values.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Set<String> removals = new HashSet<>();
                private boolean clear = false;

                @Override
                public Editor putString(String key, String value) {
                    if (value == null) removals.add(key);
                    else pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, Set<String> value) {
                    if (value == null) removals.add(key);
                    else pending.put(key, new HashSet<>(value));
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    removals.add(key);
                    pending.remove(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    clear = true;
                    pending.clear();
                    removals.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    if (clear) values.clear();
                    for (String k : removals) values.remove(k);
                    values.putAll(pending);
                    return true;
                }

                @Override
                public void apply() {
                    commit();
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }
    }
}

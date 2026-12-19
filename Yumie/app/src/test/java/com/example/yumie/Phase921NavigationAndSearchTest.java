package com.example.yumie;

import android.content.SharedPreferences;

import com.example.yumie.adapters.CategoryGridAdapter;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SearchHistoryHelper;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị cho Phase 9.2.1:
 * - SearchHistoryHelper: tối đa 10 mục, không lưu rỗng/trùng lặp, đưa từ khóa tìm lại lên đầu, tách theo tài khoản.
 * - CategoryGridAdapter: đủ 8 danh mục chuẩn database.
 * - RecipeFilterHelper: trạng thái mặc định vs có bộ lọc cho Explore & SearchActivity.
 */
public class Phase921NavigationAndSearchTest {

    private static SharedPreferences createInMemoryPrefs() {
        Map<String, Object> store = new HashMap<>();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("putString".equals(name)) {
                        if (args[1] == null) {
                            store.remove((String) args[0]);
                        } else {
                            store.put((String) args[0], args[1]);
                        }
                        return proxy;
                    }
                    if ("remove".equals(name)) {
                        store.remove((String) args[0]);
                        return proxy;
                    }
                    if ("clear".equals(name)) {
                        store.clear();
                        return proxy;
                    }
                    if ("commit".equals(name)) {
                        return true;
                    }
                    return proxy;
                }
        );
        return (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getString".equals(name)) {
                        Object v = store.get((String) args[0]);
                        return v instanceof String ? v : args[1];
                    }
                    if ("edit".equals(name)) {
                        return editor;
                    }
                    return null;
                }
        );
    }

    @Test
    public void searchHistoryHelper_enforcesPerAccountIsolationMax10NoEmptyAndDeduplication() {
        SearchHistoryHelper helper = new SearchHistoryHelper(createInMemoryPrefs());
        String accountA = "user-aaa-111";
        String accountB = "user-bbb-222";

        // Không lưu chuỗi rỗng hoặc toàn khoảng trắng
        assertFalse(helper.addQuery(accountA, null));
        assertFalse(helper.addQuery(accountA, ""));
        assertFalse(helper.addQuery(accountA, "   \t  "));
        assertTrue(helper.getHistory(accountA).isEmpty());

        // Lưu 12 từ khóa -> chỉ giữ tối đa 10 từ khóa gần nhất (Món 12 .. Món 3)
        for (int i = 1; i <= 12; i++) {
            assertTrue(helper.addQuery(accountA, "Món " + i));
        }
        ArrayList<String> listA = helper.getHistory(accountA);
        assertEquals(10, listA.size());
        assertEquals("Món 12", listA.get(0));
        assertEquals("Món 3", listA.get(9));

        // Tìm lại từ khóa trùng lặp (khác hoa thường / thừa khoảng trắng) -> đưa lên đầu, không trùng
        assertTrue(helper.addQuery(accountA, "  món   5 "));
        listA = helper.getHistory(accountA);
        assertEquals(10, listA.size());
        assertEquals("món 5", listA.get(0));
        assertEquals("Món 12", listA.get(1));

        // Xóa từng mục
        assertTrue(helper.removeQuery(accountA, "Món 12"));
        listA = helper.getHistory(accountA);
        assertEquals(9, listA.size());
        assertFalse(listA.contains("Món 12"));

        // Tài khoản B hoàn toàn tách biệt khỏi tài khoản A
        assertTrue(helper.getHistory(accountB).isEmpty());
        assertTrue(helper.addQuery(accountB, "Bún bò Huế"));
        assertEquals(1, helper.getHistory(accountB).size());
        assertEquals("Bún bò Huế", helper.getHistory(accountB).get(0));
        assertFalse(helper.getHistory(accountA).contains("Bún bò Huế"));

        // Xóa toàn bộ lịch sử tài khoản A không ảnh hưởng tài khoản B
        assertTrue(helper.clearHistory(accountA));
        assertTrue(helper.getHistory(accountA).isEmpty());
        assertEquals(1, helper.getHistory(accountB).size());
    }

    @Test
    public void categoryGridAdapter_hasAllEightDatabaseCategoriesWithValidMetadata() {
        List<CategoryGridAdapter.CategoryItem> items = CategoryGridAdapter.buildDefaultCategories();
        assertEquals(8, items.size());

        List<String> expectedCodes = Arrays.asList(
                RecipeFilterHelper.CATEGORY_FAST_FOOD,
                RecipeFilterHelper.CATEGORY_SNACK,
                RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE,
                RecipeFilterHelper.CATEGORY_RICE,
                RecipeFilterHelper.CATEGORY_VEGAN,
                RecipeFilterHelper.CATEGORY_NUTRITIOUS,
                RecipeFilterHelper.CATEGORY_DESSERT,
                RecipeFilterHelper.CATEGORY_MAIN
        );
        for (int i = 0; i < expectedCodes.size(); i++) {
            assertEquals(expectedCodes.get(i), items.get(i).categoryCode);
            assertFalse(items.get(i).title.trim().isEmpty());
            assertTrue(items.get(i).iconRes != 0);
        }
    }

    @Test
    public void filterState_distinguishesDefaultExploreFromFilteredSearch() {
        RecipeFilterHelper.FilterState empty = new RecipeFilterHelper.FilterState();
        assertFalse(empty.hasQuery());
        assertFalse(empty.hasActiveFilters());
        assertFalse(empty.isSearchOrFilterActive());
        assertEquals(0, empty.countActiveFilters());

        RecipeFilterHelper.FilterState catMain = new RecipeFilterHelper.FilterState();
        catMain.category = RecipeFilterHelper.CATEGORY_MAIN;
        assertTrue(catMain.hasActiveFilters());
        assertTrue(catMain.isSearchOrFilterActive());
        assertEquals(1, catMain.countActiveFilters());

        catMain.query = "thịt kho";
        catMain.timeFilter = RecipeFilterHelper.TIME_UNDER_30;
        assertEquals(2, catMain.countActiveFilters());
        catMain.resetFiltersKeepQuery();
        assertEquals("thịt kho", catMain.query);
        assertEquals(0, catMain.countActiveFilters());
        assertTrue(catMain.isSearchOrFilterActive());
    }
}

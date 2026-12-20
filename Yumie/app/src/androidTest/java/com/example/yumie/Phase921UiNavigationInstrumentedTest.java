package com.example.yumie;

import android.content.Context;
import android.content.Intent;
import android.view.Menu;
import android.view.View;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.yumie.activities.AccountInfoActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.SearchActivity;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.User;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SearchHistoryHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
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
 * Instrumentation tests cho Phase 9.2.1:
 * - BottomNavigationView 4 tab: Trang chủ | Khám phá | Cộng đồng | Cá nhân.
 * - HomeFragment: nút tìm kiếm không nhập liệu trực tiếp & RecyclerView GridLayoutManager ngang cho Favorites.
 * - SearchActivity: mặc định ẩn bộ lọc, hiển thị 8 danh mục GridView 2 cột, gợi ý thật khi gõ, lọc/kết quả, xóa từ khóa về mặc định.
 * - Live RPC search_public_recipes (phân trang 10 món không trùng) & get_public_community_feed (chỉ user public).
 */
@RunWith(AndroidJUnit4.class)
public class Phase921UiNavigationInstrumentedTest {

    private static final String QA_UID_A = "aaaa1111-1111-4111-8111-111111111111";
    private static final String QA_UID_B = "bbbb2222-2222-4222-8222-222222222222";

    private Context context;
    private SessionHelper sessionHelper;
    private SearchHistoryHelper searchHistoryHelper;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        sessionHelper = new SessionHelper(context);
        searchHistoryHelper = new SearchHistoryHelper(context);
        sessionHelper.clearSession();
        searchHistoryHelper.clearHistory(QA_UID_A);
        searchHistoryHelper.clearHistory(QA_UID_B);

        long futureExpiry = (System.currentTimeMillis() / 1000L) + 3600L;
        sessionHelper.saveSession(
                "instr.dummy.access",
                "instr.dummy.refresh",
                futureExpiry,
                new User(QA_UID_A, "instr@yumie.local", "Instr User", null, null)
        );
        FavoriteSessionCache.replaceAll(sessionHelper.getSessionGeneration(), Collections.emptySet());
    }

    @After
    public void tearDown() {
        searchHistoryHelper.clearHistory(QA_UID_A);
        searchHistoryHelper.clearHistory(QA_UID_B);
        sessionHelper.clearSession();
        FavoriteSessionCache.clear();
    }

    @Test
    public void liveSupabase_searchPagination_andCommunityFeed_enforceDataRules() throws InterruptedException {
        RecipeDAO dao = new RecipeDAO(context);

        CountDownLatch page1Latch = new CountDownLatch(1);
        AtomicReference<RecipeDAO.SearchPageResult> p1Ref = new AtomicReference<>();
        AtomicReference<String> p1Err = new AtomicReference<>();
        dao.searchPublicRecipes(new RecipeFilterHelper.FilterState(), 0, 10, "Instr921_P1",
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        p1Ref.set(result);
                        page1Latch.countDown();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        p1Err.set(errorMessage);
                        page1Latch.countDown();
                    }
                });
        assertTrue(page1Latch.await(25, TimeUnit.SECONDS));
        assertNull(p1Err.get());
        assertNotNull(p1Ref.get());
        assertEquals(10, p1Ref.get().recipes.size());

        CountDownLatch page2Latch = new CountDownLatch(1);
        AtomicReference<RecipeDAO.SearchPageResult> p2Ref = new AtomicReference<>();
        AtomicReference<String> p2Err = new AtomicReference<>();
        dao.searchPublicRecipes(new RecipeFilterHelper.FilterState(), 10, 10, "Instr921_P2",
                new RecipeDAO.SearchPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.SearchPageResult result) {
                        p2Ref.set(result);
                        page2Latch.countDown();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        p2Err.set(errorMessage);
                        page2Latch.countDown();
                    }
                });
        assertTrue(page2Latch.await(25, TimeUnit.SECONDS));
        assertNull(p2Err.get());
        assertNotNull(p2Ref.get());
        assertEquals(10, p2Ref.get().recipes.size());

        Set<String> seenIds = new HashSet<>();
        for (Recipe r : p1Ref.get().recipes) {
            assertEquals("published", r.getStatus());
            assertEquals("public", r.getVisibility());
            assertTrue(seenIds.add(r.getId()));
        }
        for (Recipe r : p2Ref.get().recipes) {
            assertEquals("published", r.getStatus());
            assertEquals("public", r.getVisibility());
            assertTrue("Duplicate recipe across page 1 and page 2: " + r.getId(), seenIds.add(r.getId()));
        }

        // Community feed chỉ được chứa source_type='user', published, public (không có wiki)
        CountDownLatch feedLatch = new CountDownLatch(1);
        AtomicReference<RecipeDAO.FeedPageResult> feedRef = new AtomicReference<>();
        AtomicReference<String> feedErr = new AtomicReference<>();
        dao.getPublicCommunityFeed(null, null, 10, "Instr921_Feed",
                new RecipeDAO.FeedPageCallback() {
                    @Override
                    public void onSuccess(RecipeDAO.FeedPageResult result) {
                        feedRef.set(result);
                        feedLatch.countDown();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        feedErr.set(errorMessage);
                        feedLatch.countDown();
                    }
                });
        assertTrue(feedLatch.await(25, TimeUnit.SECONDS));
        assertNull(feedErr.get());
        assertNotNull(feedRef.get());
        for (Recipe r : feedRef.get().recipes) {
            assertEquals("user", r.getSourceType());
            assertEquals("published", r.getStatus());
            assertEquals("public", r.getVisibility());
        }
    }

    @Test
    public void searchHistoryHelper_persistsPerAccountAndRespectsDeleteClearInRealPrefs() {
        searchHistoryHelper.addQuery(QA_UID_A, "Phở bò");
        searchHistoryHelper.addQuery(QA_UID_A, "Canh chua");
        searchHistoryHelper.addQuery(QA_UID_B, "Bánh mì");

        ArrayList<String> histA = searchHistoryHelper.getHistory(QA_UID_A);
        ArrayList<String> histB = searchHistoryHelper.getHistory(QA_UID_B);
        assertEquals(2, histA.size());
        assertEquals("Canh chua", histA.get(0));
        assertEquals("Phở bò", histA.get(1));
        assertEquals(1, histB.size());
        assertEquals("Bánh mì", histB.get(0));

        searchHistoryHelper.removeQuery(QA_UID_A, "Canh chua");
        assertEquals(1, searchHistoryHelper.getHistory(QA_UID_A).size());

        searchHistoryHelper.clearHistory(QA_UID_A);
        assertTrue(searchHistoryHelper.getHistory(QA_UID_A).isEmpty());
        assertEquals(1, searchHistoryHelper.getHistory(QA_UID_B).size());
    }

    @Test
    public void mainActivity_showsFourBottomTabs_horizontalFavoritesGrid_andRestoredExploreAndCommunity() {
        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.putExtra(MainActivity.EXTRA_OPEN_TAB, R.id.nav_explore);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(launchIntent)) {
            scenario.onActivity(activity -> {
                activity.getSupportFragmentManager().executePendingTransactions();

                BottomNavigationView nav = activity.findViewById(R.id.bottomNavigation);
                assertNotNull(nav);
                Menu menu = nav.getMenu();
                assertEquals(4, menu.size());
                assertEquals(R.id.nav_home, menu.getItem(0).getItemId());
                assertEquals(R.id.nav_explore, menu.getItem(1).getItemId());
                assertEquals(R.id.nav_community, menu.getItem(2).getItemId());
                assertEquals(R.id.nav_profile, menu.getItem(3).getItemId());

                // Kiểm tra Explore tab
                View explorePrompt = activity.findViewById(R.id.tvExploreSearchPrompt);
                assertNotNull(explorePrompt);
                assertFalse(explorePrompt instanceof EditText);
                TextView header = activity.findViewById(R.id.tvExploreModeHeader);
                assertNotNull(header);
                assertEquals(activity.getString(R.string.explore_all_recipes_header), header.getText().toString());
                assertNotNull(activity.findViewById(R.id.layoutExploreFilterRow));

                // Chuyển sang Community tab
                nav.setSelectedItemId(R.id.nav_community);
                activity.getSupportFragmentManager().executePendingTransactions();

                TextView commTitle = activity.findViewById(R.id.tvCommunityTitle);
                assertNotNull(commTitle);
                assertEquals(activity.getString(R.string.community_title), commTitle.getText().toString());
                assertNotNull(activity.findViewById(R.id.btnCommunityAdd));

                // Chuyển sang Home tab (kiểm tra đồng bộ trước khi callback Favorites async hoàn tất)
                nav.setSelectedItemId(R.id.nav_home);
                activity.getSupportFragmentManager().executePendingTransactions();

                View homeSearchPrompt = activity.findViewById(R.id.tvHomeSearchPrompt);
                assertNotNull(homeSearchPrompt);
                assertFalse(homeSearchPrompt instanceof EditText);
                RecyclerView rvFav = activity.findViewById(R.id.rvHomeFavorites);
                assertNotNull(rvFav);
                assertTrue(rvFav.getLayoutManager() instanceof GridLayoutManager);
                GridLayoutManager glm = (GridLayoutManager) rvFav.getLayoutManager();
                assertEquals(RecyclerView.HORIZONTAL, glm.getOrientation());
                assertEquals(1, glm.getSpanCount());

                TextView btnWheelCta = activity.findViewById(R.id.btnHeroSuggest);
                assertNotNull(btnWheelCta);
                assertEquals(activity.getString(R.string.home_hero_cta), btnWheelCta.getText().toString());

                // Chuyển sang Profile tab để kiểm tra avatar hiển thị (nút sửa ảnh đã chuyển qua AccountInfoActivity)
                nav.setSelectedItemId(R.id.nav_profile);
                activity.getSupportFragmentManager().executePendingTransactions();
                View profileAvatar = activity.findViewById(R.id.ivProfileAvatar);
                assertNotNull(profileAvatar);
                assertEquals(View.VISIBLE, profileAvatar.getVisibility());
                assertFalse(profileAvatar.isClickable());
            });
        }

        try (ActivityScenario<AccountInfoActivity> accountScenario = ActivityScenario.launch(AccountInfoActivity.class)) {
            accountScenario.onActivity(accountActivity -> {
                View avatarPicker = accountActivity.findViewById(R.id.flAccountAvatarPicker);
                View cameraBadge = accountActivity.findViewById(R.id.ivAccountAvatarCameraBadge);
                assertNotNull(avatarPicker);
                assertNotNull(cameraBadge);
                assertTrue(avatarPicker.isClickable());
                assertEquals(View.VISIBLE, cameraBadge.getVisibility());
            });
        }
    }

    @Test
    public void searchActivity_defaultHidesFilterRow_showsEightCategories_loadsSuggestionsAndResults()
            throws InterruptedException {
        try (ActivityScenario<SearchActivity> scenario = ActivityScenario.launch(SearchActivity.class)) {
            scenario.onActivity(activity -> {
                assertNull(activity.findViewById(R.id.bottomNavigation));
                assertEquals(View.GONE, activity.findViewById(R.id.layoutSearchFilterRow).getVisibility());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.scrollSearchDefault).getVisibility());

                GridView gv = activity.findViewById(R.id.gvSearchCategories);
                assertNotNull(gv);
                assertEquals(2, gv.getNumColumns());
                assertNotNull(gv.getAdapter());
                assertEquals(8, gv.getAdapter().getCount());

                // Gõ từ khóa -> chuyển sang Suggestions, bộ lọc vẫn ẩn
                EditText et = activity.findViewById(R.id.etSearchQuery);
                et.setText("pho");
            });

            long suggDeadline = System.currentTimeMillis() + 10000L;
            final boolean[] suggLoaded = {false};
            while (System.currentTimeMillis() < suggDeadline && !suggLoaded[0]) {
                scenario.onActivity(activity -> {
                    View suggContainer = activity.findViewById(R.id.layoutSearchSuggestionsContainer);
                    View filterRow = activity.findViewById(R.id.layoutSearchFilterRow);
                    ListView lvSugg = activity.findViewById(R.id.lvSearchSuggestions);
                    if (suggContainer.getVisibility() == View.VISIBLE
                            && filterRow.getVisibility() == View.GONE
                            && lvSugg.getAdapter() != null
                            && lvSugg.getAdapter().getCount() > 0) {
                        suggLoaded[0] = true;
                    }
                });
                if (!suggLoaded[0]) {
                    Thread.sleep(300);
                }
            }
            assertTrue("Expected real suggestions for 'pho'", suggLoaded[0]);

            // Bấm xóa -> quay về DEFAULT, xóa bộ lọc
            scenario.onActivity(activity -> activity.findViewById(R.id.btnSearchClear).performClick());
            Thread.sleep(300);
            scenario.onActivity(activity -> {
                assertEquals(View.VISIBLE, activity.findViewById(R.id.scrollSearchDefault).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.layoutSearchFilterRow).getVisibility());

                // Chọn danh mục Món chay trong GridView (index 4) -> sang RESULTS + hiện hàng Bộ lọc
                GridView gv = activity.findViewById(R.id.gvSearchCategories);
                View veganTile = gv.getAdapter().getView(4, null, gv);
                veganTile.performClick();
            });

            long resDeadline = System.currentTimeMillis() + 15000L;
            final boolean[] resultsLoaded = {false};
            while (System.currentTimeMillis() < resDeadline && !resultsLoaded[0]) {
                scenario.onActivity(activity -> {
                    View filterRow = activity.findViewById(R.id.layoutSearchFilterRow);
                    ListView lvRes = activity.findViewById(R.id.lvSearchResults);
                    if (filterRow.getVisibility() == View.VISIBLE
                            && lvRes.getVisibility() == View.VISIBLE
                            && lvRes.getAdapter() != null
                            && lvRes.getAdapter().getCount() > 0) {
                        resultsLoaded[0] = true;
                    }
                });
                if (!resultsLoaded[0]) {
                    Thread.sleep(300);
                }
            }
            assertTrue("Expected SearchActivity category results with filter row visible", resultsLoaded[0]);
        }
    }
}

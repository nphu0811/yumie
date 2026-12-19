package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.yumie.R;
import com.example.yumie.fragments.CommunityFragment;
import com.example.yumie.fragments.ExploreFragment;
import com.example.yumie.fragments.HomeFragment;
import com.example.yumie.fragments.ProfileFragment;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Activity chính của ứng dụng Yumie, chứa FragmentContainerView và BottomNavigationView:
 * Trang chủ, Khám phá, Cộng đồng và Cá nhân.
 * Bảo vệ điều hướng: không giữ màn hình chính khi phiên cục bộ đã bị xóa.
 */
public class MainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_TAB = "extra_open_tab";
    private static final String KEY_SELECTED_NAV_ID = "selected_nav_id";

    private static final String TAG_HOME = "tab_home";
    private static final String TAG_EXPLORE = "tab_explore";
    private static final String TAG_COMMUNITY = "tab_community";
    private static final String TAG_PROFILE = "tab_profile";

    private static final String[] TAB_TAGS = {
            TAG_HOME, TAG_EXPLORE, TAG_COMMUNITY, TAG_PROFILE
    };

    private int selectedNavId = R.id.nav_home;
    private SessionHelper sessionHelper;
    private BottomNavigationView bottomNavigation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            navigateToLogin(null, false);
            return;
        }

        setContentView(R.layout.activity_main);
        bottomNavigation = findViewById(R.id.bottomNavigation);

        if (savedInstanceState != null) {
            int restored = savedInstanceState.getInt(KEY_SELECTED_NAV_ID, R.id.nav_home);
            selectedNavId = isSupportedTabNavId(restored) ? restored : R.id.nav_home;
        } else if (getIntent() != null && getIntent().hasExtra(EXTRA_OPEN_TAB)) {
            int requested = getIntent().getIntExtra(EXTRA_OPEN_TAB, R.id.nav_home);
            if (isSupportedTabNavId(requested)) {
                selectedNavId = requested;
            }
        }

        showTabForNavId(selectedNavId);
        bottomNavigation.setSelectedItemId(selectedNavId);

        bottomNavigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (!isSupportedTabNavId(itemId)) {
                return false;
            }
            if (itemId != selectedNavId) {
                selectedNavId = itemId;
                showTabForNavId(itemId);
            }
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_OPEN_TAB)) {
            int requested = intent.getIntExtra(EXTRA_OPEN_TAB, R.id.nav_home);
            if (isSupportedTabNavId(requested)) {
                selectedNavId = requested;
                showTabForNavId(selectedNavId);
                if (bottomNavigation != null && bottomNavigation.getSelectedItemId() != selectedNavId) {
                    bottomNavigation.setSelectedItemId(selectedNavId);
                }
            }
        }
    }

    /**
     * Chuyển sang tab Khám phá (Explore) và áp dụng từ khóa hoặc danh mục từ màn hình Home.
     */
    public void openExploreTab(String query, String categoryCode) {
        RecipeFilterHelper.FilterState state = new RecipeFilterHelper.FilterState();
        state.query = query != null ? query : "";
        state.category = (categoryCode != null && !categoryCode.trim().isEmpty())
                ? categoryCode.trim() : RecipeFilterHelper.CATEGORY_ALL;
        openExploreWithFilter(state);
    }

    /**
     * Chuyển sang tab Khám phá với FilterState gọn nhẹ (tuyệt đối không truyền List<Recipe> qua Intent).
     */
    public void openExploreWithFilter(RecipeFilterHelper.FilterState filterState) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        selectedNavId = R.id.nav_explore;
        showTabForNavId(R.id.nav_explore);
        if (bottomNavigation != null && bottomNavigation.getSelectedItemId() != R.id.nav_explore) {
            bottomNavigation.setSelectedItemId(R.id.nav_explore);
        }

        FragmentManager fm = getSupportFragmentManager();
        fm.executePendingTransactions();
        Fragment fragment = fm.findFragmentByTag(TAG_EXPLORE);
        if (fragment instanceof ExploreFragment) {
            ((ExploreFragment) fragment).applyExternalFilterState(filterState);
        }
    }

    public void openCommunityTab() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        selectedNavId = R.id.nav_community;
        showTabForNavId(R.id.nav_community);
        if (bottomNavigation != null && bottomNavigation.getSelectedItemId() != R.id.nav_community) {
            bottomNavigation.setSelectedItemId(R.id.nav_community);
        }
    }

    public void openProfileTab() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        selectedNavId = R.id.nav_profile;
        showTabForNavId(R.id.nav_profile);
        if (bottomNavigation != null && bottomNavigation.getSelectedItemId() != R.id.nav_profile) {
            bottomNavigation.setSelectedItemId(R.id.nav_profile);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionHelper == null) {
            sessionHelper = new SessionHelper(this);
        }
        if (!sessionHelper.hasSavedSession()) {
            navigateToLogin(null, true);
        }
    }

    /**
     * Điều hướng về màn hình đăng nhập và xóa sạch back stack để nút Back không quay lại được màn hình riêng tư.
     */
    public void navigateToLogin(String authMessage, boolean openAccountLogin) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent intent = new Intent(MainActivity.this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, openAccountLogin);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SELECTED_NAV_ID, selectedNavId);
    }

    private void showTabForNavId(@IdRes int navId) {
        String targetTag = getTagForNavId(navId);
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction transaction = fm.beginTransaction();

        Fragment targetFragment = fm.findFragmentByTag(targetTag);
        if (targetFragment == null) {
            targetFragment = createFragmentForNavId(navId);
            transaction.add(R.id.fragmentContainer, targetFragment, targetTag);
        } else {
            transaction.show(targetFragment);
        }

        for (String tag : TAB_TAGS) {
            if (!tag.equals(targetTag)) {
                Fragment other = fm.findFragmentByTag(tag);
                if (other != null && !other.isHidden()) {
                    transaction.hide(other);
                }
            }
        }

        transaction.commit();
    }

    private boolean isSupportedTabNavId(@IdRes int navId) {
        return navId == R.id.nav_home
                || navId == R.id.nav_explore
                || navId == R.id.nav_community
                || navId == R.id.nav_profile;
    }

    private String getTagForNavId(@IdRes int navId) {
        if (navId == R.id.nav_explore) {
            return TAG_EXPLORE;
        } else if (navId == R.id.nav_community) {
            return TAG_COMMUNITY;
        } else if (navId == R.id.nav_profile) {
            return TAG_PROFILE;
        }
        return TAG_HOME;
    }

    private Fragment createFragmentForNavId(@IdRes int navId) {
        if (navId == R.id.nav_explore) {
            return new ExploreFragment();
        } else if (navId == R.id.nav_community) {
            return new CommunityFragment();
        } else if (navId == R.id.nav_profile) {
            return new ProfileFragment();
        }
        return new HomeFragment();
    }
}

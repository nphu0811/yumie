package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.yumie.R;
import com.example.yumie.fragments.ExploreFragment;
import com.example.yumie.fragments.FavoritesFragment;
import com.example.yumie.fragments.HomeFragment;
import com.example.yumie.fragments.ProfileFragment;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Activity chính của ứng dụng Yumie, chứa FragmentContainerView và BottomNavigationView
 * để chuyển đổi giữa 4 tab: Trang chủ, Khám phá, Yêu thích và Cá nhân.
 * Bảo vệ điều hướng: không giữ màn hình chính khi phiên cục bộ đã bị xóa.
 */
public class MainActivity extends AppCompatActivity {

    private static final String KEY_SELECTED_NAV_ID = "selected_nav_id";

    private static final String TAG_HOME = "tab_home";
    private static final String TAG_EXPLORE = "tab_explore";
    private static final String TAG_FAVORITES = "tab_favorites";
    private static final String TAG_PROFILE = "tab_profile";

    private static final String[] TAB_TAGS = {
            TAG_HOME, TAG_EXPLORE, TAG_FAVORITES, TAG_PROFILE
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
            selectedNavId = savedInstanceState.getInt(KEY_SELECTED_NAV_ID, R.id.nav_home);
        }

        showTabForNavId(selectedNavId);
        bottomNavigation.setSelectedItemId(selectedNavId);

        bottomNavigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId != selectedNavId) {
                selectedNavId = itemId;
                showTabForNavId(itemId);
            }
            return true;
        });
    }

    /**
     * Chuyển sang tab Khám phá (Explore) và áp dụng từ khóa hoặc danh mục từ màn hình Home.
     */
    public void openExploreTab(String query, String categoryCode) {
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
            ((ExploreFragment) fragment).applyExternalSearchOrCategory(query, categoryCode);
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

    private String getTagForNavId(@IdRes int navId) {
        if (navId == R.id.nav_explore) {
            return TAG_EXPLORE;
        } else if (navId == R.id.nav_favorites) {
            return TAG_FAVORITES;
        } else if (navId == R.id.nav_profile) {
            return TAG_PROFILE;
        }
        return TAG_HOME;
    }

    private Fragment createFragmentForNavId(@IdRes int navId) {
        if (navId == R.id.nav_explore) {
            return new ExploreFragment();
        } else if (navId == R.id.nav_favorites) {
            return new FavoritesFragment();
        } else if (navId == R.id.nav_profile) {
            return new ProfileFragment();
        }
        return new HomeFragment();
    }
}

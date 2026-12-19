package com.example.yumie.fragments;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.yumie.R;
import com.example.yumie.activities.AccountInfoActivity;
import com.example.yumie.activities.AddEditRecipeActivity;
import com.example.yumie.activities.AvatarCropActivity;
import com.example.yumie.activities.FavoritesActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.MyRecipesActivity;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.utils.ThemeHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Cá nhân (ProfileFragment):
 * - Header + nút cờ Việt Nam chọn ngôn ngữ (AlertDialog RadioButton Tiếng Việt).
 * - Thông tin tài khoản tóm tắt & thống kê số công thức / số món yêu thích.
 * - 4 mục menu theo đúng thứ tự: Thêm món ăn mới, Công thức của tôi, Thông tin tài khoản, Giao diện (Switch).
 * - Footer chuẩn: Yumie - Phiên bản <versionName>.
 */
public class ProfileFragment extends Fragment {

    private static final String REQUEST_TAG = "ProfileFragment";

    private View btnProfileLanguage;
    private View flProfileAvatarPicker;
    private ImageView ivProfileAvatar;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileMyRecipeCount;
    private TextView tvProfileFavoriteCount;
    private LinearLayout layoutProfileLoading;
    private LinearLayout layoutProfileError;
    private TextView tvProfileStatusMessage;
    private MaterialButton btnProfileReload;

    private View layoutStatRecipes;
    private View layoutStatFavorites;
    private View menuAddRecipe;
    private View menuMyRecipes;
    private View menuAccountInfo;
    private View menuTheme;
    private SwitchMaterial switchProfileThemeDark;
    private TextView tvProfileFooterVersion;

    private SessionHelper sessionHelper;
    private ProfileDAO profileDAO;
    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private StorageHelper storageHelper;
    private boolean suppressThemeToggle = false;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickAvatarLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null && isAdded()) {
                    validateAndOpenCropScreen(uri);
                }
            });

    private final ActivityResultLauncher<Intent> cropAvatarLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && isAdded() && getView() != null) {
                    bindCachedSessionFirst();
                    refreshAllProfileData();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        sessionHelper = new SessionHelper(requireContext());
        profileDAO = new ProfileDAO(requireContext());
        recipeDAO = new RecipeDAO(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());
        storageHelper = new StorageHelper(requireContext());

        bindViews(view);
        bindCachedSessionFirst();
        bindThemeSwitchState();
        bindFooterVersion();
        setupListeners();
        refreshAllProfileData();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            bindCachedSessionFirst();
            bindThemeSwitchState();
            refreshAllProfileData();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            bindCachedSessionFirst();
            bindThemeSwitchState();
            refreshAllProfileData();
        }
    }

    private void bindViews(@NonNull View view) {
        btnProfileLanguage = view.findViewById(R.id.btnProfileLanguage);
        flProfileAvatarPicker = view.findViewById(R.id.flProfileAvatarPicker);
        ivProfileAvatar = view.findViewById(R.id.ivProfileAvatar);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileMyRecipeCount = view.findViewById(R.id.tvProfileMyRecipeCount);
        tvProfileFavoriteCount = view.findViewById(R.id.tvProfileFavoriteCount);
        layoutProfileLoading = view.findViewById(R.id.layoutProfileLoading);
        layoutProfileError = view.findViewById(R.id.layoutProfileError);
        tvProfileStatusMessage = view.findViewById(R.id.tvProfileStatusMessage);
        btnProfileReload = view.findViewById(R.id.btnProfileReload);

        layoutStatRecipes = view.findViewById(R.id.layoutStatRecipes);
        layoutStatFavorites = view.findViewById(R.id.layoutStatFavorites);
        menuAddRecipe = view.findViewById(R.id.menuAddRecipe);
        menuMyRecipes = view.findViewById(R.id.menuMyRecipes);
        menuAccountInfo = view.findViewById(R.id.menuAccountInfo);
        menuTheme = view.findViewById(R.id.menuTheme);
        switchProfileThemeDark = view.findViewById(R.id.switchProfileThemeDark);
        tvProfileFooterVersion = view.findViewById(R.id.tvProfileFooterVersion);
    }

    private void bindCachedSessionFirst() {
        User cachedUser = sessionHelper.getCurrentUser();
        applyUserToUi(cachedUser);
    }

    private void bindThemeSwitchState() {
        if (switchProfileThemeDark == null || !isAdded()) {
            return;
        }
        suppressThemeToggle = true;
        switchProfileThemeDark.setChecked(ThemeHelper.isDarkMode(requireContext()));
        suppressThemeToggle = false;
    }

    private void bindFooterVersion() {
        if (tvProfileFooterVersion == null || !isAdded()) {
            return;
        }
        String versionName = "1.0.0";
        try {
            PackageInfo info = requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0);
            if (info != null && info.versionName != null && !info.versionName.trim().isEmpty()) {
                versionName = info.versionName.trim();
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        tvProfileFooterVersion.setText(getString(R.string.profile_footer_version_prefix, versionName));
    }

    private void setupListeners() {
        if (flProfileAvatarPicker != null) {
            flProfileAvatarPicker.setOnClickListener(v -> showAvatarOptionsDialog());
        }

        if (btnProfileLanguage != null) {
            btnProfileLanguage.setOnClickListener(v -> showLanguageDialog());
        }

        if (btnProfileReload != null) {
            btnProfileReload.setOnClickListener(v -> refreshAllProfileData());
        }

        if (layoutStatRecipes != null) {
            layoutStatRecipes.setOnClickListener(v -> openMyRecipes());
        }

        if (layoutStatFavorites != null) {
            layoutStatFavorites.setOnClickListener(v -> openFavorites());
        }

        if (menuAddRecipe != null) {
            menuAddRecipe.setOnClickListener(v -> openCreateRecipeForm());
        }

        if (menuMyRecipes != null) {
            menuMyRecipes.setOnClickListener(v -> openMyRecipes());
        }

        if (menuAccountInfo != null) {
            menuAccountInfo.setOnClickListener(v -> openAccountInfo());
        }

        if (menuTheme != null && switchProfileThemeDark != null) {
            menuTheme.setOnClickListener(v -> switchProfileThemeDark.toggle());
            switchProfileThemeDark.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (suppressThemeToggle || !isAdded()) {
                    return;
                }
                ThemeHelper.setDarkMode(requireContext(), isChecked);
            });
        }
    }

    private void showAvatarOptionsDialog() {
        if (!isAdded()) {
            return;
        }
        User cached = sessionHelper.getCurrentUser();
        final String currentAvatarUrl = cached != null ? cached.getAvatarUrl() : sessionHelper.getAvatarUrl();
        boolean hasAvatar = currentAvatarUrl != null && !currentAvatarUrl.trim().isEmpty();

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.avatar_dialog_title)
                .setMessage(R.string.avatar_public_notice)
                .setPositiveButton(R.string.avatar_option_choose, (d, which) -> launchAvatarPhotoPicker())
                .setNeutralButton(R.string.avatar_action_cancel, null);

        if (hasAvatar) {
            builder.setNegativeButton(R.string.avatar_option_remove, (d, which) -> confirmRemoveAvatar(currentAvatarUrl));
        }
        builder.show();
    }

    private void launchAvatarPhotoPicker() {
        pickAvatarLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void validateAndOpenCropScreen(@NonNull Uri selectedUri) {
        if (!isAdded() || storageHelper == null) {
            return;
        }
        storageHelper.validateSelectedImageAsync(selectedUri, REQUEST_TAG, new StorageHelper.LocalValidationCallback() {
            @Override
            public void onValid() {
                if (!isAdded() || getContext() == null) {
                    return;
                }
                User cached = sessionHelper.getCurrentUser();
                String currentAvatarUrl = cached != null ? cached.getAvatarUrl() : sessionHelper.getAvatarUrl();
                Intent cropIntent = new Intent(requireContext(), AvatarCropActivity.class);
                cropIntent.putExtra(AvatarCropActivity.EXTRA_IMAGE_URI, selectedUri);
                cropIntent.putExtra(AvatarCropActivity.EXTRA_OLD_AVATAR_URL, currentAvatarUrl);
                cropAvatarLauncher.launch(cropIntent);
            }

            @Override
            public void onInvalid(String errorMessage) {
                if (isAdded() && getContext() != null) {
                    Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void confirmRemoveAvatar(String oldAvatarUrl) {
        if (!isAdded()) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.avatar_remove_confirm_title)
                .setMessage(R.string.avatar_remove_confirm_msg)
                .setPositiveButton(R.string.avatar_remove_confirm_btn, (d, which) -> executeRemoveAvatar(oldAvatarUrl))
                .setNegativeButton(R.string.avatar_action_cancel, null)
                .show();
    }

    private void executeRemoveAvatar(String oldAvatarUrl) {
        if (!isAdded() || getContext() == null || profileDAO == null) {
            return;
        }
        Toast.makeText(requireContext(), R.string.avatar_removing, Toast.LENGTH_SHORT).show();
        final String ownerId = sessionHelper.getUserId();
        final String oldOwnedPath = StorageHelper.extractOwnedUserAvatarPath(ownerId, oldAvatarUrl);

        profileDAO.updateMyAvatar(sessionHelper, null, REQUEST_TAG, new ProfileDAO.UpdateAvatarCallback() {
            @Override
            public void onSuccess(User updatedUser, String message) {
                if (getContext() != null) {
                    PicassoHelper.invalidateImage(getContext(), oldAvatarUrl);
                }
                if (oldOwnedPath != null && storageHelper != null) {
                    storageHelper.cleanupReplacedUserAvatar(
                            sessionHelper,
                            oldOwnedPath,
                            "ProfileAvatarRemoveCleanup",
                            new StorageHelper.DiscardCallback() {
                                @Override
                                public void onResult(boolean removed, boolean retainedReferenced, String msg) {
                                }

                                @Override
                                public void onError(String errMsg) {
                                }
                            }
                    );
                }
                if (!isAdded() || getView() == null) {
                    return;
                }
                applyUserToUi(updatedUser);
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isAdded() && getContext() != null) {
                    Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void showLanguageDialog() {
        if (!isAdded()) {
            return;
        }
        int padH = (int) (24 * getResources().getDisplayMetrics().density);
        int padV = (int) (12 * getResources().getDisplayMetrics().density);

        RadioGroup radioGroup = new RadioGroup(requireContext());
        radioGroup.setOrientation(RadioGroup.VERTICAL);
        radioGroup.setPadding(padH, padV, padH, padV);

        RadioButton rbVietnamese = new RadioButton(requireContext());
        rbVietnamese.setId(View.generateViewId());
        rbVietnamese.setText(R.string.profile_language_vi);
        rbVietnamese.setChecked(true);
        rbVietnamese.setTextSize(15f);
        radioGroup.addView(rbVietnamese);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.profile_language_dialog_title)
                .setView(radioGroup)
                .setPositiveButton(R.string.profile_language_confirm, (dialog, which) ->
                        Toast.makeText(requireContext(), "Đang sử dụng ngôn ngữ: Tiếng Việt", Toast.LENGTH_SHORT).show())
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private void refreshAllProfileData() {
        loadProfile();
        loadMyRecipeCount();
        loadFavoriteCount();
    }

    private void openCreateRecipeForm() {
        if (!isAdded()) {
            return;
        }
        startActivity(new Intent(requireContext(), AddEditRecipeActivity.class));
    }

    private void openMyRecipes() {
        if (!isAdded()) {
            return;
        }
        startActivity(new Intent(requireContext(), MyRecipesActivity.class));
    }

    private void openFavorites() {
        if (!isAdded()) {
            return;
        }
        startActivity(new Intent(requireContext(), FavoritesActivity.class));
    }

    private void openAccountInfo() {
        if (!isAdded()) {
            return;
        }
        startActivity(new Intent(requireContext(), AccountInfoActivity.class));
    }

    private void loadProfile() {
        if (!isAdded() || getView() == null) {
            return;
        }
        layoutProfileLoading.setVisibility(View.VISIBLE);
        layoutProfileError.setVisibility(View.GONE);

        final long startGeneration = sessionHelper.getSessionGeneration();
        profileDAO.getMyProfile(sessionHelper, REQUEST_TAG, new ProfileDAO.ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                layoutProfileError.setVisibility(View.GONE);
                applyUserToUi(profile);
            }

            @Override
            public void onNetworkError(User cachedUser, String errorMessage) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                applyUserToUi(cachedUser);
                tvProfileStatusMessage.setText(errorMessage);
                layoutProfileError.setVisibility(View.VISIBLE);
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                tvProfileStatusMessage.setText(errorMessage);
                layoutProfileError.setVisibility(View.VISIBLE);
            }
        });
    }

    private void loadMyRecipeCount() {
        if (!isAdded() || getView() == null) {
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        recipeDAO.getMyRecipes(sessionHelper, REQUEST_TAG, new RecipeDAO.UserRecipesCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                tvProfileMyRecipeCount.setText(String.valueOf(recipes != null ? recipes.size() : 0));
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getView() != null && sessionHelper.getSessionGeneration() == startGeneration) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
            }
        });
    }

    private void loadFavoriteCount() {
        if (!isAdded() || getView() == null || favoriteDAO == null) {
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(Set<String> favoriteIds) {
                if (!isAdded() || getView() == null || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                tvProfileFavoriteCount.setText(String.valueOf(favoriteIds != null ? favoriteIds.size() : 0));
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getView() != null && sessionHelper.getSessionGeneration() == startGeneration) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                tvProfileFavoriteCount.setText(
                        String.valueOf(FavoriteSessionCache.getSnapshot(sessionHelper.getSessionGeneration()).size())
                );
            }
        });
    }

    private void applyUserToUi(User user) {
        if (tvProfileName == null || tvProfileEmail == null) {
            return;
        }
        String displayName = user != null ? user.getDisplayName() : null;
        if (displayName == null || displayName.trim().isEmpty()) {
            displayName = getString(R.string.profile_default_name);
        }
        tvProfileName.setText(displayName.trim());

        String email = user != null ? user.getEmail() : sessionHelper.getEmail();
        if (email != null && !email.trim().isEmpty()) {
            tvProfileEmail.setText(email.trim());
            tvProfileEmail.setVisibility(View.VISIBLE);
        } else {
            tvProfileEmail.setVisibility(View.GONE);
        }

        if (ivProfileAvatar != null && getContext() != null) {
            PicassoHelper.loadAvatarImage(
                    getContext(),
                    user != null ? user.getAvatarUrl() : null,
                    ivProfileAvatar
            );
        }
    }

    private void redirectToLogin(String authMessage) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToLogin(authMessage, true);
        }
    }

    @Override
    public void onDestroyView() {
        if (profileDAO != null) {
            profileDAO.cancelRequests(REQUEST_TAG);
        }
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_TAG);
        }
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        if (storageHelper != null) {
            storageHelper.cancelRequests(REQUEST_TAG);
        }
        super.onDestroyView();
    }
}

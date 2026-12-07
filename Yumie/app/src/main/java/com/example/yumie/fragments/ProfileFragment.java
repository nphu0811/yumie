package com.example.yumie.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.activities.AddEditRecipeActivity;
import com.example.yumie.activities.MainActivity;
import com.example.yumie.activities.RecipeDetailActivity;
import com.example.yumie.activities.SplashActivity;
import com.example.yumie.adapters.MyRecipesAdapter;
import com.example.yumie.dao.AuthDAO;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.dao.ProfileDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.User;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Set;

/**
 * Màn hình Cá nhân kết nối bảng public.profiles, danh sách công thức cá nhân ("Công thức của tôi"),
 * số lượng yêu thích thật và hỗ trợ đăng xuất sạch qua AuthDAO.
 */
public class ProfileFragment extends Fragment {

    private static final String REQUEST_TAG = "ProfileFragment";

    private NestedScrollView scrollProfile;
    private ImageView ivProfileAvatar;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileMyRecipeCount;
    private TextView tvProfileFavoriteCount;
    private LinearLayout layoutProfileLoading;
    private LinearLayout layoutProfileError;
    private TextView tvProfileStatusMessage;
    private MaterialButton btnProfileReload;
    private MaterialButton btnProfileLogout;

    private View cardMyRecipesSection;
    private MaterialButton btnProfileAddRecipe;
    private View layoutMyRecipesLoading;
    private View layoutMyRecipesError;
    private TextView tvMyRecipesErrorMessage;
    private MaterialButton btnMyRecipesRetry;
    private TextView tvMyRecipesEmpty;
    private RecyclerView rvMyRecipes;

    private SessionHelper sessionHelper;
    private AuthDAO authDAO;
    private ProfileDAO profileDAO;
    private RecipeDAO recipeDAO;
    private FavoriteDAO favoriteDAO;
    private MyRecipesAdapter myRecipesAdapter;
    private final ArrayList<Recipe> myRecipesList = new ArrayList<>();
    private boolean isLoggingOut = false;

    private final ActivityResultLauncher<Intent> addEditLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && isAdded()) {
                    loadMyRecipes();
                }
            }
    );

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
        authDAO = new AuthDAO(requireContext());
        profileDAO = new ProfileDAO(requireContext());
        recipeDAO = new RecipeDAO(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());

        bindViews(view);
        setupRecyclerView();
        setupListeners(view);
        refreshAllProfileData();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && getView() != null && !isHidden()) {
            syncFavoriteCountFromCache();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            refreshAllProfileData();
        }
    }

    private void bindViews(View view) {
        scrollProfile = view.findViewById(R.id.scrollProfile);
        ivProfileAvatar = view.findViewById(R.id.ivProfileAvatar);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileMyRecipeCount = view.findViewById(R.id.tvProfileMyRecipeCount);
        tvProfileFavoriteCount = view.findViewById(R.id.tvProfileFavoriteCount);
        layoutProfileLoading = view.findViewById(R.id.layoutProfileLoading);
        layoutProfileError = view.findViewById(R.id.layoutProfileError);
        tvProfileStatusMessage = view.findViewById(R.id.tvProfileStatusMessage);
        btnProfileReload = view.findViewById(R.id.btnProfileReload);
        btnProfileLogout = view.findViewById(R.id.btnProfileLogout);

        cardMyRecipesSection = view.findViewById(R.id.cardMyRecipesSection);
        btnProfileAddRecipe = view.findViewById(R.id.btnProfileAddRecipe);
        layoutMyRecipesLoading = view.findViewById(R.id.layoutMyRecipesLoading);
        layoutMyRecipesError = view.findViewById(R.id.layoutMyRecipesError);
        tvMyRecipesErrorMessage = view.findViewById(R.id.tvMyRecipesErrorMessage);
        btnMyRecipesRetry = view.findViewById(R.id.btnMyRecipesRetry);
        tvMyRecipesEmpty = view.findViewById(R.id.tvMyRecipesEmpty);
        rvMyRecipes = view.findViewById(R.id.rvMyRecipes);
    }

    private void setupRecyclerView() {
        myRecipesAdapter = new MyRecipesAdapter(
                new ArrayList<>(),
                new MyRecipesAdapter.OnMyRecipeListener() {
                    @Override
                    public void onRecipePrimaryClick(Recipe recipe) {
                        handleMyRecipeClick(recipe);
                    }

                    @Override
                    public void onDeleteDraftClick(Recipe recipe) {
                        confirmDeleteDraft(recipe);
                    }
                }
        );
        rvMyRecipes.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvMyRecipes.setAdapter(myRecipesAdapter);
    }

    private void setupListeners(View view) {
        btnProfileReload.setOnClickListener(v -> refreshAllProfileData());
        btnProfileLogout.setOnClickListener(v -> performLogout());
        btnMyRecipesRetry.setOnClickListener(v -> loadMyRecipes());
        btnProfileAddRecipe.setOnClickListener(v -> openCreateRecipeForm());

        View menuMyRecipes = view.findViewById(R.id.menuMyRecipes);
        View menuAddRecipe = view.findViewById(R.id.menuAddRecipe);
        View menuSettings = view.findViewById(R.id.menuSettings);
        View menuAboutYumie = view.findViewById(R.id.menuAboutYumie);

        if (menuMyRecipes != null) {
            menuMyRecipes.setOnClickListener(v -> {
                if (scrollProfile != null && cardMyRecipesSection != null) {
                    scrollProfile.post(() -> scrollProfile.smoothScrollTo(0, cardMyRecipesSection.getTop()));
                }
            });
        }

        if (menuAddRecipe != null) {
            menuAddRecipe.setOnClickListener(v -> openCreateRecipeForm());
        }

        if (menuSettings != null) {
            menuSettings.setOnClickListener(v -> {
                if (isAdded()) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.profile_menu_settings)
                            .setMessage("Ứng dụng hiện sử dụng giao diện Yumie Tiếng Việt và đồng bộ trực tiếp với tài khoản Supabase của bạn.")
                            .setPositiveButton("Đóng", null)
                            .show();
                }
            });
        }

        if (menuAboutYumie != null) {
            menuAboutYumie.setOnClickListener(v -> {
                if (isAdded()) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.profile_menu_about)
                            .setMessage("Yumie v1.0 — Không biết nấu gì? Để Yumie chọn giúp!\nKho dữ liệu công thức món Việt chuẩn hóa trên Supabase.")
                            .setPositiveButton("Đóng", null)
                            .show();
                }
            });
        }
    }

    private void refreshAllProfileData() {
        loadProfile();
        loadMyRecipes();
        loadFavoriteCount();
    }

    private void openCreateRecipeForm() {
        if (!isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), AddEditRecipeActivity.class);
        addEditLauncher.launch(intent);
    }

    private void handleMyRecipeClick(Recipe recipe) {
        if (!isAdded() || recipe == null || recipe.getId() == null) {
            return;
        }
        String status = recipe.getStatus();
        if ("draft".equals(status) || "rejected".equals(status)) {
            Intent intent = new Intent(requireContext(), AddEditRecipeActivity.class);
            intent.putExtra(AddEditRecipeActivity.EXTRA_RECIPE_ID, recipe.getId());
            addEditLauncher.launch(intent);
        } else {
            Intent intent = new Intent(requireContext(), RecipeDetailActivity.class);
            intent.putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
            intent.putExtra(RecipeDetailActivity.EXTRA_ALLOW_OWN_UNPUBLISHED, true);
            startActivity(intent);
        }
    }

    private void confirmDeleteDraft(Recipe recipe) {
        if (!isAdded() || recipe == null || recipe.getId() == null) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Xóa công thức")
                .setMessage("Bạn có chắc muốn xóa công thức \"" + recipe.getTitle() + "\" không?")
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xóa", (dialog, which) -> performDeleteDraft(recipe))
                .show();
    }

    private void performDeleteDraft(Recipe recipe) {
        if (!isAdded()) {
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        recipeDAO.deleteMyDraftRecipe(sessionHelper, recipe.getId(), REQUEST_TAG, new RecipeDAO.DeleteRecipeCallback() {
            @Override
            public void onSuccess() {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                Toast.makeText(requireContext(), "Đã xóa công thức.", Toast.LENGTH_SHORT).show();
                loadMyRecipes();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getView() != null && sessionHelper.getSessionGeneration() == startGeneration) {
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

    private void loadProfile() {
        if (!isAdded() || getView() == null) {
            return;
        }
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        User cachedUser = sessionHelper.getCurrentUser();
        if (cachedUser != null) {
            renderUserProfile(cachedUser);
        }

        layoutProfileLoading.setVisibility(View.VISIBLE);
        layoutProfileError.setVisibility(View.GONE);

        profileDAO.getMyProfile(sessionHelper, REQUEST_TAG, new ProfileDAO.ProfileCallback() {
            @Override
            public void onSuccess(User profile) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                layoutProfileError.setVisibility(View.GONE);
                renderUserProfile(profile);
            }

            @Override
            public void onNetworkError(User fallbackUser, String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                if (fallbackUser != null) {
                    renderUserProfile(fallbackUser);
                }
                tvProfileStatusMessage.setText(errorMessage);
                layoutProfileError.setVisibility(View.VISIBLE);
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                redirectToLogin(errorMessage);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutProfileLoading.setVisibility(View.GONE);
                tvProfileStatusMessage.setText(errorMessage);
                layoutProfileError.setVisibility(View.VISIBLE);
            }
        });
    }

    private void loadMyRecipes() {
        if (!isAdded() || getView() == null || !sessionHelper.hasSavedSession()) {
            return;
        }
        final long startGeneration = sessionHelper.getSessionGeneration();
        layoutMyRecipesLoading.setVisibility(View.VISIBLE);
        layoutMyRecipesError.setVisibility(View.GONE);
        tvMyRecipesEmpty.setVisibility(View.GONE);
        rvMyRecipes.setVisibility(View.GONE);

        recipeDAO.getMyRecipes(sessionHelper, REQUEST_TAG, new RecipeDAO.UserRecipesCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutMyRecipesLoading.setVisibility(View.GONE);
                myRecipesList.clear();
                if (recipes != null) {
                    myRecipesList.addAll(recipes);
                }
                tvProfileMyRecipeCount.setText(String.valueOf(myRecipesList.size()));
                myRecipesAdapter.updateData(myRecipesList);
                if (myRecipesList.isEmpty()) {
                    tvMyRecipesEmpty.setVisibility(View.VISIBLE);
                    rvMyRecipes.setVisibility(View.GONE);
                } else {
                    tvMyRecipesEmpty.setVisibility(View.GONE);
                    rvMyRecipes.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getView() != null && sessionHelper.getSessionGeneration() == startGeneration) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null || getContext() == null
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutMyRecipesLoading.setVisibility(View.GONE);
                layoutMyRecipesError.setVisibility(View.VISIBLE);
                tvMyRecipesErrorMessage.setText(errorMessage);
                tvProfileMyRecipeCount.setText("--");
            }
        });
    }

    private void loadFavoriteCount() {
        if (!isAdded() || getView() == null || !sessionHelper.hasSavedSession()) {
            return;
        }
        long generation = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(generation)) {
            syncFavoriteCountFromCache();
            return;
        }
        tvProfileFavoriteCount.setText("--");
        favoriteDAO.loadMyFavoriteIds(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoriteIdsCallback() {
            @Override
            public void onSuccess(Set<String> favoriteIds) {
                if (!isAdded() || getView() == null
                        || sessionHelper.getSessionGeneration() != generation) {
                    return;
                }
                syncFavoriteCountFromCache();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (isAdded() && getView() != null && sessionHelper.getSessionGeneration() == generation) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isAdded() && getView() != null) {
                    tvProfileFavoriteCount.setText("--");
                }
            }
        });
    }

    private void syncFavoriteCountFromCache() {
        if (tvProfileFavoriteCount == null || sessionHelper == null) {
            return;
        }
        long generation = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(generation)) {
            tvProfileFavoriteCount.setText(
                    String.valueOf(FavoriteSessionCache.getSnapshot(generation).size())
            );
        } else {
            tvProfileFavoriteCount.setText("--");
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
        super.onDestroyView();
    }

    private void renderUserProfile(User user) {
        if (user == null || !isAdded() || getContext() == null) {
            return;
        }

        String displayName = user.getDisplayName();
        if (displayName == null || displayName.trim().isEmpty()) {
            tvProfileName.setText(R.string.profile_default_name);
        } else {
            tvProfileName.setText(displayName.trim());
        }

        String email = user.getEmail();
        if (email != null && !email.trim().isEmpty()) {
            tvProfileEmail.setText(email.trim());
            tvProfileEmail.setVisibility(View.VISIBLE);
        } else {
            tvProfileEmail.setVisibility(View.GONE);
        }

        String avatarUrl = user.getAvatarUrl();
        PicassoHelper.loadAvatarImage(requireContext(), avatarUrl, ivProfileAvatar);
    }

    private void performLogout() {
        if (isLoggingOut || !isAdded()) {
            return;
        }
        isLoggingOut = true;
        btnProfileLogout.setEnabled(false);
        btnProfileLogout.setText(R.string.profile_logout_loading);

        authDAO.logout(sessionHelper, (serverRevoked, isNetworkError, message) -> {
            if (!isAdded() || getContext() == null) {
                return;
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            redirectToLogin(null);
        });
    }

    private void redirectToLogin(String authMessage) {
        if (!isAdded()) {
            return;
        }
        boolean openAccountLogin = authMessage != null && !authMessage.trim().isEmpty();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToLogin(authMessage, openAccountLogin);
            return;
        }
        Intent intent = new Intent(requireContext(), SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, openAccountLogin);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        requireActivity().finish();
    }
}

package com.example.yumie.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.GridView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.adapters.MyRecipesGridAdapter;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/**
 * Màn hình Công thức của tôi (MyRecipesActivity) sử dụng GridView 2 cột + BaseAdapter,
 * chỉ hiển thị công thức thuộc sở hữu của người dùng hiện tại và hỗ trợ Xem/Sửa/Xóa theo phân quyền.
 */
public class MyRecipesActivity extends AppCompatActivity {

    private static final String REQUEST_TAG = "MyRecipesActivity";

    private View layoutLoading;
    private View layoutError;
    private TextView tvErrorMessage;
    private MaterialButton btnRetry;
    private GridView gvMyRecipes;
    private View layoutEmpty;

    private SessionHelper sessionHelper;
    private RecipeDAO recipeDAO;
    private StorageHelper storageHelper;
    private MyRecipesGridAdapter adapter;
    private final ArrayList<Recipe> myRecipes = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        setContentView(R.layout.activity_my_recipes);

        recipeDAO = new RecipeDAO(this);
        storageHelper = new StorageHelper(this);

        bindViews();
        setupGridView();
        setupListeners();
        loadMyRecipes();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            redirectToLogin(null);
            return;
        }
        loadMyRecipes();
    }

    private void bindViews() {
        layoutLoading = findViewById(R.id.layoutMyRecipesLoading);
        layoutError = findViewById(R.id.layoutMyRecipesError);
        tvErrorMessage = findViewById(R.id.tvMyRecipesErrorMessage);
        btnRetry = findViewById(R.id.btnMyRecipesRetry);
        gvMyRecipes = findViewById(R.id.gvMyRecipes);
        layoutEmpty = findViewById(R.id.layoutMyRecipesEmpty);
    }

    private void setupGridView() {
        adapter = new MyRecipesGridAdapter(this, new MyRecipesGridAdapter.OnMyRecipeGridListener() {
            @Override
            public void onViewClick(Recipe recipe) {
                openRecipeDetail(recipe);
            }

            @Override
            public void onEditClick(Recipe recipe) {
                openRecipeEdit(recipe);
            }

            @Override
            public void onDeleteClick(Recipe recipe) {
                confirmDeleteRecipe(recipe);
            }
        });
        gvMyRecipes.setAdapter(adapter);
    }

    private void setupListeners() {
        View btnBack = findViewById(R.id.btnMyRecipesBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
        View btnAdd = findViewById(R.id.btnMyRecipesAdd);
        if (btnAdd != null) {
            btnAdd.setOnClickListener(v -> openCreateRecipe());
        }
        View btnEmptyAdd = findViewById(R.id.btnMyRecipesEmptyAdd);
        if (btnEmptyAdd != null) {
            btnEmptyAdd.setOnClickListener(v -> openCreateRecipe());
        }
        if (btnRetry != null) {
            btnRetry.setOnClickListener(v -> loadMyRecipes());
        }
    }

    private void loadMyRecipes() {
        if (sessionHelper == null || recipeDAO == null || isFinishing() || isDestroyed()) {
            return;
        }
        if (myRecipes.isEmpty()) {
            showLoading();
        }
        final long startGen = sessionHelper.getSessionGeneration();
        recipeDAO.getMyRecipes(sessionHelper, REQUEST_TAG, new RecipeDAO.UserRecipesCallback() {
            @Override
            public void onSuccess(ArrayList<Recipe> recipes) {
                if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGen) {
                    return;
                }
                myRecipes.clear();
                if (recipes != null) {
                    myRecipes.addAll(recipes);
                }
                adapter.updateData(myRecipes);
                renderContent();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (myRecipes.isEmpty()) {
                    showError(errorMessage);
                } else {
                    Toast.makeText(MyRecipesActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void renderContent() {
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        if (myRecipes.isEmpty()) {
            gvMyRecipes.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            layoutEmpty.setVisibility(View.GONE);
            gvMyRecipes.setVisibility(View.VISIBLE);
        }
    }

    private void showLoading() {
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        layoutEmpty.setVisibility(View.GONE);
        gvMyRecipes.setVisibility(View.GONE);
    }

    private void showError(String message) {
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.VISIBLE);
        layoutEmpty.setVisibility(View.GONE);
        gvMyRecipes.setVisibility(View.GONE);
        tvErrorMessage.setText(message);
    }

    private void openCreateRecipe() {
        startActivity(new Intent(this, AddEditRecipeActivity.class));
    }

    private void openRecipeDetail(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        Intent intent = new Intent(this, RecipeDetailActivity.class);
        intent.putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.getId());
        intent.putExtra(RecipeDetailActivity.EXTRA_ALLOW_OWN_UNPUBLISHED, true);
        startActivity(intent);
    }

    private void openRecipeEdit(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        if ("removed".equals(recipe.getStatus())) {
            Toast.makeText(this, "Công thức đã bị gỡ khỏi cộng đồng và chỉ có thể xem hoặc xóa.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, AddEditRecipeActivity.class);
        intent.putExtra(AddEditRecipeActivity.EXTRA_RECIPE_ID, recipe.getId());
        startActivity(intent);
    }

    private void confirmDeleteRecipe(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Xóa công thức")
                .setMessage("Bạn có chắc muốn xóa \"" + recipe.getTitle() + "\" khỏi Yumie không?")
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xóa", (d, w) -> performDeleteRecipe(recipe))
                .show();
    }

    private void performDeleteRecipe(Recipe recipe) {
        final long startGen = sessionHelper.getSessionGeneration();
        final String oldImageUrl = recipe.getImageUrl();
        final String userId = sessionHelper.getUserId();

        recipeDAO.deleteMyRecipe(sessionHelper, recipe.getId(), REQUEST_TAG, new RecipeDAO.DeleteRecipeCallback() {
            @Override
            public void onSuccess() {
                if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGen) {
                    return;
                }
                if (oldImageUrl != null && !oldImageUrl.trim().isEmpty()) {
                    PicassoHelper.invalidateImage(MyRecipesActivity.this, oldImageUrl);
                    String storagePath = StorageHelper.extractStoragePathFromPublicUrl(oldImageUrl);
                    if (storagePath != null && userId != null) {
                        storageHelper.cleanupReplacedUserRecipeImage(
                                sessionHelper, storagePath, REQUEST_TAG,
                                new StorageHelper.DiscardCallback() {
                                    @Override
                                    public void onResult(boolean removed, boolean retainedReferenced, String message) {
                                    }

                                    @Override
                                    public void onError(String errorMessage) {
                                    }
                                }
                        );
                    }
                }
                Toast.makeText(MyRecipesActivity.this, "Đã xóa công thức.", Toast.LENGTH_SHORT).show();
                loadMyRecipes();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(MyRecipesActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void redirectToLogin(String authMessage) {
        Intent intent = new Intent(this, SplashActivity.class);
        intent.putExtra(SplashActivity.EXTRA_SHOW_ACCOUNT_LOGIN, true);
        if (authMessage != null && !authMessage.trim().isEmpty()) {
            intent.putExtra(SplashActivity.EXTRA_AUTH_MESSAGE, authMessage.trim());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (recipeDAO != null) {
            recipeDAO.cancelRequests(REQUEST_TAG);
        }
        if (storageHelper != null) {
            storageHelper.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

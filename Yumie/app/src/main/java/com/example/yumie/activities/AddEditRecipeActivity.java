package com.example.yumie.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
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
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.yumie.R;
import com.example.yumie.dao.IngredientDAO;
import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.models.Ingredient;
import com.example.yumie.models.Recipe;
import com.example.yumie.models.RecipeIngredient;
import com.example.yumie.models.RecipeStep;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.RecipeFilterHelper;
import com.example.yumie.utils.RecipeFormValidator;
import com.example.yumie.utils.SessionHelper;
import com.example.yumie.utils.UserMediaJournal;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Màn hình thêm mới hoặc chỉnh sửa công thức cá nhân (Nháp / Từ chối):
 * - Idempotency theo UUID tạo trước cho thao tác tạo mới + đối chiếu lại máy chủ khi timeout.
 * - Optimistic concurrency theo p_expected_updated_at khi chỉnh sửa.
 * - Tách riêng kiểm tra file ảnh trên luồng nền và theo dõi vòng đời ảnh qua UserMediaJournal.
 */
public class AddEditRecipeActivity extends AppCompatActivity {

    public static final String EXTRA_RECIPE_ID = "recipe_id";
    private static final String REQUEST_TAG = "AddEditRecipeActivity";

    private static final String KEY_PENDING_RECIPE_ID = "key_pending_recipe_id";
    private static final String KEY_IS_NEW_RECIPE = "key_is_new_recipe";
    private static final String KEY_EXPECTED_UPDATED_AT = "key_expected_updated_at";
    private static final String KEY_EXISTING_IMAGE_URL = "key_existing_image_url";
    private static final String KEY_ORIGINAL_SAVED_IMAGE_URL = "key_original_saved_image_url";
    private static final String KEY_NEW_UPLOADED_PATH = "key_new_uploaded_path";
    private static final String KEY_SELECTED_LOCAL_URI = "key_selected_local_uri";
    private static final String KEY_AMBIGUOUS_SAVE = "key_ambiguous_save";

    private View btnFormBack;
    private TextView tvFormTitle;
    private View layoutFormLoading;
    private View scrollAddEditForm;
    private TextView tvFormStatusBanner;

    private View boxUploadPhoto;
    private ImageView ivFormPhotoPreview;
    private View layoutFormPhotoPlaceholder;
    private MaterialButton btnClearFormPhoto;

    private EditText etRecipeName;
    private EditText etRecipeDescription;
    private Chip chipFormCatMain;
    private Chip chipFormCatFastFood;
    private Chip chipFormCatSnack;
    private Chip chipFormCatNoodles;
    private Chip chipFormCatRice;
    private Chip chipFormCatVegan;
    private Chip chipFormCatNutritious;
    private Chip chipFormCatDessert;
    private Chip chipFormMealBreakfast;
    private Chip chipFormMealLunch;
    private Chip chipFormMealDinner;
    private Chip chipFormDishSavory;
    private Chip chipFormDishBroth;
    private Chip chipFormDishVegan;
    private Chip chipFormDishOther;
    private CheckBox cbFormIsSoup;

    private EditText etRecipePrepTime;
    private EditText etRecipeCookTime;
    private EditText etRecipeServings;
    private CheckBox cbFormTimeEstimate;

    private Chip chipFormDiffEasy;
    private Chip chipFormDiffMedium;
    private Chip chipFormDiffHard;
    private Chip chipFormCostLow;
    private Chip chipFormCostMedium;
    private Chip chipFormCostHigh;

    private LinearLayout layoutIngredientsContainer;
    private MaterialButton btnAddIngredientRow;
    private LinearLayout layoutStepsContainer;
    private MaterialButton btnAddStepRow;
    private EditText etRecipeTip;
    private RadioGroup rgFormVisibility;
    private RadioButton rbFormVisPrivate;
    private RadioButton rbFormVisPublic;

    private TextView tvFormSavingStatus;
    private MaterialButton btnSaveDraft;
    private MaterialButton btnSubmitPending;

    private SessionHelper sessionHelper;
    private RecipeDAO recipeDAO;
    private IngredientDAO ingredientDAO;
    private StorageHelper storageHelper;
    private UserMediaJournal mediaJournal;

    private String pendingRecipeId;
    private boolean isNewRecipe = true;
    private boolean readOnlyRemovedRecipe = false;
    private String originalVisibility = "private";
    private String expectedUpdatedAt;
    private String existingImageUrl;
    private String originalSavedImageUrl;
    private String pendingUploadedPath;
    private Uri selectedLocalImageUri;
    private boolean ambiguousSavePending = false;
    private boolean isSaving = false;

    private final ArrayList<Ingredient> catalogIngredients = new ArrayList<>();
    private final ArrayList<String> catalogIngredientNames = new ArrayList<>();
    private final Map<String, Ingredient> ingredientByNormalizedName = new HashMap<>();

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.PickVisualMedia(),
                    uri -> {
                        if (uri == null || isSaving) {
                            return;
                        }
                        storageHelper.validateSelectedImageAsync(uri, REQUEST_TAG, new StorageHelper.LocalValidationCallback() {
                            @Override
                            public void onValid() {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                selectedLocalImageUri = uri;
                                renderImageSelection();
                            }

                            @Override
                            public void onInvalid(String errorMessage) {
                                if (!isFinishing() && !isDestroyed()) {
                                    Toast.makeText(AddEditRecipeActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionHelper = new SessionHelper(this);
        if (!sessionHelper.hasSavedSession()) {
            redirectToLogin("Bạn cần đăng nhập để thêm công thức cá nhân.");
            return;
        }

        setContentView(R.layout.activity_add_edit_recipe);
        recipeDAO = new RecipeDAO(this);
        ingredientDAO = new IngredientDAO(this);
        storageHelper = new StorageHelper(this);
        storageHelper.markTagActive(REQUEST_TAG);
        mediaJournal = new UserMediaJournal(this);

        bindViews();
        setupListeners();
        loadIngredientCatalog();

        String intentRecipeId = getIntent() != null ? getIntent().getStringExtra(EXTRA_RECIPE_ID) : null;
        if (savedInstanceState != null) {
            restoreInstanceState(savedInstanceState);
        } else if (intentRecipeId != null && !intentRecipeId.trim().isEmpty()) {
            isNewRecipe = false;
            pendingRecipeId = intentRecipeId.trim();
            tvFormTitle.setText(R.string.form_title_edit);
            loadExistingRecipeForEdit(pendingRecipeId);
        } else {
            isNewRecipe = true;
            pendingRecipeId = UUID.randomUUID().toString();
            addIngredientRow(null);
            addStepRow(null);
            checkPendingJournalOnStartup();
        }
        storageHelper.cleanupPendingRetiredImages(sessionHelper, REQUEST_TAG);
        updateActionButtonsForState();
    }

    private void restoreInstanceState(@NonNull Bundle saved) {
        pendingRecipeId = saved.getString(KEY_PENDING_RECIPE_ID, UUID.randomUUID().toString());
        isNewRecipe = saved.getBoolean(KEY_IS_NEW_RECIPE, true);
        expectedUpdatedAt = saved.getString(KEY_EXPECTED_UPDATED_AT, null);
        existingImageUrl = saved.getString(KEY_EXISTING_IMAGE_URL, null);
        originalSavedImageUrl = saved.getString(KEY_ORIGINAL_SAVED_IMAGE_URL, null);
        pendingUploadedPath = saved.getString(KEY_NEW_UPLOADED_PATH, null);
        ambiguousSavePending = saved.getBoolean(KEY_AMBIGUOUS_SAVE, false);
        String uriStr = saved.getString(KEY_SELECTED_LOCAL_URI, null);
        if (uriStr != null && !uriStr.isEmpty()) {
            selectedLocalImageUri = Uri.parse(uriStr);
        }
        tvFormTitle.setText(isNewRecipe ? R.string.form_title_add : R.string.form_title_edit);
        renderImageSelection();
        if (layoutIngredientsContainer.getChildCount() == 0) {
            addIngredientRow(null);
        }
        if (layoutStepsContainer.getChildCount() == 0) {
            addStepRow(null);
        }
        if (!isNewRecipe && expectedUpdatedAt == null && !ambiguousSavePending) {
            loadExistingRecipeForEdit(pendingRecipeId);
        }
    }

    private void checkPendingJournalOnStartup() {
        String userId = sessionHelper.getUserId();
        UserMediaJournal.PendingSaveOp pendingOp = mediaJournal.getPendingSave(userId);
        if (pendingOp != null && UserMediaJournal.SAVE_STATE_AMBIGUOUS.equals(pendingOp.state)) {
            pendingRecipeId = pendingOp.recipeId;
            isNewRecipe = pendingOp.isCreate;
            expectedUpdatedAt = pendingOp.expectedUpdatedAt;
            pendingUploadedPath = pendingOp.pendingImagePath;
            ambiguousSavePending = true;
            tvFormStatusBanner.setText(
                    "Phiên trước có thao tác lưu công thức chưa xác định kết quả. Hãy bấm 'Đối chiếu máy chủ' trước khi gửi lại để tránh trùng."
            );
            tvFormStatusBanner.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_PENDING_RECIPE_ID, pendingRecipeId);
        outState.putBoolean(KEY_IS_NEW_RECIPE, isNewRecipe);
        outState.putString(KEY_EXPECTED_UPDATED_AT, expectedUpdatedAt);
        outState.putString(KEY_EXISTING_IMAGE_URL, existingImageUrl);
        outState.putString(KEY_ORIGINAL_SAVED_IMAGE_URL, originalSavedImageUrl);
        outState.putString(KEY_NEW_UPLOADED_PATH, pendingUploadedPath);
        outState.putBoolean(KEY_AMBIGUOUS_SAVE, ambiguousSavePending);
        if (selectedLocalImageUri != null) {
            outState.putString(KEY_SELECTED_LOCAL_URI, selectedLocalImageUri.toString());
        }
    }

    private void bindViews() {
        btnFormBack = findViewById(R.id.btnFormBack);
        tvFormTitle = findViewById(R.id.tvFormTitle);
        layoutFormLoading = findViewById(R.id.layoutFormLoading);
        scrollAddEditForm = findViewById(R.id.scrollAddEditForm);
        tvFormStatusBanner = findViewById(R.id.tvFormStatusBanner);

        boxUploadPhoto = findViewById(R.id.boxUploadPhoto);
        ivFormPhotoPreview = findViewById(R.id.ivFormPhotoPreview);
        layoutFormPhotoPlaceholder = findViewById(R.id.layoutFormPhotoPlaceholder);
        btnClearFormPhoto = findViewById(R.id.btnClearFormPhoto);

        etRecipeName = findViewById(R.id.etRecipeName);
        etRecipeDescription = findViewById(R.id.etRecipeDescription);
        chipFormCatMain = findViewById(R.id.chipFormCatMain);
        chipFormCatFastFood = findViewById(R.id.chipFormCatFastFood);
        chipFormCatSnack = findViewById(R.id.chipFormCatSnack);
        chipFormCatNoodles = findViewById(R.id.chipFormCatNoodles);
        chipFormCatRice = findViewById(R.id.chipFormCatRice);
        chipFormCatVegan = findViewById(R.id.chipFormCatVegan);
        chipFormCatNutritious = findViewById(R.id.chipFormCatNutritious);
        chipFormCatDessert = findViewById(R.id.chipFormCatDessert);
        chipFormMealBreakfast = findViewById(R.id.chipFormMealBreakfast);
        chipFormMealLunch = findViewById(R.id.chipFormMealLunch);
        chipFormMealDinner = findViewById(R.id.chipFormMealDinner);

        chipFormDishSavory = findViewById(R.id.chipFormDishSavory);
        chipFormDishBroth = findViewById(R.id.chipFormDishBroth);
        chipFormDishVegan = findViewById(R.id.chipFormDishVegan);
        chipFormDishOther = findViewById(R.id.chipFormDishOther);
        cbFormIsSoup = findViewById(R.id.cbFormIsSoup);

        etRecipePrepTime = findViewById(R.id.etRecipePrepTime);
        etRecipeCookTime = findViewById(R.id.etRecipeCookTime);
        etRecipeServings = findViewById(R.id.etRecipeServings);
        cbFormTimeEstimate = findViewById(R.id.cbFormTimeEstimate);

        chipFormDiffEasy = findViewById(R.id.chipFormDiffEasy);
        chipFormDiffMedium = findViewById(R.id.chipFormDiffMedium);
        chipFormDiffHard = findViewById(R.id.chipFormDiffHard);

        chipFormCostLow = findViewById(R.id.chipFormCostLow);
        chipFormCostMedium = findViewById(R.id.chipFormCostMedium);
        chipFormCostHigh = findViewById(R.id.chipFormCostHigh);

        layoutIngredientsContainer = findViewById(R.id.layoutIngredientsContainer);
        btnAddIngredientRow = findViewById(R.id.btnAddIngredientRow);
        layoutStepsContainer = findViewById(R.id.layoutStepsContainer);
        btnAddStepRow = findViewById(R.id.btnAddStepRow);
        etRecipeTip = findViewById(R.id.etRecipeTip);
        rgFormVisibility = findViewById(R.id.rgFormVisibility);
        rbFormVisPrivate = findViewById(R.id.rbFormVisPrivate);
        rbFormVisPublic = findViewById(R.id.rbFormVisPublic);

        tvFormSavingStatus = findViewById(R.id.tvFormSavingStatus);
        btnSaveDraft = findViewById(R.id.btnSaveDraft);
        btnSubmitPending = findViewById(R.id.btnSubmitPending);
    }

    private void setupListeners() {
        btnFormBack.setOnClickListener(v -> finish());
        boxUploadPhoto.setOnClickListener(v -> {
            if (!isSaving && !ambiguousSavePending && !readOnlyRemovedRecipe) {
                pickMediaLauncher.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build());
            }
        });
        btnClearFormPhoto.setOnClickListener(v -> handleClearPhotoClick());

        chipFormDishBroth.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                cbFormIsSoup.setChecked(true);
            }
        });

        btnAddIngredientRow.setOnClickListener(v -> addIngredientRow(null));
        btnAddStepRow.setOnClickListener(v -> addStepRow(null));

        btnSaveDraft.setOnClickListener(v -> {
            if (ambiguousSavePending) {
                reconcileAmbiguousSave();
            } else {
                handleSubmit("draft");
            }
        });
        btnSubmitPending.setOnClickListener(v -> {
            if (ambiguousSavePending) {
                reconcileAmbiguousSave();
            } else {
                handleSubmit("published");
            }
        });
    }

    private void handleClearPhotoClick() {
        if (isSaving) {
            return;
        }
        selectedLocalImageUri = null;
        if (pendingUploadedPath != null) {
            String pathToDiscard = pendingUploadedPath;
            storageHelper.discardUploadedImageIfUnused(
                    sessionHelper,
                    pathToDiscard,
                    false,
                    REQUEST_TAG,
                    new StorageHelper.DiscardCallback() {
                        @Override
                        public void onResult(boolean removed, boolean retainedReferenced, String message) {
                            if (removed || retainedReferenced) {
                                pendingUploadedPath = null;
                            }
                            existingImageUrl = null;
                            renderImageSelection();
                            if (!isFinishing() && !isDestroyed()) {
                                Toast.makeText(AddEditRecipeActivity.this, message, Toast.LENGTH_SHORT).show();
                            }
                        }

                        @Override
                        public void onError(String errorMessage) {
                            existingImageUrl = null;
                            renderImageSelection();
                            if (!isFinishing() && !isDestroyed()) {
                                Toast.makeText(AddEditRecipeActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
            );
            return;
        }
        existingImageUrl = null;
        renderImageSelection();
    }

    private void loadIngredientCatalog() {
        ingredientDAO.getAllIngredients(REQUEST_TAG, new IngredientDAO.IngredientListCallback() {
            @Override
            public void onSuccess(ArrayList<Ingredient> ingredients) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                catalogIngredients.clear();
                catalogIngredientNames.clear();
                ingredientByNormalizedName.clear();
                if (ingredients != null) {
                    catalogIngredients.addAll(ingredients);
                    for (int i = 0; i < ingredients.size(); i++) {
                        Ingredient ing = ingredients.get(i);
                        if (ing.getName() != null) {
                            catalogIngredientNames.add(ing.getName());
                            ingredientByNormalizedName.put(
                                    ing.getName().trim().toLowerCase(Locale.ROOT),
                                    ing
                            );
                        }
                    }
                }
                refreshExistingIngredientAutocompletes();
            }

            @Override
            public void onError(String errorMessage) {
                // Người dùng vẫn có thể tự nhập tên nguyên liệu mới.
            }
        });
    }

    private void loadExistingRecipeForEdit(String recipeId) {
        layoutFormLoading.setVisibility(View.VISIBLE);
        scrollAddEditForm.setVisibility(View.GONE);
        setSavingState(true, "Đang tải công thức...");

        final long startGeneration = sessionHelper.getSessionGeneration();
        recipeDAO.getMyRecipeById(sessionHelper, recipeId, REQUEST_TAG, new RecipeDAO.UserRecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                if (isFinishing() || isDestroyed() || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                layoutFormLoading.setVisibility(View.GONE);
                scrollAddEditForm.setVisibility(View.VISIBLE);
                setSavingState(false, null);
                populateFormFromRecipe(recipe);
            }

            @Override
            public void onNotFound() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                layoutFormLoading.setVisibility(View.GONE);
                Toast.makeText(
                        AddEditRecipeActivity.this,
                        "Công thức không còn tồn tại hoặc đã bị xóa.",
                        Toast.LENGTH_LONG
                ).show();
                finish();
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
                layoutFormLoading.setVisibility(View.GONE);
                Toast.makeText(AddEditRecipeActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void populateFormFromRecipe(Recipe recipe) {
        pendingRecipeId = recipe.getId();
        isNewRecipe = false;
        expectedUpdatedAt = recipe.getUpdatedAt();

        etRecipeName.setText(recipe.getTitle());
        if (recipe.getDescription() != null) {
            etRecipeDescription.setText(recipe.getDescription());
        }
        existingImageUrl = recipe.getImageUrl();
        originalSavedImageUrl = recipe.getImageUrl();
        renderImageSelection();

        if (recipe.getPrepMinutes() != null) {
            etRecipePrepTime.setText(String.valueOf(recipe.getPrepMinutes()));
        }
        if (recipe.getCookMinutes() != null) {
            etRecipeCookTime.setText(String.valueOf(recipe.getCookMinutes()));
        }
        if (recipe.getServings() != null) {
            etRecipeServings.setText(String.valueOf(recipe.getServings()));
        }
        cbFormTimeEstimate.setChecked(recipe.isTimeIsEstimate());
        cbFormIsSoup.setChecked(recipe.isSoup());
        if (recipe.getTips() != null) {
            etRecipeTip.setText(recipe.getTips());
        }

        ArrayList<String> meals = recipe.getMealTypes();
        chipFormMealBreakfast.setChecked(meals != null && meals.contains("sang"));
        chipFormMealLunch.setChecked(meals != null && meals.contains("trua"));
        chipFormMealDinner.setChecked(meals != null && meals.contains("toi"));

        String dishType = recipe.getDishType();
        if ("mon_nuoc".equals(dishType)) {
            chipFormDishBroth.setChecked(true);
        } else if ("mon_chay".equals(dishType)) {
            chipFormDishVegan.setChecked(true);
        } else if ("khac".equals(dishType)) {
            chipFormDishOther.setChecked(true);
        } else {
            chipFormDishSavory.setChecked(true);
        }

        selectCategoryChip(recipe.getCategory());
        originalVisibility = "public".equals(recipe.getVisibility()) ? "public" : "private";
        if ("public".equals(originalVisibility) && !"draft".equals(recipe.getStatus())) {
            rbFormVisPublic.setChecked(true);
        } else {
            rbFormVisPrivate.setChecked(true);
        }

        String diff = recipe.getDifficulty();
        if ("trung_binh".equals(diff)) {
            chipFormDiffMedium.setChecked(true);
        } else if ("kho".equals(diff)) {
            chipFormDiffHard.setChecked(true);
        } else {
            chipFormDiffEasy.setChecked(true);
        }

        String cost = recipe.getCostLevel();
        if ("thap".equals(cost)) {
            chipFormCostLow.setChecked(true);
        } else if ("cao".equals(cost)) {
            chipFormCostHigh.setChecked(true);
        } else {
            chipFormCostMedium.setChecked(true);
        }

        layoutIngredientsContainer.removeAllViews();
        ArrayList<RecipeIngredient> existingIngs = recipe.getIngredients();
        if (existingIngs != null && !existingIngs.isEmpty()) {
            for (int i = 0; i < existingIngs.size(); i++) {
                addIngredientRow(existingIngs.get(i));
            }
        } else {
            addIngredientRow(null);
        }

        layoutStepsContainer.removeAllViews();
        ArrayList<RecipeStep> existingSteps = recipe.getSteps();
        if (existingSteps != null && !existingSteps.isEmpty()) {
            for (int i = 0; i < existingSteps.size(); i++) {
                addStepRow(existingSteps.get(i));
            }
        } else {
            addStepRow(null);
        }

        String status = recipe.getStatus();
        readOnlyRemovedRecipe = "removed".equals(status);
        if (readOnlyRemovedRecipe) {
            String note = recipe.getModerationNote() != null ? recipe.getModerationNote().trim() : "";
            String bannerText = note.isEmpty()
                    ? "Công thức này đã bị quản trị viên gỡ khỏi cộng đồng nên không thể chỉnh sửa."
                    : "Công thức này đã bị gỡ khỏi cộng đồng. Lý do: " + note;
            tvFormStatusBanner.setText(bannerText);
            tvFormStatusBanner.setVisibility(View.VISIBLE);
            rbFormVisPrivate.setEnabled(false);
            rbFormVisPublic.setEnabled(false);
            updateActionButtonsForState();
        } else if ("rejected".equals(status)) {
            tvFormStatusBanner.setText("Công thức này từng bị từ chối. Hãy chỉnh sửa lại rồi bấm Lưu công thức.");
            tvFormStatusBanner.setVisibility(View.VISIBLE);
        } else if ("published".equals(status)) {
            tvFormStatusBanner.setText("public".equals(originalVisibility)
                    ? "Công thức đang hiển thị Công khai với cộng đồng."
                    : "Công thức đang ở chế độ Riêng tư (chỉ mình bạn xem).");
            tvFormStatusBanner.setVisibility(View.VISIBLE);
        } else if (!"draft".equals(status)) {
            tvFormStatusBanner.setText("Công thức đang ở trạng thái " + status + ".");
            tvFormStatusBanner.setVisibility(View.VISIBLE);
        }
    }

    private void renderImageSelection() {
        if (selectedLocalImageUri != null) {
            ivFormPhotoPreview.setVisibility(View.VISIBLE);
            layoutFormPhotoPlaceholder.setVisibility(View.GONE);
            btnClearFormPhoto.setVisibility(View.VISIBLE);
            ivFormPhotoPreview.setImageURI(selectedLocalImageUri);
            return;
        }
        if (existingImageUrl != null && !existingImageUrl.trim().isEmpty()) {
            ivFormPhotoPreview.setVisibility(View.VISIBLE);
            layoutFormPhotoPlaceholder.setVisibility(View.GONE);
            btnClearFormPhoto.setVisibility(View.VISIBLE);
            PicassoHelper.loadRecipeImage(this, existingImageUrl, ivFormPhotoPreview);
            return;
        }
        ivFormPhotoPreview.setImageDrawable(null);
        ivFormPhotoPreview.setVisibility(View.GONE);
        layoutFormPhotoPlaceholder.setVisibility(View.VISIBLE);
        btnClearFormPhoto.setVisibility(View.GONE);
    }

    private void addIngredientRow(RecipeIngredient prefill) {
        View row = LayoutInflater.from(this).inflate(
                R.layout.item_form_ingredient_row, layoutIngredientsContainer, false
        );
        AutoCompleteTextView actvName = row.findViewById(R.id.actvRowIngName);
        EditText etQty = row.findViewById(R.id.etRowIngQty);
        EditText etNote = row.findViewById(R.id.etRowIngNote);
        CheckBox cbOptional = row.findViewById(R.id.cbRowIngOptional);
        MaterialButton btnRemove = row.findViewById(R.id.btnRowIngRemove);

        bindAutocompleteAdapter(actvName);
        actvName.setOnItemClickListener((parent, view, position, id) -> {
            String pickedName = String.valueOf(parent.getItemAtPosition(position));
            Ingredient match = ingredientByNormalizedName.get(pickedName.trim().toLowerCase(Locale.ROOT));
            if (match != null) {
                row.setTag(match);
            }
        });

        if (prefill != null) {
            if (prefill.getIngredient() != null) {
                actvName.setText(prefill.getIngredient().getName(), false);
                row.setTag(prefill.getIngredient());
            }
            if (prefill.getQuantityText() != null) {
                etQty.setText(prefill.getQuantityText());
            }
            if (prefill.getNote() != null) {
                etNote.setText(prefill.getNote());
            }
            cbOptional.setChecked(prefill.isOptional());
        }

        btnRemove.setOnClickListener(v -> {
            if (layoutIngredientsContainer.getChildCount() <= 1) {
                actvName.setText("");
                etQty.setText("");
                etNote.setText("");
                cbOptional.setChecked(false);
                row.setTag(null);
                return;
            }
            layoutIngredientsContainer.removeView(row);
            renumberIngredientRows();
        });

        layoutIngredientsContainer.addView(row);
        renumberIngredientRows();
    }

    private void refreshExistingIngredientAutocompletes() {
        for (int i = 0; i < layoutIngredientsContainer.getChildCount(); i++) {
            View row = layoutIngredientsContainer.getChildAt(i);
            AutoCompleteTextView actv = row.findViewById(R.id.actvRowIngName);
            if (actv != null) {
                bindAutocompleteAdapter(actv);
            }
        }
    }

    private void bindAutocompleteAdapter(AutoCompleteTextView actv) {
        if (catalogIngredientNames.isEmpty()) {
            return;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                catalogIngredientNames
        );
        actv.setAdapter(adapter);
    }

    private void renumberIngredientRows() {
        for (int i = 0; i < layoutIngredientsContainer.getChildCount(); i++) {
            View row = layoutIngredientsContainer.getChildAt(i);
            TextView tvIndex = row.findViewById(R.id.tvRowIngIndex);
            if (tvIndex != null) {
                tvIndex.setText("Nguyên liệu " + (i + 1));
            }
        }
    }

    private void addStepRow(RecipeStep prefill) {
        View row = LayoutInflater.from(this).inflate(
                R.layout.item_form_step_row, layoutStepsContainer, false
        );
        EditText etTitle = row.findViewById(R.id.etRowStepTitle);
        EditText etInstruction = row.findViewById(R.id.etRowStepInstruction);
        MaterialButton btnRemove = row.findViewById(R.id.btnRowStepRemove);

        if (prefill != null) {
            if (prefill.getTitle() != null) {
                etTitle.setText(prefill.getTitle());
            }
            if (prefill.getInstruction() != null) {
                etInstruction.setText(prefill.getInstruction());
            }
        }

        btnRemove.setOnClickListener(v -> {
            if (layoutStepsContainer.getChildCount() <= 1) {
                etTitle.setText("");
                etInstruction.setText("");
                return;
            }
            layoutStepsContainer.removeView(row);
            renumberStepRows();
        });

        layoutStepsContainer.addView(row);
        renumberStepRows();
    }

    private void renumberStepRows() {
        for (int i = 0; i < layoutStepsContainer.getChildCount(); i++) {
            View row = layoutStepsContainer.getChildAt(i);
            TextView badge = row.findViewById(R.id.tvRowStepBadge);
            TextView label = row.findViewById(R.id.tvRowStepLabel);
            if (badge != null) {
                badge.setText(String.valueOf(i + 1));
            }
            if (label != null) {
                label.setText("Bước " + (i + 1));
            }
        }
    }

    private void handleSubmit(String targetStatus) {
        if (isSaving || ambiguousSavePending) {
            return;
        }
        RecipeFormValidator.RecipeFormInput input = collectFormInput(targetStatus);
        if (input == null) {
            return;
        }

        RecipeFormValidator.ValidationResult validation = RecipeFormValidator.validate(input);
        if (!validation.valid) {
            Toast.makeText(this, validation.errorMessage, Toast.LENGTH_LONG).show();
            return;
        }

        final long startGeneration = sessionHelper.getSessionGeneration();
        if (selectedLocalImageUri != null) {
            setSavingState(true, "Đang kiểm tra & tải ảnh lên Supabase Storage...");
            storageHelper.uploadUserRecipeImage(
                    sessionHelper,
                    selectedLocalImageUri,
                    REQUEST_TAG,
                    new StorageHelper.UploadCallback() {
                        @Override
                        public void onSuccess(String storagePath, String publicImageUrl) {
                            if (isFinishing() || isDestroyed()
                                    || sessionHelper.getSessionGeneration() != startGeneration) {
                                return;
                            }
                            pendingUploadedPath = storagePath;
                            existingImageUrl = publicImageUrl;
                            selectedLocalImageUri = null;
                            input.imageUrl = publicImageUrl;
                            saveFormViaRpc(input, startGeneration);
                        }

                        @Override
                        public void onUncertainError(String storagePath, String publicImageUrl, String errorMessage) {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            setSavingState(false, null);
                            new AlertDialog.Builder(AddEditRecipeActivity.this)
                                    .setTitle("Chưa xác định kết quả tải ảnh")
                                    .setMessage(errorMessage)
                                    .setPositiveButton("Đóng", null)
                                    .show();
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
                            setSavingState(false, null);
                            Toast.makeText(AddEditRecipeActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                        }
                    }
            );
        } else {
            saveFormViaRpc(input, startGeneration);
        }
    }

    private void saveFormViaRpc(RecipeFormValidator.RecipeFormInput input, long expectedGeneration) {
        final String userId = sessionHelper.getUserId();
        final String candidateReplacedOldPath = StorageHelper.resolveReplacedUserImagePathForCleanup(
                userId,
                originalSavedImageUrl,
                input.imageUrl
        );
        boolean recorded = mediaJournal.rememberPendingSave(
                userId,
                new UserMediaJournal.PendingSaveOp(
                        pendingRecipeId,
                        isNewRecipe,
                        expectedUpdatedAt,
                        input.targetStatus,
                        pendingUploadedPath,
                        candidateReplacedOldPath,
                        UserMediaJournal.SAVE_STATE_SAVING,
                        System.currentTimeMillis()
                )
        );
        if (!recorded) {
            setSavingState(false, null);
            Toast.makeText(this, "Không thể ghi nhận trạng thái thao tác cục bộ trước khi gửi.", Toast.LENGTH_LONG).show();
            return;
        }

        setSavingState(
                true,
                "published".equals(input.targetStatus) ? "Đang lưu công thức..." : "Đang lưu bản nháp..."
        );

        recipeDAO.saveUserRecipe(sessionHelper, input, REQUEST_TAG, new RecipeDAO.SaveRecipeCallback() {
            @Override
            public void onSuccess(RecipeDAO.SaveRecipeResult result) {
                mediaJournal.clearPendingSave(userId);
                if (pendingUploadedPath != null) {
                    mediaJournal.forgetUpload(userId, pendingUploadedPath);
                    pendingUploadedPath = null;
                }
                final String committedImageUrl = input.imageUrl;
                final String oldImagePathToCleanup = StorageHelper.resolveReplacedUserImagePathForCleanup(
                        userId,
                        originalSavedImageUrl,
                        committedImageUrl
                );
                if (oldImagePathToCleanup != null) {
                    mediaJournal.rememberUpload(
                            userId,
                            new UserMediaJournal.UploadEntry(
                                    oldImagePathToCleanup,
                                    originalSavedImageUrl,
                                    UserMediaJournal.STATE_RETIRED,
                                    System.currentTimeMillis()
                            )
                    );
                }
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != expectedGeneration
                        || !sessionHelper.hasSavedSession()) {
                    return;
                }
                isNewRecipe = false;
                pendingRecipeId = result.recipeId;
                expectedUpdatedAt = result.updatedAt;
                String oldVisBeforeSave = originalVisibility;
                originalSavedImageUrl = committedImageUrl;
                originalVisibility = result.visibility != null ? result.visibility : input.visibility;
                ambiguousSavePending = false;
                if (committedImageUrl != null && !committedImageUrl.trim().isEmpty()) {
                    PicassoHelper.invalidateImage(AddEditRecipeActivity.this, committedImageUrl);
                }
                if ("public".equals(oldVisBeforeSave) && !"public".equals(originalVisibility)) {
                    PicassoHelper.clearPrivateImageCache(AddEditRecipeActivity.this);
                }

                Runnable finishSuccessUi = () -> {
                    if (isFinishing() || isDestroyed()
                            || sessionHelper.getSessionGeneration() != expectedGeneration
                            || !sessionHelper.hasSavedSession()) {
                        return;
                    }
                    setSavingState(false, null);
                    String successToast;
                    if ("published".equals(result.status)) {
                        successToast = "public".equals(result.visibility)
                                ? "Đã lưu công thức ở chế độ Công khai!"
                                : "Đã lưu công thức ở chế độ Riêng tư!";
                    } else {
                        successToast = "Đã lưu bản nháp công thức!";
                    }
                    Toast.makeText(
                            AddEditRecipeActivity.this,
                            successToast,
                            Toast.LENGTH_SHORT
                    ).show();
                    setResult(RESULT_OK);
                    finish();
                };

                if (oldImagePathToCleanup != null) {
                    setSavingState(true, "Đang dọn ảnh cũ không còn sử dụng...");
                    storageHelper.cleanupReplacedUserRecipeImage(
                            sessionHelper,
                            oldImagePathToCleanup,
                            REQUEST_TAG,
                            new StorageHelper.DiscardCallback() {
                                @Override
                                public void onResult(boolean removed, boolean retainedReferenced, String message) {
                                    finishSuccessUi.run();
                                }

                                @Override
                                public void onError(String errorMessage) {
                                    finishSuccessUi.run();
                                }
                            }
                    );
                } else {
                    finishSuccessUi.run();
                }
            }

            @Override
            public void onConflict(String errorMessage) {
                mediaJournal.clearPendingSave(userId);
                cleanupUnusedUploadAfterDefiniteFailure(userId);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setSavingState(false, null);
                new AlertDialog.Builder(AddEditRecipeActivity.this)
                        .setTitle("Dữ liệu công thức đã thay đổi")
                        .setMessage(errorMessage)
                        .setNegativeButton("Đóng", null)
                        .setPositiveButton("Tải lại ngay", (d, w) -> reconcileAmbiguousSave())
                        .show();
            }

            @Override
            public void onAmbiguousOutcome(String recipeIdInFlight, String errorMessage) {
                ambiguousSavePending = true;
                mediaJournal.rememberPendingSave(
                        userId,
                        new UserMediaJournal.PendingSaveOp(
                                pendingRecipeId,
                                isNewRecipe,
                                expectedUpdatedAt,
                                input.targetStatus,
                                pendingUploadedPath,
                                candidateReplacedOldPath,
                                UserMediaJournal.SAVE_STATE_AMBIGUOUS,
                                System.currentTimeMillis()
                        )
                );
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setSavingState(false, null);
                updateActionButtonsForState();
                tvFormStatusBanner.setText(errorMessage);
                tvFormStatusBanner.setVisibility(View.VISIBLE);
                new AlertDialog.Builder(AddEditRecipeActivity.this)
                        .setTitle("Chưa xác định kết quả lưu")
                        .setMessage(errorMessage)
                        .setPositiveButton("Đối chiếu ngay", (d, w) -> reconcileAmbiguousSave())
                        .setNegativeButton("Để sau", null)
                        .show();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isFinishing() && !isDestroyed()) {
                    redirectToLogin(errorMessage);
                }
            }

            @Override
            public void onError(String errorMessage) {
                mediaJournal.clearPendingSave(userId);
                cleanupUnusedUploadAfterDefiniteFailure(userId);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setSavingState(false, null);
                Toast.makeText(AddEditRecipeActivity.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * Chỉ dọn ảnh mới upload khi RPC thất bại XÁC ĐỊNH và vẫn giữ tham chiếu cũ nếu có.
     */
    private void cleanupUnusedUploadAfterDefiniteFailure(String userId) {
        if (pendingUploadedPath == null) {
            return;
        }
        final String pathToClean = pendingUploadedPath;
        storageHelper.discardUploadedImageIfUnused(
                sessionHelper,
                pathToClean,
                false,
                REQUEST_TAG,
                new StorageHelper.DiscardCallback() {
                    @Override
                    public void onResult(boolean removed, boolean retainedReferenced, String message) {
                        if (removed || retainedReferenced) {
                            pendingUploadedPath = null;
                            existingImageUrl = null;
                            if (!isFinishing() && !isDestroyed()) {
                                renderImageSelection();
                            }
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        // Giữ nhật ký để đối chiếu an toàn về sau, không xóa liều.
                    }
                }
        );
    }

    /**
     * Đối chiếu trạng thái công thức theo ID thao tác trước khi cho phép gửi lại.
     */
    private void reconcileAmbiguousSave() {
        if (isSaving || pendingRecipeId == null) {
            return;
        }
        final String userId = sessionHelper.getUserId();
        final long startGeneration = sessionHelper.getSessionGeneration();
        final UserMediaJournal.PendingSaveOp pendingOpSnapshot = mediaJournal.getPendingSave(userId);
        final String previousUrlBeforeReconcile = originalSavedImageUrl;
        setSavingState(true, "Đang đối chiếu dữ liệu với Supabase...");

        recipeDAO.getMyRecipeById(sessionHelper, pendingRecipeId, REQUEST_TAG, new RecipeDAO.UserRecipeDetailCallback() {
            @Override
            public void onSuccess(Recipe recipe) {
                mediaJournal.clearPendingSave(userId);
                if (pendingUploadedPath != null) {
                    mediaJournal.forgetUpload(userId, pendingUploadedPath);
                    pendingUploadedPath = null;
                }
                String oldPathToCleanup = StorageHelper.resolveReplacedUserImagePathForCleanup(
                        userId,
                        previousUrlBeforeReconcile,
                        recipe.getImageUrl()
                );
                if (oldPathToCleanup == null
                        && pendingOpSnapshot != null
                        && StorageHelper.shouldCleanupRetiredPathAfterReconcile(
                                userId,
                                pendingOpSnapshot.replacedImagePath,
                                recipe.getImageUrl()
                        )) {
                    oldPathToCleanup = pendingOpSnapshot.replacedImagePath;
                }
                if (oldPathToCleanup != null
                        && sessionHelper.getSessionGeneration() == startGeneration
                        && sessionHelper.hasSavedSession()) {
                    mediaJournal.rememberUpload(
                            userId,
                            new UserMediaJournal.UploadEntry(
                                    oldPathToCleanup,
                                    StorageHelper.buildPublicUrl(oldPathToCleanup),
                                    UserMediaJournal.STATE_RETIRED,
                                    System.currentTimeMillis()
                            )
                    );
                    storageHelper.cleanupReplacedUserRecipeImage(
                            sessionHelper,
                            oldPathToCleanup,
                            REQUEST_TAG,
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
                if (isFinishing() || isDestroyed()
                        || sessionHelper.getSessionGeneration() != startGeneration) {
                    return;
                }
                ambiguousSavePending = false;
                setSavingState(false, null);
                populateFormFromRecipe(recipe);
                updateActionButtonsForState();
                tvFormStatusBanner.setText(
                        "Đối chiếu thành công: công thức đã được lưu trên máy chủ (" + recipe.getStatus() + ")."
                );
                tvFormStatusBanner.setVisibility(View.VISIBLE);
                setResult(RESULT_OK);
            }

            @Override
            public void onNotFound() {
                mediaJournal.clearPendingSave(userId);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                ambiguousSavePending = false;
                isNewRecipe = true;
                expectedUpdatedAt = null;
                setSavingState(false, null);
                updateActionButtonsForState();
                tvFormStatusBanner.setText(
                        "Đối chiếu hoàn tất: công thức chưa được ghi trên máy chủ. Bạn có thể bấm lưu lại an toàn."
                );
                tvFormStatusBanner.setVisibility(View.VISIBLE);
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
                setSavingState(false, null);
                Toast.makeText(
                        AddEditRecipeActivity.this,
                        "Chưa đối chiếu được trạng thái (" + errorMessage + "). Giữ khóa để tránh lưu trùng.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private RecipeFormValidator.RecipeFormInput collectFormInput(String targetStatus) {
        RecipeFormValidator.RecipeFormInput input = new RecipeFormValidator.RecipeFormInput();
        input.recipeId = pendingRecipeId;
        input.expectedUpdatedAt = isNewRecipe ? null : expectedUpdatedAt;
        input.title = textOf(etRecipeName);
        input.description = textOf(etRecipeDescription);
        input.imageUrl = existingImageUrl;
        input.targetStatus = targetStatus;
        input.category = resolveSelectedCategoryCode();
        input.visibility = "draft".equals(targetStatus)
                ? "private"
                : (rbFormVisPublic.isChecked() ? "public" : "private");
        input.tips = textOf(etRecipeTip);
        input.timeIsEstimate = cbFormTimeEstimate.isChecked();
        input.isSoup = cbFormIsSoup.isChecked();

        try {
            input.prepMinutes = parseOptionalInteger(textOf(etRecipePrepTime), "Thời gian sơ chế");
            input.cookMinutes = parseOptionalInteger(textOf(etRecipeCookTime), "Thời gian nấu");
            input.servings = parseOptionalInteger(textOf(etRecipeServings), "Khẩu phần");
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show();
            return null;
        }

        ArrayList<String> meals = new ArrayList<>();
        if (chipFormMealBreakfast.isChecked()) {
            meals.add("sang");
        }
        if (chipFormMealLunch.isChecked()) {
            meals.add("trua");
        }
        if (chipFormMealDinner.isChecked()) {
            meals.add("toi");
        }
        input.mealTypes = meals;

        if (chipFormDishBroth.isChecked()) {
            input.dishType = "mon_nuoc";
        } else if (chipFormDishVegan.isChecked()) {
            input.dishType = "mon_chay";
        } else if (chipFormDishOther.isChecked()) {
            input.dishType = "khac";
        } else {
            input.dishType = "mon_man";
        }

        if (chipFormDiffHard.isChecked()) {
            input.difficulty = "kho";
        } else if (chipFormDiffMedium.isChecked()) {
            input.difficulty = "trung_binh";
        } else {
            input.difficulty = "de";
        }

        if (chipFormCostLow.isChecked()) {
            input.costLevel = "thap";
        } else if (chipFormCostHigh.isChecked()) {
            input.costLevel = "cao";
        } else {
            input.costLevel = "vua";
        }

        for (int i = 0; i < layoutIngredientsContainer.getChildCount(); i++) {
            View row = layoutIngredientsContainer.getChildAt(i);
            AutoCompleteTextView actvName = row.findViewById(R.id.actvRowIngName);
            EditText etQty = row.findViewById(R.id.etRowIngQty);
            EditText etNote = row.findViewById(R.id.etRowIngNote);
            CheckBox cbOptional = row.findViewById(R.id.cbRowIngOptional);

            String typedName = textOf(actvName);
            String qty = textOf(etQty);
            String note = textOf(etNote);
            boolean optional = cbOptional != null && cbOptional.isChecked();

            String matchedId = "";
            String matchedGroup = "khac";
            Ingredient exactMatch = ingredientByNormalizedName.get(typedName.toLowerCase(Locale.ROOT));
            if (exactMatch != null) {
                matchedId = exactMatch.getId();
                matchedGroup = exactMatch.getIngredientGroup();
            } else if (row.getTag() instanceof Ingredient) {
                Ingredient tagged = (Ingredient) row.getTag();
                if (tagged.getName() != null && tagged.getName().trim().equalsIgnoreCase(typedName)) {
                    matchedId = tagged.getId();
                    matchedGroup = tagged.getIngredientGroup();
                }
            }

            input.ingredients.add(new RecipeFormValidator.IngredientInput(
                    matchedId,
                    typedName,
                    matchedGroup,
                    qty,
                    note,
                    optional
            ));
        }

        for (int i = 0; i < layoutStepsContainer.getChildCount(); i++) {
            View row = layoutStepsContainer.getChildAt(i);
            EditText etTitle = row.findViewById(R.id.etRowStepTitle);
            EditText etInstruction = row.findViewById(R.id.etRowStepInstruction);
            input.steps.add(new RecipeFormValidator.StepInput(
                    textOf(etTitle),
                    textOf(etInstruction)
            ));
        }

        return input;
    }

    private Integer parseOptionalInteger(String raw, String fieldLabel) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldLabel + " phải là số nguyên hợp lệ.");
        }
    }

    private String textOf(EditText editText) {
        if (editText == null || editText.getText() == null) {
            return "";
        }
        return editText.getText().toString().trim();
    }

    private void setSavingState(boolean saving, String message) {
        isSaving = saving;
        updateActionButtonsForState();
        if (saving && message != null && !message.isEmpty()) {
            tvFormSavingStatus.setText(message);
            tvFormSavingStatus.setVisibility(View.VISIBLE);
        } else {
            tvFormSavingStatus.setVisibility(View.GONE);
        }
    }

    private void updateActionButtonsForState() {
        boolean canModify = !isSaving && !readOnlyRemovedRecipe;
        btnSaveDraft.setEnabled(canModify);
        btnSubmitPending.setEnabled(canModify);
        btnClearFormPhoto.setEnabled(canModify);
        btnAddIngredientRow.setEnabled(canModify && !ambiguousSavePending);
        btnAddStepRow.setEnabled(canModify && !ambiguousSavePending);
        if (ambiguousSavePending) {
            btnSaveDraft.setText("Đối chiếu máy chủ");
            btnSubmitPending.setText("Đối chiếu máy chủ");
        } else {
            btnSaveDraft.setText(R.string.form_cta_save_draft);
            btnSubmitPending.setText(R.string.form_cta_save_complete);
        }
    }

    private void selectCategoryChip(String categoryCode) {
        if (RecipeFilterHelper.CATEGORY_FAST_FOOD.equals(categoryCode)) {
            chipFormCatFastFood.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_SNACK.equals(categoryCode)) {
            chipFormCatSnack.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE.equals(categoryCode)) {
            chipFormCatNoodles.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_RICE.equals(categoryCode)) {
            chipFormCatRice.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_VEGAN.equals(categoryCode)) {
            chipFormCatVegan.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_NUTRITIOUS.equals(categoryCode)) {
            chipFormCatNutritious.setChecked(true);
        } else if (RecipeFilterHelper.CATEGORY_DESSERT.equals(categoryCode)) {
            chipFormCatDessert.setChecked(true);
        } else {
            chipFormCatMain.setChecked(true);
        }
    }

    private String resolveSelectedCategoryCode() {
        if (chipFormCatFastFood.isChecked()) {
            return RecipeFilterHelper.CATEGORY_FAST_FOOD;
        }
        if (chipFormCatSnack.isChecked()) {
            return RecipeFilterHelper.CATEGORY_SNACK;
        }
        if (chipFormCatNoodles.isChecked()) {
            return RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE;
        }
        if (chipFormCatRice.isChecked()) {
            return RecipeFilterHelper.CATEGORY_RICE;
        }
        if (chipFormCatVegan.isChecked()) {
            return RecipeFilterHelper.CATEGORY_VEGAN;
        }
        if (chipFormCatNutritious.isChecked()) {
            return RecipeFilterHelper.CATEGORY_NUTRITIOUS;
        }
        if (chipFormCatDessert.isChecked()) {
            return RecipeFilterHelper.CATEGORY_DESSERT;
        }
        return RecipeFilterHelper.CATEGORY_MAIN;
    }

    private void redirectToLogin(String authMessage) {
        Intent intent = new Intent(AddEditRecipeActivity.this, SplashActivity.class);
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
        if (ingredientDAO != null) {
            ingredientDAO.cancelRequests(REQUEST_TAG);
        }
        if (storageHelper != null) {
            storageHelper.cancelRequests(REQUEST_TAG);
        }
        super.onDestroy();
    }
}

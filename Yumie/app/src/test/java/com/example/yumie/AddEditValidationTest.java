package com.example.yumie;

import com.example.yumie.dao.RecipeDAO;
import com.example.yumie.network.StorageHelper;
import com.example.yumie.utils.RecipeFormValidator;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Kiểm thử đơn vị cho kiểm tra dữ liệu công thức cá nhân, RPC payload và quy tắc Storage ảnh.
 */
public class AddEditValidationTest {

    private RecipeFormValidator.RecipeFormInput buildValidPendingInput() {
        RecipeFormValidator.RecipeFormInput input = new RecipeFormValidator.RecipeFormInput();
        input.title = "Trứng chiên hành";
        input.prepMinutes = 5;
        input.cookMinutes = 10;
        input.servings = 2;
        input.difficulty = "de";
        input.dishType = "mon_man";
        input.mealTypes = new ArrayList<>(Collections.singletonList("sang"));
        input.costLevel = "thap";
        input.targetStatus = "pending";
        input.ingredients.add(new RecipeFormValidator.IngredientInput(
                "aaaaaaaa-0000-4000-8000-000000000001", "Trứng gà", "trung", "3 quả", "", false
        ));
        input.steps.add(new RecipeFormValidator.StepInput(
                "Đánh trứng", "Đập trứng ra tô và đánh đều tay cùng hành lá."
        ));
        return input;
    }

    @Test
    public void validate_pendingRequiresAtLeastOneIngredientAndStep() {
        RecipeFormValidator.RecipeFormInput missingIng = buildValidPendingInput();
        missingIng.ingredients.clear();
        assertFalse(RecipeFormValidator.validate(missingIng).valid);

        RecipeFormValidator.RecipeFormInput missingStep = buildValidPendingInput();
        missingStep.steps.clear();
        assertFalse(RecipeFormValidator.validate(missingStep).valid);

        // Bản nháp có thể lưu sớm khi chưa nhập nguyên liệu hoặc bước
        missingIng.targetStatus = "draft";
        assertTrue(RecipeFormValidator.validate(missingIng).valid);
    }

    @Test
    public void validate_enforcesSchemaV2BoundsAndStepMinLength() {
        RecipeFormValidator.RecipeFormInput badStep = buildValidPendingInput();
        badStep.steps.set(0, new RecipeFormValidator.StepInput("Ngắn", "Quá ngắn"));
        assertFalse(RecipeFormValidator.validate(badStep).valid);

        RecipeFormValidator.RecipeFormInput badPrep = buildValidPendingInput();
        badPrep.prepMinutes = 481;
        assertFalse(RecipeFormValidator.validate(badPrep).valid);

        RecipeFormValidator.RecipeFormInput badCook = buildValidPendingInput();
        badCook.cookMinutes = 1441;
        assertFalse(RecipeFormValidator.validate(badCook).valid);

        RecipeFormValidator.RecipeFormInput badServings = buildValidPendingInput();
        badServings.servings = 31;
        assertFalse(RecipeFormValidator.validate(badServings).valid);

        RecipeFormValidator.RecipeFormInput forbiddenPublished = buildValidPendingInput();
        forbiddenPublished.targetStatus = "published";
        assertFalse(RecipeFormValidator.validate(forbiddenPublished).valid);
    }

    @Test
    public void buildUserSaveRpcBody_neverIncludesGeneratedTotalMinutes() throws Exception {
        RecipeFormValidator.RecipeFormInput input = buildValidPendingInput();
        JSONObject rpcBody = RecipeDAO.buildUserSaveRpcBody(input);
        assertFalse(rpcBody.has("total_minutes"));
        assertFalse(rpcBody.has("p_total_minutes"));
        assertEquals("pending", rpcBody.getString("p_status"));
        assertEquals(1, rpcBody.getJSONArray("p_ingredients").length());
        assertEquals(1, rpcBody.getJSONArray("p_steps").length());
    }

    @Test
    public void storageHelper_validatesAllowedImageMimeExtensionSizeAndUserPath() {
        assertEquals("jpg", StorageHelper.mapMimeToExtension("image/jpeg"));
        assertEquals("png", StorageHelper.mapMimeToExtension("image/png"));
        assertEquals("webp", StorageHelper.mapMimeToExtension("image/webp"));
        assertEquals(null, StorageHelper.mapMimeToExtension("application/pdf"));

        assertTrue(StorageHelper.isAllowedImageSize(1024));
        assertTrue(StorageHelper.isAllowedImageSize(5L * 1024L * 1024L));
        assertFalse(StorageHelper.isAllowedImageSize(0));
        assertFalse(StorageHelper.isAllowedImageSize(5L * 1024L * 1024L + 1L));

        assertEquals(
                "users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg",
                StorageHelper.buildUserStoragePath(
                        "20000000-0000-4000-8000-000000000002",
                        "40000000-0000-4000-8000-000000000004",
                        "jpg"
                )
        );
    }
}

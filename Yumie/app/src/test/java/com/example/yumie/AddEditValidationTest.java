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

    private RecipeFormValidator.RecipeFormInput buildValidPublishedInput() {
        RecipeFormValidator.RecipeFormInput input = new RecipeFormValidator.RecipeFormInput();
        input.title = "Trứng chiên hành";
        input.prepMinutes = 5;
        input.cookMinutes = 10;
        input.servings = 2;
        input.difficulty = "de";
        input.dishType = "mon_man";
        input.category = "mon_chinh";
        input.visibility = "private";
        input.mealTypes = new ArrayList<>(Collections.singletonList("sang"));
        input.costLevel = "thap";
        input.targetStatus = "published";
        input.ingredients.add(new RecipeFormValidator.IngredientInput(
                "aaaaaaaa-0000-4000-8000-000000000001", "Trứng gà", "trung", "3 quả", "", false
        ));
        input.steps.add(new RecipeFormValidator.StepInput(
                "Đánh trứng", "Đập trứng ra tô và đánh đều tay cùng hành lá."
        ));
        return input;
    }

    @Test
    public void validate_publishedRequiresAtLeastOneIngredientAndStep() {
        RecipeFormValidator.RecipeFormInput missingIng = buildValidPublishedInput();
        missingIng.ingredients.clear();
        assertFalse(RecipeFormValidator.validate(missingIng).valid);

        RecipeFormValidator.RecipeFormInput missingStep = buildValidPublishedInput();
        missingStep.steps.clear();
        assertFalse(RecipeFormValidator.validate(missingStep).valid);

        // Bản nháp có thể lưu sớm khi chưa nhập nguyên liệu hoặc bước
        missingIng.targetStatus = "draft";
        assertTrue(RecipeFormValidator.validate(missingIng).valid);
    }

    @Test
    public void validate_enforcesSchemaV2BoundsAndStepMinLength() {
        RecipeFormValidator.RecipeFormInput badStep = buildValidPublishedInput();
        badStep.steps.set(0, new RecipeFormValidator.StepInput("Ngắn", "Quá ngắn"));
        assertFalse(RecipeFormValidator.validate(badStep).valid);

        RecipeFormValidator.RecipeFormInput badPrep = buildValidPublishedInput();
        badPrep.prepMinutes = 481;
        assertFalse(RecipeFormValidator.validate(badPrep).valid);

        RecipeFormValidator.RecipeFormInput badCook = buildValidPublishedInput();
        badCook.cookMinutes = 1441;
        assertFalse(RecipeFormValidator.validate(badCook).valid);

        RecipeFormValidator.RecipeFormInput badServings = buildValidPublishedInput();
        badServings.servings = 31;
        assertFalse(RecipeFormValidator.validate(badServings).valid);

        RecipeFormValidator.RecipeFormInput validPublishedPublic = buildValidPublishedInput();
        validPublishedPublic.targetStatus = "published";
        validPublishedPublic.visibility = "public";
        assertTrue(RecipeFormValidator.validate(validPublishedPublic).valid);

        RecipeFormValidator.RecipeFormInput badStatus = buildValidPublishedInput();
        badStatus.targetStatus = "removed";
        assertFalse(RecipeFormValidator.validate(badStatus).valid);

        RecipeFormValidator.RecipeFormInput badCategory = buildValidPublishedInput();
        badCategory.category = "khong_ton_tai";
        assertFalse(RecipeFormValidator.validate(badCategory).valid);
    }

    @Test
    public void buildUserSaveRpcBody_neverIncludesGeneratedTotalMinutes() throws Exception {
        RecipeFormValidator.RecipeFormInput input = buildValidPublishedInput();
        JSONObject rpcBody = RecipeDAO.buildUserSaveRpcBody(input);
        assertFalse(rpcBody.has("total_minutes"));
        assertFalse(rpcBody.has("p_total_minutes"));
        assertEquals("published", rpcBody.getString("p_status"));
        assertEquals("private", rpcBody.getString("p_visibility"));
        assertEquals("mon_chinh", rpcBody.getString("p_category"));
        assertEquals(1, rpcBody.getJSONArray("p_ingredients").length());
        assertEquals(1, rpcBody.getJSONArray("p_steps").length());

        // Bản nháp luôn ép p_visibility = private kể cả khi visibility ban đầu là public
        input.targetStatus = "draft";
        input.visibility = "public";
        JSONObject draftBody = RecipeDAO.buildUserSaveRpcBody(input);
        assertEquals("draft", draftBody.getString("p_status"));
        assertEquals("private", draftBody.getString("p_visibility"));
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

package com.example.yumie.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Helper kiểm tra hợp lệ dữ liệu biểu mẫu công thức theo ràng buộc CHECK của Yumie Schema V2.
 * Không ghi đè cột generated total_minutes.
 */
public final class RecipeFormValidator {

    public static final int MAX_PREP_MINUTES = 480;
    public static final int MAX_COOK_MINUTES = 1440;
    public static final int MIN_SERVINGS = 1;
    public static final int MAX_SERVINGS = 30;
    public static final int MIN_STEP_INSTRUCTION_LEN = 10;

    private static final Set<String> VALID_DIFFICULTIES = new HashSet<>(
            Arrays.asList("de", "trung_binh", "kho")
    );
    private static final Set<String> VALID_MEAL_TYPES = new HashSet<>(
            Arrays.asList("sang", "trua", "toi")
    );
    private static final Set<String> VALID_DISH_TYPES = new HashSet<>(
            Arrays.asList("mon_man", "mon_nuoc", "mon_chay", "khac")
    );
    private static final Set<String> VALID_COST_LEVELS = new HashSet<>(
            Arrays.asList("thap", "vua", "cao")
    );
    private static final Set<String> VALID_CATEGORIES = new HashSet<>(
            RecipeFilterHelper.ASSIGNABLE_CATEGORIES
    );

    public static class IngredientInput {
        public final String ingredientId;
        public final String ingredientName;
        public final String ingredientGroup;
        public final String quantityText;
        public final String note;
        public final boolean optional;

        public IngredientInput(
                String ingredientId,
                String ingredientName,
                String ingredientGroup,
                String quantityText,
                String note,
                boolean optional
        ) {
            this.ingredientId = ingredientId != null ? ingredientId.trim() : "";
            this.ingredientName = ingredientName != null ? ingredientName.trim() : "";
            this.ingredientGroup = (ingredientGroup != null && !ingredientGroup.trim().isEmpty())
                    ? ingredientGroup.trim()
                    : "khac";
            this.quantityText = quantityText != null ? quantityText.trim() : "";
            this.note = note != null ? note.trim() : "";
            this.optional = optional;
        }

        public boolean isCompletelyEmpty() {
            return ingredientId.isEmpty()
                    && ingredientName.isEmpty()
                    && quantityText.isEmpty()
                    && note.isEmpty();
        }
    }

    public static class StepInput {
        public final String title;
        public final String instruction;

        public StepInput(String title, String instruction) {
            this.title = title != null ? title.trim() : "";
            this.instruction = instruction != null ? instruction.trim() : "";
        }

        public boolean isCompletelyEmpty() {
            return title.isEmpty() && instruction.isEmpty();
        }
    }

    public static class RecipeFormInput {
        public String recipeId;
        public String expectedUpdatedAt;
        public String title;
        public String description;
        public String imageUrl;
        public Integer prepMinutes;
        public Integer cookMinutes;
        public Integer servings;
        public String difficulty;
        public ArrayList<String> mealTypes = new ArrayList<>();
        public String dishType;
        public String category = RecipeFilterHelper.CATEGORY_MAIN;
        public boolean isSoup;
        public String costLevel;
        public String tips;
        public boolean timeIsEstimate;
        public String targetStatus = "published";
        public String visibility = "private";
        public ArrayList<IngredientInput> ingredients = new ArrayList<>();
        public ArrayList<StepInput> steps = new ArrayList<>();
    }

    public static class ValidationResult {
        public final boolean valid;
        public final String errorMessage;

        public ValidationResult(boolean valid, String errorMessage) {
            this.valid = valid;
            this.errorMessage = errorMessage;
        }
    }

    private RecipeFormValidator() {
    }

    public static ValidationResult validate(RecipeFormInput input) {
        if (input == null) {
            return new ValidationResult(false, "Dữ liệu công thức không hợp lệ.");
        }

        String title = input.title != null ? input.title.trim() : "";
        if (title.length() < 2) {
            return new ValidationResult(false, "Tên món ăn cần có ít nhất 2 ký tự.");
        }

        String status = input.targetStatus != null ? input.targetStatus.trim() : "published";
        if ("pending".equals(status)) {
            status = "published";
        }
        if (!"draft".equals(status) && !"published".equals(status)) {
            return new ValidationResult(false, "Trạng thái lưu chỉ hỗ trợ Lưu công thức hoặc Lưu nháp.");
        }

        String visibility = input.visibility != null ? input.visibility.trim() : "private";
        if ("draft".equals(status)) {
            visibility = "private";
        }
        if (!"private".equals(visibility) && !"public".equals(visibility)) {
            return new ValidationResult(false, "Chế độ hiển thị phải là Riêng tư hoặc Công khai.");
        }

        String category = (input.category != null && !input.category.trim().isEmpty())
                ? input.category.trim()
                : RecipeFilterHelper.CATEGORY_MAIN;
        if (!VALID_CATEGORIES.contains(category)) {
            return new ValidationResult(false, "Danh mục món ăn không hợp lệ.");
        }

        if (input.prepMinutes != null && (input.prepMinutes < 0 || input.prepMinutes > MAX_PREP_MINUTES)) {
            return new ValidationResult(false, "Thời gian sơ chế phải từ 0 đến 480 phút.");
        }

        if (input.cookMinutes != null && (input.cookMinutes < 0 || input.cookMinutes > MAX_COOK_MINUTES)) {
            return new ValidationResult(false, "Thời gian nấu phải từ 0 đến 1440 phút.");
        }

        if (input.servings != null && (input.servings < MIN_SERVINGS || input.servings > MAX_SERVINGS)) {
            return new ValidationResult(false, "Khẩu phần phải từ 1 đến 30 người.");
        }

        if (input.difficulty != null && !input.difficulty.trim().isEmpty()
                && !VALID_DIFFICULTIES.contains(input.difficulty.trim())) {
            return new ValidationResult(false, "Độ khó không hợp lệ.");
        }

        if (input.dishType == null || !VALID_DISH_TYPES.contains(input.dishType.trim())) {
            return new ValidationResult(false, "Loại món ăn không hợp lệ.");
        }

        if (input.mealTypes == null || input.mealTypes.isEmpty()) {
            return new ValidationResult(false, "Vui lòng chọn ít nhất một bữa ăn phù hợp.");
        }
        for (int i = 0; i < input.mealTypes.size(); i++) {
            if (!VALID_MEAL_TYPES.contains(input.mealTypes.get(i))) {
                return new ValidationResult(false, "Giá trị bữa ăn không hợp lệ.");
            }
        }

        if (input.costLevel != null && !input.costLevel.trim().isEmpty()
                && !VALID_COST_LEVELS.contains(input.costLevel.trim())) {
            return new ValidationResult(false, "Mức chi phí không hợp lệ.");
        }

        List<IngredientInput> activeIngredients = filterActiveIngredients(input.ingredients);
        for (int i = 0; i < activeIngredients.size(); i++) {
            IngredientInput ing = activeIngredients.get(i);
            if (ing.ingredientId.isEmpty() && ing.ingredientName.isEmpty()) {
                return new ValidationResult(false, "Vui lòng nhập tên nguyên liệu thứ " + (i + 1) + ".");
            }
            if (ing.quantityText.isEmpty()) {
                return new ValidationResult(false, "Vui lòng nhập định lượng cho nguyên liệu thứ " + (i + 1) + ".");
            }
        }

        List<StepInput> activeSteps = filterActiveSteps(input.steps);
        for (int i = 0; i < activeSteps.size(); i++) {
            StepInput step = activeSteps.get(i);
            if (step.instruction.length() < MIN_STEP_INSTRUCTION_LEN) {
                return new ValidationResult(
                        false,
                        "Hướng dẫn bước " + (i + 1) + " cần tối thiểu " + MIN_STEP_INSTRUCTION_LEN + " ký tự."
                );
            }
        }

        if ("published".equals(status)) {
            if (activeIngredients.isEmpty()) {
                return new ValidationResult(false, "Công thức hoàn chỉnh phải có ít nhất 1 nguyên liệu.");
            }
            if (activeSteps.isEmpty()) {
                return new ValidationResult(false, "Công thức hoàn chỉnh phải có ít nhất 1 bước chế biến.");
            }
        }

        return new ValidationResult(true, null);
    }

    public static ArrayList<IngredientInput> filterActiveIngredients(List<IngredientInput> raw) {
        ArrayList<IngredientInput> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        for (int i = 0; i < raw.size(); i++) {
            IngredientInput item = raw.get(i);
            if (item != null && !item.isCompletelyEmpty()) {
                result.add(item);
            }
        }
        return result;
    }

    public static ArrayList<StepInput> filterActiveSteps(List<StepInput> raw) {
        ArrayList<StepInput> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        for (int i = 0; i < raw.size(); i++) {
            StepInput item = raw.get(i);
            if (item != null && !item.isCompletelyEmpty()) {
                result.add(item);
            }
        }
        return result;
    }
}

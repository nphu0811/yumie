package com.example.yumie.models;

/**
 * Model dòng nguyên liệu thuộc một công thức tương ứng bảng public.recipe_ingredients.
 */
public class RecipeIngredient {

    private String id;
    private String recipeId;
    private String ingredientId;
    private String quantityText;
    private String note;
    private boolean optional;
    private int position;
    private Ingredient ingredient;

    public RecipeIngredient() {
    }

    public RecipeIngredient(
            String id,
            String recipeId,
            String ingredientId,
            String quantityText,
            String note,
            boolean optional,
            int position,
            Ingredient ingredient
    ) {
        this.id = id;
        this.recipeId = recipeId;
        this.ingredientId = ingredientId;
        this.quantityText = quantityText;
        this.note = note;
        this.optional = optional;
        this.position = position;
        this.ingredient = ingredient;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getRecipeId() {
        return recipeId;
    }

    public void setRecipeId(String recipeId) {
        this.recipeId = recipeId;
    }

    public String getIngredientId() {
        return ingredientId;
    }

    public void setIngredientId(String ingredientId) {
        this.ingredientId = ingredientId;
    }

    public String getQuantityText() {
        return quantityText;
    }

    public void setQuantityText(String quantityText) {
        this.quantityText = quantityText;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public boolean isOptional() {
        return optional;
    }

    public void setOptional(boolean optional) {
        this.optional = optional;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public void setIngredient(Ingredient ingredient) {
        this.ingredient = ingredient;
    }
}

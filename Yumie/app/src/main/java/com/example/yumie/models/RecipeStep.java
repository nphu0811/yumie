package com.example.yumie.models;

/**
 * Model bước chế biến tương ứng bảng public.recipe_steps trên Supabase.
 */
public class RecipeStep {

    private String id;
    private String recipeId;
    private int stepNumber;
    private String title;
    private String instruction;

    public RecipeStep() {
    }

    public RecipeStep(String id, String recipeId, int stepNumber, String title, String instruction) {
        this.id = id;
        this.recipeId = recipeId;
        this.stepNumber = stepNumber;
        this.title = title;
        this.instruction = instruction;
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

    public int getStepNumber() {
        return stepNumber;
    }

    public void setStepNumber(int stepNumber) {
        this.stepNumber = stepNumber;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getInstruction() {
        return instruction;
    }

    public void setInstruction(String instruction) {
        this.instruction = instruction;
    }
}

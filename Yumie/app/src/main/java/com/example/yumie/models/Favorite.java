package com.example.yumie.models;

/**
 * Model ánh xạ bảng public.favorites trong Yumie Schema V2.
 */
public class Favorite {

    private String userId;
    private String recipeId;
    private String createdAt;
    private Recipe recipe;

    public Favorite() {
    }

    public Favorite(String userId, String recipeId, String createdAt, Recipe recipe) {
        this.userId = userId;
        this.recipeId = recipeId;
        this.createdAt = createdAt;
        this.recipe = recipe;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getRecipeId() {
        return recipeId;
    }

    public void setRecipeId(String recipeId) {
        this.recipeId = recipeId;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public void setRecipe(Recipe recipe) {
        this.recipe = recipe;
    }
}

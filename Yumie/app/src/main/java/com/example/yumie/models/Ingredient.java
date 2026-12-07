package com.example.yumie.models;

/**
 * Model nguyên liệu chuẩn hóa tương ứng bảng public.ingredients trên Supabase.
 */
public class Ingredient {

    private String id;
    private String name;
    private String ingredientGroup;
    private String createdBy;

    public Ingredient() {
    }

    public Ingredient(String id, String name, String ingredientGroup, String createdBy) {
        this.id = id;
        this.name = name;
        this.ingredientGroup = ingredientGroup;
        this.createdBy = createdBy;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIngredientGroup() {
        return ingredientGroup;
    }

    public void setIngredientGroup(String ingredientGroup) {
        this.ingredientGroup = ingredientGroup;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}

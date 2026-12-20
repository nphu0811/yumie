package com.example.yumie.models;

import java.util.ArrayList;

/**
 * Model công thức nấu ăn tương ứng bảng public.recipes (Schema V2) trên Supabase.
 * Dùng kiểu Integer cho các cột thời gian và khẩu phần có thể NULL.
 */
public class Recipe {

    private String id;
    private String ownerId;
    private String title;
    private String description;
    private String imageUrl;
    private Integer prepMinutes;
    private Integer cookMinutes;
    private Integer totalMinutes;
    private Integer servings;
    private String difficulty;
    private ArrayList<String> mealTypes = new ArrayList<>();
    private String dishType;
    private boolean soup;
    private String costLevel;
    private String tips;
    private boolean timeIsEstimate;
    private String sourceType;
    private String status;
    private String category;
    private String visibility;
    private String publishedAt;
    private String moderationNote;
    private String removedAt;
    private String authorDisplayName;
    private String authorAvatarUrl;
    private String sourceUrl;
    private String sourceAuthor;
    private String sourceLicense;
    private String sourceChanges;
    private String imageSourceUrl;
    private String imageAuthor;
    private String imageLicense;
    private String createdAt;
    private String updatedAt;
    private int favoriteCount = 0;
    private ArrayList<RecipeIngredient> ingredients = new ArrayList<>();
    private ArrayList<RecipeStep> steps = new ArrayList<>();

    public Recipe() {
    }

    public Recipe(
            String id,
            String ownerId,
            String title,
            String description,
            String imageUrl,
            Integer prepMinutes,
            Integer cookMinutes,
            Integer totalMinutes,
            Integer servings,
            String difficulty,
            ArrayList<String> mealTypes,
            String dishType,
            boolean soup,
            String costLevel,
            String tips,
            boolean timeIsEstimate,
            String sourceType,
            String status,
            String sourceUrl,
            String sourceAuthor,
            String sourceLicense,
            String sourceChanges,
            String imageSourceUrl,
            String imageAuthor,
            String imageLicense,
            String createdAt,
            String updatedAt
    ) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.description = description;
        this.imageUrl = imageUrl;
        this.prepMinutes = prepMinutes;
        this.cookMinutes = cookMinutes;
        this.totalMinutes = totalMinutes;
        this.servings = servings;
        this.difficulty = difficulty;
        if (mealTypes != null) {
            this.mealTypes = new ArrayList<>(mealTypes);
        }
        this.dishType = dishType;
        this.soup = soup;
        this.costLevel = costLevel;
        this.tips = tips;
        this.timeIsEstimate = timeIsEstimate;
        this.sourceType = sourceType;
        this.status = status;
        this.sourceUrl = sourceUrl;
        this.sourceAuthor = sourceAuthor;
        this.sourceLicense = sourceLicense;
        this.sourceChanges = sourceChanges;
        this.imageSourceUrl = imageSourceUrl;
        this.imageAuthor = imageAuthor;
        this.imageLicense = imageLicense;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public Integer getPrepMinutes() {
        return prepMinutes;
    }

    public void setPrepMinutes(Integer prepMinutes) {
        this.prepMinutes = prepMinutes;
    }

    public Integer getCookMinutes() {
        return cookMinutes;
    }

    public void setCookMinutes(Integer cookMinutes) {
        this.cookMinutes = cookMinutes;
    }

    public Integer getTotalMinutes() {
        return totalMinutes;
    }

    public void setTotalMinutes(Integer totalMinutes) {
        this.totalMinutes = totalMinutes;
    }

    public Integer getServings() {
        return servings;
    }

    public void setServings(Integer servings) {
        this.servings = servings;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public ArrayList<String> getMealTypes() {
        return mealTypes;
    }

    public void setMealTypes(ArrayList<String> mealTypes) {
        if (mealTypes != null) {
            this.mealTypes = new ArrayList<>(mealTypes);
        } else {
            this.mealTypes = new ArrayList<>();
        }
    }

    public String getDishType() {
        return dishType;
    }

    public void setDishType(String dishType) {
        this.dishType = dishType;
    }

    public boolean isSoup() {
        return soup;
    }

    public void setSoup(boolean soup) {
        this.soup = soup;
    }

    public String getCostLevel() {
        return costLevel;
    }

    public void setCostLevel(String costLevel) {
        this.costLevel = costLevel;
    }

    public String getTips() {
        return tips;
    }

    public void setTips(String tips) {
        this.tips = tips;
    }

    public boolean isTimeIsEstimate() {
        return timeIsEstimate;
    }

    public void setTimeIsEstimate(boolean timeIsEstimate) {
        this.timeIsEstimate = timeIsEstimate;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getVisibility() {
        return visibility;
    }

    public void setVisibility(String visibility) {
        this.visibility = visibility;
    }

    public String getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(String publishedAt) {
        this.publishedAt = publishedAt;
    }

    public String getModerationNote() {
        return moderationNote;
    }

    public void setModerationNote(String moderationNote) {
        this.moderationNote = moderationNote;
    }

    public String getRemovedAt() {
        return removedAt;
    }

    public void setRemovedAt(String removedAt) {
        this.removedAt = removedAt;
    }

    public String getAuthorDisplayName() {
        return authorDisplayName;
    }

    public void setAuthorDisplayName(String authorDisplayName) {
        this.authorDisplayName = authorDisplayName;
    }

    public String getAuthorAvatarUrl() {
        return authorAvatarUrl;
    }

    public void setAuthorAvatarUrl(String authorAvatarUrl) {
        this.authorAvatarUrl = authorAvatarUrl;
    }

    public boolean isPublicPublished() {
        if (!"published".equals(status)) {
            return false;
        }
        if (visibility != null && !visibility.trim().isEmpty()) {
            return "public".equals(visibility.trim());
        }
        // Tương thích ngược tạm thời khi DB live chưa chạy migration 010
        return "wiki".equals(sourceType);
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
    }

    public String getSourceAuthor() {
        return sourceAuthor;
    }

    public void setSourceAuthor(String sourceAuthor) {
        this.sourceAuthor = sourceAuthor;
    }

    public String getSourceLicense() {
        return sourceLicense;
    }

    public void setSourceLicense(String sourceLicense) {
        this.sourceLicense = sourceLicense;
    }

    public String getSourceChanges() {
        return sourceChanges;
    }

    public void setSourceChanges(String sourceChanges) {
        this.sourceChanges = sourceChanges;
    }

    public String getImageSourceUrl() {
        return imageSourceUrl;
    }

    public void setImageSourceUrl(String imageSourceUrl) {
        this.imageSourceUrl = imageSourceUrl;
    }

    public String getImageAuthor() {
        return imageAuthor;
    }

    public void setImageAuthor(String imageAuthor) {
        this.imageAuthor = imageAuthor;
    }

    public String getImageLicense() {
        return imageLicense;
    }

    public void setImageLicense(String imageLicense) {
        this.imageLicense = imageLicense;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public int getFavoriteCount() {
        return favoriteCount;
    }

    public void setFavoriteCount(int favoriteCount) {
        this.favoriteCount = Math.max(0, favoriteCount);
    }

    public ArrayList<RecipeIngredient> getIngredients() {
        return ingredients;
    }

    public void setIngredients(ArrayList<RecipeIngredient> ingredients) {
        if (ingredients != null) {
            this.ingredients = new ArrayList<>(ingredients);
        } else {
            this.ingredients = new ArrayList<>();
        }
    }

    public ArrayList<RecipeStep> getSteps() {
        return steps;
    }

    public void setSteps(ArrayList<RecipeStep> steps) {
        if (steps != null) {
            this.steps = new ArrayList<>(steps);
        } else {
            this.steps = new ArrayList<>();
        }
    }
}

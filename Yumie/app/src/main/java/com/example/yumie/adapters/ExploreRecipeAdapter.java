package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Adapter hiển thị danh sách công thức dạng lưới 2 cột trong màn hình Explore.
 */
public class ExploreRecipeAdapter extends RecyclerView.Adapter<ExploreRecipeAdapter.ViewHolder> {

    public interface OnRecipeClickListener {
        void onRecipeClick(Recipe recipe);
    }

    public interface OnFavoriteClickListener {
        void onFavoriteClick(Recipe recipe);
    }

    private final ArrayList<Recipe> recipeList;
    private final Set<String> favoriteRecipeIds = new HashSet<>();
    private final OnRecipeClickListener recipeClickListener;
    private final OnFavoriteClickListener favoriteClickListener;

    public ExploreRecipeAdapter(
            ArrayList<Recipe> recipeList,
            OnRecipeClickListener recipeClickListener,
            OnFavoriteClickListener favoriteClickListener
    ) {
        this.recipeList = recipeList != null ? recipeList : new ArrayList<>();
        this.recipeClickListener = recipeClickListener;
        this.favoriteClickListener = favoriteClickListener;
    }

    public void updateData(ArrayList<Recipe> newRecipes) {
        recipeList.clear();
        if (newRecipes != null) {
            recipeList.addAll(newRecipes);
        }
        notifyDataSetChanged();
    }

    public void setFavoriteRecipeIds(Set<String> favoriteIds) {
        favoriteRecipeIds.clear();
        if (favoriteIds != null) {
            favoriteRecipeIds.addAll(favoriteIds);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_explore_recipe, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recipe recipe = recipeList.get(position);
        Context context = holder.itemView.getContext();

        holder.tvTitle.setText(recipe.getTitle());
        holder.tvTime.setText(RecipeDisplayHelper.formatTotalTime(
                recipe.getTotalMinutes(), recipe.isTimeIsEstimate()
        ));

        String difficulty = recipe.getDifficulty();
        holder.tvDifficulty.setText(RecipeDisplayHelper.getDifficultyLabel(difficulty));
        if ("de".equals(difficulty)) {
            holder.tvDifficulty.setBackgroundResource(R.drawable.bg_badge_green);
            holder.tvDifficulty.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_fresh_green_text)
            );
        } else {
            holder.tvDifficulty.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvDifficulty.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_primary_text_accent)
            );
        }

        holder.tvDishType.setText(
                RecipeDisplayHelper.getDishTypeLabel(recipe.getDishType(), recipe.isSoup())
        );

        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);

        boolean isFavorited = recipe.getId() != null && favoriteRecipeIds.contains(recipe.getId());
        if (isFavorited) {
            holder.ivFavorite.setImageResource(R.drawable.ic_heart_filled);
            holder.ivFavorite.setImageTintList(null);
            holder.btnFavorite.setContentDescription(context.getString(R.string.action_unfavorite));
        } else {
            holder.ivFavorite.setImageResource(R.drawable.ic_heart_outline);
            holder.ivFavorite.setImageTintList(
                    ContextCompat.getColorStateList(context, R.color.yumie_text_primary)
            );
            holder.btnFavorite.setContentDescription(context.getString(R.string.action_favorite));
        }

        holder.itemView.setOnClickListener(v -> {
            if (recipeClickListener != null) {
                recipeClickListener.onRecipeClick(recipe);
            }
        });

        holder.btnFavorite.setOnClickListener(v -> {
            if (favoriteClickListener != null) {
                favoriteClickListener.onFavoriteClick(recipe);
            }
        });
    }

    @Override
    public int getItemCount() {
        return recipeList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final TextView tvTime;
        final View btnFavorite;
        final ImageView ivFavorite;
        final TextView tvTitle;
        final TextView tvDifficulty;
        final TextView tvDishType;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivItemExploreImage);
            tvTime = itemView.findViewById(R.id.tvItemExploreTime);
            btnFavorite = itemView.findViewById(R.id.btnItemExploreFavorite);
            ivFavorite = itemView.findViewById(R.id.ivItemExploreFavorite);
            tvTitle = itemView.findViewById(R.id.tvItemExploreTitle);
            tvDifficulty = itemView.findViewById(R.id.tvItemExploreDifficulty);
            tvDishType = itemView.findViewById(R.id.tvItemExploreDishType);
        }
    }
}

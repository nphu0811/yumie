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
 * Adapter hiển thị danh sách món ăn dạng thẻ dọc trên Trang chủ.
 */
public class HomeQuickAdapter extends RecyclerView.Adapter<HomeQuickAdapter.ViewHolder> {

    public interface OnRecipeClickListener {
        void onRecipeClick(Recipe recipe);
    }

    public interface OnFavoriteClickListener {
        void onFavoriteClick(Recipe recipe);
    }

    private final ArrayList<Recipe> recipeList;
    private final Set<String> favoriteRecipeIds = new HashSet<>();
    private final OnRecipeClickListener listener;
    private final OnFavoriteClickListener favoriteListener;

    public HomeQuickAdapter(ArrayList<Recipe> recipeList, OnRecipeClickListener listener) {
        this(recipeList, listener, null);
    }

    public HomeQuickAdapter(
            ArrayList<Recipe> recipeList,
            OnRecipeClickListener listener,
            OnFavoriteClickListener favoriteListener
    ) {
        this.recipeList = recipeList != null ? recipeList : new ArrayList<>();
        this.listener = listener;
        this.favoriteListener = favoriteListener;
    }

    public void setFavoriteRecipeIds(Set<String> ids) {
        favoriteRecipeIds.clear();
        if (ids != null) {
            favoriteRecipeIds.addAll(ids);
        }
        notifyDataSetChanged();
    }

    public void updateData(ArrayList<Recipe> newRecipes) {
        recipeList.clear();
        if (newRecipes != null) {
            recipeList.addAll(newRecipes);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recipe_quick, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recipe recipe = recipeList.get(position);
        Context context = holder.itemView.getContext();

        holder.tvTitle.setText(recipe.getTitle());

        String description = recipe.getDescription();
        if (description != null && !description.trim().isEmpty()) {
            holder.tvDescription.setText(description);
            holder.tvDescription.setVisibility(View.VISIBLE);
        } else {
            holder.tvDescription.setVisibility(View.GONE);
        }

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
                    ContextCompat.getColorStateList(context, R.color.yumie_text_secondary)
            );
            holder.btnFavorite.setContentDescription(context.getString(R.string.action_favorite));
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRecipeClick(recipe);
            }
        });

        holder.btnFavorite.setOnClickListener(v -> {
            if (favoriteListener != null) {
                favoriteListener.onFavoriteClick(recipe);
            }
        });
    }

    @Override
    public int getItemCount() {
        return recipeList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final View btnFavorite;
        final ImageView ivFavorite;
        final TextView tvTitle;
        final TextView tvDescription;
        final TextView tvTime;
        final TextView tvDifficulty;
        final TextView tvDishType;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivItemQuickImage);
            btnFavorite = itemView.findViewById(R.id.btnItemQuickFavorite);
            ivFavorite = itemView.findViewById(R.id.ivItemQuickFavorite);
            tvTitle = itemView.findViewById(R.id.tvItemQuickTitle);
            tvDescription = itemView.findViewById(R.id.tvItemQuickDescription);
            tvTime = itemView.findViewById(R.id.tvItemQuickTime);
            tvDifficulty = itemView.findViewById(R.id.tvItemQuickDifficulty);
            tvDishType = itemView.findViewById(R.id.tvItemQuickDishType);
        }
    }
}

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
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;

import java.util.ArrayList;

/**
 * Adapter hiển thị danh sách món ăn yêu thích thật từ public.favorites.
 */
public class FavoritesAdapter extends RecyclerView.Adapter<FavoritesAdapter.ViewHolder> {

    public interface OnFavoriteItemClickListener {
        void onRecipeClick(Recipe recipe);
    }

    public interface OnRemoveFavoriteListener {
        void onRemoveFavoriteClick(Favorite favorite);
    }

    private final ArrayList<Favorite> favoriteList;
    private final OnFavoriteItemClickListener recipeClickListener;
    private final OnRemoveFavoriteListener removeFavoriteListener;

    public FavoritesAdapter(
            ArrayList<Favorite> favoriteList,
            OnFavoriteItemClickListener recipeClickListener,
            OnRemoveFavoriteListener removeFavoriteListener
    ) {
        this.favoriteList = favoriteList != null ? favoriteList : new ArrayList<>();
        this.recipeClickListener = recipeClickListener;
        this.removeFavoriteListener = removeFavoriteListener;
    }

    public void updateData(ArrayList<Favorite> newFavorites) {
        favoriteList.clear();
        if (newFavorites != null) {
            favoriteList.addAll(newFavorites);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_favorite_recipe, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Favorite favorite = favoriteList.get(position);
        Recipe recipe = favorite.getRecipe();
        if (recipe == null) {
            return;
        }
        Context context = holder.itemView.getContext();

        holder.tvCategory.setText(
                RecipeDisplayHelper.getDishTypeLabel(recipe.getDishType(), recipe.isSoup())
        );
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

        holder.ivImage.setContentDescription(recipe.getTitle());
        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);
        RecipeDisplayHelper.bindFavoriteHeartWithCount(
                context,
                holder.btnRemove,
                holder.ivHeart,
                holder.tvHeartCount,
                true,
                recipe,
                false
        );

        holder.itemView.setOnClickListener(v -> {
            if (recipeClickListener != null) {
                recipeClickListener.onRecipeClick(recipe);
            }
        });

        holder.btnRemove.setOnClickListener(v -> {
            if (removeFavoriteListener != null) {
                removeFavoriteListener.onRemoveFavoriteClick(favorite);
            }
        });
    }

    @Override
    public int getItemCount() {
        return favoriteList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final TextView tvCategory;
        final TextView tvTitle;
        final TextView tvTime;
        final TextView tvDifficulty;
        final View btnRemove;
        final ImageView ivHeart;
        final TextView tvHeartCount;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivItemFavImage);
            tvCategory = itemView.findViewById(R.id.tvItemFavCategory);
            tvTitle = itemView.findViewById(R.id.tvItemFavTitle);
            tvTime = itemView.findViewById(R.id.tvItemFavTime);
            tvDifficulty = itemView.findViewById(R.id.tvItemFavDifficulty);
            btnRemove = itemView.findViewById(R.id.btnItemFavRemove);
            ivHeart = itemView.findViewById(R.id.ivItemFavHeart);
            tvHeartCount = itemView.findViewById(R.id.tvItemFavHeartCount);
        }
    }
}

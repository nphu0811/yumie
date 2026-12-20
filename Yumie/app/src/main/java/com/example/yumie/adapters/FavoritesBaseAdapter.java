package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.example.yumie.R;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.List;

/**
 * BaseAdapter chuẩn cho ListView của FavoritesActivity, tái sử dụng convertView + ViewHolder.
 */
public class FavoritesBaseAdapter extends BaseAdapter {

    public interface OnFavoriteClickListener {
        void onRecipeClick(Recipe recipe);

        void onRemoveClick(Favorite favorite);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<Favorite> favorites = new ArrayList<>();
    private final OnFavoriteClickListener listener;

    public FavoritesBaseAdapter(Context context, List<Favorite> initialData, OnFavoriteClickListener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
        if (initialData != null) {
            this.favorites.addAll(initialData);
        }
    }

    public void updateData(List<Favorite> newList) {
        favorites.clear();
        if (newList != null) {
            favorites.addAll(newList);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return favorites.size();
    }

    @Override
    public Favorite getItem(int position) {
        return favorites.get(position);
    }

    @Override
    public long getItemId(int position) {
        Favorite fav = favorites.get(position);
        return fav != null && fav.getRecipeId() != null ? fav.getRecipeId().hashCode() : position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_favorite_recipe, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final Favorite favorite = favorites.get(position);
        final Recipe recipe = favorite != null ? favorite.getRecipe() : null;
        if (recipe == null) {
            return convertView;
        }

        holder.tvTitle.setText(recipe.getTitle());
        holder.tvCategory.setText(
                recipe.getCategory() != null
                        ? RecipeDisplayHelper.getCategoryLabel(recipe.getCategory())
                        : RecipeDisplayHelper.getDishTypeLabel(recipe.getDishType(), recipe.isSoup())
        );
        holder.tvTime.setText(RecipeDisplayHelper.formatTotalTime(recipe.getTotalMinutes(), recipe.isTimeIsEstimate()));

        String diffLabel = RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty());
        if ("Chưa rõ".equals(diffLabel)) {
            holder.tvDifficulty.setVisibility(View.GONE);
        } else {
            holder.tvDifficulty.setVisibility(View.VISIBLE);
            holder.tvDifficulty.setText(diffLabel);
        }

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

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRecipeClick(recipe);
            }
        });
        holder.btnRemove.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRemoveClick(favorite);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        final ShapeableImageView ivImage;
        final TextView tvCategory;
        final TextView tvTitle;
        final TextView tvTime;
        final TextView tvDifficulty;
        final View btnRemove;
        final ImageView ivHeart;
        final TextView tvHeartCount;

        ViewHolder(View itemView) {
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

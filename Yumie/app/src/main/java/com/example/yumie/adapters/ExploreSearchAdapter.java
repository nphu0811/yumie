package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.yumie.R;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * BaseAdapter chuẩn cho ListView kết quả tìm kiếm/lọc trên ExploreFragment (ảnh trái; tên, thời gian, độ khó, danh mục, tim phải).
 */
public class ExploreSearchAdapter extends BaseAdapter {

    public interface OnSearchRecipeListener {
        void onRecipeClick(Recipe recipe);

        void onFavoriteClick(Recipe recipe);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<Recipe> items = new ArrayList<>();
    private final Set<String> favoriteIds = new HashSet<>();
    private final OnSearchRecipeListener listener;

    public ExploreSearchAdapter(Context context, OnSearchRecipeListener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void replaceData(List<Recipe> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void setFavoriteIds(Set<String> ids) {
        favoriteIds.clear();
        if (ids != null) {
            favoriteIds.addAll(ids);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Recipe getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        Recipe r = items.get(position);
        return r != null && r.getId() != null ? r.getId().hashCode() : position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_recipe_quick, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final Recipe recipe = items.get(position);
        holder.tvTitle.setText(recipe.getTitle());

        String desc = recipe.getDescription();
        if (desc == null || desc.trim().isEmpty()) {
            holder.tvDesc.setVisibility(View.GONE);
        } else {
            holder.tvDesc.setVisibility(View.VISIBLE);
            holder.tvDesc.setText(desc.trim());
        }

        holder.tvTime.setText(RecipeDisplayHelper.formatTotalTime(recipe.getTotalMinutes(), recipe.isTimeIsEstimate()));

        String diffLabel = RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty());
        if ("Chưa rõ".equals(diffLabel)) {
            holder.tvDifficulty.setVisibility(View.GONE);
        } else {
            holder.tvDifficulty.setVisibility(View.VISIBLE);
            holder.tvDifficulty.setText(diffLabel);
        }

        holder.tvCategory.setText(RecipeDisplayHelper.getCategoryLabel(recipe.getCategory()));

        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);

        boolean isFav = recipe.getId() != null && favoriteIds.contains(recipe.getId());
        holder.ivFavorite.setImageResource(isFav ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
        holder.ivFavorite.setColorFilter(ContextCompat.getColor(
                context,
                isFav ? R.color.yumie_primary : R.color.yumie_text_secondary
        ));
        holder.btnFavorite.setContentDescription(context.getString(
                isFav ? R.string.action_unfavorite : R.string.action_favorite
        ));

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRecipeClick(recipe);
            }
        });
        holder.btnFavorite.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFavoriteClick(recipe);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        final ShapeableImageView ivImage;
        final TextView tvTitle;
        final TextView tvDesc;
        final TextView tvTime;
        final TextView tvDifficulty;
        final TextView tvCategory;
        final View btnFavorite;
        final ImageView ivFavorite;

        ViewHolder(View itemView) {
            ivImage = itemView.findViewById(R.id.ivItemQuickImage);
            tvTitle = itemView.findViewById(R.id.tvItemQuickTitle);
            tvDesc = itemView.findViewById(R.id.tvItemQuickDescription);
            tvTime = itemView.findViewById(R.id.tvItemQuickTime);
            tvDifficulty = itemView.findViewById(R.id.tvItemQuickDifficulty);
            tvCategory = itemView.findViewById(R.id.tvItemQuickDishType);
            btnFavorite = itemView.findViewById(R.id.btnItemQuickFavorite);
            ivFavorite = itemView.findViewById(R.id.ivItemQuickFavorite);
        }
    }
}

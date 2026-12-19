package com.example.yumie.adapters;

import android.content.Context;
import android.util.DisplayMetrics;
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
import java.util.List;
import java.util.Set;

/**
 * RecyclerView Adapter hiển thị section Món ăn yêu thích trên HomeFragment dưới dạng
 * Grid 1 hàng cuộn ngang (~2 card vừa khít chiều ngang màn hình, kích thước đồng nhất).
 */
public class HomeFavoriteGridAdapter extends RecyclerView.Adapter<HomeFavoriteGridAdapter.ViewHolder> {

    public interface OnFavoriteRecipeListener {
        void onRecipeClick(Recipe recipe);

        void onFavoriteClick(Recipe recipe);
    }

    private final ArrayList<Recipe> recipes = new ArrayList<>();
    private final Set<String> favoriteIds = new HashSet<>();
    private final OnFavoriteRecipeListener listener;

    public HomeFavoriteGridAdapter(OnFavoriteRecipeListener listener) {
        this.listener = listener;
    }

    public void updateData(List<Recipe> newList) {
        recipes.clear();
        if (newList != null) {
            recipes.addAll(newList);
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

    /**
     * Tính chiều rộng đồng nhất cho từng card sao cho hiển thị khoảng 2 card trên màn hình.
     */
    public static int computeCardWidthPx(Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int screenWidth = dm.widthPixels;
        float density = dm.density;
        int reservedPx = Math.round(56f * density);
        int width = Math.max(0, (screenWidth - reservedPx) / 2);
        int minWidth = Math.round(148f * density);
        int maxWidth = Math.round(210f * density);
        return Math.max(minWidth, Math.min(maxWidth, width));
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_home_favorite_card, parent, false);
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null) {
            lp.width = computeCardWidthPx(parent.getContext());
            view.setLayoutParams(lp);
        }
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        final Recipe recipe = recipes.get(position);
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

        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);

        boolean isFav = recipe.getId() != null && favoriteIds.contains(recipe.getId());
        if (isFav) {
            holder.ivHeart.setImageResource(R.drawable.ic_heart_filled);
            holder.ivHeart.setImageTintList(null);
            holder.btnHeart.setContentDescription(context.getString(R.string.action_unfavorite));
        } else {
            holder.ivHeart.setImageResource(R.drawable.ic_heart_outline);
            holder.ivHeart.setImageTintList(
                    ContextCompat.getColorStateList(context, R.color.yumie_text_primary)
            );
            holder.btnHeart.setContentDescription(context.getString(R.string.action_favorite));
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRecipeClick(recipe);
            }
        });
        holder.btnHeart.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFavoriteClick(recipe);
            }
        });
    }

    @Override
    public int getItemCount() {
        return recipes.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final View btnHeart;
        final ImageView ivHeart;
        final TextView tvTitle;
        final TextView tvTime;
        final TextView tvDifficulty;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivFavCardImage);
            btnHeart = itemView.findViewById(R.id.btnFavCardHeart);
            ivHeart = itemView.findViewById(R.id.ivFavCardHeart);
            tvTitle = itemView.findViewById(R.id.tvFavCardTitle);
            tvTime = itemView.findViewById(R.id.tvFavCardTime);
            tvDifficulty = itemView.findViewById(R.id.tvFavCardDifficulty);
        }
    }
}

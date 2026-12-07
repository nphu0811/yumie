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
import com.example.yumie.models.RecommendationResult;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Adapter hiển thị danh sách món ăn gợi ý kèm điểm phù hợp (%) và lý do chọn món.
 */
public class RecommendationResultsAdapter
        extends RecyclerView.Adapter<RecommendationResultsAdapter.ViewHolder> {

    public interface OnRecipeClickListener {
        void onRecipeClick(Recipe recipe);
    }

    public interface OnFavoriteClickListener {
        void onFavoriteClick(Recipe recipe);
    }

    private final ArrayList<RecommendationResult> resultList;
    private final Set<String> favoriteRecipeIds = new HashSet<>();
    private final OnRecipeClickListener recipeClickListener;
    private final OnFavoriteClickListener favoriteClickListener;

    public RecommendationResultsAdapter(
            ArrayList<RecommendationResult> resultList,
            OnRecipeClickListener recipeClickListener,
            OnFavoriteClickListener favoriteClickListener
    ) {
        this.resultList = resultList != null ? resultList : new ArrayList<>();
        this.recipeClickListener = recipeClickListener;
        this.favoriteClickListener = favoriteClickListener;
    }

    public void updateData(ArrayList<RecommendationResult> newResults) {
        resultList.clear();
        if (newResults != null) {
            resultList.addAll(newResults);
        }
        notifyDataSetChanged();
    }

    public void setFavoriteRecipeIds(Set<String> ids) {
        favoriteRecipeIds.clear();
        if (ids != null) {
            favoriteRecipeIds.addAll(ids);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recommendation_result, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        RecommendationResult item = resultList.get(position);
        Recipe recipe = item.getRecipe();
        Context context = holder.itemView.getContext();

        holder.tvTitle.setText(recipe.getTitle());

        if (item.isFallback()) {
            holder.layoutScoreBadge.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvScoreBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_primary_text_accent)
            );
            holder.tvScoreBadge.setText(
                    item.hasScoredMatch()
                            ? "Khác thời gian • " + item.getMatchScore() + "%"
                            : "Khác thời gian"
            );
        } else if (item.hasScoredMatch()) {
            holder.layoutScoreBadge.setBackgroundResource(R.drawable.bg_badge_green);
            holder.tvScoreBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_fresh_green_text)
            );
            holder.tvScoreBadge.setText("Phù hợp " + item.getMatchScore() + "%");
        } else {
            holder.layoutScoreBadge.setBackgroundResource(R.drawable.bg_badge_green);
            holder.tvScoreBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_fresh_green_text)
            );
            holder.tvScoreBadge.setText("Gợi ý mở");
        }

        String reasonsText = buildReasonsLine(item);
        if (!reasonsText.isEmpty()) {
            holder.tvReasons.setText(reasonsText);
            holder.tvReasons.setVisibility(View.VISIBLE);
        } else if (recipe.getDescription() != null && !recipe.getDescription().trim().isEmpty()) {
            holder.tvReasons.setText(recipe.getDescription().trim());
            holder.tvReasons.setVisibility(View.VISIBLE);
        } else {
            holder.tvReasons.setVisibility(View.GONE);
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

        if (item.getSelectedIngredientGroupsCount() > 0) {
            holder.tvIngMatch.setText(
                    "Khớp " + item.getMatchedIngredientGroupsCount()
                            + "/" + item.getSelectedIngredientGroupsCount() + " nguyên liệu"
            );
            holder.tvIngMatch.setTextColor(ContextCompat.getColor(
                    context,
                    item.getMatchedIngredientGroupsCount() > 0
                            ? R.color.yumie_fresh_green_text
                            : R.color.yumie_text_secondary
            ));
            holder.tvIngMatch.setVisibility(View.VISIBLE);
        } else {
            holder.tvIngMatch.setText(
                    RecipeDisplayHelper.getDishTypeLabel(recipe.getDishType(), recipe.isSoup())
            );
            holder.tvIngMatch.setTextColor(ContextCompat.getColor(context, R.color.yumie_text_secondary));
        }

        holder.ivImage.setContentDescription(recipe.getTitle());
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

    private String buildReasonsLine(RecommendationResult item) {
        ArrayList<String> reasons = item.getMatchReasons();
        if (reasons == null || reasons.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < reasons.size(); i++) {
            if (i > 0) {
                sb.append(" • ");
            }
            sb.append(reasons.get(i));
        }
        return sb.toString();
    }

    @Override
    public int getItemCount() {
        return resultList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final View layoutScoreBadge;
        final TextView tvScoreBadge;
        final View btnFavorite;
        final ImageView ivFavorite;
        final TextView tvTitle;
        final TextView tvReasons;
        final TextView tvTime;
        final TextView tvDifficulty;
        final TextView tvIngMatch;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivResultImage);
            layoutScoreBadge = itemView.findViewById(R.id.layoutResultScoreBadge);
            tvScoreBadge = itemView.findViewById(R.id.tvResultScoreBadge);
            btnFavorite = itemView.findViewById(R.id.btnResultFavorite);
            ivFavorite = itemView.findViewById(R.id.ivResultFavorite);
            tvTitle = itemView.findViewById(R.id.tvResultTitle);
            tvReasons = itemView.findViewById(R.id.tvResultReasons);
            tvTime = itemView.findViewById(R.id.tvResultTime);
            tvDifficulty = itemView.findViewById(R.id.tvResultDifficulty);
            tvIngMatch = itemView.findViewById(R.id.tvResultIngMatch);
        }
    }
}

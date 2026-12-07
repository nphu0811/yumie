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
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/**
 * Adapter hiển thị danh sách công thức cá nhân do người dùng hiện tại tạo (Nháp / Chờ duyệt / Từ chối / Đã duyệt).
 */
public class MyRecipesAdapter extends RecyclerView.Adapter<MyRecipesAdapter.ViewHolder> {

    public interface OnMyRecipeListener {
        void onRecipePrimaryClick(Recipe recipe);

        void onDeleteDraftClick(Recipe recipe);
    }

    private final ArrayList<Recipe> recipes;
    private final OnMyRecipeListener listener;

    public MyRecipesAdapter(ArrayList<Recipe> recipes, OnMyRecipeListener listener) {
        this.recipes = recipes != null ? recipes : new ArrayList<>();
        this.listener = listener;
    }

    public void updateData(ArrayList<Recipe> newRecipes) {
        recipes.clear();
        if (newRecipes != null) {
            recipes.addAll(newRecipes);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_my_recipe, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recipe recipe = recipes.get(position);
        Context context = holder.itemView.getContext();

        holder.tvTitle.setText(recipe.getTitle());
        String timeText = RecipeDisplayHelper.formatTotalTime(
                recipe.getTotalMinutes(), recipe.isTimeIsEstimate()
        );
        String diffText = RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty());
        holder.tvMeta.setText(timeText + " • " + diffText);

        String status = recipe.getStatus();
        boolean canEditOrDelete = "draft".equals(status) || "rejected".equals(status);
        if ("published".equals(status)) {
            holder.tvStatus.setText("Đã duyệt");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_green);
            holder.tvStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_fresh_green_text)
            );
        } else if ("pending".equals(status)) {
            holder.tvStatus.setText("Chờ duyệt");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_primary_text_accent)
            );
        } else if ("rejected".equals(status)) {
            holder.tvStatus.setText("Bị từ chối");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_danger_red)
            );
        } else {
            holder.tvStatus.setText("Bản nháp");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.yumie_text_secondary)
            );
        }

        holder.btnAction.setText(canEditOrDelete ? "Sửa" : "Xem");
        holder.btnDelete.setVisibility(canEditOrDelete ? View.VISIBLE : View.GONE);

        holder.ivImage.setContentDescription(recipe.getTitle());
        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);

        View.OnClickListener primaryClick = v -> {
            if (listener != null) {
                listener.onRecipePrimaryClick(recipe);
            }
        };
        holder.itemView.setOnClickListener(primaryClick);
        holder.btnAction.setOnClickListener(primaryClick);

        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDeleteDraftClick(recipe);
            }
        });
    }

    @Override
    public int getItemCount() {
        return recipes.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivImage;
        final TextView tvStatus;
        final TextView tvTitle;
        final TextView tvMeta;
        final MaterialButton btnAction;
        final MaterialButton btnDelete;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivImage = itemView.findViewById(R.id.ivMyRecipeImage);
            tvStatus = itemView.findViewById(R.id.tvMyRecipeStatus);
            tvTitle = itemView.findViewById(R.id.tvMyRecipeTitle);
            tvMeta = itemView.findViewById(R.id.tvMyRecipeMeta);
            btnAction = itemView.findViewById(R.id.btnMyRecipeAction);
            btnDelete = itemView.findViewById(R.id.btnMyRecipeDelete);
        }
    }
}

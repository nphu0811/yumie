package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.yumie.R;
import com.example.yumie.models.Recipe;
import com.example.yumie.network.PicassoHelper;
import com.example.yumie.utils.RecipeDisplayHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.List;

/**
 * BaseAdapter chuẩn cho GridView 2 cột trong MyRecipesActivity (tái sử dụng convertView + ViewHolder).
 */
public class MyRecipesGridAdapter extends BaseAdapter {

    public interface OnMyRecipeGridListener {
        void onViewClick(Recipe recipe);

        void onEditClick(Recipe recipe);

        void onDeleteClick(Recipe recipe);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<Recipe> recipes = new ArrayList<>();
    private final OnMyRecipeGridListener listener;

    public MyRecipesGridAdapter(Context context, OnMyRecipeGridListener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void updateData(List<Recipe> newList) {
        recipes.clear();
        if (newList != null) {
            recipes.addAll(newList);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return recipes.size();
    }

    @Override
    public Recipe getItem(int position) {
        return recipes.get(position);
    }

    @Override
    public long getItemId(int position) {
        Recipe r = recipes.get(position);
        return r != null && r.getId() != null ? r.getId().hashCode() : position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_my_recipe_grid, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final Recipe recipe = recipes.get(position);
        holder.tvTitle.setText(recipe.getTitle());

        String timeText = RecipeDisplayHelper.formatTotalTime(recipe.getTotalMinutes(), recipe.isTimeIsEstimate());
        String diffText = RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty());
        holder.tvMeta.setText(timeText + " • " + diffText);

        String status = recipe.getStatus();
        String visibility = recipe.getVisibility();
        String badgeText = RecipeDisplayHelper.getPrivacyStatusLabel(status, visibility);
        holder.tvStatus.setText(badgeText);

        if ("published".equals(status) && "public".equals(visibility)) {
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_green);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.yumie_fresh_green_text));
        } else if ("removed".equals(status) || "rejected".equals(status)) {
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.yumie_danger_red));
        } else if ("draft".equals(status)) {
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.yumie_text_secondary));
        } else {
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_peach);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.yumie_primary_text_accent));
        }

        boolean canEdit = !"removed".equals(status);
        holder.btnEdit.setVisibility(canEdit ? View.VISIBLE : View.GONE);

        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivImage);

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onViewClick(recipe);
            }
        });
        holder.btnView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onViewClick(recipe);
            }
        });
        holder.btnEdit.setOnClickListener(v -> {
            if (listener != null) {
                listener.onEditClick(recipe);
            }
        });
        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDeleteClick(recipe);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        final ShapeableImageView ivImage;
        final TextView tvStatus;
        final TextView tvTitle;
        final TextView tvMeta;
        final MaterialButton btnView;
        final MaterialButton btnEdit;
        final View btnDelete;

        ViewHolder(View itemView) {
            ivImage = itemView.findViewById(R.id.ivMyGridImage);
            tvStatus = itemView.findViewById(R.id.tvMyGridStatus);
            tvTitle = itemView.findViewById(R.id.tvMyGridTitle);
            tvMeta = itemView.findViewById(R.id.tvMyGridMeta);
            btnView = itemView.findViewById(R.id.btnMyGridView);
            btnEdit = itemView.findViewById(R.id.btnMyGridEdit);
            btnDelete = itemView.findViewById(R.id.btnMyGridDelete);
        }
    }
}

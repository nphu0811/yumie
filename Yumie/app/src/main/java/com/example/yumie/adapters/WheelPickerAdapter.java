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
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter ListView chọn món cho chế độ Tùy chỉnh của Vòng quay Yumie (2–8 món, không trùng lặp).
 */
public class WheelPickerAdapter extends BaseAdapter {

    public interface OnPickerItemToggleListener {
        void onToggleRecipe(Recipe recipe);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<Recipe> items = new ArrayList<>();
    private final Set<String> selectedIds = new LinkedHashSet<>();
    private final OnPickerItemToggleListener listener;

    public WheelPickerAdapter(Context context, OnPickerItemToggleListener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void setData(List<Recipe> newItems, Set<String> currentSelectedIds) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        selectedIds.clear();
        if (currentSelectedIds != null) {
            selectedIds.addAll(currentSelectedIds);
        }
        notifyDataSetChanged();
    }

    public void updateSelectedIds(Set<String> currentSelectedIds) {
        selectedIds.clear();
        if (currentSelectedIds != null) {
            selectedIds.addAll(currentSelectedIds);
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
            convertView = inflater.inflate(R.layout.item_wheel_picker_recipe, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final Recipe recipe = items.get(position);
        holder.tvTitle.setText(recipe.getTitle());

        String timeText = RecipeDisplayHelper.formatTotalTime(
                recipe.getTotalMinutes(), recipe.isTimeIsEstimate()
        );
        String diffText = RecipeDisplayHelper.getDifficultyLabel(recipe.getDifficulty());
        holder.tvMeta.setText(timeText + " • " + diffText);

        PicassoHelper.loadRecipeImage(context, recipe.getImageUrl(), holder.ivThumb);

        boolean selected = recipe.getId() != null && selectedIds.contains(recipe.getId().trim());
        if (selected) {
            holder.tvAction.setText("Đã chọn ✓");
            holder.tvAction.setBackgroundResource(R.drawable.bg_category_active);
            holder.tvAction.setTextColor(ContextCompat.getColor(context, R.color.yumie_text_on_primary));
        } else {
            holder.tvAction.setText("+ Thêm");
            holder.tvAction.setBackgroundResource(R.drawable.bg_category_inactive);
            holder.tvAction.setTextColor(ContextCompat.getColor(context, R.color.yumie_text_primary));
        }

        View.OnClickListener clickListener = v -> {
            if (listener != null) {
                listener.onToggleRecipe(recipe);
            }
        };
        convertView.setOnClickListener(clickListener);
        holder.tvAction.setOnClickListener(clickListener);

        return convertView;
    }

    private static class ViewHolder {
        final ShapeableImageView ivThumb;
        final TextView tvTitle;
        final TextView tvMeta;
        final TextView tvAction;

        ViewHolder(View root) {
            ivThumb = root.findViewById(R.id.ivWheelPickerThumb);
            tvTitle = root.findViewById(R.id.tvWheelPickerTitle);
            tvMeta = root.findViewById(R.id.tvWheelPickerMeta);
            tvAction = root.findViewById(R.id.tvWheelPickerAction);
        }
    }
}

package com.example.yumie.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.models.Ingredient;
import com.example.yumie.models.RecipeIngredient;

import java.util.ArrayList;

/**
 * Adapter hiển thị danh sách nguyên liệu, định lượng và ghi chú trong chi tiết công thức.
 */
public class RecipeIngredientAdapter extends RecyclerView.Adapter<RecipeIngredientAdapter.ViewHolder> {

    private final ArrayList<RecipeIngredient> ingredientList;

    public RecipeIngredientAdapter(ArrayList<RecipeIngredient> ingredientList) {
        this.ingredientList = ingredientList != null ? ingredientList : new ArrayList<>();
    }

    public void updateData(ArrayList<RecipeIngredient> newItems) {
        ingredientList.clear();
        if (newItems != null) {
            ingredientList.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recipe_ingredient, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        RecipeIngredient item = ingredientList.get(position);
        Ingredient ing = item.getIngredient();

        String name = ing != null && ing.getName() != null ? ing.getName() : "Nguyên liệu";
        if (item.isOptional()) {
            name = name + " (tùy chọn)";
        }
        holder.tvName.setText(name);

        String note = item.getNote();
        if (note != null && !note.trim().isEmpty()) {
            holder.tvNote.setText(note.trim());
            holder.tvNote.setVisibility(View.VISIBLE);
        } else {
            holder.tvNote.setVisibility(View.GONE);
        }

        holder.tvQuantity.setText(item.getQuantityText() != null ? item.getQuantityText() : "");
        holder.divider.setVisibility(position == ingredientList.size() - 1 ? View.GONE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return ingredientList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvNote;
        final TextView tvQuantity;
        final View divider;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvItemIngName);
            tvNote = itemView.findViewById(R.id.tvItemIngNote);
            tvQuantity = itemView.findViewById(R.id.tvItemIngQty);
            divider = itemView.findViewById(R.id.viewItemIngDivider);
        }
    }
}

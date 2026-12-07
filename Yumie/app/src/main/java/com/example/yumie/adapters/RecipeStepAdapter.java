package com.example.yumie.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.yumie.R;
import com.example.yumie.models.RecipeStep;

import java.util.ArrayList;

/**
 * Adapter hiển thị danh sách các bước chế biến theo thứ tự step_number tăng dần.
 */
public class RecipeStepAdapter extends RecyclerView.Adapter<RecipeStepAdapter.ViewHolder> {

    private final ArrayList<RecipeStep> stepList;

    public RecipeStepAdapter(ArrayList<RecipeStep> stepList) {
        this.stepList = stepList != null ? stepList : new ArrayList<>();
    }

    public void updateData(ArrayList<RecipeStep> newSteps) {
        stepList.clear();
        if (newSteps != null) {
            stepList.addAll(newSteps);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recipe_step, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        RecipeStep step = stepList.get(position);
        int stepNum = step.getStepNumber();

        holder.tvStepNumber.setText(String.valueOf(stepNum));
        if (stepNum == 1) {
            holder.tvStepNumber.setBackgroundResource(R.drawable.bg_step_number);
            holder.tvStepNumber.setTextColor(
                    ContextCompat.getColor(holder.itemView.getContext(), R.color.yumie_text_on_primary)
            );
        } else {
            holder.tvStepNumber.setBackgroundResource(R.drawable.bg_step_number_soft);
            holder.tvStepNumber.setTextColor(
                    ContextCompat.getColor(holder.itemView.getContext(), R.color.yumie_primary_text_accent)
            );
        }

        String title = step.getTitle();
        if (title != null && !title.trim().isEmpty()) {
            holder.tvStepTitle.setText(title.trim());
        } else {
            holder.tvStepTitle.setText("Bước " + stepNum);
        }

        holder.tvStepInstruction.setText(
                step.getInstruction() != null ? step.getInstruction() : ""
        );
    }

    @Override
    public int getItemCount() {
        return stepList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvStepNumber;
        final TextView tvStepTitle;
        final TextView tvStepInstruction;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvStepNumber = itemView.findViewById(R.id.tvItemStepNumber);
            tvStepTitle = itemView.findViewById(R.id.tvItemStepTitle);
            tvStepInstruction = itemView.findViewById(R.id.tvItemStepInstruction);
        }
    }
}

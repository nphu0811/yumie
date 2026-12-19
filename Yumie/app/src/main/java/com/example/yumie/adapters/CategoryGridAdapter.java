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
import com.example.yumie.utils.RecipeDisplayHelper;
import com.example.yumie.utils.RecipeFilterHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * BaseAdapter cho GridView 2 cột hiển thị đầy đủ 8 danh mục món ăn chuẩn database trong SearchActivity.
 */
public class CategoryGridAdapter extends BaseAdapter {

    public static class CategoryItem {
        public final String categoryCode;
        public final String title;
        public final int iconRes;
        public final boolean greenAccent;

        public CategoryItem(String categoryCode, String title, int iconRes, boolean greenAccent) {
            this.categoryCode = categoryCode;
            this.title = title;
            this.iconRes = iconRes;
            this.greenAccent = greenAccent;
        }
    }

    public interface OnCategoryClickListener {
        void onCategoryClick(CategoryItem item);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<CategoryItem> categories = new ArrayList<>();
    private final OnCategoryClickListener listener;

    public CategoryGridAdapter(Context context, OnCategoryClickListener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
        this.categories.addAll(buildDefaultCategories());
    }

    public static List<CategoryItem> buildDefaultCategories() {
        return Arrays.asList(
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_FAST_FOOD,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_FAST_FOOD),
                        R.drawable.ic_cat_fast_food,
                        false
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_SNACK,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_SNACK),
                        R.drawable.ic_cat_snack,
                        false
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE),
                        R.drawable.ic_cat_noodles,
                        false
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_RICE,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_RICE),
                        R.drawable.ic_cat_rice,
                        false
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_VEGAN,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_VEGAN),
                        R.drawable.ic_cat_vegan,
                        true
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_NUTRITIOUS,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_NUTRITIOUS),
                        R.drawable.ic_cat_nutritious,
                        true
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_DESSERT,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_DESSERT),
                        R.drawable.ic_cat_dessert,
                        false
                ),
                new CategoryItem(
                        RecipeFilterHelper.CATEGORY_MAIN,
                        RecipeDisplayHelper.getCategoryLabel(RecipeFilterHelper.CATEGORY_MAIN),
                        R.drawable.ic_cat_main,
                        false
                )
        );
    }

    @Override
    public int getCount() {
        return categories.size();
    }

    @Override
    public CategoryItem getItem(int position) {
        return categories.get(position);
    }

    @Override
    public long getItemId(int position) {
        return categories.get(position).categoryCode.hashCode();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_category_grid, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final CategoryItem item = categories.get(position);
        holder.tvLabel.setText(item.title);
        holder.ivIcon.setImageResource(item.iconRes);
        if (item.greenAccent) {
            holder.layoutIconBg.setBackgroundResource(R.drawable.bg_icon_circle_green);
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.yumie_fresh_green_text));
        } else {
            holder.layoutIconBg.setBackgroundResource(R.drawable.bg_icon_circle_peach);
            holder.ivIcon.setColorFilter(ContextCompat.getColor(context, R.color.yumie_primary_dark));
        }

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onCategoryClick(item);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        final View layoutIconBg;
        final ImageView ivIcon;
        final TextView tvLabel;

        ViewHolder(View itemView) {
            layoutIconBg = itemView.findViewById(R.id.layoutCatGridIconBg);
            ivIcon = itemView.findViewById(R.id.ivCatGridIcon);
            tvLabel = itemView.findViewById(R.id.tvCatGridLabel);
        }
    }
}

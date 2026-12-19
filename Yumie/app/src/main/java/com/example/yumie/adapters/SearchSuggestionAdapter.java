package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.example.yumie.R;
import com.example.yumie.dao.RecipeDAO;

import java.util.ArrayList;
import java.util.List;

/**
 * BaseAdapter cho danh sách gợi ý tìm kiếm theo dữ liệu thật trong ExploreFragment.
 */
public class SearchSuggestionAdapter extends BaseAdapter {

    public interface OnSuggestionClickListener {
        void onSuggestionClick(RecipeDAO.SearchSuggestion suggestion);
    }

    private final LayoutInflater inflater;
    private final ArrayList<RecipeDAO.SearchSuggestion> items = new ArrayList<>();
    private final OnSuggestionClickListener listener;

    public SearchSuggestionAdapter(Context context, OnSuggestionClickListener listener) {
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void updateData(List<RecipeDAO.SearchSuggestion> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public RecipeDAO.SearchSuggestion getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_search_suggestion, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final RecipeDAO.SearchSuggestion item = items.get(position);
        holder.tvText.setText(item.text);
        holder.tvType.setText("ingredient".equals(item.type) ? "Nguyên liệu" : "Món ăn");

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onSuggestionClick(item);
            }
        });
        return convertView;
    }

    private static class ViewHolder {
        final TextView tvText;
        final TextView tvType;

        ViewHolder(View itemView) {
            tvText = itemView.findViewById(R.id.tvSuggestionText);
            tvType = itemView.findViewById(R.id.tvSuggestionType);
        }
    }
}

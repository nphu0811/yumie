package com.example.yumie.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.example.yumie.R;

import java.util.ArrayList;
import java.util.List;

/**
 * BaseAdapter cho danh sách lịch sử tìm kiếm gần đây trong SearchActivity.
 */
public class SearchHistoryAdapter extends BaseAdapter {

    public interface OnHistoryActionListener {
        void onHistorySelected(String keyword);

        void onHistoryDelete(String keyword);
    }

    private final LayoutInflater inflater;
    private final ArrayList<String> keywords = new ArrayList<>();
    private final OnHistoryActionListener listener;

    public SearchHistoryAdapter(Context context, OnHistoryActionListener listener) {
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void updateData(List<String> items) {
        keywords.clear();
        if (items != null) {
            keywords.addAll(items);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return keywords.size();
    }

    @Override
    public String getItem(int position) {
        return keywords.get(position);
    }

    @Override
    public long getItemId(int position) {
        return keywords.get(position).hashCode();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_search_history, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final String keyword = keywords.get(position);
        holder.tvKeyword.setText(keyword);

        convertView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onHistorySelected(keyword);
            }
        });
        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) {
                listener.onHistoryDelete(keyword);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        final TextView tvKeyword;
        final View btnDelete;

        ViewHolder(View itemView) {
            tvKeyword = itemView.findViewById(R.id.tvHistoryKeyword);
            btnDelete = itemView.findViewById(R.id.btnHistoryDeleteItem);
        }
    }
}

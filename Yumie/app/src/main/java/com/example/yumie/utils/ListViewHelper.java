package com.example.yumie.utils;

import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.ListAdapter;
import android.widget.ListView;

/**
 * Helper tính chiều cao chính xác cho ListView hiển thị cố định số lượng ít phần tử (tối đa 3 món/mục trên Home)
 * để hòa hợp với NestedScrollView mà vẫn giữ ListView + BaseAdapter (ViewHolder + tái sử dụng convertView).
 */
public final class ListViewHelper {

    private ListViewHelper() {
    }

    public static void setMeasuredHeightForItems(ListView listView) {
        if (listView == null) {
            return;
        }
        ListAdapter adapter = listView.getAdapter();
        if (adapter == null) {
            return;
        }
        int itemCount = adapter.getCount();
        if (itemCount == 0) {
            ViewGroup.LayoutParams params = listView.getLayoutParams();
            params.height = 0;
            listView.setLayoutParams(params);
            listView.requestLayout();
            return;
        }

        int width = listView.getWidth();
        if (width <= 0 && listView.getParent() instanceof View) {
            width = ((View) listView.getParent()).getWidth()
                    - listView.getPaddingLeft() - listView.getPaddingRight();
        }
        int widthSpec = width > 0
                ? View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
                : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);

        int totalHeight = listView.getPaddingTop() + listView.getPaddingBottom();
        for (int i = 0; i < itemCount; i++) {
            View listItem = adapter.getView(i, null, listView);
            if (listItem != null) {
                listItem.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                totalHeight += listItem.getMeasuredHeight();
            }
        }
        if (itemCount > 1) {
            totalHeight += listView.getDividerHeight() * (itemCount - 1);
        }

        ViewGroup.LayoutParams params = listView.getLayoutParams();
        params.height = totalHeight;
        listView.setLayoutParams(params);
        listView.requestLayout();
    }

    /**
     * Tính chiều cao chính xác cho GridView hiển thị bên trong ScrollView mà không xung đột cuộn.
     */
    public static void setMeasuredHeightForGridView(GridView gridView, int numColumns) {
        if (gridView == null || numColumns <= 0) {
            return;
        }
        ListAdapter adapter = gridView.getAdapter();
        if (adapter == null) {
            return;
        }
        int count = adapter.getCount();
        if (count == 0) {
            ViewGroup.LayoutParams params = gridView.getLayoutParams();
            params.height = 0;
            gridView.setLayoutParams(params);
            gridView.requestLayout();
            return;
        }

        int gridWidth = gridView.getWidth();
        if (gridWidth <= 0 && gridView.getParent() instanceof View) {
            gridWidth = ((View) gridView.getParent()).getWidth();
        }
        int contentWidth = Math.max(0, gridWidth - gridView.getPaddingLeft() - gridView.getPaddingRight()
                - gridView.getHorizontalSpacing() * (numColumns - 1));
        int cellWidth = contentWidth > 0 ? contentWidth / numColumns : 0;
        int cellWidthSpec = cellWidth > 0
                ? View.MeasureSpec.makeMeasureSpec(cellWidth, View.MeasureSpec.EXACTLY)
                : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);

        int rows = (count + numColumns - 1) / numColumns;
        int totalHeight = gridView.getPaddingTop() + gridView.getPaddingBottom();
        for (int row = 0; row < rows; row++) {
            int rowHeight = 0;
            for (int col = 0; col < numColumns; col++) {
                int index = row * numColumns + col;
                if (index >= count) {
                    break;
                }
                View item = adapter.getView(index, null, gridView);
                if (item != null) {
                    item.measure(cellWidthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    rowHeight = Math.max(rowHeight, item.getMeasuredHeight());
                }
            }
            totalHeight += rowHeight;
        }
        if (rows > 1) {
            totalHeight += gridView.getVerticalSpacing() * (rows - 1);
        }

        ViewGroup.LayoutParams params = gridView.getLayoutParams();
        params.height = totalHeight;
        gridView.setLayoutParams(params);
        gridView.requestLayout();
    }
}

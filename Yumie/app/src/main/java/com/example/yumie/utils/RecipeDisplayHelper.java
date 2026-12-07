package com.example.yumie.utils;

import com.example.yumie.models.Recipe;

import java.util.ArrayList;

/**
 * Hàm hỗ trợ định dạng nhãn hiển thị tiếng Việt chuẩn Schema V2 cho UI Yumie.
 */
public final class RecipeDisplayHelper {

    private RecipeDisplayHelper() {
    }

    /**
     * Định dạng tổng thời gian nấu cho danh sách và thẻ món ăn:
     * - NULL -> "Chưa rõ thời gian"
     * - time_is_estimate == true -> "Khoảng X phút"
     * - chính xác -> "X phút"
     */
    public static String formatTotalTime(Integer totalMinutes, boolean timeIsEstimate) {
        if (totalMinutes == null) {
            return "Chưa rõ thời gian";
        }
        if (timeIsEstimate) {
            return "Khoảng " + totalMinutes + " phút";
        }
        return totalMinutes + " phút";
    }

    /**
     * Định dạng thời gian chuẩn bị và nấu trên màn hình chi tiết.
     */
    public static String formatPrepCookDetail(Recipe recipe) {
        if (recipe == null) {
            return "Chưa rõ thời gian";
        }
        Integer prep = recipe.getPrepMinutes();
        Integer cook = recipe.getCookMinutes();
        Integer total = recipe.getTotalMinutes();
        String prefix = recipe.isTimeIsEstimate() ? "Khoảng " : "";

        if (prep != null && cook != null) {
            return prefix + prep + "p • " + cook + "p";
        }
        if (total != null) {
            return prefix + total + " phút";
        }
        return "Chưa rõ thời gian";
    }

    /**
     * Định dạng số khẩu phần, giữ nguyên trạng thái chưa rõ nếu NULL.
     */
    public static String formatServings(Integer servings) {
        if (servings == null || servings <= 0) {
            return "Chưa rõ";
        }
        return servings + " người";
    }

    /**
     * Chuyển mã difficulty sang nhãn tiếng Việt.
     */
    public static String getDifficultyLabel(String difficultyCode) {
        if ("de".equals(difficultyCode)) {
            return "Dễ";
        }
        if ("trung_binh".equals(difficultyCode)) {
            return "Trung bình";
        }
        if ("kho".equals(difficultyCode)) {
            return "Khó";
        }
        return "Chưa rõ";
    }

    /**
     * Chuyển mã dish_type và is_soup sang nhãn loại món dễ đọc.
     */
    public static String getDishTypeLabel(String dishType, boolean isSoup) {
        if ("mon_chay".equals(dishType)) {
            return isSoup ? "Món nước chay" : "Món chay";
        }
        if ("mon_nuoc".equals(dishType)) {
            return "Món nước";
        }
        if ("mon_man".equals(dishType)) {
            return "Món mặn";
        }
        if ("khac".equals(dishType)) {
            return "Món bánh / Cuốn / Chè";
        }
        return "Món khác";
    }

    /**
     * Trả về nhãn bữa ăn đầu tiên phù hợp để hiển thị gọn trên thẻ món ăn.
     */
    public static String getPrimaryMealLabel(ArrayList<String> mealTypes) {
        if (mealTypes == null || mealTypes.isEmpty()) {
            return "Mọi bữa";
        }
        String first = mealTypes.get(0);
        if ("sang".equals(first)) {
            return "Bữa sáng";
        }
        if ("trua".equals(first)) {
            return "Bữa trưa";
        }
        if ("toi".equals(first)) {
            return "Bữa tối";
        }
        return "Mọi bữa";
    }

    /**
     * Trả về URL giải thích giấy phép mở tương ứng với tên giấy phép lưu trên DB.
     */
    public static String resolveLicenseUrl(String licenseName) {
        if (licenseName == null) {
            return null;
        }
        String normalized = licenseName.trim().toUpperCase(java.util.Locale.ROOT);
        if (normalized.contains("CC BY-SA 4.0") || normalized.contains("CC-BY-SA-4.0")) {
            return "https://creativecommons.org/licenses/by-sa/4.0/";
        }
        if (normalized.contains("CC BY-SA 3.0") || normalized.contains("CC-BY-SA-3.0")) {
            return "https://creativecommons.org/licenses/by-sa/3.0/";
        }
        if (normalized.contains("CC BY-SA 2.0") || normalized.contains("CC-BY-SA-2.0")) {
            return "https://creativecommons.org/licenses/by-sa/2.0/";
        }
        if (normalized.contains("CC BY 4.0") || normalized.contains("CC-BY-4.0")) {
            return "https://creativecommons.org/licenses/by/4.0/";
        }
        if (normalized.contains("CC BY 3.0") || normalized.contains("CC-BY-3.0")) {
            return "https://creativecommons.org/licenses/by/3.0/";
        }
        if (normalized.contains("CC BY 2.0") || normalized.contains("CC-BY-2.0")) {
            return "https://creativecommons.org/licenses/by/2.0/";
        }
        if (normalized.contains("CC0")) {
            return "https://creativecommons.org/publicdomain/zero/1.0/";
        }
        if (normalized.contains("PUBLIC DOMAIN")) {
            return "https://creativecommons.org/publicdomain/mark/1.0/";
        }
        return null;
    }
}

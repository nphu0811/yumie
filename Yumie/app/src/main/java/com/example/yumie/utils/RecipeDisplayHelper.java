package com.example.yumie.utils;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.yumie.R;
import com.example.yumie.models.Recipe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
     * Chuyển mã category (migration 009) sang nhãn tiếng Việt hiển thị trên UI.
     */
    public static String getCategoryLabel(String categoryCode) {
        if (categoryCode == null) {
            return "Món chính";
        }
        switch (categoryCode.trim()) {
            case RecipeFilterHelper.CATEGORY_FAST_FOOD:
                return "Thức ăn nhanh";
            case RecipeFilterHelper.CATEGORY_SNACK:
                return "Ăn vặt";
            case RecipeFilterHelper.CATEGORY_NOODLES_PORRIDGE:
                return "Bún/Phở/Mì/Cháo";
            case RecipeFilterHelper.CATEGORY_RICE:
                return "Cơm";
            case RecipeFilterHelper.CATEGORY_VEGAN:
                return "Món chay";
            case RecipeFilterHelper.CATEGORY_NUTRITIOUS:
                return "Món dinh dưỡng";
            case RecipeFilterHelper.CATEGORY_DESSERT:
                return "Tráng miệng";
            case RecipeFilterHelper.CATEGORY_SOUP:
                return "Món canh";
            case RecipeFilterHelper.CATEGORY_MEAT:
                return "Món thịt";
            case RecipeFilterHelper.CATEGORY_MAIN:
            default:
                return "Món chính";
        }
    }

    /**
     * Trả về nhãn trạng thái hiển thị cho màn Công thức của tôi & Chi tiết món cá nhân.
     */
    public static String getPrivacyStatusLabel(String status, String visibility) {
        if ("removed".equals(status)) {
            return "Đã gỡ";
        }
        if ("rejected".equals(status)) {
            return "Từ chối";
        }
        if ("draft".equals(status)) {
            return "Nháp";
        }
        if ("published".equals(status)) {
            return "public".equals(visibility) ? "Công khai" : "Riêng tư";
        }
        if ("pending".equals(status)) {
            return "Riêng tư";
        }
        return "Riêng tư";
    }

    public static String formatPublishedDateShort(String isoTimestamp) {
        if (isoTimestamp == null || isoTimestamp.trim().length() < 10) {
            return "Vừa đăng";
        }
        String datePart = isoTimestamp.trim().substring(0, 10);
        String[] parts = datePart.split("-");
        if (parts.length == 3) {
            return parts[2] + "/" + parts[1] + "/" + parts[0];
        }
        return datePart;
    }

    public static String formatAuthorDisplayName(String displayName) {
        if (displayName == null || displayName.trim().isEmpty()) {
            return "Đầu bếp Yumie";
        }
        return displayName.trim();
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

    /**
     * Ưu tiên các công thức có URL ảnh hợp lệ lên đầu danh sách nhưng giữ nguyên thứ tự tương đối,
     * chỉ bổ sung món dùng placeholder nếu số món có ảnh ít hơn {@code limit}.
     */
    public static ArrayList<Recipe> prioritizeRecipesWithImages(List<Recipe> source, int limit) {
        ArrayList<Recipe> result = new ArrayList<>();
        if (source == null || source.isEmpty() || limit <= 0) {
            return result;
        }
        ArrayList<Recipe> withImages = new ArrayList<>();
        ArrayList<Recipe> withoutImages = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();

        for (int i = 0; i < source.size(); i++) {
            Recipe recipe = source.get(i);
            if (recipe == null) {
                continue;
            }
            String id = recipe.getId();
            if (id != null && !id.trim().isEmpty()) {
                if (!seenIds.add(id.trim())) {
                    continue;
                }
            }
            if (RecipeWheelHelper.hasValidImageUrl(recipe)) {
                withImages.add(recipe);
            } else {
                withoutImages.add(recipe);
            }
        }

        for (int i = 0; i < withImages.size() && result.size() < limit; i++) {
            result.add(withImages.get(i));
        }
        for (int i = 0; i < withoutImages.size() && result.size() < limit; i++) {
            result.add(withoutImages.get(i));
        }
        return result;
    }

    /**
     * Định dạng rút gọn số lượt yêu thích theo tiếng Việt:
     * - Dưới 1.000: giữ nguyên số nguyên (0, 12, 999)
     * - 1.000 .. 999.999: dùng "N" với dấu phẩy thập phân (1.000 -> "1N", 1.200 -> "1,2N")
     * - 1.000.000 .. 999.999.999: dùng "tr" (1.000.000 -> "1 tr", 1.200.000 -> "1,2 tr")
     * - Từ 1.000.000.000: dùng "tỷ" (1.200.000.000 -> "1,2 tỷ")
     */
    public static String formatFavoriteCount(int count) {
        int safe = Math.max(0, count);
        if (safe < 1000) {
            return String.valueOf(safe);
        }
        if (safe < 1_000_000) {
            return formatCompactUnit(safe, 100, "N");
        }
        if (safe < 1_000_000_000) {
            return formatCompactUnit(safe, 100_000, " tr");
        }
        return formatCompactUnit(safe, 100_000_000, " tỷ");
    }

    private static String formatCompactUnit(int value, int tenthDivisor, String suffix) {
        int scaled = value / tenthDivisor;
        int whole = scaled / 10;
        int dec = scaled % 10;
        return dec == 0 ? (whole + suffix) : (whole + "," + dec + suffix);
    }

    /**
     * Gắn đồng bộ trạng thái icon trái tim + số lượt yêu thích rút gọn lên các card và màn hình chi tiết.
     */
    public static void bindFavoriteHeartWithCount(
            Context context,
            @Nullable View btnFavorite,
            @Nullable ImageView ivFavorite,
            @Nullable TextView tvCount,
            boolean isFavorited,
            @Nullable Recipe recipe,
            boolean isPhotoOverlay
    ) {
        if (context == null) {
            return;
        }
        int inactiveColorRes = isPhotoOverlay ? R.color.yumie_text_primary : R.color.yumie_text_secondary;
        if (ivFavorite != null) {
            ivFavorite.clearColorFilter();
            if (isFavorited) {
                ivFavorite.setImageResource(R.drawable.ic_heart_filled);
                ivFavorite.setImageTintList(null);
            } else {
                ivFavorite.setImageResource(R.drawable.ic_heart_outline);
                ivFavorite.setImageTintList(ContextCompat.getColorStateList(context, inactiveColorRes));
            }
        }
        if (btnFavorite != null) {
            btnFavorite.setContentDescription(context.getString(
                    isFavorited ? R.string.action_unfavorite : R.string.action_favorite
            ));
        }
        if (tvCount != null) {
            int resolved = FavoriteSessionCache.resolveFavoriteCount(recipe);
            tvCount.setText(formatFavoriteCount(resolved));
            tvCount.setTextColor(ContextCompat.getColor(
                    context,
                    isFavorited ? R.color.yumie_primary : inactiveColorRes
            ));
        }
    }
}

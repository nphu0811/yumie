package com.example.yumie.utils;

import com.example.yumie.models.Recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Logic nghiệp vụ thuần Java cho Vòng quay Yumie (Phase 9.2.2):
 * - Chỉ chọn công thức hợp lệ ở trạng thái published + public, chống trùng lặp theo ID.
 * - Chế độ Tự động: trộn đều toàn bộ kho công thức Public (ưu tiên món có ảnh hợp lệ), tối đa 8 món, tối thiểu 2 món.
 * - Chế độ Tùy chỉnh: đối chiếu danh sách ID đã lưu với kho Public hiện tại (loại món Private/Removed/đã xóa).
 * - Tính góc dừng chính xác và giải mã vị trí kim chỉ cố định phía trên (12 giờ) khớp tuyệt đối với kết quả Random.
 */
public final class RecipeWheelHelper {

    public static final int MIN_WHEEL_ITEMS = 2;
    public static final int MAX_WHEEL_ITEMS = 8;
    public static final long SPIN_MIN_DURATION_MS = 3600L;
    public static final long SPIN_MAX_DURATION_MS = 4800L;
    public static final int MIN_EXTRA_TURNS = 6;
    public static final int MAX_EXTRA_TURNS = 8;

    private RecipeWheelHelper() {
    }

    public static class SpinTarget {
        public final int winnerIndex;
        public final float targetRotationDegrees;
        public final long durationMs;

        public SpinTarget(int winnerIndex, float targetRotationDegrees, long durationMs) {
            this.winnerIndex = winnerIndex;
            this.targetRotationDegrees = targetRotationDegrees;
            this.durationMs = durationMs;
        }
    }

    public static class ReconcileResult {
        public final ArrayList<Recipe> validRecipes;
        public final ArrayList<String> validIds;
        public final int removedCount;

        public ReconcileResult(ArrayList<Recipe> validRecipes, ArrayList<String> validIds, int removedCount) {
            this.validRecipes = validRecipes;
            this.validIds = validIds;
            this.removedCount = removedCount;
        }
    }

    /**
     * Chỉ công thức đã xuất bản Công khai (published + public) mới đủ điều kiện lên vòng quay.
     */
    public static boolean isEligiblePublicRecipe(Recipe recipe) {
        if (recipe == null || isBlank(recipe.getId()) || isBlank(recipe.getTitle())) {
            return false;
        }
        return "published".equals(recipe.getStatus()) && "public".equals(recipe.getVisibility());
    }

    public static boolean hasValidImageUrl(Recipe recipe) {
        if (recipe == null || recipe.getImageUrl() == null) {
            return false;
        }
        String url = recipe.getImageUrl().trim().toLowerCase(java.util.Locale.ROOT);
        return url.startsWith("https://") || url.startsWith("http://");
    }

    public static ArrayList<Recipe> dedupeEligiblePublicRecipes(List<Recipe> source) {
        ArrayList<Recipe> out = new ArrayList<>();
        if (source == null) {
            return out;
        }
        Set<String> seenIds = new LinkedHashSet<>();
        for (int i = 0; i < source.size(); i++) {
            Recipe r = source.get(i);
            if (!isEligiblePublicRecipe(r)) {
                continue;
            }
            String id = r.getId().trim();
            if (seenIds.add(id)) {
                out.add(r);
            }
        }
        return out;
    }

    /**
     * Chọn ngẫu nhiên tối đa 8 công thức Public từ TOÀN BỘ kho (ưu tiên món có ảnh hợp lệ).
     * Trả về rỗng nếu kho có ít hơn MIN_WHEEL_ITEMS (2) món.
     */
    public static ArrayList<Recipe> pickAutoWheelRecipes(List<Recipe> fullPool, Random random) {
        Random rng = random != null ? random : new Random();
        ArrayList<Recipe> eligible = dedupeEligiblePublicRecipes(fullPool);
        if (eligible.size() < MIN_WHEEL_ITEMS) {
            return new ArrayList<>();
        }

        ArrayList<Recipe> withImages = new ArrayList<>();
        ArrayList<Recipe> withoutImages = new ArrayList<>();
        for (int i = 0; i < eligible.size(); i++) {
            Recipe r = eligible.get(i);
            if (hasValidImageUrl(r)) {
                withImages.add(r);
            } else {
                withoutImages.add(r);
            }
        }

        Collections.shuffle(withImages, rng);
        Collections.shuffle(withoutImages, rng);

        ArrayList<Recipe> chosen = new ArrayList<>();
        for (int i = 0; i < withImages.size() && chosen.size() < MAX_WHEEL_ITEMS; i++) {
            chosen.add(withImages.get(i));
        }
        for (int i = 0; i < withoutImages.size() && chosen.size() < MAX_WHEEL_ITEMS; i++) {
            chosen.add(withoutImages.get(i));
        }
        // Trộn nhẹ thứ tự xuất hiện trên các ô màu (khi đã có phần fallback không ảnh xen vào)
        Collections.shuffle(chosen, rng);
        return chosen;
    }

    /**
     * Kiểm tra các món đã lưu trong cấu hình Tùy chỉnh của tài khoản còn tồn tại và Public hay không.
     */
    public static ReconcileResult reconcileCustomSelection(List<String> savedIds, List<Recipe> latestPublicPool) {
        ArrayList<Recipe> eligible = dedupeEligiblePublicRecipes(latestPublicPool);
        Map<String, Recipe> byId = new HashMap<>();
        for (int i = 0; i < eligible.size(); i++) {
            Recipe r = eligible.get(i);
            byId.put(r.getId().trim(), r);
        }

        ArrayList<Recipe> validRecipes = new ArrayList<>();
        ArrayList<String> validIds = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int removed = 0;

        if (savedIds != null) {
            for (int i = 0; i < savedIds.size(); i++) {
                String rawId = savedIds.get(i);
                if (isBlank(rawId)) {
                    continue;
                }
                String id = rawId.trim();
                if (!seen.add(id)) {
                    continue;
                }
                Recipe matched = byId.get(id);
                if (matched == null) {
                    removed++;
                } else if (validRecipes.size() < MAX_WHEEL_ITEMS) {
                    validRecipes.add(matched);
                    validIds.add(id);
                }
            }
        }
        return new ReconcileResult(validRecipes, validIds, removed);
    }

    public static float normalizeDegrees(float degrees) {
        float mod = degrees % 360f;
        if (mod < 0f) {
            mod += 360f;
        }
        if (mod >= 360f) {
            mod -= 360f;
        }
        return mod;
    }

    /**
     * Tính đích góc quay và thời lượng animation (3.2s–4.6s) với xác suất đều 1/sliceCount.
     * Ô i nằm ở cung [-90 + i*sweep, -90 + (i+1)*sweep] trong hệ tọa độ Canvas; kim chỉ cố định tại -90° (12 giờ).
     */
    public static SpinTarget computeSpinTarget(int sliceCount, float currentRotationDeg, Random random) {
        if (sliceCount < MIN_WHEEL_ITEMS) {
            throw new IllegalArgumentException("Vòng quay cần tối thiểu " + MIN_WHEEL_ITEMS + " món.");
        }
        Random rng = random != null ? random : new Random();
        int winnerIndex = rng.nextInt(sliceCount);
        float sweepAngle = 360f / sliceCount;

        // Lệch nhẹ ngẫu nhiên trong vùng an toàn giữa ô (±26% độ rộng ô) để không bao giờ đứng sát vạch chia
        float jitter = (rng.nextFloat() * 2f - 1f) * (sweepAngle * 0.26f);
        float desiredCenterOffsetFromTop = (winnerIndex + 0.5f) * sweepAngle + jitter;
        float desiredMod = normalizeDegrees(360f - desiredCenterOffsetFromTop);

        float currentMod = normalizeDegrees(currentRotationDeg);
        float deltaMod = normalizeDegrees(desiredMod - currentMod);
        int extraTurns = MIN_EXTRA_TURNS + rng.nextInt(MAX_EXTRA_TURNS - MIN_EXTRA_TURNS + 1);
        float targetRotation = currentRotationDeg + extraTurns * 360f + deltaMod;

        long durationRange = SPIN_MAX_DURATION_MS - SPIN_MIN_DURATION_MS;
        long duration = SPIN_MIN_DURATION_MS + (long) (rng.nextDouble() * durationRange);

        return new SpinTarget(winnerIndex, targetRotation, duration);
    }

    /**
     * Xác định chỉ số ô nằm ngay dưới kim chỉ 12 giờ tại góc xoay bất kỳ.
     */
    public static int resolveWinningIndex(float finalRotationDeg, int sliceCount) {
        if (sliceCount <= 0) {
            return -1;
        }
        float sweepAngle = 360f / sliceCount;
        float localAngleFromTop = normalizeDegrees(-finalRotationDeg);
        int idx = (int) Math.floor(localAngleFromTop / sweepAngle);
        if (idx < 0) {
            idx = 0;
        }
        return idx % sliceCount;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}

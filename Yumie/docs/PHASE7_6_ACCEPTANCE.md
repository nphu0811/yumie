# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.6

**Mục tiêu giai đoạn:** Triển khai đầy đủ tính năng gợi ý món ăn "Hôm nay nấu gì?" (`WhatToCookBottomSheet` → `RecommendationResultsActivity` + `RecommendationEngine`) dựa trên dữ liệu thật trên Supabase (`status = 'published'`, nhúng `recipe_ingredients` và `ingredients.ingredient_group`), tuyệt đối không dùng Python Backend hay AI/LLM/RAG.

---

## 1. Các thành phần đã triển khai

- [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java): Bổ sung `getPublishedRecipesForRecommendation(...)` tải 1 lần theo trang (`limit=200&offset=...`) gồm thông tin thẻ món và liên kết nhẹ `recipe_ingredients(is_optional,ingredients(id,ingredient_group))` (không tải nội dung các bước nấu).
- [RecommendationFilter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/RecommendationFilter.java) & [RecommendationResult.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/RecommendationResult.java): Model tiêu chí lọc và kết quả chấm điểm kèm lý do gợi ý.
- [RecommendationEngine.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecommendationEngine.java):
  - Kiểm tra ràng buộc bắt buộc: bữa ăn (`meal_types`), khoảng thời gian (`<15`, `15–30`, `>30` loại `total_minutes IS NULL`), sở thích (`mon_chay`, `is_soup || mon_nuoc`, `mon_man`).
  - Khử trùng lặp nhóm nguyên liệu bằng `Set<String>` và bỏ qua nguyên liệu tùy chọn (`is_optional = true`).
  - Chấm điểm trọng số `matchScore` chuẩn hóa `0..100`, xử lý trường hợp người dùng không chọn tiêu chí nào mà không chia cho 0, giải thích lý do bằng tiếng Việt trung thực (giữ nhãn `"Khoảng ... phút"` nếu `time_is_estimate = true`), tách rõ nhánh fallback `"Gần đúng"` và không bao giờ nới lỏng tiêu chí `Món chay` thành món mặn.
  - Xem chi tiết công thức toán học tại [RECOMMENDATION_ALGORITHM.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/RECOMMENDATION_ALGORITHM.md).
- [WhatToCookBottomSheet.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/WhatToCookBottomSheet.java): Thu thập lựa chọn từ chip thật, hỗ trợ **Đặt lại**, truyền `RecommendationFilter` qua `Intent` sang màn hình kết quả hoặc cập nhật tại chỗ khi mở từ nút **Sửa tiêu chí**.
- [RecommendationResultsAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/RecommendationResultsAdapter.java), [item_recommendation_result.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_recommendation_result.xml), [activity_recommendation_results.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/activity_recommendation_results.xml), [RecommendationResultsActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecommendationResultsActivity.java): Hiển thị danh sách kết quả thật, chip tiêu chí động, trạng thái Loading/Error/Empty trung thực, nút **Đổi gợi ý**, mở chi tiết món và đồng bộ thả tim qua `FavoriteToggleHelper`.

---

## 2. Kết quả kiểm thử Phase 7.6

- **JVM Unit Test ([RecommendationEngineTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/RecommendationEngineTest.java)):** **5/5** test đạt (`timeBandBoundaries_excludeExactBoundariesAndNullTimes`, `ingredientScoring_deduplicatesSameGroupAndExcludesOptionalIngredients`, `veganConstraint_neverRelaxesIntoMeatFallback`, `brothPreference_matchesEitherIsSoupOrMonNuoc`, `noCriteriaSelected_handlesEmptyWeightsWithoutDivisionByZeroAndBoundsScore`).
- **Instrumentation Test ([ExploreAndRecommendationInstrumentedTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/androidTest/java/com/example/yumie/ExploreAndRecommendationInstrumentedTest.java)):** Kiểm thử trên máy ảo `Medium_Phone` với 100 công thức thật từ Supabase và mở thật `RecommendationResultsActivity` tải dữ liệu thành công.

# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.3

**Mục tiêu giai đoạn:** Kết nối màn hình Khám phá (`ExploreFragment`) với kho dữ liệu thật trên Supabase (`status = 'published'`), hỗ trợ tìm kiếm tiếng Việt có dấu / không dấu (`đ`/`Đ`), lọc danh mục và kết hợp bộ lọc AND, phân trang đầy đủ không bỏ sót dữ liệu.

---

## 1. Các thay đổi đã thực hiện

- [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java): Bổ sung phân trang `limit=200` + `offset` đệ quy trong `fetchPublishedPage(...)` để đọc toàn bộ danh sách `published` dù kho công thức vượt 200 hoặc 1000 món.
- [RecipeFilterHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecipeFilterHelper.java):
  - `normalizeVietnamese(String)`: xử lý chữ `đ`/`Đ`, khử dấu Unicode `Normalizer.Form.NFD`, rút gọn khoảng trắng, lowercase `Locale.ROOT`.
  - `filterExploreRecipes(...)`: lọc kết hợp **AND** giữa từ khóa, danh mục (`all`, `breakfast` → `sang`, `lunch` → `trua`, `dinner` → `toi`, `quick` → `totalMinutes != null && <= 30`, `vegan` → `mon_chay`, `soup` → `isSoup || mon_nuoc`) và bộ lọc nhanh (`< 30 phút` với điều kiện `totalMinutes != null && < 30`, độ khó `de`, chi phí `thap`, `Có ảnh`). Không sửa danh sách gốc.
- [item_explore_recipe.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_explore_recipe.xml) & [ExploreRecipeAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/ExploreRecipeAdapter.java): Thẻ công thức dạng lưới 2 cột dùng `PicassoHelper` và `RecipeDisplayHelper`, kèm nút yêu thích đồng bộ.
- [fragment_explore.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_explore.xml) & [ExploreFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ExploreFragment.java): Thay thế toàn bộ thẻ tĩnh mẫu và chip "Phổ biến" giả bằng `RecyclerView` 2 cột thật, chip `Có ảnh`, các trạng thái Loading / DB rỗng / Không khớp bộ lọc (`Xóa bộ lọc` + `Nhờ Yumie gợi ý`) / Lỗi + `Tải lại`, giữ trạng thái khi xoay màn hình và hủy Volley tag trong `onDestroyView()`.
- [MainActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/MainActivity.java) & [HomeFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/HomeFragment.java): Nối thanh tìm kiếm (`etHomeSearch`), nút lọc (`btnHomeFilter`) và 6 nút danh mục trên Home sang `ExploreFragment` qua `openExploreTab(...)`.

---

## 2. Kiểm thử đã chạy

- [ExploreFilterTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/ExploreFilterTest.java): **5/5** JVM unit tests đạt (`normalizeVietnamese`, tìm `pho bo`/`dau hu`/`TRUNG`, biên `< 30` loại `30` và `NULL`, kết hợp AND, không đột biến danh sách gốc).
- [ExploreAndRecommendationInstrumentedTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/androidTest/java/com/example/yumie/ExploreAndRecommendationInstrumentedTest.java): Kiểm tra truy vấn 100 công thức thật từ Supabase và lọc không dấu + AND.

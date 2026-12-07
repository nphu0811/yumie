# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.5

**Mục tiêu giai đoạn:** Cho phép người dùng quản lý công thức cá nhân ("Công thức của tôi" trong `ProfileFragment`), tạo/chỉnh sửa công thức mới kèm ảnh (`AddEditRecipeActivity` + `StorageHelper`) và lưu nguyên tử trạng thái `draft` / `pending` qua RPC `user_save_recipe`.

---

## 1. Các thành phần đã triển khai

### 1.1. SQL Migrations chuẩn bị (chỉ chạy trên Postgres cục bộ, CHƯA chạy trên Supabase thật)
- [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql): Hàm `public.user_save_recipe(...)` (`SECURITY INVOKER`) ghi trọn gói `recipes` + `recipe_ingredients` + `recipe_steps` trong 1 transaction, tuân thủ RLS (`owner_id = auth.uid()`, `source_type = 'user'`, `status IN ('draft', 'pending')`).
- [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql): Chính sách bucket `recipe-images` cho phép user tải ảnh vào `users/<auth.uid()>/<uuid>.(jpg|png|webp)`, cập nhật cả `RESTRICTIVE` guard của migration `003` và giữ nguyên quyền Admin cho `system/`.

### 1.2. Logic Android (Java/XML)
- [IngredientDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/IngredientDAO.java): Tải danh mục nguyên liệu chuẩn hóa (`207+` nguyên liệu) từ `public.ingredients` có phân trang.
- [RecipeFormValidator.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecipeFormValidator.java): Kiểm tra đầy đủ ràng buộc `CHECK` của Schema V2 (`prep_minutes` 0..480, `cook_minutes` 0..1440, `servings` 1..30, `instruction >= 10` ký tự, bắt buộc `>= 1` nguyên liệu và `>= 1` bước khi gửi duyệt `pending`, không bao giờ ghi `total_minutes`).
- [StorageHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/StorageHelper.java): Đọc ảnh qua `ContentResolver`, kiểm tra định dạng PNG/JPG/WebP và kích thước ≤ 5 MB, upload lên `/storage/v1/object/recipe-images/users/<uid>/<uuid>.ext` (chỉ lấy URL công khai sau khi HTTP 200 thành công; báo rõ nếu Supabase Storage chưa chạy migration `006`).
- [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java): Bổ sung `getMyRecipes(...)`, `getMyRecipeById(...)` (đọc cả `draft`/`pending`/`rejected` theo RLS), `saveUserRecipe(...)` gọi `/rest/v1/rpc/user_save_recipe` (xử lý rõ PGRST202/404 nếu chưa chạy migration `005`), và `deleteMyDraftRecipe(...)`.
- [MyRecipesAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/MyRecipesAdapter.java), [ProfileFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ProfileFragment.java), [AddEditRecipeActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AddEditRecipeActivity.java), [RecipeDetailActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecipeDetailActivity.java).

---

## 2. Kết quả kiểm thử Phase 7.5

- **PostgreSQL 18 cục bộ (cô lập `001`..`006` + RLS):** **PASS** (toàn bộ kịch bản: tạo `pending` nguyên tử, rollback khi bước `< 10` ký tự, chặn sửa `published`, chặn user khác xem `pending` hoặc ghi vào `system/`, cho phép sửa/xóa `draft`, Admin duyệt bài vẫn hoạt động chuẩn).
- **JVM Unit Test ([AddEditValidationTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/AddEditValidationTest.java)):** **4/4** test đạt.
- **Tích hợp ghi thật lên Supabase Live (`user_save_recipe` & Storage upload `users/<uid>/...`):** **BLOCKED** cho tới khi người dùng chạy thủ công migration [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql) và [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql) trên Supabase Dashboard.

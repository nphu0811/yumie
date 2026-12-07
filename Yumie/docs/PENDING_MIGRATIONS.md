# YUMIE — DANH SÁCH SQL MIGRATIONS & TRẠNG THÁI TRIỂN KHAI

> [!IMPORTANT]
> Các file SQL migration **không tự động chạy** từ ứng dụng Android hay bộ script test. Mọi thay đổi schema/RPC đều được chuẩn bị sẵn trong `Yumie_Admin/sql/`, kiểm thử tái lập trên **PostgreSQL 18 cục bộ** với phân quyền `anon` / `authenticated` và chính sách RLS đầy đủ trước khi áp dụng lên Supabase Cloud.

---

## 1. Thứ tự cài đặt chuẩn cho môi trường mới (`001` → `008`)

1. Khởi tạo schema & bảng gốc từ Schema V2 (`recipes`, `ingredients`, `recipe_ingredients`, `recipe_steps`, `favorites`, `profiles`, `private.admin_users`).
2. [001_admin_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/001_admin_save_recipe_rpc.sql) — RPC `public.admin_save_recipe(...)` lưu trọn gói công thức cho Admin.
3. [002_admin_review_recipe.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/002_admin_review_recipe.sql) — RPC `public.admin_review_recipe(...)` gốc (giữ nguyên để bảo toàn lịch sử `001–004`, được nâng cấp bởi `007`).
4. [003_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/003_recipe_images_storage.sql) — Cấu hình bucket `recipe-images` và policy Storage gốc cho Admin (`system/`).
5. [004_import_wiki_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/004_import_wiki_recipes.sql) — Import bộ 100 công thức Wiki & nguyên liệu gốc (**chỉ chạy một lần lúc khởi tạo dữ liệu; không chạy lại khi vá lỗi**).
6. [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql) — RPC `public.user_save_recipe(...)`, khóa dòng ảnh `private.verify_and_lock_user_recipe_image(text)` và trigger `private.guard_user_recipe_write()`.
7. [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql) — Policy Storage `users/<auth.uid()>/<uuid>.(jpg|png|webp)` và trigger `BEFORE DELETE` bảo vệ ảnh đang tham chiếu trên `storage.objects`.
8. **[007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql)** — **Migration vá lỗi BUG-2** (chuyển `40001` → `PT409` trên cả `public.user_save_recipe` & `public.admin_review_recipe`, đồng thời đồng bộ `private.guard_user_recipe_write()`).
9. **[008_social_login_profiles_and_identity_guard.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/008_social_login_profiles_and_identity_guard.sql)** — **Migration Phase 8.3** nâng cấp trigger `public.profiles` hỗ trợ metadata OAuth (`full_name`/`name`/`avatar_url`/`picture`), chỉ chấp nhận URL avatar `https://`, fallback an toàn khi thiếu email và đồng bộ khi liên kết danh tính hợp lệ mà không tạo profile trùng.

---

## 2. Chi tiết & Trạng thái trên Supabase thật (`005` → `008`)

### A. [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql)
- Tạo `public.user_save_recipe(...)` (`SECURITY INVOKER`, trả `jsonb { id, updated_at, status }`) thực thi idempotent create (`p_recipe_id`) và optimistic concurrency (`p_expected_updated_at`).
- Khóa hàng `storage.objects` bằng `private.verify_and_lock_user_recipe_image(text)` (`SECURITY DEFINER`, `set search_path = ''`) để tuần tự hóa với xóa ảnh đồng thời.
- **Trạng thái Supabase thật:** Đã triển khai và được nâng cấp đầy đủ bởi **`007_fix_rpc_conflict_sqlstate.sql`**.

### B. [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql)
- Policy upload `users/<auth.uid()>/...` (`x-upsert=false`), gỡ quyền `UPDATE` của user thường, trigger `BEFORE DELETE` trên `storage.objects` ném `SQLSTATE 23503` nếu ảnh còn được tham chiếu trong `public.recipes`.
- **Trạng thái Supabase thật:** Đã triển khai và xác nhận qua bộ kiểm thử bảo mật RLS/Storage `SEC-01..SEC-13` cũng như tái kiểm thử `BUG-3`.

### C. [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) *(ĐÃ TRIỂN KHAI & XÁC NHẬN LIVE)*
- **Vấn đề xử lý (`BUG-2`):** Chuyển lỗi xung đột nghiệp vụ chủ động trong `public.user_save_recipe(...)` và `public.admin_review_recipe(...)` từ `SQLSTATE 40001` sang **`SQLSTATE PT409`** (tránh PostgREST lặp retry >45 giây) và đồng bộ `private.guard_user_recipe_write()`.
- **Bảo toàn ràng buộc:** Giữ nguyên chữ ký hàm, `SECURITY INVOKER`, `set search_path = ''`, phân quyền `EXECUTE`, xử lý `serialization_failure` thật của PostgreSQL, không đụng dữ liệu `004`, không làm suy yếu `006`.
- **Trạng thái kiểm thử:**
  - PostgreSQL `18.4` cục bộ: **PASS** (`PG_REGRESSION_EXIT=0`, `PG_CONCURRENCY_EXIT=0`).
  - Supabase thật & Admin Web Playwright ([live-007-pt409-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/live-007-pt409-results.json)): **PASS** (`user_save_recipe` trùng UUID trả `HTTP 409 / PT409` trong `273ms`, sai `p_expected_updated_at` trả `409 / PT409` trong `235ms`, `admin_review_recipe` xung đột trả `409 / PT409` trong `311ms`, Admin Web Approvals cảnh báo tải lại và không tự retry).

### D. [008_social_login_profiles_and_identity_guard.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/008_social_login_profiles_and_identity_guard.sql) *(ĐÃ TRIỂN KHAI & XÁC NHẬN LIVE)*
- **Nội dung cuối cùng (đã đồng bộ local với bản chạy trên Supabase Cloud):** `private.extract_oauth_avatar_url(jsonb)` chỉ chấp nhận URL avatar giao thức **`https://`** (`v_url !~* '^https://\S+$'`), độ dài `<= 2048`. Trigger `yumie_on_auth_user_created` và `yumie_on_auth_user_updated` tạo đúng `1` dòng `public.profiles` và giữ nguyên tên/avatar tùy chỉnh khi đồng bộ metadata OAuth.
- **Trạng thái kiểm thử:**
  - PostgreSQL `18.4` cục bộ (`phase8-postgres-regression.sql` Group 4): **PASS** (xác nhận từ chối `http://` và `javascript:`, nhận `https://`, không tạo trùng profile).
  - Supabase thật (Google Login live, [google-live-checklist.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/google-live-checklist.json)): **PASS** (`1` dòng `public.profiles`, `display_name` đọc từ Google metadata, `avatar_url` HTTPS `lh3.googleusercontent.com`; đăng nhập lại giữ nguyên `1` dòng).

---

## 3. Lưu ý vận hành

- Không chạy lại [004_import_wiki_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/004_import_wiki_recipes.sql) trên cơ sở dữ liệu đã có bộ 100 công thức Wiki.
- Toàn bộ migrations `001`–`008` đã hoàn tất cho phạm vi MVP Phase 8; chưa có migration Phase 7.7 / Phase 9 (`pgvector` / AI).

# YUMIE — PHASE 9.2: ADMIN WEB OVERHAUL & KIỂM DUYỆT CỘNG ĐỒNG SAU KHI ĐĂNG

**Ngày cập nhật:** 08/12/2026  
**Phạm vi:** Gỡ bỏ luồng duyệt trước (*Duyệt công thức* / `pending`), tách biệt hoàn toàn **Kho công thức Wiki** (`source_type = 'wiki'`) và **Kiểm duyệt cộng đồng** (`source_type = 'user'`, `status = 'published'`, `visibility = 'public'`), cô lập tuyệt đối công thức **Riêng tư (`private`)** của người dùng.

---

## 1. Các thay đổi đã triển khai trong `Yumie_Admin`

1. **Gỡ bỏ luồng duyệt trước:**
   - Xóa `Yumie_Admin/pages/approvals.html`, `Yumie_Admin/js/approvals.js`, `Yumie_Admin/js/approval-dao.js`.
   - Loại bỏ liên kết *Duyệt công thức* trên toàn bộ sidebar ([index.html](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/index.html), `pages/recipes.html`, `pages/recipe-form.html`, `pages/ingredients.html`, `pages/users.html`) và thay bằng **Kiểm duyệt cộng đồng** (`pages/community.html`).
   - Gỡ bỏ `public.admin_review_recipe(...)` trong [010_public_private_community_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/010_public_private_community_recipes.sql).
2. **Trang Kiểm duyệt cộng đồng ([community.html](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/pages/community.html), [community-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/community-dao.js), [community.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/community.js)):**
   - **Tab Công thức Công khai:** chỉ truy vấn công thức cộng đồng `source_type = 'user'`, `status = 'published'`, `visibility = 'public'`; chỉ đọc `display_name` của tác giả (tuyệt đối không lộ `email`, `phone`, `birth_date` hay bài `private`/`draft`).
   - **Không cho Admin sửa bài cộng đồng:** không có nút/liên kết *Sửa* trong danh sách và khung xem chi tiết; nếu mở trực tiếp [recipe-form.html](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/pages/recipe-form.html) với `?id=<user_recipe>`, biểu mẫu khóa chỉ đọc và chặn lưu.
   - **Gỡ công thức vi phạm (`admin_remove_public_recipe`):** kiểm tra `PT409` (`updated_at`), giữ lý do gỡ (`moderation_note`), yêu cầu Admin tải lại khi xung đột hoặc khi tác giả vừa tự chuyển sang Riêng tư, **tuyệt đối không tự retry**.
   - **Tab Lịch sử đã gỡ (`admin_list_removed_community_recipes`):** chỉ liệt kê bài từng Công khai đã bị gỡ (`status = 'removed'`); công thức Riêng tư cá nhân vẫn ẩn theo RLS.
   - Khi DB Supabase Cloud chưa chạy `009`–`010` (`42703` / `PGRST202`), giao diện hiển thị thông báo rõ ràng, không sập trang và không báo giả thành công.
3. **Kho công thức Wiki ([recipes.html](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/pages/recipes.html), [recipes.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/recipes.js), [recipe-form.html](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/pages/recipe-form.html), [recipe-form.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/recipe-form.js), [recipe-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/recipe-dao.js)):**
   - Lọc theo `source_type = 'wiki'` + `category` + trạng thái Wiki (`published` / `draft`).
   - Form soạn thảo bổ sung trường **Danh mục món ăn (`category`)** với `8` giá trị hợp lệ, chỉ cho phép `source_type = 'wiki'` và gửi `p_category` qua `admin_save_recipe(...)` (có fallback an toàn trên `PGRST202` nếu DB Cloud chưa nâng cấp `009`–`010`).
4. **Tổng quan Dashboard ([dashboard-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/dashboard-dao.js), [dashboard.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/dashboard.js), [navigation.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/navigation.js), [auth-guard.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/auth-guard.js)):**
   - Thay KPI *Đang chờ duyệt* bằng **Cộng đồng Công khai**, cập nhật bảng **Công thức Wiki mới nhất** và danh sách **Cộng đồng Công khai gần đây**.

---

## 2. Kết quả kiểm thử Phase 9.2

| Hạng mục kiểm thử | Môi trường / Lệnh chạy | Kết quả | Chi tiết |
| --- | --- | --- | --- |
| **PostgreSQL 18.4 Regression (`001`–`012` + Rollback)** | `psql -h 127.0.0.1 -p 55481 -U yumie_qa -d yumie_final -f Yumie_Admin/tests/phase9-postgres-regression.sql` | **PASS (`exit 0`)** | `PHASE9_SQL_REGRESSION_AND_ROLLBACK_PASS`: xác nhận Admin bị chặn đọc Private/Draft/Removed (`0` dòng), chặn gọi `admin_save_recipe` với `source_type='user'` (`42501`), chặn sửa trực tiếp dòng `user`, `admin_remove_public_recipe` trả `PT409` khi xung đột và gỡ đúng về `removed`, `admin_list_removed_community_recipes` ẩn bài Private. |
| **Admin Web Unit & JSDOM Tests** | `node --test Yumie_Admin/tests/phase4.test.cjs Yumie_Admin/tests/phase5.test.cjs Yumie_Admin/tests/phase5-auth.test.cjs` | **PASS (53/53)** | `0` fail: kiểm tra 26 tham số `admin_save_recipe` + `p_category`, chặn edit bài user, DAO Community chỉ lọc Public + `display_name`, gỡ bài `PT409` không retry, XSS-safe DOM, Storage validation. |
| **Admin Web Browser (Playwright Edge)** | `node Yumie_Admin/tests/phase5-browser.cjs` (`1440px` & `390px`) | **PASS (`exit 0`)** | Không tràn ngang, không lỗi JS/console trên Dashboard, Community (`public` + gỡ vi phạm + reason), Users, Wiki Recipe Form + Upload/Cleanup mô phỏng. |
| **Admin Web Live trên Supabase Cloud (`admin_remove_public_recipe`)** | Supabase Cloud hiện mới có `001`–`008` | **BLOCKED** | Chưa thể kiểm thử RPC/RLS mới (`009`–`012`) trên Supabase Cloud cho tới khi người dùng review & triển khai migration ([PENDING_MIGRATIONS.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PENDING_MIGRATIONS.md)). |

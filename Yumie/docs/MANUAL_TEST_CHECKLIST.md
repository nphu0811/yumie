# YUMIE — DANH SÁCH KIỂM THỬ THỦ CÔNG (TÀI KHOẢN THƯỜNG & ADMIN WEB)

Do cấu hình Supabase Auth thật đang bật **`mailer_autoconfirm = false`**, sinh viên/người kiểm thử thực hiện các bước sau trên Supabase SQL Editor và thiết bị hoặc máy ảo trước khi nghiệm thu trực tiếp:

---

## Phần A — Chuẩn bị Supabase trước khi test ghi dữ liệu Phase 7.5 & bản vá Phase 8.2

1. Mở **Supabase Dashboard** → **SQL Editor**.
2. Kiểm tra các migration `001`–`004` (bao gồm [003_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/003_recipe_images_storage.sql)) đã tồn tại trên dự án.
3. Chạy [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql).
4. Chạy [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql).
5. Chạy [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) để cập nhật `user_save_recipe` và `admin_review_recipe` sang `PT409` + đồng bộ khóa ảnh cho `guard_user_recipe_write` (chỉ áp dụng lên Supabase thật sau khi xác nhận triển khai).

---

## Phần B — Kiểm thử tài khoản thường (Email xác minh thật)

| STT | Kịch bản kiểm thử | Kết quả kỳ vọng |
| --- | --- | --- |
| B1 | Mở app → chuyển sang Đăng ký tài khoản với email thật mới + Tên hiển thị + Mật khẩu. | Hộp thoại yêu cầu xác minh email; không tự đánh dấu đã đăng nhập trước khi bấm link email. |
| B2 | Đăng nhập lại ngay **trước khi** bấm link trong email. | Báo lỗi rõ ràng yêu cầu xác minh email; không vào `MainActivity`. |
| B3 | Mở email xác nhận → bấm link xác minh → quay lại app đăng nhập đúng email + mật khẩu. | Vào `MainActivity`; tab **Cá nhân** tải đúng `display_name` từ `public.profiles` và hiển thị email thật; Logcat không chứa token/mật khẩu. |
| B4 | Tắt app hoàn toàn (`Force stop` / Recents) rồi mở lại app. | Vào thẳng `MainActivity` bằng phiên mã hóa `AndroidKeyStore` / `refresh_token`. |
| B5 | Nhấn thả tim một món trên **Home** → chuyển sang **Khám phá** → mở **Chi tiết món** → mở tab **Yêu thích**. | Trạng thái trái tim đồng bộ tức thì; tab **Yêu thích** hiển thị đúng món vừa lưu; nhấn đúp nhanh không gây lỗi trùng khóa. |
| B6 | Bỏ tim một món trên **Yêu thích** → quay lại **Home** và **Khám phá**. | Món biến mất khỏi danh sách Yêu thích và tim trên Home/Khám phá chuyển rỗng ngay lập tức. |
| B7 | Tab **Cá nhân** → **Thêm món ăn mới** → chọn ảnh từ thư viện, nhập tên, nguyên liệu, bước (`>= 10` ký tự) → bấm **Lưu nháp**. | Báo lưu nháp thành công; xuất hiện trong mục **Công thức của tôi** với huy hiệu **Bản nháp**; **KHÔNG** xuất hiện trên Home/Khám phá công khai. |
| B8 | Mở lại công thức Nháp → sửa nội dung → thử ngắt mạng / giả lập timeout khi bấm **Gửi duyệt** → bật lại mạng → bấm Lưu / Đối chiếu. | Không tạo công thức trùng trên Supabase; đối chiếu theo UUID trả về bản ghi đã lưu hoặc giữ nguyên dữ liệu để lưu tiếp; huy hiệu đổi sang **Chờ duyệt**; nút Sửa/Xóa nháp bị khóa đối với bài `pending`. |
| B9 | Tạo một nháp khác có ảnh mới → thử hủy không lưu hoặc đổi sang ảnh khác → xóa nháp. | Ảnh nháp không gắn vào bài được dọn sạch trên Storage (có xác nhận qua list); sau khi xóa nháp, bản ghi biến mất khỏi `public.recipes`. |
| B10 | Bấm **Đăng xuất** → bấm nút **Back** hệ thống → thử đăng nhập bằng tài khoản thường thứ hai (User B). | Đóng hết `MainActivity`, không thể quay lại màn hình riêng tư; User B **không** thấy bài Nháp/Chờ duyệt, nhật ký ảnh tạm, hoặc Yêu thích của User A. |

---

## Phần C — Kiểm thử nối tiếp Admin Web (`Yumie_Admin`) & RLS Phase 5

| STT | Kịch bản kiểm thử | Kết quả kỳ vọng |
| --- | --- | --- |
| C1 | Đăng nhập `Yumie_Admin` bằng tài khoản Admin thật → mở **Duyệt công thức**. | Nhìn thấy công thức **Chờ duyệt** vừa gửi từ Android ở bước B8 kèm nguyên liệu, bước nấu và ảnh (nếu có). |
| C2 | Thử đăng nhập `Yumie_Admin` bằng tài khoản thường ở Phần B. | Bị chặn vào trang quản trị (`my_admin_status() = false`). |
| C3 | Trên Admin Web (tài khoản Admin), bấm **Từ chối (Reject)** một bài test → User A mở lại trên Android để **Chỉnh sửa và Gửi duyệt lại**. | Trên Android huy hiệu đổi thành **Bị từ chối** (`rejected`), mở lại form giữ nguyên dữ liệu và gửi duyệt lại thành công với `p_expected_updated_at` khớp; nếu cố lưu đè khi Admin đã duyệt song song sẽ báo xung đột phiên bản (`PT409` / HTTP `409`, tương thích ngược `40001`). |
| C4 | Trên Admin Web (tài khoản Admin), bấm **Duyệt & Xuất bản** công thức của bước B8 / C3. | Thành công; quay lại Android tab **Home** / **Khám phá** kéo tải lại thấy công thức mới xuất hiện công khai; tab **Cá nhân** đổi huy hiệu thành **Đã duyệt** (`published`). |
| C5 | **Dọn dữ liệu test sau khi nghiệm thu xong:** Xóa bài test trên Admin Web/SQL và kiểm tra `favorites` + `recipe-images/users/...` sạch dữ liệu thử nghiệm. | Kho dữ liệu quay lại đúng trạng thái sạch sau nghiệm thu. |

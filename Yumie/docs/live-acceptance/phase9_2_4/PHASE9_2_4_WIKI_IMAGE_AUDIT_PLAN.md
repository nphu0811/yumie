# Phase 9.2.4 — Báo Cáo Audit Ảnh Công Thức Wiki & Kế Hoạch Khôi Phục

## 1. Kết quả kiểm tra 100 công thức Wiki (Chỉ đọc)
- **59 công thức** có URL Wikimedia: tải được HTTP 200, giải mã PIL thành công 59/59, kiểm tra trực quan 3 contact sheets khớp đúng món.
- **41 công thức** có `image_url = null` (`EMPTY_OR_NULL`). Không có ca 404, 403, timeout, non-image hoặc sai món trong 59 URL hiện có.

## 2. Kết quả tìm ảnh thay thế mở & kiểm định trực quan
- Trong 41 công thức thiếu ảnh, đã tìm và xác minh trực quan **7 ảnh thay thế** đúng món ăn với giấy phép mở hợp lệ (`CC BY 2.0`, `CC BY-SA 2.0`, `CC BY-SA 4.0`) cùng đầy đủ tác giả & URL nguồn (`#14, #15, #30, #59, #64, #72, #100`).
- **34 công thức** còn lại không có ảnh mở khớp chính xác đúng món ăn (từ chối dùng ảnh món khác, ảnh có thịt cho món chay, ảnh nguyên liệu sống hoặc menu); danh sách chi tiết nằm tại `wiki_unrecoverable_recipes_report.md` để chủ đồ án quyết định giữ với placeholder hay xóa.

## 3. Kế hoạch lưu ổn định lên bucket `recipe-images` (Chờ phê duyệt)
- Tổng số ảnh đã nén sẵn sang chuẩn WebP cục bộ: **66 ảnh** (59 hiện có + 7 khôi phục mới).
- Kích thước trung bình sau nén: **107.8 KB/ảnh** (tổng ~6.95 MB).
- Định danh object riêng theo UUID công thức: `system/<recipe_id>.webp` trong bucket `recipe-images` (không đụng `user-recipe-images`).
- Quy trình an toàn trong `Yumie_Admin/scripts/apply-wiki-image-migration-924.mjs`: upload từng ảnh -> kiểm tra HTTP GET & MIME/size tải được từ CDN -> chỉ sau đó mới `UPDATE public.recipes` (`image_url`, `image_source_url`, `image_license`, `image_author`); kèm script khôi phục `Yumie_Admin/sql/rollback/rollback_924_wiki_images.sql`.

# Nghiệm thu Supabase thật — Giai đoạn 5

Ngày ghi nhận: 02/12/2026. Thực hiện theo checklist và tài khoản Admin do chủ dự án cung cấp. Không ghi mật khẩu, access token hay refresh token trong báo cáo hoặc source code.

**Kết quả: 9/10 mục đạt trên Supabase thật; 1 mục chưa kiểm thử do chưa có tài khoản thường. Không có mục thất bại sau khi hoàn tất lượt kiểm tra.**

## Checklist yêu cầu

| Mục | Kết quả | Bằng chứng |
|---|---|---|
| Dashboard hiển thị số liệu thật | Đạt | Trước test: UI/API cùng trả 0 recipes, 0 ingredients, 1 profile. Khi có dữ liệu: 3 recipes gồm 1 draft, 1 published, 1 rejected, 0 pending; UI khớp API. |
| Users hiển thị đúng hồ sơ | Đạt | Hồ sơ hiển thị khớp public.profiles của tài khoản hiện tại. Khi có dữ liệu, số recipe là 3 và drawer có đúng 3 recipe theo owner. |
| Thêm công thức có upload ảnh | Đạt | Tạo qua form thật, upload PNG tự tạo vào recipe-images, lưu nháp qua RPC 001 và đọc lại recipe/nguyên liệu/bước nấu. |
| F5 vẫn thấy công thức và ảnh | Đạt | Reload trang, đợi ảnh tải hoàn tất: title, public URL, ảnh 64×64, tác giả/giấy phép đều còn đúng; source_type vẫn bị khóa. |
| Chỉnh sửa công thức | Đạt | Đọc lại cùng UUID sau khi sửa title, thời gian nấu và bước nấu. total_minutes=20; owner_id, source_type và URL ảnh giữ nguyên. |
| Duyệt công thức pending | Đạt | Tạo pending TEST qua DAO, duyệt bằng giao diện và xác nhận. RPC thật đổi sang published; owner/source giữ nguyên. |
| Từ chối công thức pending | Đạt | Pending TEST khác được từ chối qua giao diện; đọc lại rejected, owner/source giữ nguyên. |
| Chặn xóa ảnh đang được sử dụng | Đạt | Cả 3 recipe TEST tham chiếu cùng ảnh. Gọi trực tiếp Storage remove bằng Admin trả 0 object bị xóa; list xác nhận ảnh vẫn tồn tại. |
| Chặn tài khoản thường gọi RPC Admin và upload ảnh | **Chưa kiểm thử thật** | Chủ dự án xác nhận chưa có tài khoản thường. Không tạo account mới và không dùng anonymous để thay thế ca authenticated non-admin. |
| Dọn toàn bộ dữ liệu kiểm thử | Đạt | Xóa 3 recipe qua giao diện, kiểm tra 0 dòng con; xóa 1 ingredient và 1 object Storage. Counts cuối giống ban đầu; profile gốc được giữ nguyên. |

## Điều kiện và cách thực hiện

- Web chạy local tại `http://127.0.0.1:5500/login.html`; API/Auth/Storage dùng dự án Supabase thật đã cấu hình trong source.
- Đăng nhập bằng giao diện thật, xác minh `my_admin_status() = true`. Không thay Auth Guard, không mock HTTP/Auth trong lượt này.
- Browser plugin vẫn thiếu runtime `browser-service.mjs`, nên dùng một cửa sổ Microsoft Edge riêng qua Playwright, không dùng profile trình duyệt cá nhân. Các thao tác form, reload, dialog duyệt/từ chối và xóa recipe được thực hiện trên giao diện đang chạy.
- Trước khi tạo dữ liệu, lời gọi thăm dò RPC review với UUID không tồn tại trả `P0002`; list Storage thành công. Sau đó các thao tác duyệt/upload thật đều thành công. RPC review và bucket đã sẵn sàng trên dự án thật tại thời điểm kiểm tra. Trợ lý **không chạy migration** trong lượt này.
- Dùng API/DAO đọc lại để đối chiếu kết quả sau thao tác UI. Hai pending TEST được tạo qua DAO để đưa dữ liệu vào hàng đợi, vì form hiện có nút Nháp/Xuất bản.
- Ảnh PNG 64×64 được tạo riêng với chữ TEST, không dùng ảnh người dùng hay ảnh ngoài có vấn đề bản quyền.
- Ảnh được dùng chung bởi 3 recipe TEST để kiểm tra chính sách bảo vệ tham chiếu. Không sửa/xóa dữ liệu có sẵn.

## Kiểm tra anonymous riêng

Đã gửi request không có phiên đăng nhập, chỉ dùng publishable key:

- `admin_review_recipe`: HTTP **401**, SQLSTATE **42501**.
- Upload PNG hợp lệ với path UUID hợp lệ vào recipe-images: HTTP **400**, `Unauthorized`, thông báo `new row violates row-level security policy`.
- Admin kiểm tra lại bằng Storage list: path thăm dò upload anonymous không tồn tại.

Đây là bằng chứng chặn anonymous thật, **không phải bằng chứng chặn tài khoản thường đã đăng nhập**. Phần authenticated non-admin vẫn chỉ có kiểm thử PostgreSQL/RLS cục bộ ở báo cáo trước, chưa đủ để đánh dấu đạt thật.

## Đánh dấu và dọn dữ liệu

Marker của lượt thử: `[YUMIE_P5_LIVE_5a1c8e6d-0c8d-464d-a446-3441159fcc44]`.

Nhật ký UUID/path và kết quả từng bước ở `docs/phase5-live-results.json`, không chứa thông tin đăng nhập. Chỉ dọn dữ liệu có marker và các UUID/path được ghi nhận trong lượt này.

Kết quả xác minh sau cleanup:

| Tài nguyên | Còn lại thuộc lượt thử |
|---|---:|
| recipes | 0 |
| recipe_ingredients | 0 |
| recipe_steps | 0 |
| ingredients | 0 |
| Object Storage đã upload | 0; đã xóa 1 object bằng Storage API sau khi gỡ hết reference |
| Object từ upload anonymous | 0 |

Toàn database sau cleanup: **0 recipes, 0 ingredients, 1 profile**, khớp baseline. Không xóa profile hoặc tài khoản Admin.

## Giới hạn còn lại

- Chưa có tài khoản thường nên chưa hoàn tất ca authenticated non-admin thật. Cần dùng một tài khoản thường sẵn có để gọi RPC và upload bằng phiên của chính tài khoản đó, rồi xác nhận bị từ chối và dọn path TEST nếu có hành vi bất thường.
- Các recipe TEST đều do Admin hiện tại tạo; không có hồ sơ thứ hai để nghiệm thu thật trường hợp Admin sửa/duyệt recipe thuộc người dùng khác. Giữ owner/source của các recipe vừa tạo đã được xác nhận thật.
- Chỉ có một profile, nên lượt này xác minh hồ sơ, số lượng và danh sách recipe đúng owner; chưa có dữ liệu thật để nghiệm thu phân trang nhiều hồ sơ. Phân trang đã có kiểm thử mô phỏng trước đó.
- Lượt này không tạo lỗi transaction/RPC hoặc ngắt mạng có chủ đích để kiểm tra rollback/cleanup upload thất bại trên Supabase thật. Các ca đó vẫn là kết quả cục bộ/mô phỏng trong `PHASE5_ACCEPTANCE.md`, không được tự nâng thành đạt thật.

Các chức năng trong checklist đã đạt có thể nghiệm thu riêng; chưa chốt toàn bộ yêu cầu phân quyền authenticated non-admin trên Supabase thật.

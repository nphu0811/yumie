# Nghiệm thu Giai đoạn 4 — 02/12/2026

**Trạng thái: đã hoàn thiện phần code và đạt kiểm thử cục bộ; chưa ký nghiệm thu toàn bộ trên Supabase thật.** Chưa có phiên Admin/tài khoản thường đã đăng nhập để chạy CRUD và kiểm tra RLS thật. Việc chạy migration thành công do chủ dự án xác nhận không thay thế các ca kiểm thử đó.

## 1. SQL và 25 tham số RPC

Đã đọc `C:/Users/admin/Downloads/001_admin_save_recipe_rpc_reviewed.sql` và so với `sql/001_admin_save_recipe_rpc.sql`. Hai file trùng từng byte, cùng SHA-256:

`74260344EC993820B7670C459B9BFA9CA355BC9A924CDA76DEC6266021877BAD`

Không chỉnh sửa hai file migration. Kiểm thử tự động đối chiếu tên, thứ tự và giá trị của toàn bộ 25 tham số với đối tượng truyền vào `client.rpc('admin_save_recipe', rpcParams)` trong `js/recipe-dao.js`:

| # | Tham số SQL | Kiểu SQL | Trường payload trong DAO |
|---|---|---|---|
| 1 | p_recipe_id | uuid | id hoặc null |
| 2 | p_title | text | title |
| 3 | p_description | text | description hoặc null |
| 4 | p_image_url | text | image_url hoặc null |
| 5 | p_prep_minutes | integer | prep_minutes |
| 6 | p_cook_minutes | integer | cook_minutes |
| 7 | p_servings | integer | servings |
| 8 | p_difficulty | text | difficulty hoặc null |
| 9 | p_meal_types | text[] | meal_types |
| 10 | p_dish_type | text | dish_type |
| 11 | p_is_soup | boolean | Boolean(is_soup) |
| 12 | p_cost_level | text | cost_level hoặc null |
| 13 | p_tips | text | tips hoặc null |
| 14 | p_time_is_estimate | boolean | Boolean(time_is_estimate) |
| 15 | p_source_type | text | source_type |
| 16 | p_status | text | status |
| 17 | p_source_url | text | source_url hoặc null |
| 18 | p_source_author | text | source_author hoặc null |
| 19 | p_source_license | text | source_license hoặc null |
| 20 | p_source_changes | text | source_changes hoặc null |
| 21 | p_image_source_url | text | image_source_url hoặc null |
| 22 | p_image_author | text | image_author hoặc null |
| 23 | p_image_license | text | image_license hoặc null |
| 24 | p_ingredients | jsonb | ingredients hoặc [] |
| 25 | p_steps | jsonb | steps hoặc [] |

Các trường nguyên liệu: `ingredient_id, quantity_text, note, is_optional`; bước nấu: `title, instruction`. SQL tự gán `position` và `step_number` từ 1 theo thứ tự mảng. Không có `p_owner_id` hoặc `p_total_minutes`. PostgREST ánh xạ theo tên; kiểm tra thứ tự là kiểm tra bổ sung. Mã kiểu JavaScript được kiểm tra qua payload thực và kết quả PostgreSQL cục bộ; schema triển khai thật cần xem bằng `sql/phase4_verify_readonly.sql` hoặc chạy bộ live.

## 2. Khóa nguồn và giữ chủ sở hữu khi sửa

`js/recipe-form.js` khóa select nguồn khi tải công thức đã tồn tại và ngay sau lần lưu đầu tiên. Payload dùng nguồn gốc đã nạp, kể cả khi giá trị DOM bị thay đổi; đặt lại biểu mẫu tạo mới sẽ mở khóa. SQL khóa dòng bằng `FOR UPDATE`, từ chối đổi nguồn với `22023`, đọc owner gốc và không gán lại `owner_id`/`source_type` trong UPDATE. DAO không nhận quyền thay owner từ frontend.

Kiểm thử DOM đã đạt. Kiểm thử SQL cục bộ đã đổi danh tính Admin giữa tạo và sửa, xác nhận owner giữ nguyên. Chưa thực hiện tình huống hai Admin thật trên Supabase.

Đã bổ sung phân loại `22023` thành lỗi validation và `P0002` thành không tìm thấy. Form chặn hơn 100 nguyên liệu/bước như RPC. Nếu tải dữ liệu sửa hoặc danh mục nguyên liệu thất bại, form không âm thầm biến thành tạo mới; các nút lưu bị khóa và thông báo lỗi vẫn hiện.

## 3. Lưu nháp, xuất bản, sửa, xóa công thức

| Kiểm tra | Kết quả đã chạy | Supabase thật với Admin |
|---|---|---|
| Nháp rỗng nguyên liệu/bước | Đạt, DOM + DAO mô phỏng | Chưa chạy |
| Nháp đủ dữ liệu, total_minutes tự tính | Đạt, PostgreSQL cục bộ | Chưa chạy |
| Xuất bản thiếu nguyên liệu hoặc bước | Bị chặn ở form và SQL cục bộ | Chưa chạy |
| Xuất bản đủ dữ liệu | Đạt, DOM/DAO + SQL cục bộ | Chưa chạy |
| Sửa cùng ID, thay danh sách con, đổi thứ tự bước | Đạt, DOM/DAO + SQL cục bộ | Chưa chạy |
| Xóa recipe và cascade dữ liệu con | Đạt trên fixture cục bộ; DAO xử lý xóa 0 dòng đúng | Chưa xác minh FK/cascade thật |
| RPC lỗi, giữ dữ liệu nhập và cho thử lại | Đạt, DOM + Edge với API mô phỏng | Chưa chạy |

Ảnh chụp form ở 1440px và 390px nằm trong `docs/phase4-form-1440.png` và `docs/phase4-form-390.png`. Đã xem cả hai ảnh. Edge headless không có lỗi JavaScript hay tràn ngang trong các trạng thái đã chạy. Auth và phản hồi Supabase ở lần chạy trình duyệt này được mô phỏng; toast có chữ Supabase trong ảnh không phải chứng cứ lưu thật. Không dùng profile/phiên đăng nhập cá nhân. Browser plugin lỗi thiếu `browser-service.mjs`; lần kiểm tra này dùng Edge cục bộ qua Playwright làm phương án thay thế.

## 4. CRUD nguyên liệu

Đã kiểm thử DAO với phản hồi mô phỏng: tạo, đọc, lọc nhóm/từ khóa, sửa không ghi đè created_by, loại chính bản ghi đang sửa khỏi kiểm tra trùng tên, chặn tên trùng không phân biệt hoa/thường, chặn xóa nguyên liệu đang dùng và xử lý lỗi FK nếu dữ liệu thay đổi giữa kiểm tra và xóa. Kiểm tra usage trước khi xóa chỉ là tiện ích giao diện; FK/RLS thật vẫn phải bảo vệ dữ liệu.

CRUD nguyên liệu trên Supabase thật chưa chạy. Bộ live dùng DAO thực và đọc lại sau tạo/sửa/xóa; không ghi trực tiếp dữ liệu ứng dụng ngoài các bản ghi TEST.

## 5. Tính đồng bộ trong một transaction

DAO chỉ gửi một request RPC, không gửi INSERT/UPDATE rời cho ba bảng. SQL nguyên bản được chạy trên PostgreSQL/WASM cục bộ (PGlite) với fixture schema tối thiểu, tạo riêng trong bộ nhớ. Đã xác nhận recipes + recipe_ingredients + recipe_steps cùng được lưu, số thứ tự đúng, UPDATE thay thế dữ liệu con và không sinh trùng.

Fixture là mô phỏng môi trường Supabase: các bảng/ràng buộc và `auth.uid()/private.is_admin()` được dựng phục vụ kiểm thử; không phải schema, RLS, trigger hay hàm xác thực thật. Không được suy kết quả này thành nghiệm thu RLS/transaction trên Supabase thật.

## 6. Rollback khi RPC thất bại

Đã chạy SQL nguyên bản trên fixture PostgreSQL cục bộ:

- UPDATE parent, xóa con cũ, chèn nguyên liệu đầu hợp lệ, nguyên liệu tiếp theo lỗi FK `23503`: ảnh chụp dữ liệu của cả ba bảng trước/sau giống nhau.
- UPDATE parent, thay nguyên liệu, chèn bước đầu hợp lệ, bước tiếp theo chỉ có `short`, lỗi CHECK `23514`: toàn bộ dữ liệu/ID con cũ được khôi phục.
- Hai tình huống tương tự ở nhánh tạo mới: số lượng bản ghi cả ba bảng không tăng, không còn parent/con dở dang.

SQL không nuốt exception và không chia thành nhiều request. Bộ live đã có đủ bốn ca rollback tương ứng nhưng chưa chạy thật. Kiểm tra rollback tạo mới ở live đọc lại tiêu đề TEST; kiểm tra orphan đầy đủ phụ thuộc FK thực đã xác minh trong SQL read-only và ca xóa/cascade.

## 7. Phân quyền RPC Admin

**Đã gọi Supabase thật** `POST /rest/v1/rpc/admin_save_recipe` bằng publishable key hiện có, đủ 25 tham số hợp lệ, không có phiên đăng nhập. Kết quả: HTTP **401**, SQLSTATE **42501**, `permission denied for function admin_save_recipe`. Không có thao tác ghi thành công, không tạo tài khoản kiểm thử.

**Chưa chạy thật:** tài khoản thường đã đăng nhập. Không được dùng kết quả anonymous để thay thế ca authenticated non-admin. Kiểm thử cục bộ đã xác nhận guard `private.is_admin() = false` làm hàm nguyên bản trả `42501`; hàm kiểm tra quyền trong fixture là giả lập.

SQL cấp EXECUTE cho `authenticated`, nên tài khoản thường có thể gửi request đến RPC nhưng phải bị chặn trong thân hàm. `SECURITY INVOKER` tiếp tục chịu quyền bảng/RLS. Cần kiểm tra bằng phiên thật; chạy SQL Editor dưới quyền quản trị dự án không chứng minh được ca này.

## 8. Tự kiểm thử bằng Admin thật, không chia sẻ mật khẩu

1. Tại thư mục dự án, chạy `python -m http.server 5500 --bind 127.0.0.1`. Đây chỉ là server file tĩnh phục vụ kiểm thử, không triển khai Python Backend.
2. Mở `http://127.0.0.1:5500/login.html`, tự đăng nhập tài khoản Admin. Sau đó mở `http://127.0.0.1:5500/tests/phase4-live.html` trên cùng trình duyệt/địa chỉ. Có thể tự đăng nhập trực tiếp tại trang kiểm thử. Không gửi mật khẩu hoặc token cho trợ lý.
3. Trang kiểm thử hiển thị phiên Admin sẵn sàng. Bấm **Chạy bộ kiểm thử Admin thật**. Nó gọi các DAO thực và đọc lại dữ liệu trên Supabase thật: CRUD nguyên liệu, nháp, xuất bản/sửa, thứ tự con, nguồn/owner, hai kiểu lỗi rollback ở nhánh tạo/sửa, xóa/cascade và cleanup.
4. Chỉ đánh dấu đạt khi mọi dòng đều `passed: true`, đặc biệt dòng cleanup cuối. Nếu có dòng false, dừng nghiệm thu, giữ nội dung kết quả và test marker/UUID; không chạy lại migration hay thay schema để bỏ qua lỗi.
5. Tự kiểm tra giao diện sản phẩm: tạo nguyên liệu tên `[YUMIE_P4_MANUAL_<mã riêng>]`, nhóm Rau. Tạo công thức cùng nhãn, nguồn user; lưu nháp, mở lại và thấy select nguồn bị khóa. Thêm nguyên liệu `100 g`, hai bước có hướng dẫn >=10 ký tự, đổi thứ tự rồi xuất bản. Tải lại và đối chiếu nội dung, trạng thái, thứ tự. Sửa thời gian 5+10 phút và xác nhận tổng 15. Thử xóa nguyên liệu đang dùng để thấy bị chặn. Xóa công thức qua dialog xác nhận, rồi xóa nguyên liệu và tìm lại nhãn để bảo đảm đã hết. Những bản ghi MANUAL phải tự dọn; bộ tự động chỉ dọn nhãn của nó.
6. Nếu có hai Admin thật: tạo công thức TEST bằng A, ghi UUID/owner từ SQL Editor hoặc Network response; B mở cùng UUID, sửa và đọc lại, owner vẫn là A. Chỉ dùng công thức TEST và dọn sau khi xong. Nếu không có B, đánh dấu ca này chưa chạy thật.
7. Để kiểm tra tài khoản thường, dùng form đăng nhập ngay tại trang **tests/phase4-live.html** với tài khoản thường sẵn có. Trang này không nạp auth-guard của sản phẩm. Bấm **Kiểm tra tài khoản thường bị từ chối RPC**: phải nhận `42501`. Không coi lỗi thiếu RPC `PGRST202`, lỗi network hoặc JWT là đạt. Không tạo user mới, không cấp Admin cho user thường.
8. Đăng nhập lại Admin trên cùng địa chỉ; bấm **Dọn dữ liệu TEST còn sót bằng Admin**. Kết quả phải đạt. Đăng xuất khi hoàn tất. Sao chép phần JSON kết quả (không có mật khẩu/token) vào biên bản nếu cần nghiệm thu tiếp.

Để kiểm tra bản triển khai mà không sửa schema, chạy `sql/phase4_verify_readonly.sql` trong Supabase SQL Editor. Xác minh chỉ có chữ ký RPC mong muốn, `parameter_count = 25`, `security_definer_must_be_false = false`, search_path rỗng, anon_execute false, authenticated_execute true, định nghĩa hàm khớp file reviewed và các FK recipe con thực sự có cascade. File này chỉ SELECT metadata, không thực hiện ca CRUD hay chứng minh quyền user thường.

## 9. Đánh dấu và dọn dữ liệu thử nghiệm

Trong lần làm việc này, dữ liệu thử của bộ SQL chỉ tồn tại trong bộ nhớ; đã xóa fixture rồi đóng database. Mọi request Supabase trong kiểm thử Edge được chặn và phản hồi mô phỏng. Ca anonymous thật bị từ chối trước khi ghi. **Không có dữ liệu thử tạo thành công trên Supabase thật trong phiên này.**

Bộ live dùng marker ngẫu nhiên `[YUMIE_P4_TEST_<UUID>]`, lưu marker và UUID recipe do chính bộ kiểm thử tạo trong localStorage để có thể dọn sau khi mất mạng/đóng tab. Ledger chỉ chứa mã dữ liệu thử, không chứa thông tin đăng nhập. Cleanup truy vấn tiêu đề/tên chính xác và UUID, xóa recipe trước rồi nguyên liệu, kiểm tra lại dữ liệu con và các bản ghi còn sót. Chỉ xóa ledger sau khi dọn thành công; ca quyền thường cũng giữ marker để Admin kiểm tra/dọn sau đó. Nếu callback tạo recipe thành công phía server nhưng mất phản hồi, cleanup tìm lại bằng tiêu đề marker chính xác.

Giữ cùng origin (`127.0.0.1` khác `localhost`, và đổi port cũng khác origin) và cùng trình duyệt tới khi dọn xong. Nếu ledger bị mất, tìm chính xác marker đã in trong console/ghi trong Network rồi dọn từng UUID thử nghiệm; không xóa theo từ khóa chung và không đụng dữ liệu người dùng thật. Nếu recipe thử đã bị đổi tên bên ngoài bộ kiểm thử, cleanup giữ ledger và báo lỗi để dọn có kiểm tra bằng UUID.

## 10. Impeccable detector

Đã chạy launcher Windows hiện có và `detect --json` cho recipes.html, recipe-form.html, ingredients.html, recipe-form.js, recipe-dao.js. Lệnh hoàn tất, không tái hiện lỗi detector không chạy trong lần kiểm tra này; không tìm thấy báo cáo trước trong workspace để so từng thông báo lỗi cũ.

**Exit code 2, chưa phải kết quả sạch cảnh báo.** File `docs/phase4-impeccable.json` ghi 3 cảnh báo `cream-palette` ở ba trang và 2 advisory `design-system-color` cho màu nút xóa `rgb(184, 56, 43)` ở recipes/ingredients. Nền `#FFF9F3` được PRODUCT.md và DESIGN.md chỉ định rõ, nên cảnh báo nền kem không phải lỗi chức năng và giữ nguyên theo yêu cầu chủ dự án. Advisory màu nút xóa là drift có sẵn trong CSS; không đổi palette, không thêm ignore để làm báo cáo xanh. Không tuyên bố WCAG toàn diện chỉ từ detector này.

## Lệnh và bằng chứng kiểm thử

Kết quả cuối: **37/37 kiểm thử Node đạt** (21 ca DAO/DOM, 4 ca bộ live, 11 ca con PostgreSQL và 1 ca bao ngoài). Log nằm trong `docs/phase4-test-results.txt`. Kiểm tra Edge với transport mô phỏng đạt riêng; request anonymous trên Supabase thật đạt riêng. Không có kết quả Admin hoặc authenticated non-admin thật được nhập vào log này.

Dependency kiểm thử được cài riêng trong `%TEMP%/yumie-phase4-tools`, không thêm build step/dependency cho ứng dụng. Phiên bản đã dùng: jsdom 29.1.1, PGlite 0.6.1, Playwright 1.65.2, Node 24.14.0. Có thể tái lập trong PowerShell:

```powershell
$phase4Tools = Join-Path $env:TEMP 'yumie-phase4-tools'
npm install --prefix $phase4Tools --no-audit --no-fund jsdom@29.1.1 @electric-sql/pglite@0.6.1 playwright@1.65.2
$env:NODE_PATH = Join-Path $phase4Tools 'node_modules'
node --test tests/phase4.test.cjs tests/phase4-harness.test.cjs tests/phase4-postgres.test.cjs
node tests/phase4-browser.cjs
node tests/phase4-anon-live.cjs
```

Lệnh browser dùng Microsoft Edge đã cài sẵn, mở browser headless riêng và server file tĩnh ở cổng ngẫu nhiên trên loopback; tự đóng cả hai khi xong. Lệnh anon là gọi mạng thật, chỉ được ghi nhận đạt khi nhận đúng 401/403 và 42501. Các test khác không truy cập Supabase thật.

Không thay schema Supabase, seed data, nhập Wiki hàng loạt hay triển khai các phần Dashboard, Approvals, Users, Storage, Python Backend, Android. Chỉ sửa `js/recipe-form.js`, `js/recipe-dao.js`, thêm kiểm thử/báo cáo và truy vấn metadata read-only.

## Điều kiện chốt nghiệm thu thật

- [x] Chủ dự án xác nhận chạy thành công migration reviewed (đã có thông tin này trong chat; chưa kiểm chứng function body triển khai bằng quyền DB).
- [ ] Bộ Admin live đạt và cleanup đạt.
- [ ] Bộ authenticated non-admin live trả đúng 42501, Admin dọn marker sau đó.
- [ ] Kiểm tra thao tác thủ công và dữ liệu con sau tải lại đạt; dọn hết nhãn MANUAL.
- [ ] Nếu yêu cầu nghiệm thu sửa công thức của Admin khác: chạy ca A/B hoặc giữ trạng thái chưa chạy.

Không ký nghiệm thu Supabase thật khi những ô còn lại chưa có bằng chứng.

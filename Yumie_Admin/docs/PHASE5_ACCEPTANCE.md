# Nghiệm thu Giai đoạn 5 — 02/12/2026

> **Cập nhật sau lượt kiểm thử thật:** xem [PHASE5_LIVE_ACCEPTANCE.md](PHASE5_LIVE_ACCEPTANCE.md) và `phase5-live-results.json`. Checklist mới đạt 9/10 mục trên Supabase thật, đã dọn hết dữ liệu TEST. Mục authenticated non-admin chưa thử do chủ dự án xác nhận chưa có tài khoản thường. RPC review và bucket đã hoạt động tại thời điểm thử; trợ lý không chạy migration. Các phần bên dưới là biên bản triển khai/kiểm thử cục bộ trước lượt xác minh thật, không thay thế trạng thái cập nhật này.

## 1. Kết luận và phạm vi nghiệm thu

**Đã hoàn thiện triển khai Admin Web và kiểm thử cục bộ. Chưa nghiệm thu vận hành trên Supabase thật bằng tài khoản Admin/người dùng thường.** Hai migration mới chỉ được soạn và chạy trong PostgreSQL cục bộ phục vụ kiểm thử; chưa chạy trên dự án Supabase của bạn. Duyệt công thức và upload Storage cần bạn xem xét migration trước khi sử dụng.

Dashboard và Users dùng Data API hiện có, không yêu cầu migration mới. Không tạo seed data, nhập Wiki hàng loạt, sửa Android, viết Python Backend hay tích hợp AI/RAG. Không thêm framework/build dependency vào ứng dụng. HTML giữ shell, bảng, drawer, palette và các class responsive hiện có; không thay CSS. `ui.js` chỉ giữ điều hướng, toast và bật/tắt hiển thị mật khẩu.

## 2. Tài liệu và mã đã đối chiếu

- Không tìm thấy AGENTS.md áp dụng ở dự án hoặc các thư mục cha đã kiểm tra. Đã đọc `C:/Users/admin/AndroidStudioProjects/CODING_STYLE.md`, nhất là quy tắc áp dụng cho Admin Web.
- Đã đọc `docs/PHASE4_ACCEPTANCE.md`: Giai đoạn 4 đạt kiểm thử cục bộ nhưng CRUD và RLS với tài khoản thật vẫn chưa được xác nhận. Giai đoạn 5 không tự chuyển các ca đó thành đạt.
- Schema V2 đọc từ `C:/Users/admin/Downloads/yumie_schema_v2_admin.sql`. Bản sao nguyên vẹn tại `tests/fixtures/yumie_schema_v2_admin.sql` chỉ phục vụ PostgreSQL trong bộ nhớ; không nằm trong gói production, không được chạy lại trên database thật. SHA-256: `8959A24DAEB58696141E3C5C32020404CAAB612011830EF8F8634319F0A34164`.
- Migration 001 giữ nguyên SHA-256 `74260344EC993820B7670C459B9BFA9CA355BC9A924CDA76DEC6266021877BAD`; hợp đồng 25 tham số của DAO được giữ nguyên.
- Đã đọc DAO, controller, `auth.js`, `auth-guard.js`, cấu hình Supabase, HTML/CSS và quy tắc thiết kế hiện có. `auth.js`, `auth-guard.js` và publishable key không bị thay đổi.

## 3. File triển khai

| Nhóm | File | Thay đổi |
|---|---|---|
| Dashboard | `js/dashboard-dao.js`, `js/dashboard.js` | Đếm thật, công thức mới, trạng thái, hàng đợi, loading/error/empty và drawer chi tiết |
| Approvals | `js/approval-dao.js`, `js/approvals.js` | Hàng đợi pending, tìm tên/phân trang, chi tiết, duyệt/từ chối qua RPC |
| Users | `js/user-dao.js`, `js/users.js` | public.profiles, avatar, tìm tên, phân trang, số công thức và danh sách theo owner |
| Storage | `js/storage-helper.js` | Kiểm tra ảnh, upload, public URL, journal phục hồi và dọn ảnh mới không được dùng |
| Dùng chung | `js/page-ui.js`, `js/navigation.js` | DOM an toàn, badge/ngày, pagination, drawer, chi tiết và số đếm sidebar |
| DAO hiện có | `js/recipe-dao.js` | Xuất hàm phân loại lỗi để dùng lại; không nuốt lỗi của từng truy vấn đếm trạng thái |
| Controller hiện có | `js/recipe-form.js` | Tích hợp file ảnh, preview, upload khi lưu, cleanup, khóa lưu lặp sau kết quả không rõ; giữ khóa nguồn/owner từ Giai đoạn 4 |
| UI chung hiện có | `js/ui.js` | Gỡ dataset/controller Demo; giữ các tương tác điều hướng/login/toast đang dùng |
| HTML | `index.html`, `pages/approvals.html`, `pages/users.html`, `pages/recipe-form.html` | Nối các controller, dữ liệu thật, trạng thái tải/lỗi, điều khiển ảnh; giữ cấu trúc thiết kế |
| HTML sidebar | `pages/recipes.html`, `pages/ingredients.html` và các trang trên | Gỡ số đếm/tên Admin minh họa; nối số liệu và danh tính thật sau Auth Guard |
| SQL đề xuất | `sql/002_admin_review_recipe.sql`, `sql/003_recipe_images_storage.sql` | RPC duyệt và bucket/policies Storage, chưa triển khai thật |
| Metadata | `sql/phase5_verify_readonly.sql` | Chỉ SELECT để xác minh migration và policies sau khi bạn chạy |
| Đóng gói | `scripts/package-production.ps1` | Tạo `dist/yumie-admin.zip` theo allowlist; loại tests/docs/sql/tool files |

Các file `tests/phase5*.cjs`, fixture schema, log JSON/TXT và ảnh `docs/phase5-*.png` là bằng chứng phát triển, không nằm trong production. Các ảnh `docs/phase4-form-*.png` được cập nhật bởi lần chạy hồi quy form với code hiện tại; chúng là ảnh API mô phỏng, không phải chứng cứ Supabase thật.

## 4. Dashboard

Đọc số công thức tổng, published, pending, draft, rejected; tổng nguyên liệu; tổng hồ sơ; 6 công thức tạo gần nhất và tối đa 3 công thức pending mới nhất. Các truy vấn đếm dùng `count: 'exact', head: true`. Database rỗng trả số 0, bảng/queue hiện empty state. Khi lỗi, hiển thị thông báo và nút tải lại, không thay lỗi bằng dữ liệu giả. Thống kê trạng thái và sidebar lấy số thật. Nút Xem tải recipe + nguyên liệu + các bước nấu từ DAO hiện có.

Không còn các con số Demo, tỷ lệ tăng trưởng giả, tên Admin giả hay dữ liệu mẫu được khởi tạo bởi JavaScript production. Trạng thái chờ xác minh/chờ tải dùng dấu `—`, không coi đó là 0.

## 5. Approvals

Chỉ truy vấn `status = pending`, tìm theo tên món, phân trang 10 mục. Chi tiết lấy recipe, nguyên liệu, bước nấu và thông tin bản quyền. Nút duyệt bị khóa nếu thiếu nguyên liệu/bước; RPC kiểm tra lại điều kiện ở database. Có xác nhận trước khi duyệt hoặc từ chối. Sau thành công, tải lại hàng đợi, cập nhật sidebar và chỉ tăng bộ đếm phiên khi nhận phản hồi thành công.

RPC `admin_review_recipe(uuid, text, timestamptz)`:

- `SECURITY INVOKER`, `search_path = ''`, kiểm tra `private.is_admin()` trước khi xử lý dữ liệu.
- Khóa recipe bằng `FOR UPDATE`, yêu cầu vẫn là pending và `updated_at` khớp chính xác dữ liệu đã xem. Trả `40001` khi đã thay đổi/được xử lý; không tự ghi đè nội dung mới.
- Khi duyệt, khóa/kiểm tra các dòng nguyên liệu và bước nấu, rồi chỉ UPDATE `status` thành `published`. Ràng buộc attribution Wiki của V2 vẫn áp dụng và lỗi sẽ rollback.
- Từ chối chỉ đổi `status` thành `rejected`. Không thêm cột hay giả lập lưu lý do từ chối. `owner_id`, `source_type`, nội dung và các dòng con giữ nguyên.
- Thu hồi EXECUTE của public/anon; authenticated có thể gọi nhưng tài khoản thường bị guard trong hàm từ chối `42501`. RLS bảng hiện có vẫn áp dụng.

Không có fallback UPDATE trực tiếp nếu RPC chưa tồn tại. Lỗi thiếu migration được báo rõ.

## 6. Users

Đọc `public.profiles(id, display_name, avatar_url, created_at)`; tìm tên với ký tự LIKE được escape; phân trang server 8/16/24 hồ sơ; sắp xếp tên hoặc ngày tham gia. Avatar dùng URL HTTP(S), có fallback từ ký tự đầu của tên khi chưa có ảnh. Drawer hiển thị danh sách recipe theo `owner_id`, phân trang riêng 6 mục.

Số công thức/pending của mỗi hồ sơ dùng truy vấn HEAD có lọc owner, chỉ thực hiện cho trang đang hiển thị. Ở mức 24 hồ sơ, có tối đa 48 truy vấn đếm riêng; đây là lựa chọn dễ đọc, không tải toàn bộ kho công thức và chưa cần RPC thống kê mới. Có thể tối ưu bằng RPC aggregate ở giai đoạn sau nếu quy mô yêu cầu.

Ba KPI là tổng hồ sơ, công thức có chủ sở hữu và công thức của người dùng đang pending. Gỡ thống kê lượt thích giả vì RLS V2 chỉ cho mỗi người đọc favorites của chính họ. Không truy cập `auth.users`, không hiển thị mật khẩu/token, không bổ sung khóa/xóa tài khoản.

## 7. Upload và vòng đời ảnh

Đề xuất bucket **`recipe-images`**, public, tối đa **5 MB**, chỉ MIME JPEG/PNG/WebP. Browser kiểm tra MIME, byte đầu tệp, kích thước; khi hỗ trợ còn decode ảnh và chặn chiều rộng/cao trên 8192 pixel. Storage bucket thực thi MIME/dung lượng; giới hạn pixel là kiểm tra client.

Chọn file chỉ tạo preview blob cục bộ. Ảnh được upload khi form đã hợp lệ và Admin bấm lưu; path `system/<UUID>.jpg|png|webp`, `upsert: false`. URL public trả về được đưa vào `recipes.image_url` qua RPC 001. Không ghi lại owner/source, không ghi total_minutes. Vẫn nhập trực tiếp URL Wikimedia Commons, giữ các trường nguồn/tác giả/giấy phép ảnh; chọn file không tự gán giấy phép hoặc thay tên tác giả.

Theo [tài liệu bucket Supabase](https://supabase.com/docs/guides/storage/buckets/fundamentals), bucket public phục vụ ảnh qua public URL; vì vậy cả ảnh nháp upload vào bucket này cũng có thể được xem nếu biết URL. Policies mới chỉ cho Admin upload, sửa hoặc xóa; người thường/anonymous không có quyền ghi ảnh hệ thống. Có restrictive guards để policies permissive rộng hơn không vô tình cấp quyền ghi vào bucket này. Các bucket khác giữ nguyên hành vi. Đây là mô hình [Storage RLS](https://supabase.com/docs/guides/storage/security/access-control) của Supabase.

Policies UPDATE/DELETE kiểm tra ảnh chưa được recipe nào tham chiếu, kể cả URL có query string. Helper cũng kiểm tra quyền Admin và reference trước khi gọi Storage API. Helper SQL là SECURITY INVOKER, dựa trên quyền Admin và RLS V2 để nhìn toàn bộ recipe. Không tự xóa ảnh cũ từng lưu thành công, không đổi nội dung ảnh tại path đang được dùng.

Ảnh và dữ liệu recipe **không nằm trong cùng một transaction** vì Storage và RPC là hai API riêng. Cách xử lý:

- RPC trả lỗi xác định: kiểm tra reference rồi thử xóa ảnh mới vừa upload. Giữ ảnh nếu đã được dùng. Lỗi xóa giữ journal và hiện thông báo.
- Mất phản hồi/không xác định kết quả RPC: giữ ảnh, giữ journal, khóa lưu lại/đặt lại/dọn ảnh cho đến khi tải lại và kiểm tra kết quả, tránh tạo trùng recipe hoặc xóa ảnh đã lưu.
- Upload bị từ chối 4xx rõ ràng: không lưu recipe, không thử xóa một object có thể đã tồn tại trước đó. Upload mất phản hồi/5xx giữ path để phục hồi.
- Nút **Dọn ảnh tải lên chưa sử dụng** chỉ xét path được journal ghi nhận. Yêu cầu Admin xác nhận các request trước đã kết thúc; kiểm tra lại reference, xóa qua API và xác minh kết quả hoặc xác nhận file đã vắng mặt. Nếu không xác định được, giữ journal.
- Journal localStorage chỉ chứa path/public URL/trạng thái/thời gian, không chứa password/token. Cần cùng origin và trình duyệt để phục hồi. Nếu mất journal, Admin đối chiếu request/path riêng rồi dọn bằng Storage API; không tự quét/xóa toàn bucket.

Không coi upload + RPC là giao dịch nguyên tử. Policies kiểm tra reference tại giao dịch của từng thao tác; không cam kết khóa toàn cục giữa mọi tab/request độc lập. Luồng sử dụng path mới, không overwrite và chỉ dọn ảnh upload còn treo làm giảm rủi ro giữa các thao tác đó. [Supabase yêu cầu xóa object bằng Storage API, không DELETE metadata bằng SQL](https://supabase.com/docs/guides/storage/management/delete-objects).

## 8. Migration cần bạn xem và chạy

1. Giữ migration 001 đã triển khai.
2. Xem `sql/002_admin_review_recipe.sql`, rồi tự chạy nếu chấp thuận. Không cần thay bảng/cột/RLS hiện có.
3. Xem `sql/003_recipe_images_storage.sql`, rồi tự chạy nếu chấp thuận. Nó tạo cấu hình bucket, helper kiểm tra reference và policies cho Storage; không ghi dữ liệu món ăn. Nếu bucket cùng tên có cấu hình khác hoặc storage.objects không bật RLS, migration dừng để kiểm tra thủ công, không tự ghi đè cấu hình/bật tắt RLS.
4. Chạy `sql/phase5_verify_readonly.sql`: review RPC phải có 3 tham số, SECURITY INVOKER, anon không EXECUTE; bucket public, 5242880 byte, ba MIME; storage.objects bật RLS và policies như đề xuất. Xem cả policies cũ.

**Không migration nào ở bước 2–3 đã được chạy trên Supabase thật trong phiên phát triển này.** Không chạy lại schema V2 nguyên bản trên database hiện tại.

## 9. Kết quả kiểm thử

| Hạng mục | Môi trường | Kết quả |
|---|---|---|
| Hồi quy Giai đoạn 4 | DAO/DOM mô phỏng, SQL fixture PostgreSQL | 37/37 kiểm thử cũ đạt trong bộ tổng hợp |
| Dashboard rỗng/có dữ liệu, chi tiết, lỗi quyền | DOM + Edge, auth/transport mô phỏng | Đạt |
| Duyệt/từ chối, giữ owner/source, thiếu dữ liệu, stale timestamp, Wiki attribution | SQL nguyên bản trên PostgreSQL/WASM với toàn bộ schema V2; Auth/users là fixture | Đạt |
| User thường gọi RPC hoặc UPDATE pending trực tiếp | Vai trò authenticated và RLS V2 trong PostgreSQL cục bộ | Bị chặn |
| Hồ sơ, tìm kiếm, avatar, phân trang và recipe theo owner | DAO/DOM + Edge, API mô phỏng | Đạt |
| File sai loại/nội dung, rỗng, >5 MB | Helper với file thử và browser decode | Bị chặn trong các ca đã chạy |
| Upload thành công/thất bại, lưu thất bại dọn ảnh, reference/uncertainty giữ ảnh | Storage HTTP mô phỏng, form thật chạy trên Edge | Đạt |
| RLS upload/update/delete Admin/user/anon, ảnh của owner khác, policies permissive rộng | PostgreSQL cục bộ, storage.objects/buckets là fixture metadata | Đạt; chưa phải dịch vụ Storage thật |
| Hết phiên, không có phiên, user không phải Admin, offline và RPC outage | auth.js/auth-guard.js thật, dịch vụ Auth mô phỏng | Đạt; mất mạng khóa workspace, giữ phiên và chỉ mở sau xác minh lại |
| Responsive | Edge headless 1440px/390px | Không tràn ngang/lỗi JavaScript trong các luồng đã chạy; đã xem ảnh chụp và sửa chồng nội dung hồ sơ |
| Anonymous gọi RPC 001 | **Supabase thật**, publishable key, không có phiên | **HTTP 401 / SQLSTATE 42501**, permission denied |
| Admin đọc Dashboard/Users, duyệt, upload trên dự án thật | Supabase thật | **Chưa chạy** |
| Authenticated non-admin gọi RPC mới/Storage thật | Supabase thật | **Chưa chạy** |

Log tổng hợp `docs/phase5-test-results.txt`: **76/76 kiểm thử Node đạt**, bao gồm 2 ca bao ngoài của hai bộ PostgreSQL. Browser là các lượt kiểm tra riêng trong `docs/phase5-browser-results.txt` và `docs/phase5-phase4-browser-results.txt`. Kết quả anonymous thật ở `docs/phase5-anonymous-live.json`. Ảnh chụp có nhãn TEST chỉ dùng dữ liệu mô phỏng; chữ “Supabase” trên giao diện trong ảnh không chứng minh có ghi thật.

Không tạo user, recipe, ingredient hay object Storage thật trong phiên này. Các fixture PostgreSQL tồn tại trong bộ nhớ, được xóa và đóng khi kiểm thử kết thúc. Không chạy seed.

Để chạy lại PowerShell từ project:

```powershell
$env:NODE_PATH = Join-Path $env:TEMP 'yumie-phase4-tools/node_modules'
node --test tests/phase4.test.cjs tests/phase4-harness.test.cjs tests/phase4-postgres.test.cjs tests/phase5.test.cjs tests/phase5-auth.test.cjs tests/phase5-postgres.test.cjs
node tests/phase5-browser.cjs
node tests/phase4-browser.cjs
node tests/phase4-anon-live.cjs
```

Các dependency kiểm thử (jsdom 29.1.1, PGlite 0.6.1, Playwright 1.65.2) nằm riêng trong TEMP như Giai đoạn 4; cần Microsoft Edge đã cài. Browser plugin đã lỗi runtime ở phiên trước; kiểm tra này dùng Edge headless riêng qua Playwright, không sử dụng profile/phiên đăng nhập cá nhân. Browser kiểm thử giả lập trạng thái online cho các ca HTTP; offline được kiểm tra riêng ở bộ Auth.

## 10. Impeccable Doctor và detector

Đã chạy Doctor theo yêu cầu; `docs/phase5-impeccable-doctor.json` có 2 finding, không có loại `auto` để tự sửa:

- `config-build-path-unset` (mention): chưa chọn đường dẫn comp/code cho landing/showcase; màn hình Operate của Admin vẫn đi theo code. Không làm thay đổi thiết kế trong lần này.
- `hook-not-installed` (route): chưa có hook Codex tại `.codex/hooks.json`. Nếu muốn tự kiểm tra sau mỗi lần sửa, dùng lệnh cài/cập nhật hook mà Doctor đề xuất (`impeccable update`); không tự cài hook hay cập nhật skill trong tác vụ này.

Detector cuối ở `docs/phase5-impeccable.json`, exit **2**, còn 6 `cream-palette` (các trang có nền #FFF9F3 theo thiết kế đã chốt), 2 advisory màu nút xóa có sẵn ngoài palette và 1 advisory `em-dash-overuse` ở Dashboard do các dấu chờ dữ liệu `—`. Đã xem ngữ cảnh: giữ nền theo yêu cầu, không sửa palette hoặc thêm ignore để làm kết quả xanh. Không coi Doctor/detector là chứng nhận đầy đủ WCAG, bảo mật hay hiệu năng.

## 11. Tự nghiệm thu trên Supabase thật

1. Xem/chấp thuận và tự chạy migration 002, 003; chạy file read-only xác minh cấu hình. Không gửi mật khẩu/token vào chat.
2. Mở Admin Web bằng server file tĩnh, tự đăng nhập Admin thật qua login.html. Kiểm tra Dashboard khớp bảng dữ liệu, empty state nếu môi trường thật đang rỗng. Không xóa dữ liệu người dùng để tạo tình huống database rỗng; ca đó đã có fixture cục bộ.
3. Trên Users, tìm tên, đổi 8/16/24 mục và trang; mở hồ sơ để đối chiếu avatar, tổng recipe và danh sách đúng owner. Kiểm tra loading/error bằng DevTools Network, rồi khôi phục mạng.
4. Dùng bản ghi riêng nhãn `[YUMIE_P5_MANUAL_<mã riêng>]` để kiểm thử. Tạo nguyên liệu và recipe thử; tải ảnh hợp lệ từ máy, điền nguồn/tác giả/giấy phép đúng thực tế, lưu nháp rồi tải lại. Đối chiếu public URL và attribution. Thử file sai loại/quá 5 MB; không được ghi recipe do lỗi upload. Thử URL Wikimedia Commons để xác nhận vẫn lưu được mà không upload lại.
5. Tạo pending thử qua DAO bằng phiên Admin ở trang soạn recipe (ví dụ dưới). Duyệt một công thức đủ dữ liệu; từ chối một công thức thử khác. Đối chiếu owner/source trước và sau. Với pending của tài khoản khác, chỉ chọn bản ghi TEST đã thống nhất với người dùng đó. Ca thiếu dữ liệu không được duyệt nhưng vẫn có thể bị từ chối. Dùng hai tab để xem một pending rồi sửa ở tab còn lại; tab cũ phải bị yêu cầu tải lại, không ghi đè nội dung.
6. Lưu lỗi xác định sau upload: dùng DevTools để trả lỗi kiểm thử ở bản chạy local, xác minh ảnh chưa dùng được dọn; **không ghi kết quả mô phỏng này thành Supabase thật**. Đối với ca thật, chỉ dùng recipe TEST có dữ liệu vi phạm constraint đã biết. Khi cố tình ngắt mạng trong lúc lưu, kết quả phải được coi là chưa rõ, giữ ảnh và khóa lưu lặp. Khôi phục mạng, tải lại, kiểm tra recipe rồi dùng nút dọn ảnh.
7. Kiểm tra bảo vệ ảnh bằng hai recipe TEST cùng tham chiếu một public URL: helper/policy không được xóa/overwrite ảnh khi còn reference. Gỡ reference khỏi tất cả recipe TEST trước khi dọn. Ảnh cũ đã lưu thành công không bị tự động xóa khi thay ảnh.
8. Dùng `tests/phase4-live.html` ở môi trường local để tự đăng nhập tài khoản thường sẵn có (trang Login Admin sẽ tự từ chối tài khoản thường). Qua client hiện có trong DevTools, gọi RPC review bằng UUID/timestamp hợp lệ của recipe TEST: phải trả `42501`, không coi lỗi thiếu RPC/JWT/network là đạt. Thử upload vào bucket bằng path UUID hợp lệ và một ảnh TEST: phải bị từ chối. Ghi path nếu bất ngờ upload thành công để Admin dọn. Không tạo mới account hoặc cấp quyền cho tài khoản thường chỉ để làm ca này.
9. Đăng nhập lại Admin, dọn toàn bộ recipe/nguyên liệu nhãn MANUAL, gỡ reference rồi xóa object TEST qua Storage API. Nhật ký tự động chỉ dọn path của helper, không tự dọn dữ liệu MANUAL. Xác nhận không còn dữ liệu thử; lưu JSON kết quả không chứa password/token. Đăng xuất và thử quay lại URL bảo vệ để kiểm tra Auth.

Ví dụ tạo một pending thử trong DevTools tại trang soạn recipe, sau khi bạn đã tự đăng nhập Admin; thay UUID nguyên liệu bằng nguyên liệu TEST do bạn tạo. Đây là thao tác dữ liệu thật, chỉ chạy khi đang tự nghiệm thu:

```javascript
const result = await YumieRecipeDao.saveRecipeTransaction({
  title: '[YUMIE_P5_MANUAL_ma-rieng] Cong thuc cho duyet',
  source_type: 'user', status: 'pending',
  prep_minutes: 5, cook_minutes: 10, servings: 2,
  meal_types: ['trua'], dish_type: 'mon_chay',
  ingredients: [{ ingredient_id: 'UUID_NGUYEN_LIEU_TEST', quantity_text: '100 g' }],
  steps: [{ instruction: 'Huong dan thu nghiem du muoi ky tu.' }]
});
console.log(result); // Chỉ ID/lỗi dữ liệu; không in session/token.
```

## 12. Gói production và điều kiện chốt

Đã tạo `dist/yumie-admin.zip`, kiểm tra 38 file ứng dụng khớp source hiện tại và không có tests/docs/sql/.impeccable/scripts. **Chỉ dùng nội dung gói này khi triển khai web**, không upload toàn bộ project. `scripts/package-production.ps1` có thể tạo lại gói; chưa publish hoặc triển khai web trong phiên này.

- [x] Hoàn thiện code, giữ hợp đồng RPC 001 và đạt hồi quy cục bộ.
- [x] Chuẩn bị migration riêng và kiểm tra trên PostgreSQL cục bộ, không tự chạy thật.
- [x] Chuẩn bị gói production loại trang kiểm thử.
- [ ] Bạn xem và chạy migration 002/003 trên Supabase thật.
- [ ] Đạt kiểm thử thật bằng Admin và authenticated non-admin, gồm Storage API.
- [ ] Dọn hết dữ liệu/object TEST sau kiểm thử thật; lưu kết quả nghiệm thu.

Chỉ chốt nghiệm thu Supabase thật sau khi các mục còn lại có bằng chứng.

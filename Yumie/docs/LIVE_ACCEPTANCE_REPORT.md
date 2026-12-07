# YUMIE — BÁO CÁO NGHIỆM THU TRỰC TIẾP HỆ THỐNG (PHASE 8.1 LIVE ACCEPTANCE REPORT)

> [!NOTE]
> **Cập nhật Phase 8.2 (07/12/2026):** Đây là báo cáo lịch sử ghi nhận kết quả kiểm thử Phase 8.1 (`BUG-1`, `BUG-2`, `BUG-3`). Toàn bộ bản vá Phase 8.2 và kết quả tái kiểm thử live mới nhất được cập nhật tại **[PHASE8_2_HOTFIX_REPORT.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE8_2_HOTFIX_REPORT.md)** và **[FINAL_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/FINAL_ACCEPTANCE.md)**.

**Ngày thực hiện:** 04/12/2026  
**Người thực hiện:** QA Tester (kiểm thử trực tiếp trên Android Emulator, ADB/UIAutomator, Supabase HTTPS thật, PostgreSQL 18, Yumie Admin Web qua Playwright Edge)  
**Phạm vi:** Toàn bộ ứng dụng Android Java/XML (`Yumie`), Admin Web (`Yumie_Admin`), Supabase Auth/PostgREST/Storage thật, và migrations `005` & `006`. Không triển khai Phase 7.7 (Python/AI/LLM/RAG).

---

## Kết luận tổng thể Phase 8.1

> [!WARNING]
> **KẾT LUẬN CUỐI CÙNG: CHƯA ĐẠT ĐỂ CHỐT MVP NGAY (CHỈ ĐẠT CÓ ĐIỀU KIỆN SAU KHI VÁ 2 LỖI P0 ĐÃ PHÁT HIỆN LIVE).**
>
> Luồng Authentication thật, Home/Detail/Explore, Recommendation, tạo/sửa/gửi duyệt công thức cá nhân, đồng bộ Admin Web Approvals (`C1–C4`), phân quyền RLS/Storage (`12/12` ca bảo mật) và Logcat/Lint đều hoạt động tốt. Tuy nhiên, kiểm thử trực tiếp trên Supabase thật phát hiện **2 lỗi P0 thật** mà kiểm thử cục bộ/mock trước đó bỏ sót:
> 1. **BUG-1 (P0 Blocker — Favorites):** `FavoriteDAO` gửi `Prefer: resolution=merge-duplicates` khiến PostgREST chạy `ON CONFLICT DO UPDATE` lên bảng `public.favorites` (vốn cố ý chỉ có `SELECT/INSERT/DELETE`, không có quyền `UPDATE`), gây lỗi **`HTTP 403` (`42501: permission denied for table favorites`)** và bị `handleAuthAwareError` hiểu nhầm thành hết phiên, **đẩy người dùng văng ra màn hình đăng nhập `SplashActivity`** mỗi khi thả tim.
> 2. **BUG-2 (P0 High — Optimistic Concurrency `40001` Hang trên Supabase PostgREST):** Khi `005_user_save_recipe_rpc.sql` (phiên bản đang chạy trên Supabase lúc test) hoặc `002_admin_review_recipe.sql` ném `ERRCODE = '40001'` (`serialization_failure`), **Supabase PostgREST tự động lặp retry vô hạn dẫn tới treo >45 giây (`HTTPS timeout after 45004ms`)** thay vì trả nhanh `HTTP 409 Conflict`. Bản vá tối thiểu `SQLSTATE 'PT409'` cho `005_user_save_recipe_rpc.sql` đã được chuẩn bị và kiểm chứng trên PostgreSQL 18 (`PHASE8_SQL_REGRESSION_PASS`), đang chờ xác nhận từ chủ dự án trước khi chạy lại lên Supabase thật.

---

## 1. Môi trường kiểm thử & Dữ liệu gốc (Baseline)

- **Android Toolchain & Device:** Gradle `9.5.0`, Android Studio SDK (`adb` API `37`), Emulator `emulator-5554` (`Medium_Phone`).
- **Supabase Live:** `https://piwsivlnxrmxltcdihch.supabase.co` (`mailer_autoconfirm = false`, `external.email = true`). Migrations `005` & `006` được chủ dự án chạy không lỗi trên Supabase SQL Editor trước khi kiểm thử ghi.
- **Admin Web:** `http://127.0.0.1:8081` (`node Yumie_Admin/tests/live-acceptance-server.cjs`), kiểm thử tự động qua Microsoft Edge (Playwright).
- **PostgreSQL cục bộ:** PostgreSQL `18` (`127.0.0.1:55481`).
- **Tài khoản kiểm thử (tách biệt ngoài workspace/repo):**
  - `TEST_USER_A`: tài khoản thường đã xác minh email thật (`my_admin_status() = false`, lưu ngoài repo tại `C:/Users/admin/.yumie_qa_accounts.json`).
  - `TEST_USER_B`: tài khoản thường độc lập đã xác minh email thật (`my_admin_status() = false`, lưu cùng file ngoài repo).
  - Tài khoản Admin thật: sử dụng trong bộ nhớ phiên test C1/C3/C4/C5, tuyệt đối không lưu mật khẩu/JWT/refresh token vào mã nguồn, log hay gói nén.
- **Số liệu baseline Supabase trước khi test** ([live-read-baseline.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/live-read-baseline.json)):
  - `recipes`: `100` (`100` `published`, `source_type = 'wiki'`; `12` bản ghi `total_minutes IS NULL`; `88` bản ghi `time_is_estimate = true`; `59` có ảnh, `41` không ảnh).
  - `ingredients`: `207` • `recipe_ingredients`: `1210` • `recipe_steps`: `351` • Storage `recipe-images`: `0` object ở root.

---

## 2. Kiểm tra Migration 005 & 006

- **Không sửa migrations `001`–`004`:** Toàn vẹn timestamp `12/2/2026–12/3/2026`.
- **Migration 006 ([006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql)):**
  - Trigger `BEFORE DELETE` trên `storage.objects` (`yumie_guard_user_recipe_image_delete`) fail-closed rõ ràng với `SQLSTATE 42501` nếu thiếu quyền `CREATE TRIGGER` (đã test âm tính với role không đủ quyền `yumie_nonowner_test`: thoát mã `3`, `ERROR: 42501`, log [postgres-rights-denied.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/postgres-rights-denied.log)). Khi chạy trên Supabase SQL Editor không báo lỗi nghĩa là trigger đã cài thành công.
  - Policy `UPDATE` cho người dùng thường (`yumie_user_recipe_images_update`) đã bị gỡ; kiểm chứng live với Storage API `x-upsert: true` trên chính ảnh chưa tham chiếu của User A bị chặn `400/403 Unauthorized` (`SEC-12`).
  - Xóa ảnh đang được công thức tham chiếu qua Storage REST API bị chặn `400/403 AccessDenied` và ảnh công khai vẫn trả `200 OK` (`SEC-13`).
- **Migration 005 ([005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql)):**
  - Sửa comment tên hàm nội bộ `verify_and_lock_user_recipe_image(text)` (dòng 17).
  - **Phát hiện live trên Supabase:** Raising `ERRCODE = '40001'` gây vòng lặp retry của Supabase PostgREST (`Initial create: 364ms`, `Valid update: 253ms`, **`Stale updated_at / duplicate UUID với 40001: HTTPS timeout after 45004ms`**). Hơn nữa, một request `40001` treo lâu trên PostgREST còn tái chèn bản ghi vừa bị xóa ngay khi lock/row biến mất.
  - **Đã chuẩn bị bản vá tối thiểu (chưa đẩy lên Supabase thật):** Đổi `errcode = '40001'` → `'PT409'` trong `005_user_save_recipe_rpc.sql` (PostgREST trả `HTTP 409 Conflict` ngay lập tức, khớp sẵn `statusCode == 409` trong [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java#L983-L989)) và cập nhật `phase8-postgres-regression.sql`. Chạy lại trên PostgreSQL 18 đều đạt (`PG_EXIT=0`, `CONC_EXIT=0`).
  - **Cảnh báo liên quan (`002` không sửa theo ràng buộc `001–004`):** [002_admin_review_recipe.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/002_admin_review_recipe.sql#L31) cũng dùng `errcode = '40001'` và [approval-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/approval-dao.js#L24) hiện mới bắt `code === '40001'`; cần nâng cấp đồng thời nếu chốt sửa triệt để xung đột duyệt song song trên Supabase.

---

## 3. Kết quả chạy mới toàn bộ kiểm thử tự động

| Kiểm thử | Lệnh / Công cụ | Kết quả chạy mới | Log / Bằng chứng |
| --- | --- | --- | --- |
| Android Build + Unit + Lint | `gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --rerun-tasks` | **PASS** (`BUILD SUCCESSFUL in 1m 59s`, `76` tasks) | [gradle-build-test-lint.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/gradle-build-test-lint.log) |
| JVM Unit Tests | 8 test classes (`TEST-*.xml`) | **PASS (41/41)** (0 fail, 0 skip) | [TEST-com.example.yumie.Phase8ReviewFixesTest.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/TEST-com.example.yumie.Phase8ReviewFixesTest.xml) |
| Android Lint Debug | `:app:lintDebug` | **0 errors, 313 warnings** | [lint-results-debug.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/lint-results-debug.xml), [lint-breakdown.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/lint-breakdown.json) |
| Android Instrumentation | `adb shell am instrument -w com.example.yumie.test/...AndroidJUnitRunner` | **PASS (16/16)** (`49.878s`) | [instrumentation.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/instrumentation.log) |
| Admin Web Unit Tests | `node --test tests/phase4*.test.cjs tests/phase5*.test.cjs` | **PASS (51/51)** (`pglite` suites thay bằng PG18 trực tiếp do thiếu `@electric-sql/pglite`) | [admin-unit-tests.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/admin-unit-tests.log) |
| PostgreSQL 18 Regression & Concurrency | `phase8-postgres-regression.sql` (với `PT409`) & `phase8-live-concurrency.cjs` | **PASS** (`PG_EXIT=0`, `CONC_EXIT=0`, `deleteWaited=true`, `sqlstate=23503`) | [postgres-regression.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/postgres-regression.log), [postgres-concurrency.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/postgres-concurrency.log) |

---

## 4. Kết quả kiểm thử chức năng thực tế trên Emulator & Admin Web

### 4.1. Authentication thật (`B1–B4`, `B10`) — **PASS**
- **Sai mật khẩu:** Hiển thị đúng thông báo `"Email hoặc mật khẩu không chính xác."` ([03-login-wrong-credentials.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/03-login-wrong-credentials.png)).
- **B1 (Đăng ký) & validation rỗng:** Chặn form rỗng ([05-register-validation-error.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/05-register-validation-error.png)); đăng ký `TEST_USER_A` hiện hộp thoại `"Xác minh email của bạn"` ([06-b1-register-verify-dialog.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/06-b1-register-verify-dialog.png)).
- **B2 (Chưa xác minh email):** Cố đăng nhập báo `"Tài khoản chưa xác minh email. Vui lòng kiểm tra hộp thư trước khi đăng nhập."` ([07-b2-login-unconfirmed.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/07-b2-login-unconfirmed.png)).
- **B3 (Sau xác minh & Profile):** Nhấn link xác minh thật (HTTP `303`), đăng nhập vào `MainActivity`, Profile tải đúng `Yumie Tester A` và email ([08-b3-home-logged-in.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/08-b3-home-logged-in.png), [09-b3-profile-tab.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/09-b3-profile-tab.png)).
- **B4 + Refresh Token + Mất mạng:** Force-stop vào thẳng `MainActivity`; làm hết hạn `expires_at_sec` (`1700000000`) app tự refresh token thật thành công (`1796349867`); khi tắt Wi-Fi + Data lúc token hết hạn, hiển thị đúng panel `"Mất kết nối khi khôi phục phiên"` ([10-b4-session-restore-offline.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/10-b4-session-restore-offline.png)) và khôi phục thành công khi bật lại mạng và bấm `Thử lại` (`newExp: 1796349893`).
- **B10 (Đăng xuất, Back & Đổi A → B):** Đăng xuất về `SplashActivity` (`session_generation: 5 → 6`, xóa sạch prefs), bấm Back và Force-stop mở lại vẫn ở `SplashActivity` không khôi phục phiên A ([20-b10-after-logout-relaunch.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/20-b10-after-logout-relaunch.png)); đăng nhập `TEST_USER_B` thấy hồ sơ riêng sạch (`Yumie Tester B`, `0` Công thức, `0` Yêu thích) ([21-b10-profile-user-b.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/21-b10-profile-user-b.png)).

### 4.2. Home, Detail & Explore — **PASS**
Bằng chứng chi tiết trong [section8-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section8-results.json):
- **Home:** `Đang hiển thị 15/100 công thức`, hiển thị đúng placeholder (`Ba chỉ kho nấm đông cô`) và ảnh thật (`Bánh bột lọc`) ([11-home-main.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/11-home-main.png)).
- **Detail (`Phở bò`) & `Bắt đầu nấu`:** Đầy đủ `20 nguyên liệu`, `5 bước`, `Khoảng 25p • 420p`, `Độ khó: Khó`, `Mẹo nấu ăn từ Yumie`, tác giả & `Giấy phép: CC BY-SA 4.0`, hộp thoại bước nấu `Bước 1/5` ([13-recipe-detail.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/13-recipe-detail.png), [13b-start-cooking.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/13b-start-cooking.png)).
- **Thời gian NULL & Placeholder:** `Bún ốc` hiển thị `"Chưa rõ thời gian"` (không hiện `0 phút`); `Bún xào chay` hiển thị placeholder an toàn (`Khoảng 30 phút`).
- **Tìm kiếm & Bộ lọc Explore:** `100 / 100 món`; `pho bo` (`1`), `trung` (`10`), `dau hu` (`1`); có dấu (`Phở bò: 1`, `Trứng: 10`, `Đậu hũ: 1`); danh mục (`Sáng: 43`, `Trưa: 93`, `Tối: 92`, `Nhanh: 35`, `Chay: 13`, `Nước: 27`); kết hợp bộ lọc (`Dưới 30p: 22` → `+Dễ: 22` → `+Tiết kiệm: 16` → `+Có ảnh: 5`); empty state (`0 / 100 món`) & reset; mất mạng báo `"Lỗi tải dữ liệu"` và phục hồi khi có mạng; xoay ngang không crash ([12-explore-main.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/12-explore-main.png), [12b-explore-landscape.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/12b-explore-landscape.png)).

### 4.3. Favorites thật (`B5–B6`) — **FAIL (BUG-1 P0)**
- **Hiện tượng quan sát được trên Emulator & Logcat:** Khi `TEST_USER_A` nhấn nút tim trên Home (`btnItemRecFavorite`) hoặc trong Detail (`btnDetailFavorite`), Logcat ghi nhận `Unexpected response code 403 for .../rest/v1/favorites?on_conflict=user_id,recipe_id`, bản ghi Supabase không được lưu (`count: 0`), và `FavoriteDAO` lập tức xóa phiên (`session_generation` tăng lên `2`), đẩy người dùng về `SplashActivity`.
- **Xác minh nguyên nhân gốc trên Supabase thật:** Gọi `POST /rest/v1/favorites?on_conflict=user_id,recipe_id` với `Prefer: resolution=merge-duplicates,return=minimal` (đúng header hiện tại của [FavoriteDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/FavoriteDAO.java#L473-L532)) trả về `403` (`42501: permission denied for table favorites`), trong khi `Prefer: resolution=ignore-duplicates,return=minimal` trả `201 Created` thành công.
- **Cô lập RLS `favorites` giữa User A & User B:** Đã kiểm chứng trực tiếp ở `SEC-09` (`TEST_USER_B` không đọc/chèn/xóa được bản ghi yêu thích của `TEST_USER_A`). Do BUG-1 làm kẹt UI thả tim, các thao tác đồng bộ UI qua tim Home → Explore → Favorites → Restart / nhấn liên tục / tắt mạng của B5–B6 trên UI chưa thể hoàn tất ở bản APK hiện tại.

### 4.4. Recommendation ("Hôm nay nấu gì?") — **PASS**
Bằng chứng trong [section10-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section10-results.json):
- Không chọn tiêu chí → `Tìm thấy 100 món phù hợp`, nhãn `"Gợi ý mở"`, không có `%` giả ([16b-recommendation-open.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/16b-recommendation-open.png)).
- Từng bữa (`Sáng: 43`, `Trưa: 93`, `Tối: 92`); 1 nguyên liệu (`Trứng`: `100%`) và nhiều nguyên liệu (`Trứng + Cà chua + Thịt gà`: `67%`, đúng thứ tự giảm dần).
- Khoảng thời gian khớp tuyệt đối dữ liệu thật: `< 15 phút` (`6` món, không có món `NULL`), `15–30 phút` (`29` món), `> 30 phút` (`53` món).
- Chế độ ăn nghiêm ngặt: `Món chay` (`13` món, 100% `mon_chay`, [17-recommendation-vegan.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/17-recommendation-vegan.png)), `Món nước` (`27` món).
- Tổ hợp không có kết quả (`Dưới 15 phút` + `Món nước`): trả đúng `0 món phù hợp`, không tự ý nới lỏng, hiển thị nút chủ động `"Xem 27 món khác khoảng thời gian"` ([17b-recommendation-empty-relaxed.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/17b-recommendation-empty-relaxed.png)); bấm vào hiển thị `27` món nước kèm banner giải thích.
- `Đổi gợi ý`: thay đổi thứ tự gợi ý trong cùng nhóm điểm `100%` mà không đưa món điểm thấp lên trước. Mở chi tiết hoạt động tốt (bấm tim trong màn chi tiết chịu ảnh hưởng của BUG-1).

### 4.5. Công thức cá nhân (`B7–B9`) & Fault Injection — **PASS với BUG-2 (đã có vá `PT409`) & BUG-3 (minor)**
Bằng chứng trong [section11-part1.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section11-part1.json) & [section11-fault-injection.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section11-fault-injection.json):
- Chặn dữ liệu đầu vào rỗng khi bấm Gửi duyệt.
- Tạo nháp `[YUMIE_TEST_20261204_81F] Khoai lang ap chao` (`dd599400-...`), 2 nguyên liệu, 2 bước, upload ảnh qua Android Photo Picker ([18-add-edit-recipe.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/18-add-edit-recipe.png)) → Supabase lưu `draft`, `2` nguyên liệu, `2` bước, ảnh trả HTTP `200`.
- Sửa nháp & thay ảnh #2 (`Khoai lang chanh v2`): ảnh mới lên Storage đạt HTTP `200`; **BUG-3 (minor)**: ảnh cũ của bài đã lưu vẫn còn trên Storage (`storageObjectCountForA: 2`) chứ không tự xóa sau khi thay ảnh.
- Gửi duyệt (`pending`): Profile hiện `Chờ duyệt`, ẩn nút Xóa, mở chỉ xem `RecipeDetailActivity` ([18b-profile-my-recipes.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/18b-profile-my-recipes.png)).
- Xóa nháp (`Nhap se xoa`) & Hủy soạn (`Huy soan`): xóa sạch khỏi `recipes`; hủy soạn không tạo bản ghi rác.
- **Fault injection mất phản hồi sau commit:** Reverse proxy ghi nhận Supabase RPC `user_save_recipe` commit `200 OK` rồi cắt socket (`socket.destroy()`). Đối chiếu theo `p_recipe_id` thấy đúng `1` bản ghi kèm đủ nguyên liệu/bước; gửi lại với `p_expected_updated_at` chuẩn cập nhật thành công và chỉ tồn tại **đúng `1` dòng (0 trùng lặp)**. Phép thử xung đột `updated_at` cũ trên bản `005` cũ tái hiện BUG-2 (timeout >6s/45s).

### 4.6. Tích hợp Admin Web (`C1–C4`) — **PASS**
Bằng chứng trong [section12-c2.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section12-c2.json), [section12-c1_c3.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section12-c1_c3.json), [section12-c4.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section12-c4.json):
- **C2:** `TEST_USER_A` đăng nhập Admin Web bị chặn (`"Tài khoản không có quyền quản trị"`, [18c-admin-nonadmin-blocked.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/18c-admin-nonadmin-blocked.png)).
- **C1 & C3:** Admin thấy `[YUMIE_TEST_20261204_81F] Khoai lang chanh v2` đầy đủ nguyên liệu, bước nấu, mẹo và ảnh `240px` ([19-admin-approvals.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/19-admin-approvals.png)), bấm Từ chối → Android Profile hiện `Bị từ chối`, mở form hiện banner `"Công thức này từng bị từ chối duyệt..."` ([19c-android-rejected-banner.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/19c-android-rejected-banner.png)), sửa thành `...v3` và gửi duyệt lại (`pending`).
- **C4:** Admin Duyệt & Xuất bản → trạng thái `published`, giữ nguyên `owner_id = userA`, `source_type = user`, `2` nguyên liệu, `2` bước ([19b-admin-approved-done.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/19b-admin-approved-done.png)); Android Explore cập nhật `1 / 101 món` và mở xem được công thức công khai ([19d-android-published-user-recipe.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/19d-android-published-user-recipe.png)).

---

## 5. Ma trận kiểm thử phân quyền thực tế (RLS & Storage Security — 12/12 PASS)

Toàn bộ kết quả kiểm chứng trực tiếp bằng JWT thật của `TEST_USER_A` và `TEST_USER_B` ([section13-rls-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/section13-rls-results.json)):

| Ca | Kịch bản tấn công bị chặn | HTTP Status & SQLSTATE/Code | Trạng thái dữ liệu trước/sau | Kết quả |
| --- | --- | --- | --- | --- |
| `SEC-01` | `my_admin_status()` với user thường A/B | `200`, `false` | Không có quyền admin | **PASS** |
| `SEC-02` | User A gọi `admin_review_recipe` / `admin_save_recipe` | `403`, `42501` | Draft vẫn `draft` | **PASS** |
| `SEC-03` | User A tự xuất bản (`user_save_recipe`/`PATCH`/`POST`) | `403`, `42501` | Draft vẫn `draft`, 0 bài publish | **PASS** |
| `SEC-04` | User A giả/đổi `owner_id` sang B | `403`, `42501` | `owner_id` vẫn là User A | **PASS** |
| `SEC-05` | User A đổi `source_type` thành `wiki` | `403`, `42501` | `source_type` vẫn `user` | **PASS** |
| `SEC-06` | User A sửa hoặc xóa 1 công thức `wiki` | `200` với `0` dòng tác động (`[]`) | `Phở bò` nguyên vẹn 100% | **PASS** |
| `SEC-07_08` | User B đọc/sửa/xóa/RPC vào draft riêng tư của A | `GET: []`, `PATCH/DEL: 0 rows`, RPC `500/P0002` | Tiêu đề & trạng thái draft giữ nguyên | **PASS** |
| `SEC-09` | User B đọc/chèn/xóa `favorites` của A | `GET: []`, `POST: 403/42501`, `DEL: 0 rows` | Favorite test của A còn nguyên | **PASS** |
| `SEC-10` | User thường upload vào `system/<uuid>.png` | `400` (`statusCode: 403`, `AccessDenied`) | `system/` có `0` file | **PASS** |
| `SEC-11` | User A upload vào `users/<B>/<uuid>.png` | `400` (`statusCode: 403`, `AccessDenied`) | Thư mục B có `0` file | **PASS** |
| `SEC-12` | User A `x-upsert: true` ghi đè ảnh chưa tham chiếu; B xóa/ghi đè ảnh A | A upsert `400/403`; A delete unused `200`; B `400/403` | Khóa overwrite đồng thời an toàn | **PASS** |
| `SEC-13` | User A xóa ảnh đang gắn với draft | `400` (`403 AccessDenied`) | Ảnh vẫn GET `200 OK` | **PASS** |

---

## 6. Giao diện, Hiệu năng, Logcat & Phân loại 313 cảnh báo Lint

- **UI đa điều kiện:** Dark Mode ([22-ui-dark-mode.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/22-ui-dark-mode.png)), màn hình nhỏ `720×1280 @ 320dpi` ([23-ui-small-screen.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/23-ui-small-screen.png)), xoay ngang ([12b-explore-landscape.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/screenshots/12b-explore-landscape.png)) hiển thị ổn định, không chồng lấp hay crash.
- **Đo thời gian thực tế:** Tải `100` công thức Supabase `2624ms`; tải `207` nguyên liệu `234ms`; `user_save_recipe` tạo mới `364ms`, cập nhật hợp lệ `253ms`. (Thời gian toàn trình UIAutomator chuyển màn gợi ý bao gồm chu kỳ dump XML dao động `5.5s–17s`.)
- **Audit Logcat cuối ([final-logcat-audit.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/logs/final-logcat-audit.json)):** Quét `402,594` dòng → `appCrashes: 0`, `credentialLeaks: 0`.
- **Phân loại `313` cảnh báo Lint (`0` errors)** ([lint-breakdown.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/lint-breakdown.json)):
  - **Nhóm đáng sửa sau khi chốt MVP (chất lượng/hiệu năng, tổng `133` warnings):** `SetTextI18n` (`59`), `HardcodedText` (`41` — chuẩn hóa chuỗi UI sang `strings.xml`), `NotifyDataSetChanged` (`12` — thay bằng `DiffUtil` / notify dải cụ thể), `Overdraw` (`12` — tối ưu background lồng nhau), `DisableBaselineAlignment` (`4`), `ClickableViewAccessibility` (`2` ở `SplashActivity`), `InefficientWeight` (`1`), `TooManyViews` (`1`), `RtlSymmetry` (`1`).
  - **Nhóm không ảnh hưởng hành vi MVP (`180` warnings):** `UnusedResources` (`114` — tài nguyên/icon dự phòng), `TypographyEllipsis` (`16`), `UnusedAttribute` (`15`), `IconLocation` (`10`), `UselessParent` (`9`), `ApplySharedPref` (`6` — dùng có chủ đích `.commit()` đồng bộ 2 pha trong `SessionHelper`), `UseTomlInstead` (`4`), `NewerVersionAvailable` (`2`), `CustomSplashScreen` (`1`), `AndroidGradlePluginVersion` (`1`), `GradleDependency` (`1`), `StaticFieldLeak` (`1` — `ApplicationContext` an toàn trong `PicassoHelper`). (`133 + 180 = 313` warnings.)

---

## 7. Dọn dẹp sau kiểm thử (`C5`)

Đã thực thi [cleanup_c5.cjs](file:///c:/Users/admin/.gemini/antigravity/brain/aefcc5cb-11c6-4f83-a52a-c4c8c2a266fa/scratch/cleanup_c5.cjs) và xác minh bằng `Prefer: count=exact` ([post-cleanup-c5.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261204_final/data/post-cleanup-c5.json)):
- `recipes`: `100` (`published = 100`, thiếu Wiki = `0`, thừa published = `0`).
- `ingredients`: `207` • `recipe_ingredients`: `1210` • `recipe_steps`: `351`.
- Công thức test còn lại (`*YUMIE_TEST*` / của A & B): `0`.
- Favorites còn lại (của A & B / toàn bảng): `0`.
- Storage objects còn lại (`users/A`, `users/B`, `system/`): `0`.
- Hai tài khoản thường đã xác minh (`TEST_USER_A` và `TEST_USER_B`) được giữ lại để phục vụ tái kiểm thử khi vá xong 2 lỗi P0.

---

## 8. Đề xuất hành động tối thiểu trước khi chốt MVP

1. **Sửa `BUG-1` ở Android ([FavoriteDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/FavoriteDAO.java#L473-L607)):** Đổi `Prefer` thành `resolution=ignore-duplicates,return=minimal` và không xóa phiên đăng nhập cho lỗi `403` RLS (chỉ xóa khi `401`/refresh token mất hiệu lực).
2. **Triển khai `BUG-2` SQL fix (`PT409`) lên Supabase sau khi xác nhận:** Chạy lại bản [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql) đã vá (`PT409`) trong Supabase SQL Editor (cũng cân nhắc cập nhật tương tự cho `002` + `approval-dao.js` nếu được phép sửa `001–004`).
3. Chạy lại xác nhận mục `Favorites B5–B6` và `409 Conflict` trực tiếp trên Supabase thật trước khi ký chốt MVP.

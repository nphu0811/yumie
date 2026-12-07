# YUMIE — BÁO CÁO VÁ LỖI CUỐI & TÁI KIỂM THỬ LIVE (PHASE 8.2)

**Ngày thực hiện:** 07/12/2026  
**Phạm vi:** Vá triệt để `BUG-1`, `BUG-2`, `BUG-3` phát hiện ở Phase 8.1; chạy mới toàn bộ kiểm thử tự động (Android + Admin Web + PostgreSQL 18), tái kiểm thử live trên Android Emulator (`emulator-5554`), Supabase thật, Admin Web, dọn sạch baseline `C5` và đóng gói `Yumie_MVP_Final.zip`.  
**Ngoài phạm vi MVP (giữ nguyên không triển khai):** Phase 7.7 (Python Backend, AI, ML, LLM, RAG).

> [!WARNING]
> **TRẠNG THÁI CHỐT MVP HIỆN TẠI: CHƯA THỂ KẾT LUẬN `MVP PASS` CUỐI CÙNG — ĐANG CHỜ TRIỂN KHAI MIGRATION `007` LÊN SUPABASE THẬT.**
> - **`BUG-1` (Favorites `ignore-duplicates` + giữ phiên khi gặp HTTP `403`/`429`/`5xx`/mất mạng):** Đã vá & kiểm thử live **PASS (`12/12` ca B5–B6 + `403` probe)**.
> - **`BUG-3` (Dọn ảnh cũ trên Storage sau khi lưu/đổi ảnh công thức cá nhân an toàn):** Đã vá (kèm sửa `DELETE` header Storage bỏ `Content-Type: application/json`) & kiểm thử live trên cả Draft và Rejected -> Resubmit **PASS**.
> - **`BUG-2` (`SQLSTATE PT409` cho `user_save_recipe` & `admin_review_recipe`):** Code Android ([RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java#L1213-L1309)), Admin Web ([approval-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/approval-dao.js#L26), [recipe-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/recipe-dao.js#L116)), bộ regression PostgreSQL 18 (`PG_EXIT=0`, `CONC_EXIT=0`) và file [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) đã hoàn tất và **PASS cục bộ**. Tuy nhiên, theo đúng nguyên tắc không tự đẩy SQL lên Supabase khi chưa được xác nhận, các ca **Kiểm thử BUG-2 trên Supabase thật (Mục 4)** hiện được ghi nhận là **`BLOCKED` (chờ chủ dự án duyệt & chạy migration `007`)**.

---

## 1. Tổng hợp các bản vá Phase 8.2

### 1.1. `BUG-1` — Favorites Idempotency & Xử lý lỗi giữ phiên (`403`, `429`, `5xx`, timeout)
- **[FavoriteDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/FavoriteDAO.java):**
  - Đổi header `Prefer` khi thêm yêu thích (`POST /favorites?on_conflict=user_id,recipe_id`) sang `PREFER_INSERT_IGNORE_DUPLICATES = "resolution=ignore-duplicates,return=minimal"` (dòng `40`, `545`) để PostgREST dùng `ON CONFLICT DO NOTHING`, không đụng quyền `UPDATE` (không cấp `GRANT UPDATE` trên `favorites` và không nới lỏng RLS).
  - Bổ sung `override cancel()` trong `executeFavoriteMutation` gọi `FavoriteSessionCache.unlockToggle(expectedGeneration, recipeId)` tránh kẹt khóa khi bấm nhanh hoặc hủy request.
  - Chuẩn hóa phân loại lỗi qua `ApiErrorAction`, `classifyApiErrorAction(...)` (dòng `572`) và `isUnrecoverableSessionError(...)` (dòng `587`) trong `handleAuthAwareError` (dòng `592`): HTTP `401` chỉ thử `refreshSession` tối đa 1 lần; **HTTP `403` (RLS/thiếu quyền), `429`, `5xx`, `TimeoutError` và mất mạng giữ nguyên phiên và trả thông báo lỗi nghiệp vụ**, chỉ xóa `SessionHelper` + `FavoriteSessionCache` khi phiên thực sự không thể khôi phục.
- **Rà soát đồng bộ toàn bộ DAO / Helper:** Đã áp dụng chung `FavoriteDAO.isUnrecoverableSessionError(...)` tại [ProfileDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/ProfileDAO.java#L97-L239), [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java#L630-L1191) và [StorageHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/StorageHelper.java#L348-L596).

### 1.2. `BUG-2` — Chuyển xung đột nghiệp vụ `40001` → `PT409`
- **Đối chiếu bản `005` & tạo [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql):**
  - Đối chiếu bản `005` từng triển khai sớm trước Phase 8.1 phát hiện khác biệt ở hai điểm: mã lỗi `'40001'` gây PostgREST retry >45s và nhánh ghi trực tiếp `private.guard_user_recipe_write()` chưa gọi `private.verify_and_lock_user_recipe_image(v_clean_img)`.
  - Migration `007` chạy idempotent trong `begin; ... commit;`: đồng bộ `private.guard_user_recipe_write()`, chuyển hai nhánh xung đột chủ động trong `public.user_save_recipe(...)` và một nhánh xung đột trong `public.admin_review_recipe(...)` từ `'40001'` → `'PT409'`, **giữ nguyên 100% chữ ký hàm, `SECURITY INVOKER`, `set search_path = ''`, quyền `REVOKE`/`GRANT EXECUTE to authenticated`, kiểm tra `owner_id`/`source_type`/`status`, optimistic concurrency, khóa ảnh `006`, xử lý `serialization_failure` thật của PostgreSQL và không đụng dữ liệu `004`**.
- **Admin Web & Android:**
  - [approval-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/approval-dao.js#L26) và [approvals.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/approvals.js) nhận diện `PT409` (kèm tương thích ngược `40001` và HTTP `409` không mã), thông báo Admin tải lại và tuyệt đối không auto-retry quyết định duyệt đã xung đột. [recipe-dao.js](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/js/recipe-dao.js#L116) nhận diện `PT409` / `40001` là `conflict` mà không làm sai lệch `23505`.
  - [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java#L1213-L1309) phân tách `SaveRpcErrorKind` + `classifySaveRpcError(statusCode, rawBody)`: phân biệt `PT409`/`40001` (`CONFLICT` — phân rõ `"đã tồn tại"` vs `"đã thay đổi"` thay vì gán cứng thông báo `updated_at`), HTTP `409` với `23505` (`DEFINITE_ERROR`), `P0002` (không đổ lỗi nhầm thiếu migration `005`) và `PGRST202` (`MISSING_RPC`).

### 1.3. `BUG-3` — Dọn ảnh cũ sau khi lưu / đổi ảnh an toàn (+ Sửa `DELETE` Fastify Storage)
- **[UserMediaJournal.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/UserMediaJournal.java#L26):** Bổ sung `STATE_RETIRED = "retired"` và trường `replacedImagePath` trong `PendingSaveOp` (giữ chặt phạm vi `users/<userId>/...`, tương thích ngược 7 & 8 tham số).
- **[StorageHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/StorageHelper.java#L170-L956):**
  - Bổ sung `resolveReplacedUserImagePathForCleanup(...)` (chỉ chọn ảnh cũ thuộc `users/<userId>/...`, bỏ qua ảnh `wiki`/`system/`/ngoài hệ thống/trùng đường dẫn kể cả có `?query` hoặc `#fragment`) và `cleanupReplacedUserRecipeImage(...)` / `cleanupPendingRetiredImages(...)` kiểm tra `session_generation`, tồn tại phiên, và tham chiếu `public.recipes` trước khi gửi `DELETE` chịu bảo vệ trigger `23503` của migration `006`.
  - **Sửa lỗi tương thích Supabase Storage (Fastify) phát hiện khi chạy live:** Request `DELETE /storage/v1/object/recipe-images/...` không có body bị Storage API trả `HTTP 400 FST_ERR_CTP_EMPTY_JSON_BODY` nếu kế thừa header `"Content-Type: application/json"`. Đã bổ sung `buildStorageDeleteHeaders(accessToken)` (dòng `886`) loại bỏ `Content-Type` khi gửi `DELETE`, xác nhận Storage live trả `200 OK` và danh sách bucket giảm còn đúng `1` file mới.
- **[AddEditRecipeActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AddEditRecipeActivity.java#L119-L1028):** Theo dõi `originalSavedImageUrl` (lưu/khôi phục qua `KEY_ORIGINAL_SAVED_IMAGE_URL`), giữ trạng thái chờ nhẹ cho tới khi bước dọn ảnh sau `onSuccess` (hoặc `reconcileAmbiguousSave` thành công với URL mới khác ảnh cũ) hoàn tất; tuyệt đối **không** xóa ảnh cũ khi validation lỗi, khi gặp xung đột, khi timeout chưa đối chiếu, hoặc khi hủy/thoát phiên.

---

## 2. Kết quả chạy mới toàn bộ kiểm thử tự động (sau bản sửa cuối)

| Hạng mục | Lệnh / Công cụ thực thi | Kết quả xác minh thực tế | Bằng chứng log / XML |
| --- | --- | --- | --- |
| Build Debug, AndroidTest, Unit Test & Lint | `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --rerun-tasks --no-daemon --no-configuration-cache` | **PASS** (`BUILD SUCCESSFUL in 2m 18s`, `76` tasks); `app-debug.apk` (`8,642,856` bytes) & `app-debug-androidTest.apk` (`607,623` bytes) | [gradle-build-test-lint.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/gradle-build-test-lint.log) |
| JVM Unit Tests | 8 test classes (`TEST-*.xml`) | **PASS — 47/47 tests** (`0` failures, `0` errors, `0` skipped): `AddEditValidationTest` (`4`), `AuthAndSessionTest` (`11`), `ExampleUnitTest` (`1`), `ExploreFilterTest` (`5`), `FavoriteSyncTest` (`5`), `Phase8ReviewFixesTest` (`10`), `RecipeParserAndFormatterTest` (`4`), `RecommendationEngineTest` (`7`) | `app/build/test-results/testDebugUnitTest/` |
| Android Lint Debug | `:app:lintDebug` | **PASS — `0` errors, `313` warnings** | [lint-results-debug.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/lint-results-debug.xml) |
| Android Instrumentation | `adb shell am instrument -w com.example.yumie.test/androidx.test.runner.AndroidJUnitRunner` trên `emulator-5554` | **PASS — 16/16 tests** (`Time: 36.641s`: `AuthAndProfileInstrumentedTest` `8`, `ExampleInstrumentedTest` `1`, `ExploreAndRecommendationInstrumentedTest` `4`, `RecipeDaoLiveTest` `3`) | [instrumentation.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/instrumentation.log) |
| Admin Web Unit & JSDOM Regression | `node --test tests/phase4.test.cjs tests/phase4-harness.test.cjs tests/phase5.test.cjs tests/phase5-auth.test.cjs` | **PASS — 55/55 tests** (`0` fail, `0` skip, gồm test mới cho `PT409`, `23505` và JSDOM Approvals conflict không auto-retry) | [admin-unit-tests.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/admin-unit-tests.log) |
| PostgreSQL 18 Regression (`001`–`007`) & Concurrency | `phase8-postgres-regression.sql` & `phase8-live-concurrency.cjs` trên PG `18.4` (`127.0.0.1:55481`) | **PASS** (`PG_EXIT=0`, `PHASE8_SQL_REGRESSION_PASS`; `CONC_EXIT=0`, `RPC_SAVE_THEN_DELETE` & `DIRECT_SAVE_THEN_DELETE` `23503`, `ADMIN_CONCURRENT_REVIEW_PT409` `PT409`) | [postgres-regression.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/postgres-regression.log), [postgres-concurrency.log](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/logs/postgres-concurrency.log) |

---

## 3. Kết quả tái kiểm thử trực tiếp (Live) trên Emulator, Supabase & Admin Web

### 3.1. `BUG-1` — Favorites `B5–B6` trên Supabase thật (12/12 PASS)
Chi tiết đầy đủ trong [section9-favorites-retest.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section9-favorites-retest.json):
1. Lưu món `Ba chỉ kho nấm đông cô` từ **Home**: `MainActivity` giữ nguyên không văng, DB `favorites = 1`, `session_generation` giữ nguyên (`[01-b5-home-favorited.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/01-b5-home-favorited.png)`).
2. Kiểm tra tim trên **Khám phá** (`Ba chi kho`): hiển thị `content-desc="Bỏ yêu thích"`.
3. Kiểm tra tim trên **Chi tiết**: hiển thị `"Bỏ yêu thích"`.
4. Tab **Yêu thích** (`1 món`) & **Force-stop** mở lại app: giữ đúng `1` món đã lưu (`[02-b5-favorites-saved.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/02-b5-favorites-saved.png)`).
5. Lưu trùng idempotent (`resolution=ignore-duplicates`): trả `HTTP 201`, DB giữ đúng `1` bản ghi (không trùng, không lỗi).
6. Bỏ lưu trên app: giao diện chuyển trống kèm CTA `Khám phá món ngon`, DB `0` bản ghi (`[03-b6-favorites-empty.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/03-b6-favorites-empty.png)`).
7. Bấm nhanh nhiều lần nút tim trong Detail: không crash, giữ ổn định `RecipeDetailActivity`, DB đồng bộ `1` bản ghi.
8. Mất mạng khi bỏ lưu rồi bật mạng lại: giao diện rollback giữ `1 món`, không văng khỏi `MainActivity`, DB sau khôi phục mạng vẫn là `1`.
9. Token hết hạn (`expires_at_sec = 1700000000` → tự refresh lên `1796660642`): bỏ lưu → DB `0`, lưu lại → DB `1` thành công.
10–11. Đổi tài khoản A (`gen = 1`) → B (`gen = 3`): tab Yêu thích của B trống sạch (`[04-b6-user-b-favorites-empty.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/04-b6-user-b-favorites-empty.png)`); REST với JWT B đọc/chèn/xóa favorites của A đều bị chặn (`GET: 0 rows`, `POST: 403/42501`, `DELETE: 0 rows`), bài yêu thích của A còn nguyên (`1`).
12. `HTTP 403` probe (`PATCH /rest/v1/favorites` không cấp quyền `UPDATE` trả `403 / 42501` và chèn chéo `user_id` trả `403`): app vẫn giữ phiên ổn định trên `MainActivity`, không bị đăng xuất.

### 3.2. `BUG-3` & Luồng Công thức cá nhân (`B7–B9`) + Admin Web (`C1–C4`) — PASS
Bằng chứng trong [section11-bug3-retest.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section11-bug3-retest.json), [section12-c1_c3.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section12-c1_c3.json) và [section12-c4.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section12-c4.json):
- **Validation rỗng & lỗi lưu khi sửa nháp:** Tạo nháp `Khoai lang ap chao` với Ảnh #1 (`HTTP 200`, `storageCount = 1`); sửa tên không hợp lệ (`"a"`) + xóa ảnh bấm Lưu → bị chặn validation và Ảnh #1 cũ **vẫn nguyên `HTTP 200` trên Storage** (không xóa nhầm trước khi commit).
- **Đổi ảnh trong Nháp (`BUG-3`):** Chọn Ảnh #2 qua Android Photo Picker và lưu thành công → Ảnh #1 cũ bị xóa khỏi Storage (`origin ?nocache=` trả `400`, còn Ảnh #2 trả `200`) và thư mục Storage của `TEST_USER_A` chỉ còn đúng **1 file duy nhất** (`[05-bug3-draft-replaced-photo.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/05-bug3-draft-replaced-photo.png)`).
- **Gửi duyệt `pending` & xóa nháp:** Bài `pending` khóa sửa/xóa (`delButtonsOnPending = 0`, mở sang `RecipeDetailActivity`, `[06-b8-profile-pending.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/06-b8-profile-pending.png)`); tạo & xóa nháp thứ 2 sạch DB; hủy soạn bài mới không để lại rác trong DB hay Storage.
- **Tích hợp Admin Web `C1–C4` & Đổi ảnh khi sửa bài `rejected` (`BUG-3`):**
  - `C2`: `TEST_USER_A` đăng nhập Admin Web bị chặn (`"Tài khoản không có quyền quản trị"`, `[07-c2-admin-nonadmin.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/07-c2-admin-nonadmin.png)`).
  - `C1 & C3`: Admin từ chối bài `...v2` (`[08-c1-admin-approvals.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/08-c1-admin-approvals.png)`); Android mở lại hiện banner từ chối (`[09-c3-android-rejected-banner.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/09-c3-android-rejected-banner.png)`), đổi sang **Ảnh #3** và gửi duyệt lại → Ảnh #2 cũ bị dọn (`origin ?nocache=`: `400`, Ảnh #3: `200`, `storageCountForA = 1`).
  - `C4`: Admin duyệt & xuất bản bài `...v3` (`[10-c4-admin-approved.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/10-c4-admin-approved.png)`); Explore Android cập nhật `1 / 101 món`, mở xem & thả tim công khai thành công (`[11-c4-android-published.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/11-c4-android-published.png)`).

### 3.3. Hồi quy UI (`Home`, `Explore`, `Gợi ý`), Dark Mode, Màn nhỏ, RLS (`12/12`), Logcat & Dọn dẹp `C5` — PASS
- **UI Smoke ([section8-10-14-ui-smoke.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section8-10-14-ui-smoke.json)):** Home `Đang hiển thị 15/100 công thức`; Explore tìm `pho bo` → `1 / 100 món` (`Phở bò`), `bun oc` → `"Chưa rõ thời gian"`; Gợi ý `Món chay` → `Tìm thấy 13 món phù hợp`; **Dark Mode** (`[12-ui-dark-mode.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/12-ui-dark-mode.png)`) và **màn hình nhỏ `720×1280 @ 320dpi`** (`[13-ui-small-screen.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/screenshots/13-ui-small-screen.png)`) hiển thị rõ ràng, không vỡ hay văng màn.
- **Bảo mật RLS & Storage (`SEC-01` → `SEC-13`):** **12/12 PASS** ([section13-rls-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/section13-rls-results.json)).
- **Dọn dẹp `C5` ([post-cleanup-c5.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/post-cleanup-c5.json)):** Khớp tuyệt đối baseline: `recipes published = 100` (thiếu `0`, thừa `0`), `ingredients = 207`, `recipe_ingredients = 1210`, `recipe_steps = 351`, công thức test = `0`, favorites A/B = `0`, Storage `users/A` & `users/B` & `system` = `0`.
- **Audit Logcat cuối ([logcat-audit.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_2/data/logcat-audit.json)):** Quét `147,504` dòng log hệ thống (`4,309` dòng liên quan `com.example.yumie`) → `appCrashes = 0`, `credentialLeaks = 0`, `favorites403HitsInApp = 0`. *(Trong quá trình quét log tổng cũng đã loại trừ thành công nhiễu `password: false` từ `AccessibilityNodeInfoDumper` và không lưu raw `adbd` log vào repo.)*

---

## 4. Hạng mục đang `BLOCKED` (chờ triển khai Migration `007` trên Supabase thật)

Các ca kiểm thử trong **Mục 4 (Kiểm thử `BUG-2` trên Supabase thật)** chưa thể xác nhận PASS live do chưa được phép chạy [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) lên Supabase Cloud:
1. **RPC `public.user_save_recipe` trên Supabase thật:** Tạo draft hợp lệ, cập nhật `updated_at` hợp lệ, cập nhật `updated_at` cũ nhận ngay `HTTP 409` / `PT409` (không treo >45s hay retry), tạo lại UUID đã tồn tại nhận `PT409` không sinh trùng, hai phiên chỉnh sửa cùng công thức, timeout sau commit đối chiếu kết quả, không ghi đè nội dung mới, đo thời gian phản hồi thực tế.
2. **RPC `public.admin_review_recipe` & Admin Web trên Supabase thật:** Hai phiên Admin mở cùng công thức `pending`, phiên 1 duyệt xong, phiên 2 thao tác `updated_at` cũ nhận ngay `HTTP 409` / `PT409`, Admin Web báo yêu cầu tải lại và không thay đổi trạng thái trong database.

---

## 5. Đóng gói bàn giao & Bước tiếp theo

- **Gói bàn giao sạch:** [Yumie_MVP_Final.zip](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_MVP_Final.zip) (đã loại trừ `.gradle`, `.idea`, `build`, `node_modules`, `.git`, `.impeccable`, `20261204_81`, `local.properties`, file log crash/`*.zip`, và quét `secretHits = 0` trên toàn bộ tệp văn bản).
- **Bước tiếp theo để chốt `MVP PASS`:** Chủ dự án rà soát và chạy [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) trong Supabase SQL Editor, sau đó xác nhận để chạy nốt vòng kiểm thử **Mục 4 (`PT409` live user & concurrent Admin)**.

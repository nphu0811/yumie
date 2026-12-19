# YUMIE — BÁO CÁO NGHIỆM THU PHASE 9.2.2, 9.2.3 & 9.2.4

**Ngày nghiệm thu:** 2026-12-09  
**Phiên bản nguồn:** `Yumie_Final_V2` → `Yumie_Final_V3` (`c:\Users\admin\AndroidStudioProjects\Yumie`)  
**Trạng thái:** **Đạt nghiệm thu (Triển khai thành công lên Supabase Cloud & kiểm thử đầy đủ Build, Unit, Lint, PG18, Edge, Admin Web & Emulator UI E2E)**  
**Phạm vi không triển khai:** Không tích hợp AI, RAG, Embedding, pgvector, AI Vision hoặc Phase 9.3+.

---

## 1. Sao lưu tiền triển khai (`2026-12-09`)

- Thư mục backup ngoài repository (không đóng gói vào ZIP): `C:\Users\admin\Yumie_Backups\20261209_pre_phase9_2_3_9_2_4\`
  - `db/yumie_db_full.dump` (`612,298` bytes, custom archive `665` TOC entries đã kiểm tra `pg_restore --list`)
  - `db/yumie_db_full.sql` (`833,275` bytes), `db/yumie_roles.sql`, `db/yumie_extensions.sql`
  - `edge_function_old/supabase/functions/delete-account/{index.ts,handler.ts}` (phiên bản v2 tải trước khi nâng cấp)
  - `manifest/pre_deploy_baseline.json`, `manifest/wiki_images_migration_manifest.json`, `manifest/rollback_924_wiki_images.sql`
- Lưu ý bảo mật: Toàn bộ file backup và key/credential chỉ giữ ở cục bộ ngoài repository.

---

## 2. Tổng hợp các hạng mục đã hoàn thành & triển khai Cloud

### A. Phase 9.2.2 — Vòng quay Yumie (Android Java + XML)
- **Gỡ hệ thống gợi ý cũ** (`RecommendationResultsActivity`, `RecommendationResultsAdapter`, `WhatToCookBottomSheet`, `RecommendationFilter`, `RecommendationResult`, `RecommendationEngine`, layout tương ứng và `RecommendationEngineTest`); giữ nguyên `RecipeFilterHelper` và `survey_ing_*` đang dùng chung.
- **Vòng quay Yumie (`RecipeWheelActivity`, `RecipeWheelView`, `WheelConfettiView`, `WheelCustomPickerBottomSheet`, `WheelPickerAdapter`, `RecipeWheelHelper`, `RecipeWheelConfigStore`, `RecipeDAO.getAllPublicRecipesForWheel`):**
  - Chế độ **Tự động**: chọn ngẫu nhiên 2–8 công thức `published + public` từ **toàn bộ kho món ăn** (không chỉ 10 món đầu), ưu tiên món có ảnh hợp lệ, bổ sung placeholder nếu thiếu ảnh, không trùng ID.
  - Chế độ **Tùy chỉnh**: chọn 2–8 món qua tab `Tất cả món ăn` và `Món yêu thích`, có tìm kiếm và chống trùng, lưu `SharedPreferences` tách riêng theo từng tài khoản và đối chiếu lại quyền truy cập khi mở lại.
  - Animation quay 3.2–4.6s trên Canvas + `ValueAnimator`, vô hiệu hóa thao tác thay đổi khi đang quay, hủy animation đúng lifecycle, kim chỉ 12 giờ khớp tuyệt đối kết quả Random và hộp thoại `Yumie đã chọn!` (đã sửa `WheelConfettiView.onMeasure` và padding nút ở `dialog_wheel_result.xml` sau khi rà soát ảnh chụp màn hình).
- **Home ưu tiên công thức có ảnh (`RecipeDisplayHelper.prioritizeRecipesWithImages` + `RecipeDAO.getHomeSectionRecipes`):**
  - Các section gợi ý trên Home ưu tiên công thức có URL ảnh hợp lệ và chỉ chèn món placeholder khi nhóm chưa đủ `3` món có ảnh; **không** lọc bỏ món thiếu ảnh ở Search, Explore, Favorites, My Recipes hay Vòng quay Tùy chỉnh, và giữ nguyên thứ tự Favorites.

### B. Phase 9.2.3 — Ảnh đại diện & Tài khoản (`013` + `delete-account` v3)
- **Triển khai theo thứ tự an toàn lên Supabase Cloud:**
  1. Chạy [013_user_avatars_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/013_user_avatars_storage.sql) (không chạy lại `001–012`): tạo bucket riêng tư `user-avatars` (`public = false`, giới hạn `2 MB`, MIME `image/jpeg, image/png, image/webp`); RLS cho phép chủ sở hữu upload/xem/xóa ảnh rảnh của mình, người dùng khác chỉ đọc avatar hiện hành của tác giả có bài `published + public` (ẩn hoàn toàn với `anon`); thêm cột `profiles.avatar_customized`, cập nhật `private.sync_profile_from_oauth_metadata` không ghi đè avatar người dùng đã tùy chỉnh hoặc xóa khi đăng nhập Google lại; bổ sung `public.update_my_avatar()`, trigger `yumie_guard_profile_avatar_write`, bảo vệ `23503` khi xóa avatar đang gắn và mở rộng `is_strict_owned_user_image`, `collect_user_recipe_image_paths`, `service_verify_deletable_image_paths`, `service_reconcile_deleted_auth_jobs` cho `user-avatars`.
  2. Deploy Edge Function `delete-account` **v3 (`ACTIVE`, `--no-verify-jwt`)**: xử lý cả `user-avatars` trong luồng xóa chính và reconciliation, giữ nguyên xác thực JWT nội bộ (`auth.getUser()`), re-auth (`password` / `google`), write guard và toàn bộ `completed` deletion jobs.
- **Android Client (`ProfileFragment`, `AvatarCropActivity`, `SquareCropImageView`, `StorageHelper`, `ProfileDAO`, `SessionHelper`, `CommunityFragment`):**
  - Bổ sung icon camera tại `ProfileFragment`, hộp thoại thông báo hiển thị tại Cộng đồng, dùng `ActivityResultContracts.PickVisualMedia` (không xin quyền đọc toàn bộ bộ nhớ ngoài), cắt vuông `SquareCropImageView` kèm preview & tiến trình upload, nén JPEG vuông <= 2 MB, dọn avatar cũ sau khi commit DB hoặc dọn file mồ côi khi lỗi; đồng bộ avatar trên Profile và Community; tự làm mới không ghi đè avatar tùy chỉnh khi refresh token/Google login.
  - Khắc phục lỗi phát hiện khi chạy E2E trên `AvatarCropActivity`: đổi thứ tự gán `loadedBitmap = decoded` trước `setBusyState(false)` để nút **Lưu** được kích hoạt ngay sau khi giải mã xong ảnh.

### C. Phase 9.2.4 — Khôi phục ảnh công thức Wiki & Phương án A (Giữ 100 món Wiki)
- **Upload & cập nhật nguyên tử:** Đã upload **`66` ảnh WebP** (`59` ảnh Wikimedia hợp lệ đã giải mã & kiểm tra trực quan + `7` ảnh khôi phục từ nguồn Wikimedia/mở) lên `recipe-images/system/<recipe_id>.webp`, kiểm tra HTTP GET 200 + `RIFF/WEBP` trên từng CDN URL trước khi cập nhật đồng bộ `image_url`, `image_source_url`, `image_license`, `image_author` trong một transaction cho `66` công thức Wiki (`apply-wiki-image-migration-924.mjs`).
- **Kiểm tra giải mã live sau cập nhật:** Toàn bộ **`66/66` URL CDN** trả HTTP 200 và giải mã thành công bằng Pillow (`format = WEBP`, kích thước >= 100px, đủ `image_source_url`, `image_license`, `image_author`).
- **Phương án A cho `34` món còn lại:** Giữ nguyên **`34` công thức** với `image_url = null`, bảo toàn **`100` công thức Wiki**, **`207` nguyên liệu** và **`1` favorite** gốc (`#77 Nấm kim châm hấp nước tương`). Toàn bộ 7 màn hình Android và Admin Web đều hiển thị placeholder đồng nhất.
- **Ghi công bản quyền (Attribution):** `RecipeDetailActivity` (`cardSourceAttribution` / `layoutImageAttribution`) và Admin Web (`Yumie_Admin/js/recipes.js` drawer + `page-ui.js` Community drawer + `recipe-form.js`) đều hiển thị đầy đủ tác giả ảnh, giấy phép và liên kết nguồn ảnh gốc.

---

## 3. Kết quả kiểm thử (Đầy đủ, sau bản sửa cuối)

| Nhóm kiểm thử | Kết quả thực tế | Phạm vi / Ghi chú |
|---|---|---|
| Gradle Build & Lint (`:app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`) | **PASS** (`BUILD SUCCESSFUL`) | **0 errors, 0 warnings** trong `lint-results-debug.sarif` (`353` items tổng cộng). |
| Android JVM Unit Tests (`:app:testDebugUnitTest --rerun-tasks`) | **PASS — 67 / 67 tests (11 suites)** | `0` fail, `0` err, `0` skip (gồm `RecipeWheelTest` 6, `AvatarManagementTest` 4, `RecipeParserAndFormatterTest` 5 test ưu tiên ảnh Home & 7 giấy phép Wiki). |
| Android Instrumentation Tests (`am instrument` tất cả suite trên `emulator-5554` / API 37) | **PASS — 23 / 23 tests (5 suites)** | Chạy đủ 5 lớp: `AuthAndProfileInstrumentedTest` (10), `ExampleInstrumentedTest` (1), `ExploreAndRecommendationInstrumentedTest` (5, gồm wheel + Home priority + Phở bò CDN WebP attribution), `Phase921UiNavigationInstrumentedTest` (4), `RecipeDaoLiveTest` (3). |
| PostgreSQL 18.4 Local Regression, Concurrency & Avatar RLS (`127.0.0.1:55481`) | **PASS** | `phase8-postgres-regression.sql`, `phase9-postgres-regression.sql`, `phase9-postgres-concurrency.cjs` (7/7), `phase9_2_3-avatar-postgres.test.cjs` (`013` + `rollback_013_user_avatars.sql`). *(Ghi chú trung thực: file cũ `phase7_5-postgres.test.cjs` còn kỳ vọng mã `40001` & RPC `admin_review_recipe` đã bị `007`/`010` thay thế; các suite `phase8`/`phase9`/`phase9_2_3` mới thay thế đầy đủ và PASS 100%.)* |
| Edge Function `delete-account` (`edge-delete-account.test.mjs`) | **PASS — 6 / 6** | Bao gồm re-auth, Google pre-check, lease concurrency, `auth_deleted` reconciliation, stale JWT lock và dọn `user-avatars`. |
| Admin Web Unit/JSDOM + Legacy Migration Script Tests | **PASS — 55 / 55** + PG `25 / 25` | `phase4.test.cjs` (25/25), `phase5.test.cjs` (24/24), `phase5-auth.test.cjs` (4/4), `migrate-legacy-user-images.test.mjs` (2/2), `phase4-postgres.test.cjs` (12/12), `phase5-postgres.test.cjs` (13/13). |
| Live Admin Web E2E (`live_admin_web_e2e_v2.mjs` với Supabase Cloud thật) | **PASS — 4 / 4 nhóm (`LIVE_ADMIN_WEB_E2E_V2_PASS`)** | Chặn non-admin (`forbidden`), Dashboard `100` Wiki, ảnh WebP `Phở bò` (`naturalWidth: 640`) + drawer ghi công `Nguồn ảnh:`, `Bún bung` placeholder, kiểm duyệt Cộng đồng & `390px` mobile. |
| Live Cloud Avatar + Edge v3 `--no-verify-jwt` + Reconciliation E2E (`live_phase923_924_cloud_e2e.mjs`) | **PASS — 7 / 7 nhóm (`LIVE_PHASE923_924_CLOUD_E2E_PASS`)** | Xác minh `401/403` `--no-verify-jwt`, chặn SVG/`>2MB`, isolation giữa 2 tài khoản QA, author visibility tại Cộng đồng, giữ nguyên avatar khi Google OAuth metadata sync lại, xóa tài khoản có ảnh + avatar, server reconciliation `auth_deleted` + dọn `user-avatars`, chặn JWT cũ upload lên `user-avatars` & `user-recipe-images`. |
| Live Android Emulator UI E2E (`live_phase9_full_ui_e2e.mjs` trên `emulator-5554` & Cloud thật) | **PASS — 4 / 4 nhóm (`LIVE_PHASE9_FULL_UI_E2E_PASS`)** | Home 4 tab + CTA `Quay chọn món`, Wheel Tự động/Quay/Dialog kết quả/Tùy chỉnh 3 món, `SearchActivity` -> `Phở bò` (WebP + attribution) & `Bún bung` (placeholder), Explore, `ProfileFragment` -> `PickVisualMedia` -> `AvatarCropActivity` -> upload `user-avatars` -> đồng bộ avatar trên `CommunityFragment`, Dark Mode, xóa avatar, xóa tài khoản về `SplashActivity`; `fatalCrashes = false`. |
| Google Sign-In luồng trình duyệt Android trực tiếp | **PARTIAL / ENVIRONMENT-LIMITED** | Backend token/pre-check/nonce (`edge-delete-account.test.mjs`), OAuth avatar protection live (`auth.admin.updateUserById`), và Splash OAuth URL callback guard (`AuthAndProfileInstrumentedTest`) đã kiểm thử đầy đủ; nút bấm Interactive Chrome Google Account Chooser phụ thuộc tài khoản Google đăng nhập tay trên Emulator nên không tự động hóa thao tác nhập mật khẩu tài khoản Google thật. |

Bằng chứng chi tiết (script đã khử thông tin nhạy cảm, báo cáo JSON và 17 ảnh chụp màn hình Android Light/Dark + Admin Web) được lưu tại [phase9_2_2_to_9_2_4](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/).

---

## 4. Đối chiếu Baseline Cloud sau Cleanup cuối

| Thành phần | Trước triển khai (`pre_deploy_baseline.json`) | Sau nghiệm thu & cleanup cuối | Ghi chú |
|---|---:|---:|---|
| `auth.users` | **4** | **4** | Bảo toàn 100% 4 tài khoản gốc (`Admin`, `Google cá nhân`, `QA A`, `QA B`) |
| `private.admin_users` | **1** | **1** | Bảo toàn |
| `public.profiles` | **4** (`avatar_customized = false`: 4) | **4** (`avatar_customized = false`: 4) | Avatar gốc không bị ghi đè |
| `public.recipes` (Wiki) | **100** (`59` có ảnh, `41` null) | **100** (`66` WebP CDN, `34` null/placeholder) | Đạt 100% theo Phương án A |
| `public.recipes` (User test) | **0** | **0** | Sạch dữ liệu QA |
| `public.ingredients` | **207** | **207** | Bảo toàn |
| `public.recipe_ingredients` / `recipe_steps` | **1210** / **351** | **1210** / **351** | Bảo toàn |
| `public.favorites` | **1** | **1** | Bảo toàn Favorite gốc (`#77`) |
| `public.user_private_details` | **0** | **0** | Sạch dữ liệu QA |
| `storage.objects` (`recipe-images`) | **0** | **66** (`system/<uuid>.webp`) | 66 ảnh Wiki ổn định đã kiểm tra giải mã |
| `storage.objects` (`user-recipe-images` / `user-avatars`) | **0** / **0** | **0** / **0** | Đã dọn sạch toàn bộ object QA |
| `private.account_deletion_jobs` (`completed` / incomplete) | **16** / **0** | **19** / **0** | Giữ nguyên 16 job cũ + 3 job QA xóa tài khoản mới (`completed`) để bảo toàn khóa JWT cũ |

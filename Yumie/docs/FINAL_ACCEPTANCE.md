# YUMIE — FINAL ACCEPTANCE REPORT (PHASE 8.4 + 9.1 + 9.2 LIVE VERIFIED)

**Ngày nghiệm thu cuối:** 2026-12-08  
**Trạng thái:** **PASS (LIVE VERIFIED ON SUPABASE CLOUD, ANDROID EMULATOR & ADMIN WEB)**  
**Phạm vi:** Phase 8.4 (UI/UX Refinement) + Phase 9.1 (Personal Profile, Private Details, Delete Account & Re-auth) + Phase 9.2 (Public/Private Community Recipes, Search/Pagination & Private Storage)  
**Ngoài phạm vi (Không triển khai):** AI, RAG, Embedding, pgvector, AI Vision, AI Agent, Python Backend và Phase 9.3+.

---

## 1. Tóm tắt kiến trúc & triển khai Cloud

| Thành phần | Trạng thái Cloud (`piwsivlnxrmxltcdihch`) | Ghi chú xác minh |
|---|---|---|
| Pre-migration Backup | **VERIFIED** | `C:\Users\admin\Yumie_Backups\20261208_pre_009_012\`, restore test `mismatch_count = 0`, 14 file kèm `CHECKSUMS.sha256` (nằm ngoài repo và không đóng gói vào `Yumie_Final.zip`). |
| Migrations `009`–`012` | **DEPLOYED** | `009`, `010`, `011`, `012` đã chạy trên Supabase Cloud (`piwsivlnxrmxltcdihch`). |
| Hotfix `011` Storage ACL | **DEPLOYED** | [hotfix_011_storage_write_guard_grants.sql](../../Yumie_Admin/sql/hotfix_011_storage_write_guard_grants.sql) cấp tối thiểu `USAGE ON SCHEMA private` + `EXECUTE` trên `private.acquire_user_write_guard()` và `private.is_account_deletion_active_now(uuid)` cho `service_role` và `supabase_storage_admin`. Bảng `private.*` giữ nguyên ACL `{postgres=arwdDxtm/postgres}` và `rls=true`. |
| Edge Function `delete-account` | **ACTIVE (v2)** | Deploy bằng Supabase CLI với `--no-verify-jwt`, `ezbr_sha256: 5aec4df5...631f`. Handler tự xác minh JWT qua `auth.getUser()`, re-auth (`password`/`google`), và secret/service-role cho `action: "reconcile"`. |
| Guard `010` idempotency | **FIXED & VERIFIED** | [010_public_private_community_recipes.sql](../../Yumie_Admin/sql/010_public_private_community_recipes.sql) bảo vệ hàm stub `private.acquire_user_write_guard()` để không ghi đè khóa xóa tài khoản của `011` khi chạy lại; đã kiểm chứng trên PG 18.4 (`TEST 6C`). |
| Android Client Fixes | **FIXED & VERIFIED** | [PicassoHelper.java](../app/src/main/java/com/example/yumie/network/PicassoHelper.java) đẩy `ConnectionPool.evictAll()` khỏi Main Thread (hết `NetworkOnMainThreadException` khi xóa tài khoản); [activity_recipe_detail.xml](../app/src/main/res/layout/activity_recipe_detail.xml) bỏ cố định chiều cao `38dp` cho 3 nút chủ sở hữu để `"Chuyển Công khai"` / `"Chuyển về Riêng tư"` không bị cắt chữ. |

---

## 2. Kết quả kiểm thử sau bản sửa cuối

1. **Android Debug Build & Lint (`:app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`):**
   - `BUILD SUCCESSFUL`; `lint-results-debug.sarif`: **0 errors, 366 warnings**.
2. **Android JVM Unit Tests (`:app:testDebugUnitTest --rerun-tasks`):**
   - `BUILD SUCCESSFUL`; **9 suites, 60/60 tests PASS** (`0` skipped, `0` failures, `0` errors).
3. **Android Instrumentation Tests (`am instrument` trên `emulator-5554` / Android SDK 37):**
   - **17/17 tests PASS (`OK (17 tests)`)** trên `AuthAndProfileInstrumentedTest`, `ExploreAndRecommendationInstrumentedTest`, `RecipeDaoLiveTest`, `ExampleInstrumentedTest`.
4. **Live Android Emulator UI + Storage Photo E2E (`live_emulator_ui_e2e.mjs` trên APK mới nhất):**
   - **6/6 nhóm PASS (`LIVE_EMULATOR_UI_E2E_PASS`), `fatalCrashes = false`**:
     - `HomeFragment`: đúng thứ tự 9 phần Phase 8.4 + 7 danh mục + `<30p` + món thịt + món canh; `Xem tất cả (<30p)` mở đúng `ExploreFragment` với chip `<30p`.
     - `ExploreFragment`: hiển thị News Feed công cộng, autocomplete suggestions, tìm kiếm, filter & phân trang thực tế (quan sát `23` tiêu đề), tác giả `QA Emu B` trên `RecipeDetailActivity`.
     - `Favorites`: đồng bộ giữa Home và `FavoritesActivity`.
     - `AddEditRecipeActivity` + `PicassoHelper`: chọn ảnh qua `PickVisualMedia`, upload trực tiếp lên `user-recipe-images/users/<uid>/<uuid>.png` (`StorageHelper`), lưu Private (peer bị chặn `400`), hiển thị ảnh thật qua `PicassoHelper` và nút không cắt chữ, chuyển Công khai (peer đọc được `200`).
     - `ProfileFragment` & `AccountInfoActivity`: mở dialog ngôn ngữ, bật/tắt Dark Mode (`mNightMode` xác nhận), cập nhật SĐT, re-auth sai mật khẩu báo lỗi retry, nhập đúng mật khẩu xóa sạch Auth (`404`) + Storage (`0` object) và điều hướng về `SplashActivity`.
5. **Live Supabase Cloud E2E (`live_phase9_cloud_final.mjs`):**
   - **16/16 nhóm PASS (`LIVE_CLOUD_FINAL_E2E_PASS`)**: xác minh toàn bộ Storage `012`, Public/Private, thay ảnh, chặn xóa ảnh đang tham chiếu (`23503`), Admin moderation, xóa tài khoản có ảnh, chặn JWT cũ ghi DB & upload Storage, server reconciliation (`auth_deleted`), và kiểm tra bảo mật `--no-verify-jwt` (`401`/`403`). Chi tiết xem [PHASE9_LIVE_ACCEPTANCE_REPORT.md](./PHASE9_LIVE_ACCEPTANCE_REPORT.md).
6. **Admin Web (`Yumie_Admin`) Unit + Offline Playwright + Live Playwright E2E:**
   - Unit/JSDOM (`phase4.test.cjs`, `phase4-harness.test.cjs`, `phase5.test.cjs`, `phase5-auth.test.cjs`, `migrate-legacy-user-images.test.mjs`): **59/59 PASS** (`57 + 2`).
   - Offline responsive Playwright (`phase5-browser.cjs`): **PASS** (`1440px`/`390px`, 0 overflow, 0 `pageerror`).
   - Live Admin Web E2E (`live_admin_web_e2e.mjs` với Cloud thật): **7/7 nhóm PASS (`LIVE_ADMIN_WEB_E2E_PASS`)** — chặn non-admin (`forbidden`), Dashboard `100` Wiki, tách biệt Wiki/Community, Ingredients CRUD list, Users không lộ PII, Community Moderation ẩn Private & gỡ Public sang tab Removed, mobile `390px` drawer & logout.
7. **PostgreSQL 18.4 SQL / Concurrency / Edge Local Integration Suites:**
   - Đã chạy và đạt toàn bộ sau bản vá SQL cuối cùng (`010`, `011`, `hotfix_011`, `TEST 6C`): `PHASE9_SQL_REGRESSION_AND_ROLLBACK_PASS`, `7/7` `PHASE9_CONCURRENCY_AND_FAILCLOSED_PASS`, `edge-delete-account.test.mjs` (toàn bộ 5 test tích hợp PG+HTTP), `migrate-legacy-user-images.test.mjs` (`2/2`).

---

## 3. Đối chiếu Baseline Cloud sau Cleanup cuối (`--read-only`)

| Bảng / Đối tượng | Số lượng sau cleanup | Baseline gốc | Kết luận |
|---|---:|---:|---|
| `auth.users` | **4** | 4 | Bảo toàn 100% 4 tài khoản gốc (`Admin`, `Google cá nhân`, `QA A`, `QA B`) |
| `private.admin_users` | **1** | 1 | Bảo toàn |
| `public.profiles` | **4** | 4 | Bảo toàn |
| `public.recipes` (Wiki public published) | **100** | 100 | Bảo toàn |
| `public.recipes` (User test) | **0** | 0 | Đã dọn sạch dữ liệu QA |
| `public.ingredients` | **207** | 207 | Bảo toàn |
| `public.recipe_ingredients` | **1210** | 1210 | Bảo toàn |
| `public.recipe_steps` | **351** | 351 | Bảo toàn |
| `public.favorites` / `user_private_details` | **0** / **0** | 0 / 0 | Sạch dữ liệu QA |
| `storage.objects` (`recipe-images` & `user-recipe-images`) | **0** | 0 | Đã dọn sạch toàn bộ ảnh QA |
| `private.account_deletion_jobs` | **13** (`completed`) | N/A | **Cố ý giữ nguyên** (0 incomplete, 0 trùng baseline IDs) để bảo toàn cơ chế chặn JWT cũ và lưu vết đối soát. |

Xem báo cáo chi tiết các test live Cloud, Edge `--no-verify-jwt` và Storage tại [PHASE9_LIVE_ACCEPTANCE_REPORT.md](./PHASE9_LIVE_ACCEPTANCE_REPORT.md).

---

## 5. Cập nhật Phase 9.2.1 — Navigation & Search UX Refinement (2026-12-08)

- **Điều hướng 4 tab (`MainActivity`):** `Trang chủ | Khám phá | Cộng đồng | Cá nhân` (bỏ tab `Thêm món`, giữ tạo món từ `CommunityFragment` và `ProfileFragment`/`MyRecipesActivity`).
- **HomeFragment:** Thanh tìm kiếm chuyển thành nút mở `SearchActivity` (không nhập liệu trực tiếp, bỏ icon filter); mục Yêu thích chuyển sang `RecyclerView` `GridLayoutManager` ngang (~2 thẻ đồng nhất/chiều ngang màn hình, tối đa 3 thẻ, vuốt ngang & đồng bộ tim).
- **SearchActivity độc lập:** Không Bottom Navigation; 3 trạng thái rõ ràng (`DEFAULT` gồm Lịch sử theo từng tài khoản + 8 danh mục DB GridView 2 cột, **ẩn hàng bộ lọc**; `SUGGESTIONS` gợi ý động DB debounced 350ms, **ẩn hàng bộ lọc**; `RESULTS` kết quả phân trang 10 món kèm bộ lọc/quick chips). Tự dọn lịch sử khi xóa tài khoản (`AuthDAO`).
- **ExploreFragment & CommunityFragment:** Tách News Feed Public sang `CommunityFragment` (chỉ hiển thị user Public recipes, nút `+` và empty CTA `Thêm món`); `ExploreFragment` khôi phục tìm kiếm/lọc toàn bộ công thức Public qua `search_public_recipes`.
- **Kiểm thử đạt chuẩn:** `63/63` JVM unit tests PASS, `lintDebug` 0 lỗi, `21/21` Android instrumentation tests PASS trên `emulator-5554`, `8/8` nhóm Live Emulator + Cloud UI E2E PASS kèm 12 ảnh Light/Dark Mode, hồi quy Cloud `16/16` + Admin Web `7/7` + Admin JS `57/57` + Migration `2/2` (`59/59`) PASS; baseline production được giữ nguyên vẹn (`4` tài khoản gốc, `100` Wiki recipes, `207` nguyên liệu, `0` storage objects, `16` `completed` deletion jobs được bảo toàn).
- Xem báo cáo chi tiết Phase 9.2.1 tại [PHASE9_2_1_UI_REFINEMENT_REPORT.md](./PHASE9_2_1_UI_REFINEMENT_REPORT.md).

---

## 6. Cập nhật Phase 9.2.2, 9.2.3 & 9.2.4 — Vòng quay Yumie, Avatar & Ảnh Wiki (2026-12-09)

- **Triển khai Cloud chính thức (theo xác nhận của người dùng):**
  - Sao lưu tiền triển khai (`C:\Users\admin\Yumie_Backups\20261209_pre_phase9_2_3_9_2_4\`), lưu DB archive + bản `delete-account` v2 trước khi nâng cấp.
  - Chạy [013_user_avatars_storage.sql](../../Yumie_Admin/sql/013_user_avatars_storage.sql) (không chạy lại `001–012`), tạo bucket riêng tư `user-avatars`, RLS/trigger/RPC `update_my_avatar()`, giữ nguyên avatar Google chưa tùy chỉnh và toàn bộ `completed` deletion jobs.
  - Deploy Edge Function `delete-account` v3 (`ACTIVE`, `--no-verify-jwt`), hỗ trợ xóa & đối soát cả `user-avatars` cùng kiểm tra JWT nội bộ.
  - Upload **66 ảnh WebP** vào `recipe-images/system/<uuid>.webp`, xác thực HTTP 200 & giải mã thực tế `66/66`, giữ nguyên **34 công thức thiếu ảnh** theo **Phương án A** (`100` Wiki, `207` nguyên liệu, `1` favorite gốc).
- **Phase 9.2.2 — Vòng quay Yumie:** Gỡ bỏ hoàn toàn luồng Recommendation cũ; bổ sung `RecipeWheelActivity` (`Custom View` + `ValueAnimator`, chế độ `Tự động` 2–8 món từ toàn bộ kho Public ưu tiên có ảnh, chế độ `Tùy chỉnh` lưu `SharedPreferences` theo tài khoản, hộp thoại `Yumie đã chọn!` khớp kim chỉ 12 giờ, sửa lỗi layout `WheelConfettiView.onMeasure`). Cập nhật gợi ý trên `HomeFragment` ưu tiên công thức có ảnh hợp lệ mà không thay đổi Search, Explore, Favorites hay My Recipes.
- **Phase 9.2.3 — Thay đổi ảnh đại diện:** Picker `PickVisualMedia`, `AvatarCropActivity` + `SquareCropImageView` (đã sửa thứ tự `setBusyState` kích hoạt nút **Lưu**), upload nén JPEG vào `user-avatars`, đồng bộ Profile & Community, xóa avatar và dọn object mồ côi.
- **Kiểm thử đạt chuẩn cuối cùng:** Gradle (`assembleDebug`, `assembleDebugAndroidTest`, `lintDebug` **0 errors, 0 warnings**), **67/67 JVM unit tests** (11 suites), **23/23 Android instrumentation tests** (5 suites trên `emulator-5554`), PG18 regression/concurrency/avatar `013` & `edge-delete-account` (**6/6**), Admin Web unit/integration (**55/55 + PG 25/25**), Live Admin Web V2 E2E (**4/4**, xác thực ảnh WebP & attribution drawer), Live Cloud E2E (**7/7**), và Live Emulator UI E2E (**4/4**, 16 ảnh Light/Dark + Admin Web screenshot). Baseline Cloud cuối sạch sẽ: `4` auth users, `100` Wiki (`66` WebP + `34` placeholder), `207` nguyên liệu, `1` favorite, `0` user recipes, `0` QA objects trong `user-recipe-images` & `user-avatars`, `19` `completed` deletion jobs được bảo toàn nguyên vẹn.
- Xem báo cáo chi tiết tại [PHASE9_2_2_TO_9_2_4_ACCEPTANCE_REPORT.md](./PHASE9_2_2_TO_9_2_4_ACCEPTANCE_REPORT.md).

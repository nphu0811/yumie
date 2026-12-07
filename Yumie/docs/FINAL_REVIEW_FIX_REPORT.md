# YUMIE — BÁO CÁO KHẮC PHỤC RÀ SOÁT PHASE 8

**Ngày cập nhật:** 04/12/2026  
**Mục tiêu:** Khắc phục toàn diện các vấn đề được chỉ ra từ đánh giá gói `Yumie_Android_Phase7_6_Review.zip` (81/100) trước khi nghiệm thu cuối cùng. Không triển khai Phase 7.7 (Python/AI/LLM/RAG) và không chạy migration `005`/`006` tự động lên Supabase thật.

---

## 1. Tổng hợp các lỗi đã khắc phục theo từng nhóm

### 1.1. Lưu công thức Idempotent, Optimistic Concurrency & Phân biệt kết quả chưa xác định
- **Files đã sửa:**
  - [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql)
  - [RecipeFormValidator.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecipeFormValidator.java)
  - [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java)
  - [AddEditRecipeActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AddEditRecipeActivity.java)
- **Thay đổi cụ thể:**
  - Khi tạo mới (`p_expected_updated_at IS NULL`), `AddEditRecipeActivity` sinh trước UUID công thức (`pendingRecipeId`) và giữ nguyên qua `savedInstanceState` cũng như `UserMediaJournal`. Nếu server đã commit nhưng client timeout, lần gửi lại cùng `p_recipe_id` không tạo bản ghi thứ hai và không ghi đè dữ liệu cũ (RPC khóa và trả `SQLSTATE 40001`).
  - Khi cập nhật bản ghi đã tồn tại (`p_expected_updated_at IS NOT NULL`), RPC khóa dòng `FOR UPDATE`, đối chiếu `updated_at = p_expected_updated_at` và trả về `jsonb { id, updated_at, status }`.
  - Khi gặp timeout, lỗi mạng hoặc phản hồi không phân tích được, `RecipeDAO.executeSaveUserRecipeRpc` gọi `callback.onAmbiguousOutcome(...)` (không tự động kết luận thất bại và không xóa ảnh vừa tải); `AddEditRecipeActivity` thực hiện đối chiếu trạng thái trên server (`reconcileAmbiguousSave`) qua `getMyRecipeById(...)`.
  - Bổ sung trigger `private.guard_user_recipe_write()` trên `public.recipes` để chặn ghi trực tiếp sai quyền qua PostgREST Data API (giả mạo `owner_id`, `source_type != 'user'`, tự đặt `status = 'published'`, gửi `pending` rỗng hoặc gắn `image_url` ngoài `users/<auth.uid()>/`), đồng thời chuẩn hóa khử trùng lặp tên nguyên liệu theo khoảng trắng + chữ thường.

### 1.2. Vòng đời ảnh, Kiểm tra nội dung thật & Bảo vệ Storage khỏi xóa nhầm đồng thời
- **Files đã tạo/sửa:**
  - [UserMediaJournal.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/UserMediaJournal.java)
  - [ImageValidationHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/ImageValidationHelper.java)
  - [StorageHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/StorageHelper.java)
  - [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql)
  - [backup_rules.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/xml/backup_rules.xml) & [data_extraction_rules.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/xml/data_extraction_rules.xml)
- **Thay đổi cụ thể:**
  - Tạo `UserMediaJournal` cô lập theo `userId` (đã loại trừ khỏi Auto Backup XML, không chứa token) để ghi trạng thái upload (`uploading`/`uncertain`/`uploaded`) **trước khi** gửi request. Không còn xóa ảnh trong `Activity.onDestroy()` (chỉ hủy tag/clear flag để tránh xóa ảnh khi xoay màn hình hoặc sau save timeout).
  - Đọc byte, kiểm tra MIME, magic bytes thực (`JPEG`, `PNG`, `RIFF/WEBP`), giới hạn dung lượng `<= 5 MB` và kích thước pixel `<= 8192px` + decode mẫu hoàn toàn trên background `ExecutorService` trước khi xác nhận ảnh hợp lệ.
  - Bỏ retry tự động trên request upload/xóa ảnh Storage; xác nhận xóa qua `POST /storage/v1/object/list/recipe-images` trước khi gỡ khỏi journal.
  - Nâng cấp `private.user_recipe_image_unused(text)` sang `VOLATILE SECURITY DEFINER set search_path = ''` (loại bỏ `?query` / `#fragment`, kiểm tra trên toàn bảng `public.recipes` xuyên ranh giới RLS giữa các user) kết hợp trigger `BEFORE DELETE` (`guard_user_recipe_image_delete`) + `verify_and_lock_user_recipe_image` (`FOR UPDATE`) để ngăn race condition xóa đồng thời khi đang lưu công thức.

### 1.3. Xóa nháp trung thực & Xử lý lỗi HTTP 401 vs 403
- **File đã sửa:** [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java)
- **Thay đổi cụ thể:**
  - `executeDeleteMyDraft` gửi `Prefer: return=representation` và đếm số bản ghi thực xóa bằng `parseDeletedRecipeCount(...)`. Nếu RLS trả về `200/204 []` (0 dòng bị xóa vì bài đã sang `pending`, không thuộc user hoặc đã bị xóa), client tuyệt đối không báo xóa thành công.
  - `handleAuthAwareUserError` chỉ kích hoạt refresh token khi mã lỗi HTTP là `401` (không refresh nhầm khi server từ chối quyền `403`).

### 1.4. Thuật toán Gợi ý "Hôm nay nấu gì?" (Bug A, Bug B & Minh bạch điểm)
- **Files đã sửa:**
  - [RecommendationResult.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/RecommendationResult.java)
  - [RecommendationEngine.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecommendationEngine.java)
  - [RecommendationResultsAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/RecommendationResultsAdapter.java)
  - [RecommendationResultsActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecommendationResultsActivity.java)
  - [activity_recommendation_results.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/activity_recommendation_results.xml)
  - [RECOMMENDATION_ALGORITHM.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/RECOMMENDATION_ALGORITHM.md)
- **Thay đổi cụ thể:**
  - **Sửa Bug A (`shuffleSuggestionsPreservingOrderBand`):** Chỉ xoay vòng trong từng nhóm đồng hạng cùng `(fallback, hasScoredMatch, matchScore, matchedIngredientGroupsCount)` để không bao giờ đẩy món điểm cao xuống dưới món điểm thấp.
  - **Sửa Bug B (lý do sai thời gian):** Phân biệt rõ `ngắn hơn mức Trên 30 phút`, `nhanh hơn mức 15–30 phút`, `dài hơn mức Dưới 15 phút` thay vì gán cứng `"dài hơn"`.
  - **Chống nới lỏng ngầm & Bịa điểm `%`:** Khi `exactResults` rỗng, giao diện giữ trạng thái rỗng trung thực và chỉ hiện món khác khoảng thời gian (`outOfTimeBandResults`, vẫn giữ chặt bữa ăn và chế độ ăn) nếu người dùng chủ động bấm nút `"Xem N món khác khoảng thời gian"`. Khi người dùng không chọn tiêu chí nào (`totalWeight == 0`), `hasScoredMatch = false` và hiển thị `"Gợi ý mở"` thay vì bịa điểm phần trăm `%`.

### 1.5. Auth 2-Phase Commit, Rà soát UX & Xử lý Picasso Lint
- **Files đã sửa:**
  - [SessionHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/SessionHelper.java)
  - [RecipeDetailActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecipeDetailActivity.java)
  - [AuthDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/AuthDAO.java) & [RecipeDisplayHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecipeDisplayHelper.java) (`Locale.ROOT`)
  - [strings.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values/strings.xml) (gỡ chuỗi thừa `detail_cooking_in_progress`, `profile_feature_later`)
  - [lint.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/lint.xml) & [build.gradle.kts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/build.gradle.kts)
- **Thay đổi cụ thể:**
  - `SessionHelper` thực hiện pre-clear `is_logged_in = false` trước khi ghi `tokenPrefs` ở lần đăng nhập mới, đồng thời ràng buộc `KEY_TOKEN_GENERATION` và `KEY_TOKEN_USER_ID` trên toàn bộ accessor (`isTokenBindingConsistentLocked()`) để fail-closed nếu xảy ra ghi đứt đoạn.
  - `RecipeDetailActivity` thay thế Toast placeholder ở nút **Bắt đầu nấu** bằng hộp thoại hướng dẫn từng bước thực tế (`showCookingStepDialog`) kèm xử lý `onNotFound()` và hủy request `onDestroy()`.
  - Cấu hình `app/lint.xml` bỏ qua **duy nhất** thông báo `usage from com.squareup.picasso.RemoteViewsAction.NotificationAction` trên `NotificationPermission` (vì Yumie không dùng notification/RemoteViews và không xin thừa quyền `POST_NOTIFICATIONS`), đồng thời vẫn giữ `abortOnError = true` để bắt mọi lỗi Lint thực sự.

---

## 2. Kết quả kiểm thử đã xác minh sau chỉnh sửa

| Hạng mục kiểm thử | Lệnh / Công cụ thực thi | Kết quả quan sát trực tiếp |
| --- | --- | --- |
| Build & JVM Unit Tests | `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --no-daemon --no-configuration-cache` | **PASS — 41/41 tests** (0 failed, 0 errors, 0 skipped) trên 8 lớp (`AddEditValidationTest`: 4, `AuthAndSessionTest`: 11, `ExampleUnitTest`: 1, `ExploreFilterTest`: 5, `FavoriteSyncTest`: 3, `Phase8ReviewFixesTest`: 6, `RecipeParserAndFormatterTest`: 4, `RecommendationEngineTest`: 7) |
| Android Lint (`:app:lintDebug`) | Android Lint Debug (`abortOnError = true`) | **PASS — 0 errors, 313 warnings** |
| Instrumentation Tests trên máy ảo | `am instrument -w com.example.yumie.test/androidx.test.runner.AndroidJUnitRunner` trên `Medium_Phone` | **PASS — 16/16 tests** (`63.956s`: `AuthAndProfileInstrumentedTest`: 8, `ExampleInstrumentedTest`: 1, `ExploreAndRecommendationInstrumentedTest`: 4, `RecipeDaoLiveTest`: 3) |
| Logcat Audit sau chạy máy ảo | `adb logcat -d` | **PASS — `CRASH_HITS=0`, `YUMIE_SECRET_HITS=0`** |
| PostgreSQL 18 SQL Regression | `psql -v ON_ERROR_STOP=1 -f Yumie_Admin/tests/phase8-postgres-regression.sql` | **PASS — `PHASE8_SQL_REGRESSION_PASS`** (bao gồm idempotency UUID, `40001` optimistic concurrency, `SECURITY DEFINER` cross-user image check, query string, Data API write guard, và DELETE `0` dòng khi `pending`/sai chủ) |

---

## 3. Hạng mục chưa chạy trên Supabase Live (báo cáo trung thực)

1. **Migration `005_user_save_recipe_rpc.sql` và `006_user_recipe_images_storage.sql` trên Supabase thật:** Chưa chạy tự động lên cloud theo nguyên tắc chỉ định.
2. **Luồng đăng nhập, yêu thích, tạo/sửa công thức và upload ảnh bằng tài khoản thường thật:** Chưa chạy tự động do Supabase Auth bật `mailer_autoconfirm = false` và phụ thuộc chạy `005`/`006`. Toàn bộ kịch bản kiểm thử thủ công đầu-cuối với 2 tài khoản thường + Admin Web đã được cập nhật chi tiết tại [MANUAL_TEST_CHECKLIST.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/MANUAL_TEST_CHECKLIST.md).

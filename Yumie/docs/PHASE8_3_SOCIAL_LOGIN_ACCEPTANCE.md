# YUMIE — PHASE 8.3: GOOGLE & FACEBOOK LOGIN ACCEPTANCE REPORT

- **Ngày hoàn tất:** 2026-12-08
- **Phạm vi:** Hoàn thiện & nghiệm thu Google Login (Android Credential Manager + SHA-256 cryptographic `nonce` + Supabase `id_token`) và triển khai mã nguồn Facebook Login (Browser OAuth Custom Tabs + PKCE `S256` + Deep Link), giữ kiến trúc Java/XML + Volley + `AuthDAO`/`ProfileDAO`/`SessionHelper`/AndroidKeyStore.
- **Ngoài phạm vi & Tính năng chủ động tạm hoãn:**
  - **Facebook Login công khai:** Chủ động **tạm hoãn (Deferred)** do Meta yêu cầu xác minh doanh nghiệp (Business Verification) để phát hành công khai. Nút `btnLoginFacebook` được tạm ẩn (`android:visibility="gone"`) trên giao diện production ([03-splash-fb-hidden-google-visible.png](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/03-splash-fb-hidden-google-visible.png)), **giữ nguyên toàn bộ mã nguồn OAuth PKCE** (`AuthOAuthHelper`, `OAuthRedirectActivity`, `SplashActivity.startFacebookBrowserOAuth`, `AuthDAO.exchangePkceAuthCode`).
  - **Phase 7.7 / Phase 9 (Python Backend, AI, RAG, `pgvector`):** Chưa triển khai theo đúng phạm vi Phase 8.
- **Kết luận Phase 8.3:** **PASS cho toàn bộ Google Login live & kiểm thử hồi quy; `0` ca FAIL; `0` ca BLOCKED** (Facebook Login công khai được chủ động loại khỏi phạm vi phát hành MVP giai đoạn này).

---

## 1. Cấu hình thực tế đã xác minh (Mục 1)

### 1.1. Định danh & Chứng thư ký APK
- `namespace` / `applicationId` ([build.gradle.kts](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/build.gradle.kts)): `com.example.yumie` (`minSdk = 24`, `targetSdk = 37`, `compileSdk = 37`, Java 11).
- `:app:signingReport` (`debug` / `debugAndroidTest`, keystore `C:\Users\admin\.android\debug.keystore`, alias `AndroidDebugKey`):
  - **SHA-1:** `CD:65:A1:38:F2:20:DB:76:E4:7A:99:AB:58:CE:2F:A9:6D:85:63:24`
  - **SHA-256:** `46:FC:77:64:9B:CB:1C:47:1E:43:DA:6E:66:1F:AD:B6:D8:D0:7F:F4:F6:19:61:C0:9A:B4:46:27:F9:36:EC:80`
  - **MD5:** `2B:65:B2:CF:E0:5C:B8:56:7F:9B:E8:A2:52:79:C0:33`

### 1.2. Nhà cung cấp OAuth trên Supabase & Android
- **Supabase Auth `/auth/v1/settings`:** `external.google = true`, `external.facebook = false`, `external.email = true`, `mailer_autoconfirm = false`.
- **Supabase OAuth Callback URL:** `https://piwsivlnxrmxltcdihch.supabase.co/auth/v1/callback`
- **Android Deep Link Redirect URI ([SupabaseConfig.java](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/SupabaseConfig.java#L18-L23), [AndroidManifest.xml](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/AndroidManifest.xml#L30-L45)):** `com.example.yumie://auth/callback`
- **Public Web Client ID ([strings.xml](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values/strings.xml#L27)):** `193691245113-qa4mjis7cb2s1ig75f1fptb0ov5fb67b.apps.googleusercontent.com` *(giá trị công khai xác nhận bởi chủ dự án; không có Client Secret, App Secret, password hay token trong source code)*.
- **SQL Migrations `007` & `008`:** Cả hai đã chạy thành công trên Supabase thật. Bản local [008_social_login_profiles_and_identity_guard.sql](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/008_social_login_profiles_and_identity_guard.sql#L82) và [AuthOAuthHelper.java](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/AuthOAuthHelper.java#L453-L470) đã đồng bộ quy tắc **chỉ chấp nhận URL avatar `https://`**.

---

## 2. Kết quả kiểm thử Google Login thật (Mục 2) & Tạm ẩn Facebook (Mục 3)

Bằng chứng tự động thu thập trên `emulator-5554` + Supabase Cloud ([google-live-checklist.json](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/google-live-checklist.json), [final-bug3-admin-regression.json](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/final-bug3-admin-regression.json)):

| # | Ca kiểm thử | Trạng thái | Kết quả quan sát thực tế |
|---|---|---|---|
| 1 | Đăng nhập Google lần đầu | **PASS** | User chọn tài khoản thật trên Credential Manager (`Use your account for Yumie`), Supabase cấp session thật (`userId = e4f04cc7-c332-41fc-8314-687de8aa00c3`), vào thẳng `MainActivity`; `yumie_secure_tokens.xml` mã hóa AES-GCM (`hasEncryptedTokens = true`, không lưu JWT plaintext). |
| 2 | Trigger `008` tự tạo `profile` | **PASS** | Truy vấn `public.profiles` trên Supabase thật xác nhận tồn tại đúng `1` dòng cho `e4f04cc7-...` (`created_at: 2026-12-07T17:58:56.617032+00:00`), không trùng bản ghi. |
| 3 | Tên và avatar HTTPS từ Google | **PASS** | `tvProfileName` trên UI & `public.profiles.display_name` hiển thị `"Phú Dương Ngọc"`, `avatar_url` dùng HTTPS tại `lh3.googleusercontent.com`. Quy tắc từ chối `http://` và `javascript:` đạt ở cả `008` PG18 & `AuthAndSessionTest`. |
| 4 | Đăng nhập Google lần tiếp theo & không trùng tài khoản | **PASS** | Đăng nhập lại qua Credential Manager vào `MainActivity` trả đúng `userId = e4f04cc7-...` (`sameUserId = true`) và `public.profiles` giữ nguyên `1` dòng. |
| 5 | Giữ phiên sau đóng/mở app | **PASS** | `am force-stop` và mở lại `SplashActivity` tự động khôi phục thẳng `MainActivity` với cùng `userId` và `session_generation = 1`, tải `15/100` công thức. |
| 6 | Refresh token | **PASS** | Ép `expires_at_sec = 1700000000` và mở lại app -> `AuthDAO.refreshSession` gọi Supabase `grant_type=refresh_token` cập nhật lên `1796674719` và vào `MainActivity`. |
| 7 | Logout & Đổi tài khoản (`Google ↔ TEST_USER_A`) | **PASS** | Logout từ tài khoản Google xóa sạch session & encrypted tokens, đăng nhập `TEST_USER_A` xác nhận `user_id` tách biệt hoàn toàn, logout `TEST_USER_A` quay lại `SplashActivity` Welcome sheet. |
| 8 | Người dùng hủy đăng nhập | **PASS** | Mở `CredentialChooserActivity` và nhấn Back -> quay về `SplashActivity`, `tvSocialError` hiển thị `"Bạn đã hủy đăng nhập Google."`, không lưu session. |
| 9 | Mất mạng khi đăng nhập Google | **PASS** | Tắt Wi-Fi/Data (`svc wifi/data disable`) -> chọn tài khoản Google -> `SplashActivity` giữ trạng thái chưa đăng nhập, hiển thị thông báo lỗi Credential Manager `[28404] Failed to retrieve an ID token`, không crash. |
| 10 | Callback OAuth giả mạo / thiếu PKCE | **PASS** | Deep link `com.example.yumie://auth/callback#access_token=fake-jwt&refresh_token=fake-ref` bị từ chối với `"Phản hồi OAuth không dùng mã PKCE hợp lệ và đã bị từ chối."`, không lưu session ([preconfig-live-checks.json](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/preconfig-live-checks.json)). |
| 11 | Favorites, Công thức cá nhân (`BUG-3`) & RLS theo danh tính Google | **PASS** | Dưới tài khoản Google: lưu/khôi phục/bỏ lưu Favorites (`1 món` -> `0`); tạo Draft có ảnh + sửa đổi ảnh mới (`BUG-3` dọn ảnh cũ trả `400`, ảnh mới `200`, Storage giữ `1` file) rồi xóa sạch (`remainingRecipes = 0`, `remainingStorageObjects = 0`); `TEST_USER_B` bị RLS chặn đọc Favorite (`0`), đọc Draft (`0`) và xóa Storage (`400`). |
| 12 | Liên kết danh tính an toàn với tài khoản email đã tồn tại | **PASS (PG18 + Unit + Guard)** | Tài khoản Google QA kiểm thử trên Emulator là email mới trên Supabase nên chưa phát sinh hợp nhất chéo từ tài khoản mật khẩu trùng địa chỉ Gmail tạo trước đó. Ở lớp code & DB: `AuthDAO.parseVolleyAuthError` (`AuthAndSessionTest`) ánh xạ `identity_already_exists` / `unverified email` thành `OAUTH_IDENTITY_CONFLICT`, và PG `18.4` (`008` Test Group 4) chứng minh `yumie_on_auth_user_updated` không tạo duplicate profile và giữ nguyên tên tùy chỉnh khi cập nhật metadata OAuth. |
| 13 | Provider không cung cấp email | **PASS (PG18 + Unit)** | `AuthOAuthHelper` & `AuthDAO` ánh xạ thiếu email sang `OAUTH_EMAIL_MISSING`; `008` PG18 fallback tên `'Đầu bếp Yumie'`. |
| 14 | Không ảnh hưởng Email/Password & Không vượt RLS/Admin | **PASS** | Đăng nhập/đăng xuất `TEST_USER_A` hoạt động bình thường; `008` tạo profile với quyền user thường (`role` không nâng sang admin, mọi bảng và Storage tuân thủ RLS). |
| 15 | Facebook Login công khai (Browser OAuth + PKCE) | **DEFERRED (Tạm hoãn)** | Chủ động tạm hoãn theo quyết định không xác minh doanh nghiệp Meta ở giai đoạn MVP. Nút `btnLoginFacebook` ẩn trên UI (`View.GONE` xác minh qua UIAutomator & Instrumentation test), mã nguồn OAuth PKCE vẫn giữ nguyên và qua `52/52` unit test. |

---

## 3. Hồi quy Phase 8.2 & toàn hệ thống trên phiên bản cuối

| Hạng mục | Kết quả thực tế | Bằng chứng |
|---|---|---|
| Build Debug + AndroidTest + Unit Test (`:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --max-workers=1`) | **PASS (`BUILD SUCCESSFUL in 32s`)** | Gradle wrapper exit `0` |
| JVM Unit Tests (`8` test classes) | **PASS (`52/52`, `0` fail, `0` error, `0` skipped)** | `AddEditValidationTest` (`4`), `AuthAndSessionTest` (`16`), `ExampleUnitTest` (`1`), `ExploreFilterTest` (`5`), `FavoriteSyncTest` (`5`), `Phase8ReviewFixesTest` (`10`), `RecipeParserAndFormatterTest` (`4`), `RecommendationEngineTest` (`7`) |
| Android Lint (`:app:lintDebug`) | **PASS (`0` errors, `322` warnings)** | `app/build/reports/lint-results-debug.xml` (`48s`) |
| Android Instrumentation (`am instrument` trên `emulator-5554`) | **PASS (`17/17 OK` trong `41.706s`)** | `AuthAndProfileInstrumentedTest` (`9`), `ExampleInstrumentedTest` (`1`), `ExploreAndRecommendationInstrumentedTest` (`4`), `RecipeDaoLiveTest` (`3`) |
| Admin Web Unit & JSDOM Tests | **PASS (`55/55`, `0` fail)** | `node --test` trên `tests/phase4*.test.cjs`, `tests/phase5*.test.cjs` |
| PostgreSQL `18.4` (`001`–`008` & Concurrency) | **PASS (`PG_REGRESSION_EXIT=0`, `PG_CONCURRENCY_EXIT=0`)** | [phase8-postgres-regression.sql](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/tests/phase8-postgres-regression.sql), [phase8-live-concurrency.cjs](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/tests/phase8-live-concurrency.cjs) |
| Migration `007` (`PT409`) Live trên Supabase & Admin Web | **PASS (`LIVE_007_PT409_ADMIN_PASS`)** | [live-007-pt409-results.json](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/live-007-pt409-results.json), [02-admin-pt409-conflict.png](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/02-admin-pt409-conflict.png) |
| Favorites Live (`BUG-1`, `B5–B6`) & UI Smoke (`Home/Explore/Gợi ý`) | **PASS (`SECTION9_BUG1_ALL12_PASS`, `SECTION8_10_14_UI_SMOKE_PASS`)** | `12/12` ca Favorites, `100` công thức, `Món chay` `13` món, Dark Mode, `720×1280` |
| Công thức cá nhân, `BUG-3` dọn ảnh cũ & Admin Web (`C1–C4`) trên bản cuối | **PASS (`FINAL_BUG3_AND_ADMIN_REGRESSION_PASS`)** | [final-bug3-admin-regression.json](file:///C:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/final-bug3-admin-regression.json) (`img1->img2` dọn `400`, `rejected` đổi sang `img3` dọn `img2` `400`, `Admin Web` 5 trang `0` page error, Explore `101` món) |
| Dọn sạch `C5` & Audit Logcat | **PASS** | `100` published recipes, `207` ingredients, `1210` `recipe_ingredients`, `351` `recipe_steps`, `0` dữ liệu test (`A`, `B`, Google); `169,124` dòng Logcat (`appCrashes = 0`, `credentialLeaks = 0`, `favorites403HitsInApp = 0`) |

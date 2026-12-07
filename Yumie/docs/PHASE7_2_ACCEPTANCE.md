# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.2

**Mục tiêu giai đoạn:** Triển khai đăng ký thật, đăng nhập email/mật khẩu thật qua Supabase Auth REST API, lưu phiên bền vững với `SharedPreferences` + mã hóa token bằng `AndroidKeyStore`, tự động làm mới phiên bằng `refresh_token`, kết nối `ProfileFragment` với `public.profiles`, và đăng xuất sạch.

**Trạng thái:** Đã hoàn thành toàn bộ mã nguồn Phase 7.2 cùng bản vá bảo mật/vòng đời (chặn sao lưu token trong Auto Backup/Device Transfer, khóa `session_generation` chống race condition khi logout/đổi tài khoản, phân loại lỗi `429`/`5xx`/`ParseError` rõ ràng, hủy Volley tag trong `onDestroy`/`onDestroyView`); APK biên dịch sạch (`BUILD SUCCESSFUL`), **9/9 JVM unit test** (`AuthAndSessionTest`), và **8/8 Android instrumentation test** (`AuthAndProfileInstrumentedTest`) đạt trên máy ảo `Medium_Phone` (Android SDK 37). Các bước kiểm tra tài khoản thường sau xác minh email thật (`mailer_autoconfirm = false`) được hướng dẫn ở Mục 6 và trong `MANUAL_TEST_CHECKLIST.md`.

---

## 1. Danh sách các file đã tạo mới và chỉnh sửa

### 1.1. Model & Cấu hình mạng
- [User.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/User.java) *(tạo mới)*: POJO thuần (`id`, `email`, `displayName`, `avatarUrl`, `createdAt`) kèm constructor mặc định, constructor đầy đủ và getter/setter.
- [SupabaseConfig.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/SupabaseConfig.java) *(cập nhật)*: Bổ sung `AUTH_BASE_URL`, `buildAuthHeaders()` (dùng cho `/signup`, `/token`), và `buildUserHeaders(String accessToken)` (dùng `Authorization: Bearer <user_access_token>` cho `public.profiles` và `/logout`, không bao giờ thay thế JWT người dùng bằng publishable key).

### 1.2. Quản lý phiên & Bảo mật cục bộ
- [SessionHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/SessionHelper.java) *(tạo mới)*:
  - Lưu trạng thái không nhạy cảm (`is_logged_in`, `user_id`, `email`, `display_name`, `avatar_url`, `created_at`, `expires_at_sec`) trong `SharedPreferences` `yumie_session_prefs` (`MODE_PRIVATE`).
  - Mã hóa `access_token` và `refresh_token` bằng khóa **AES-256-GCM** lưu trong `AndroidKeyStore` (alias `yumie_auth_token_key`), lưu bản mã hóa `iv:ciphertext` trong `yumie_secure_tokens` (`MODE_PRIVATE`).
  - Không lưu mật khẩu; không ghi token ra Logcat; kiểm tra hết hạn với khoảng đệm an toàn `60 giây`; hỗ trợ `clearSession()` xóa sạch cả 2 file preferences khi đăng xuất.

### 1.3. DAO gọi Supabase bằng Volley
- [AuthDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/AuthDAO.java) *(tạo mới)*:
  - `signUp(displayName, email, password, callback)` → `POST /auth/v1/signup`
  - `signInWithPassword(email, password, callback)` → `POST /auth/v1/token?grant_type=password`
  - `refreshSession(sessionHelper, callback)` → `POST /auth/v1/token?grant_type=refresh_token` (có khóa đồng bộ chống gọi nhiều request refresh đồng thời)
  - `ensureValidSession(sessionHelper, callback)` → kiểm tra hạn token hoặc tự refresh
  - `logout(sessionHelper, callback)` → `POST /auth/v1/logout` + luôn xóa `SessionHelper` và Volley HTTP cache
- [ProfileDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/ProfileDAO.java) *(tạo mới)*:
  - `getMyProfile(sessionHelper, callback)` → `GET /rest/v1/profiles?select=id,display_name,avatar_url,created_at&id=eq.<user_id>` dùng `buildUserHeaders(accessToken)`.
  - Tự refresh token 1 lần nếu gặp HTTP `401`, giữ phiên cục bộ khi mất mạng tạm thời (`onNetworkError`), chỉ xóa phiên & báo `onSessionExpired` khi phiên hết hạn không thể khôi phục.

### 1.4. Màn hình & Layout giao diện
- [SplashActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/SplashActivity.java) & [activity_splash.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/activity_splash.xml):
  - Xóa bỏ toàn bộ logic đăng nhập Demo trên nút Google, Facebook và form tài khoản.
  - Vô hiệu hóa `btnLoginGoogle` và `btnLoginFacebook`, hiển thị ghi chú rõ chưa hỗ trợ OAuth Google/Facebook.
  - Khi mở lại app: nếu `access_token` còn hạn → vào thẳng `MainActivity`; nếu `access_token` hết hạn và có `refresh_token` → gọi `refreshSession`; nếu mất mạng tạm thời → giữ nguyên phiên cục bộ và hiện nút **Thử lại** / **Đăng nhập tài khoản khác**.
- [RegisterActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RegisterActivity.java) & [activity_register.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/activity_register.xml):
  - Kiểm tra dữ liệu đầu vào, khóa nút chống bấm liên tục, hiển thị loading, truyền `data.display_name` khi signup để trigger PostgreSQL `yumie_on_auth_user_created` tự tạo đúng 1 dòng `public.profiles` (Android không INSERT trùng).
  - Nếu Supabase trả user chưa có `access_token` (do `mailer_autoconfirm = false`) → hiện hộp thoại yêu cầu xác minh email và quay về màn hình đăng nhập, tuyệt đối không đánh dấu đã đăng nhập.
- [MainActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/MainActivity.java):
  - Kiểm tra `sessionHelper.hasSavedSession()` trong `onCreate` và `onResume`; nếu chưa có phiên sẽ đóng `MainActivity` và điều hướng về `SplashActivity` với `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`.
- [ProfileFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ProfileFragment.java) & [fragment_profile.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_profile.xml):
  - Bỏ các số liệu thống kê giả (`3`, `4`, `12`) và dải công thức mẫu cứng.
  - Kết nối `ProfileDAO` hiển thị tên thật (`display_name`), email từ Auth, avatar (hoặc ảnh mặc định `img_user_avatar`), trạng thái tải/lỗi mạng có nút `Tải lại`, và nút **Đăng xuất** (`btnProfileLogout`) xóa sạch phiên + chặn quay lại bằng nút Back.
- [strings.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values/strings.xml), [colors.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values/colors.xml), [values-night/colors.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values-night/colors.xml).

### 1.5. Kiểm thử tự động
- [AuthAndSessionTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/AuthAndSessionTest.java): 9 unit test JVM cho Auth/Session (`saveSession` rollback khi lỗi lưu, cô lập `session_generation`, phân loại HTTP `429`/`5xx`/`ParseError`, parse profile/headers).
- [AuthAndProfileInstrumentedTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/androidTest/java/com/example/yumie/AuthAndProfileInstrumentedTest.java): 8 instrumentation test cho `AndroidKeyStore`, Supabase Auth HTTPS thật, `ProfileDAO`, và điều hướng bảo vệ.
- [backup_rules.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/xml/backup_rules.xml) & [data_extraction_rules.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/xml/data_extraction_rules.xml): Loại trừ `yumie_session_prefs.xml` và `yumie_secure_tokens.xml` khỏi cloud backup và device transfer.
- [VolleySingleton.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/VolleySingleton.java): Bổ sung `addToRequestQueue(Request<T>, Object tag)` và `cancelPendingRequests(Object tag)`.

---

## 2. Luồng đăng ký, đăng nhập, refresh và đăng xuất

1. **Đăng ký (`RegisterActivity` → `AuthDAO.signUp`):**
   - Kiểm tra tên (1–80 ký tự), email đúng chuẩn `Patterns.EMAIL_ADDRESS`, mật khẩu ≥ 6 ký tự, nhập lại mật khẩu khớp.
   - `POST /auth/v1/signup` với `{ email, password, data: { display_name } }`.
   - Kiểm tra trực tiếp từ `GET /auth/v1/settings` của dự án Supabase thật cho thấy `mailer_autoconfirm = false`, `external.email = true`, `external.google = false`, `external.facebook = false`.
   - Khi tài khoản đăng ký mới thành công nhưng chưa có session (`emailConfirmationRequired = true`), ứng dụng thông báo người dùng kiểm tra email và xác minh trước khi đăng nhập. Nếu phát hiện email trùng (`user_already_exists` hoặc `identities` rỗng), báo lỗi rõ ràng.
2. **Đăng nhập (`SplashActivity` → `AuthDAO.signInWithPassword` → `ProfileDAO.getMyProfile`):**
   - `POST /auth/v1/token?grant_type=password`.
   - Khi thành công: lưu `access_token`, `refresh_token` (mã hóa `AndroidKeyStore`), `expires_at`, `user_id`, `email`, `display_name` vào `SessionHelper`; gọi `ProfileDAO.getMyProfile` lấy bản ghi `public.profiles`; chuyển sang `MainActivity` với `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`.
3. **Giữ phiên & Refresh token (`SplashActivity` / `ProfileDAO` → `AuthDAO.ensureValidSession` / `refreshSession`):**
   - Mở lại app: nếu `access_token` chưa chạm ngưỡng hết hạn (`now < expiresAt - 60s`), vào thẳng `MainActivity`.
   - Nếu `access_token` hết hạn (hoặc gặp HTTP `401` từ REST API): dùng `refresh_token` gọi `POST /auth/v1/token?grant_type=refresh_token`. Nhiều yêu cầu đồng thời cùng xếp hàng chung trên `REFRESH_LOCK` để chỉ gửi **1 request refresh duy nhất**, sau đó lưu cả `access_token` và `refresh_token` mới xoay vòng từ Supabase.
   - Nếu mất mạng tạm thời: **không xóa phiên cục bộ**, giữ người dùng ở trạng thái chờ thử lại (`Thử lại` trên `SplashActivity` hoặc hiển thị dữ liệu hồ sơ đã lưu kèm nút `Tải lại` trên `ProfileFragment`). Chỉ xóa phiên và đưa về đăng nhập khi refresh token bị từ chối/hết hạn thật.
4. **Đăng xuất (`ProfileFragment` → `AuthDAO.logout` → `MainActivity.navigateToLogin`):**
   - Xóa sạch `SessionHelper` (`yumie_session_prefs` + `yumie_secure_tokens`) và Volley HTTP cache; gọi `POST /auth/v1/logout` với Bearer `access_token`.
   - Nếu mất mạng khi gọi `/logout`: vẫn kết thúc phiên cục bộ và thông báo rõ *"Đã xóa phiên trên thiết bị này, nhưng chưa xác nhận thu hồi phiên phía máy chủ"*.
   - Chuyển về `SplashActivity` với `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK` và `finish()` để nút Back không quay lại được màn hình riêng tư.

---

## 3. Các endpoint Supabase sử dụng

| Chức năng | Method & Endpoint | Header sử dụng |
|---|---|---|
| Đọc công thức công khai (7.1) | `GET /rest/v1/recipes?...` | `buildHeaders()` (`apikey` + Publishable key) |
| Kiểm tra cấu hình xác minh email | `GET /auth/v1/settings` | `apikey` |
| Đăng ký tài khoản | `POST /auth/v1/signup` | `buildAuthHeaders()` (`apikey`, JSON) |
| Đăng nhập email/mật khẩu | `POST /auth/v1/token?grant_type=password` | `buildAuthHeaders()` (`apikey`, JSON) |
| Làm mới phiên (refresh token) | `POST /auth/v1/token?grant_type=refresh_token` | `buildAuthHeaders()` (`apikey`, JSON) |
| Đọc hồ sơ cá nhân theo RLS | `GET /rest/v1/profiles?select=id,display_name,avatar_url,created_at&id=eq.<id>` | `buildUserHeaders(accessToken)` (`apikey` + `Bearer <access_token>`) |
| Đăng xuất phiên phía server | `POST /auth/v1/logout` | `buildUserHeaders(accessToken)` (`apikey` + `Bearer <access_token>`) |

---

## 4. Kết quả biên dịch & kiểm thử

### 4.1. Build & Unit Tests (JVM — mô phỏng/logic thuần)
- **Lệnh chạy:** `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --no-daemon --no-configuration-cache` (JDK: Android Studio JBR)
- **Kết quả build:** `BUILD SUCCESSFUL`
- **Kết quả JVM Unit Tests (`:app:testDebugUnitTest`):** **12/12 PASS**, 0 failed, 0 skipped:
  - `AuthAndSessionTest` (7/7): parse signup yêu cầu xác minh email (`mailer_autoconfirm = false`), phát hiện email trùng `identities: []`, parse token login/refresh, phân loại lỗi auth/network (`invalid_credentials`, `email_not_confirmed`, `user_already_exists`, `refresh_token_not_found`, `NoConnectionError`, `TimeoutError`), kiểm tra `ProfileDAO.parseMyProfileArray` khớp `user_id`, kiểm tra `SessionHelper` mã hóa token + hết hạn + xóa sạch khi logout, kiểm tra tách biệt header công khai và header user JWT.
  - `RecipeParserAndFormatterTest` (4/4): giữ nguyên kiểm thử Phase 7.1.
  - `ExampleUnitTest` (1/1).

### 4.2. Instrumentation Tests trên Emulator `Medium_Phone` (Android SDK 37)
- **Lệnh chạy:** `adb shell am instrument -w com.example.yumie.test/androidx.test.runner.AndroidJUnitRunner`
- **Kết quả:** **12/12 PASS**, 0 failed, 0 skipped (`Time: 54.357s`):
  - `AuthAndProfileInstrumentedTest` (8/8):
    1. `androidKeystoreSessionHelper_encryptsTokensAndClearsCleanly` *(AndroidKeyStore thật)*: token lưu dưới dạng ciphertext AES-GCM, giải mã khớp, `clearSession()` xóa sạch.
    2. `authDao_wrongCredentials_returnsErrorWithoutSavingSession` *(Supabase HTTPS thật)*: đăng nhập sai trả HTTP 400 `"Email hoặc mật khẩu không chính xác."` và không lưu phiên.
    3. `authDao_concurrentInvalidRefresh_sharesSingleRequestAndDoesNotCrash` *(Supabase HTTPS thật)*: 2 lời gọi `refreshSession` song song dùng chung 1 request, xử lý lỗi refresh không hợp lệ sạch sẽ.
    4. `authDao_logout_clearsLocalSessionAndEncryptedTokens`: gọi `logout` xóa sạch session và token đã mã hóa.
    5. `profileDao_invalidJwt_triggersSessionExpiredAndClearsSession` *(Supabase HTTPS thật)*: JWT không hợp lệ gửi tới `/rest/v1/profiles` kích hoạt `onSessionExpired` và xóa phiên cục bộ.
    6. `splashActivity_withoutSession_disablesFakeSocialButtons` *(UI thật)*: nút Google & Facebook bị vô hiệu hóa, không giả lập đăng nhập.
    7. `mainActivity_withoutSession_finishesImmediately` *(UI guard thật)*: `MainActivity` tự đóng (`DESTROYED`) khi không có phiên.
    8. `registerActivity_validationBlocksInvalidInputBeforeApiCall` *(UI thật)*: kiểm tra đủ lỗi tên trống, email sai, mật khẩu ngắn, mật khẩu không khớp.
  - `RecipeDaoLiveTest` (3/3 — *Supabase HTTPS thật*): Trang chủ & Chi tiết công thức Phase 7.1 vẫn đạt 100%.
  - `ExampleInstrumentedTest` (1/1).
- **Kiểm tra rò rỉ log (`adb logcat -d`):** `SENSITIVE_LOG_HITS=0` (không ghi mật khẩu hoặc JWT/refresh token vào Logcat).
- **Kiểm tra trực quan màn hình chào (`SplashActivity`):** Xác nhận nút Google & Facebook làm mờ/vô hiệu hóa và hiển thị thông báo `"Đăng nhập Google / Facebook chưa được hỗ trợ. Vui lòng dùng Email và mật khẩu."`.

---

## 5. Giới hạn kiểm thử tự động trong lượt này

- Vì dự án Supabase thật đang bật xác minh email (`mailer_autoconfirm = false`) và không dùng tài khoản của người khác, các luồng phụ thuộc **tài khoản đã xác minh email thật** (đăng nhập thành công với phiên sống thật → tắt/mở app giữ phiên → hết hạn JWT thật tự refresh → đọc `public.profiles` của user đó → thử đăng nhập Admin Web & gọi RPC/Storage với token tài khoản thường) **chưa tự chạy hết end-to-end bằng tài khoản thật** và cần bạn thực hiện bằng email thật của mình theo hướng dẫn ở Mục 6.

---

## 6. Hướng dẫn kiểm thử tài khoản thường & hoàn tất ca thiếu của Giai đoạn 5

Bạn hãy dùng **một địa chỉ email cá nhân phụ/test của riêng bạn** (hoàn toàn tách biệt với email Admin) để kiểm tra trọn vẹn cả Android Phase 7.2 và phần phân quyền tài khoản thường còn thiếu từ Phase 5 Admin Web:

### Phần A — Tạo tài khoản thường & kiểm tra trên Android
1. Mở app **Yumie** trên máy ảo / điện thoại thật → bấm **Đăng nhập** → bấm **Đăng ký tài khoản mới**.
2. Thử nhập dữ liệu sai (email không đúng định dạng, mật khẩu < 6 ký tự, nhập lại không khớp) → xác nhận báo lỗi tại ô nhập.
3. Nhập tên hiển thị (ví dụ `Yumie User Test`), email thật của bạn và mật khẩu (≥ 6 ký tự) → bấm **Đăng ký tài khoản**.
4. Quan sát:
   - App hiện loading, khóa nút tránh bấm đúp, sau đó hiện hộp thoại **"Xác minh email của bạn"** và quay về trang Đăng nhập (chưa cho vào `MainActivity`).
   - Thử đăng nhập ngay trước khi bấm link xác minh → app báo *"Tài khoản chưa xác minh email..."*.
   - Thử đăng ký lại cùng email đó → app báo *"Email này đã được đăng ký..."*.
5. Mở hộp thư email của bạn, bấm liên kết xác minh từ Supabase.
6. Quay lại Android, đăng nhập bằng email vừa xác minh và mật khẩu → xác nhận vào được `MainActivity`, Home tải đủ công thức như Giai đoạn 7.1.
7. Mở tab **Cá nhân (`ProfileFragment`)**:
   - Xác nhận hiển thị đúng **Tên hiển thị** đã đăng ký (do trigger `yumie_on_auth_user_created` tự tạo trong `public.profiles`), đúng **Email**, avatar mặc định, không còn thống kê giả.
8. Tắt hẳn app khỏi Đa nhiệm (Recents) rồi mở lại → xác nhận vào thẳng `MainActivity` không cần nhập lại mật khẩu.
9. Bật **Chế độ máy bay** rồi vào lại tab Cá nhân hoặc mở lại app → xác nhận không bị đăng xuất nhầm; tắt Chế độ máy bay và bấm **Tải lại** / **Thử lại** để khôi phục bình thường.
10. Bấm **Đăng xuất** trên tab Cá nhân → xác nhận quay về màn hình đăng nhập; bấm nút **Back** của hệ thống → xác nhận không thể quay ngược lại màn hình `Cá nhân` hay `MainActivity`.

### Phần B — Kiểm tra phân quyền tài khoản thường trên Admin Web & Supabase (ca thiếu Phase 5)
1. **Không truy cập được Admin Web:** Mở **Yumie Admin Web** (`login.html`), nhập email + mật khẩu tài khoản thường vừa tạo → xác nhận bị từ chối với thông báo `"Tài khoản không có quyền quản trị"` và tự động đăng xuất ngay (không vào được `index.html`). Nếu mở trực tiếp URL `index.html` hoặc `pages/recipes.html`, Auth Guard phải đẩy về `login.html`.
2. **Không gọi được RPC Admin (`admin_save_recipe`, `admin_review_recipe`):**
   - Trong Supabase Dashboard (hoặc bằng HTTP POST có `apikey: <publishable_key>` và `Authorization: Bearer <access_token_của_tài_khoản_thường>`):
     - `POST /rest/v1/rpc/my_admin_status` → trả `false`.
     - `POST /rest/v1/rpc/admin_save_recipe` → bị từ chối (`42501` — *"Tài khoản không có quyền quản trị."*).
     - `POST /rest/v1/rpc/admin_review_recipe` → bị từ chối (`42501`).
3. **Không upload được vào vùng `system/` của bucket `recipe-images`:**
   - Gửi `POST /storage/v1/object/recipe-images/system/00000000-0000-0000-0000-000000000001.png` bằng token của tài khoản thường → bị RLS chặn (HTTP `403`/`400` `"new row violates row-level security policy"`).
4. **Không đọc hoặc sửa `public.profiles` của người khác:**
   - Gửi `GET /rest/v1/profiles?select=id,display_name` bằng token của tài khoản thường → RLS chỉ trả về **duy nhất 1 dòng** của chính tài khoản đó (không thấy dòng của Admin).
   - Gửi `PATCH /rest/v1/profiles?id=eq.<admin_uuid>` bằng token của tài khoản thường → bị RLS từ chối (0 dòng được cập nhật).

### Phần C — Dọn dữ liệu kiểm thử sau khi kiểm tra xong
- Nếu muốn xóa tài khoản kiểm thử: vào **Supabase Dashboard → Authentication → Users**, chọn đúng email `Yumie User Test` bạn vừa tạo và nhấn **Delete user** (khóa ngoại `on delete cascade` trên `public.profiles` sẽ tự dọn dòng profile tương ứng; tuyệt đối không xóa tài khoản Admin gốc).

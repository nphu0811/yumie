# YUMIE ANDROID — BÁO CÁO NGHIỆM THU TỔNG HỆ THỐNG (PHASE 7.1–7.6 & PHASE 8.1–8.3 FINAL)

**Ngày cập nhật:** 08/12/2026  
**Phạm vi:** Ứng dụng Android Java/XML (`Yumie`) từ Giai đoạn 7.1 đến hết Giai đoạn 7.6 + toàn bộ bản sửa & nghiệm thu Phase 8.1–8.3 (`BUG-1`, `BUG-2` `PT409`, `BUG-3`, Google Login với Android Credential Manager + Migration `008`), Admin Web (`Yumie_Admin`), Supabase HTTPS/Storage/Auth thật (`100` công thức `published`, `207` nguyên liệu) và PostgreSQL `18.4`.

> [!NOTE]
> **Kết luận nghiệm thu Phase 8 cuối cùng:** **MVP PASS (0 FAIL, 0 BLOCKED).**  
> Toàn bộ migration `005`, `006`, `007` (`PT409`) và `008` (OAuth profile + avatar HTTPS) đã triển khai lên Supabase thật và kiểm thử live thành công trên Android Emulator `emulator-5554`, Admin Web Playwright và Supabase REST/Storage/Auth.  
> **Tính năng chủ động tạm hoãn / ngoài phạm vi MVP hiện tại:**
> 1. **Facebook Login công khai:** Chủ động tạm ẩn nút `btnLoginFacebook` (`android:visibility="gone"`) trên giao diện do Meta yêu cầu xác minh doanh nghiệp để phát hành công khai; giữ nguyên toàn bộ mã nguồn OAuth PKCE để bật lại khi cần.
> 2. **Phase 7.7 / Phase 9:** Python Backend, AI, ML, LLM, RAG và `pgvector` chưa triển khai theo đúng quyết định chốt MVP trước Phase 9.

---

## 1. Bảng trạng thái nghiệm thu trung thực theo từng hạng mục

| Hạng mục / Giai đoạn | Kiểm thử tự động / Môi trường đã chạy | Trạng thái cuối | Ghi chú & Bằng chứng thực tế |
| --- | --- | --- | --- |
| Build Debug & AndroidTest APK (`:app:assembleDebug`, `:app:assembleDebugAndroidTest`) | Gradle 9.5.0 (`--no-daemon --no-configuration-cache --max-workers=1`) | **PASS** | `BUILD SUCCESSFUL in 32s`, `67` tasks (chạy trên source cuối gồm `google_web_client_id` & ẩn UI Facebook) |
| JVM Unit Tests (`:app:testDebugUnitTest`) | 8 test classes (`TEST-*.xml`) | **PASS (52/52)** | `0` failed, `0` errors, `0` skipped (`AddEditValidationTest` `4`, `AuthAndSessionTest` `16`, `ExampleUnitTest` `1`, `ExploreFilterTest` `5`, `FavoriteSyncTest` `5`, `Phase8ReviewFixesTest` `10`, `RecipeParserAndFormatterTest` `4`, `RecommendationEngineTest` `7`) |
| Android Instrumentation Tests (`am instrument`) trên `emulator-5554` | 4 test classes kết nối Supabase thật | **PASS (17/17)** | `Time: 41.706s`, `0` failed, `0` skipped (`AuthAndProfileInstrumentedTest` `9`, `ExampleInstrumentedTest` `1`, `ExploreAndRecommendationInstrumentedTest` `4`, `RecipeDaoLiveTest` `3`) |
| Kiểm tra Lint (`:app:lintDebug`) | Android Lint Debug với [lint.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/lint.xml) | **PASS (`0` errors, `322` warnings)** | Build time `48s`, `app/build/reports/lint-results-debug.xml` |
| Kiểm tra Logcat cuối (`adb logcat -d`) | Quét `169,124` dòng (`2,742` dòng `com.example.yumie`) sau hồi quy `BUG-3` | **PASS** | `appCrashes = 0`, `credentialLeaks = 0`, `favorites403HitsInApp = 0` |
| Admin Web Unit & JSDOM Regression | `node --test tests/phase4*.test.cjs tests/phase5*.test.cjs` | **PASS (55/55)** | `0` fail, gồm `PT409`, `23505` và JSDOM Approvals conflict |
| SQL Migrations `001`–`008` trên PostgreSQL `18.4` | `phase8-postgres-regression.sql` & `phase8-live-concurrency.cjs` (`127.0.0.1:55481`) | **PASS** | `PG_REGRESSION_EXIT=0` (`PHASE8_SQL_REGRESSION_PASS`, gồm `008` chỉ nhận `https://`) & `PG_CONCURRENCY_EXIT=0` (`PHASE81_CONCURRENCY_PASS`) |
| Migration `007` (`PT409`) Live trên Supabase thật & Admin Web | REST RPC + Playwright Approvals trên `localhost:8081` | **PASS** | [live-007-pt409-results.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/live-007-pt409-results.json): `user_save_recipe` trùng UUID `409/PT409` (`273ms`), sai `updated_at` `409/PT409` (`235ms`), `admin_review_recipe` xung đột `409/PT409` (`311ms`), Admin Web cảnh báo tải lại và không tự retry ([02-admin-pt409-conflict.png](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/02-admin-pt409-conflict.png)) |
| Phase 8.3 Google Login Live & Migration `008` thật | Android Credential Manager + Supabase Auth/Profiles + Emulator | **PASS** | [google-live-checklist.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/google-live-checklist.json): đăng nhập lần đầu (`1` profile, avatar `https://` tại `lh3.googleusercontent.com`), đăng nhập lại không trùng, giữ phiên, `refreshSession` (`1700000000` -> `1796674719`), hủy/mất mạng, đổi tài khoản, Favorites/Công thức `BUG-3`/RLS. *(Ghi chú: liên kết chéo với email mật khẩu trùng Gmail chưa phát sinh trên email QA mới; phòng thủ kiểm chứng ở PG18 + Unit)* |
| Phase 8.3 Facebook Login công khai | Chính sách Meta Business Verification | **DEFERRED (Tạm hoãn)** | Chủ động ẩn nút UI (`android:visibility="gone"`), giữ nguyên mã nguồn OAuth PKCE ([PHASE8_3_SOCIAL_LOGIN_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE8_3_SOCIAL_LOGIN_ACCEPTANCE.md)) |
| Phase 7.2 Email/Password Auth, Keystore, B1–B4, B10 | Emulator + Supabase Auth thật (`mailer_autoconfirm = false`) | **PASS** | Đã xác minh cả đăng nhập/đăng xuất độc lập và đổi phiên với Google user |
| Phase 7.3 Home, Detail & Explore | Emulator + đối chiếu `100` công thức Supabase | **PASS** | `15/100` Home, `pho bo` (`1 / 100`), `bun oc` (`Chưa rõ thời gian`), Dark Mode & `720×1280` |
| Phase 7.4 Favorites thật (`B5–B6`, vá `BUG-1`) | Emulator + Supabase REST thật | **PASS (12/12)** | `SECTION9_BUG1_ALL12_PASS`: `ignore-duplicates` (`201`), force-stop, bấm nhanh, mất mạng rollback, refresh token, đổi A→B, `HTTP 403` giữ phiên |
| Phase 7.5 Công thức cá nhân (`B7–B9`, vá `BUG-3`) & Admin Web (`C1–C4`) | Emulator Photo Picker + Supabase Storage + Playwright Admin Web (5 trang) | **PASS** | [final-bug3-admin-regression.json](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/live-acceptance/20261207_phase8_3/final-bug3-admin-regression.json): Nháp đổi ảnh `img1`→`img2` (`img1` `400`), Rejected→Resubmit đổi `img2`→`img3` (`img2` `400`), Explore `101` món, 5 trang Admin Web `0` lỗi JS, tái xác nhận cả trên tài khoản Google |
| Phase 7.6 Recommendation ("Hôm nay nấu gì?") | Emulator trực tiếp trên `100` công thức | **PASS** | Smoke `Món chay` (`13` món) và toàn bộ quy tắc tính điểm từ Phase 8.1 |
| Bảo mật RLS & Storage (`SEC-01` → `SEC-13`) | REST JWT `A`, `B`, `Google`, `Admin` | **PASS** | Chặn ghi/đọc/xóa chéo tài khoản và Storage |
| Dọn dẹp cuối (`C5`) & Đóng gói `Yumie_Phase8_Final.zip` | Admin & User cleanup + `Prefer: count=exact` | **PASS** | Baseline khớp tuyệt đối: `100` công thức published, `207` nguyên liệu, `1210` `recipe_ingredients`, `351` `recipe_steps`, `0` bản ghi/ảnh/favorite test còn sót |
| Phase 7.7 / Phase 9 (Python Backend, AI, ML, RAG, `pgvector`) | Chủ động ngoài phạm vi Phase 8 | **NOT APPLICABLE** | Chưa triển khai |

---

## 2. Tài liệu đi kèm

- **[PHASE8_3_SOCIAL_LOGIN_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE8_3_SOCIAL_LOGIN_ACCEPTANCE.md) (Báo cáo chi tiết Google & Facebook Login Phase 8.3)**
- **[PHASE8_2_HOTFIX_REPORT.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE8_2_HOTFIX_REPORT.md) (Báo cáo vá lỗi & tái kiểm thử live Phase 8.2)**
- [LIVE_ACCEPTANCE_REPORT.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/LIVE_ACCEPTANCE_REPORT.md) *(Báo cáo phát hiện lỗi gốc Phase 8.1)*
- [FINAL_REVIEW_FIX_REPORT.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/FINAL_REVIEW_FIX_REPORT.md)
- [PHASE7_1_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_1_ACCEPTANCE.md)
- [PHASE7_2_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_2_ACCEPTANCE.md)
- [PHASE7_3_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_3_ACCEPTANCE.md)
- [PHASE7_4_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_4_ACCEPTANCE.md)
- [PHASE7_5_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_5_ACCEPTANCE.md)
- [PHASE7_6_ACCEPTANCE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PHASE7_6_ACCEPTANCE.md)
- [RECOMMENDATION_ALGORITHM.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/RECOMMENDATION_ALGORITHM.md)
- [PROJECT_ARCHITECTURE.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PROJECT_ARCHITECTURE.md)
- [PENDING_MIGRATIONS.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PENDING_MIGRATIONS.md)
- [MANUAL_TEST_CHECKLIST.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/MANUAL_TEST_CHECKLIST.md)

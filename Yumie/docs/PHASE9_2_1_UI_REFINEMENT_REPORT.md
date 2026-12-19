# YUMIE — PHASE 9.2.1 NAVIGATION & SEARCH UX REFINEMENT REPORT

**Ngày nghiệm thu:** 2026-12-08  
**Phiên bản nguồn:** `Yumie_Final` -> `Yumie_Final_V2` (`c:\Users\admin\AndroidStudioProjects\Yumie`)  
**Backup tiền chỉnh sửa:** `C:\Users\admin\Yumie_Backups\20261208_pre_phase9_2_1\Yumie_Final_pre_9_2_1.zip` (`44,005,761` bytes)  
**Trạng thái:** **Đạt nghiệm thu (PASS toàn bộ Build, Lint, Unit Test, Instrumentation Test, Live Emulator UI E2E và Hồi quy Cloud/Admin Web)**

---

## 1. Tổng quan kiến trúc & thay đổi Phase 9.2.1

Toàn bộ phần điều hướng chính, trang Khám phá, trang Cộng đồng và màn hình Tìm kiếm độc lập được chuẩn hóa bằng **Java + XML** trên hệ thống màu sắc, typography, bo góc và Dark Mode sẵn có của Yumie. Không chỉnh sửa SQL `009–012`, `hotfix_011`, RLS, Storage policies, Edge Function `delete-account` hay Admin Web, và không thêm AI/RAG/pgvector.

1. **Bottom Navigation (`MainActivity` & `menu_bottom_nav.xml`):**
   - Đổi thành 4 tab chuẩn: `Trang chủ` (`nav_home` -> `HomeFragment`) | `Khám phá` (`nav_explore` -> `ExploreFragment`) | `Cộng đồng` (`nav_community` -> `CommunityFragment`) | `Cá nhân` (`nav_profile` -> `ProfileFragment`).
   - Loại bỏ tab `Thêm món` (`nav_add_recipe`) khỏi Bottom Navigation; giữ thao tác tạo món trong `CommunityFragment` (nút `+` và CTA trạng thái rỗng) và `ProfileFragment`/`MyRecipesActivity`, bảo toàn tab hiện tại sau khi quay về từ `AddEditRecipeActivity`.

2. **HomeFragment — Tìm kiếm launcher & Favorites Grid ngang:**
   - Thanh tìm kiếm trên Home (`layoutHomeSearchBar` / `tvHomeSearchPrompt`) là nút không nhập liệu trực tiếp (không bật bàn phím), mở `SearchActivity`. Đã bỏ icon `btnHomeFilter` bên phải thanh tìm kiếm Home.
   - Mục **Món ăn yêu thích** (`rvHomeFavorites`) chuyển sang `RecyclerView` + `GridLayoutManager(context, 1, RecyclerView.HORIZONTAL, false)` với `HomeFavoriteGridAdapter` tính chiều rộng đồng nhất (~2 thẻ trên chiều ngang màn hình, tối đa 3 thẻ gần nhất), có ảnh bo góc trên, nút tim góc phải đồng bộ đa màn hình, tên tối đa 2 dòng, thời gian, độ khó và placeholder fallback; giữ nguyên nút `Xem tất cả` mở `FavoritesActivity`.

3. **SearchActivity độc lập (Không có Bottom Navigation):**
   - **Trạng thái DEFAULT (`scrollSearchDefault`):** **Ẩn hoàn toàn hàng bộ lọc** (`layoutSearchFilterRow = GONE`); hiển thị Lịch sử tìm kiếm theo từng tài khoản (`SearchHistoryHelper`, tối đa 10 từ khóa, không lưu rỗng/trùng lặp, đưa từ khóa tìm lại lên đầu, hỗ trợ xóa từng mục X và `Xóa tất cả`, tách biệt tài khoản A/B và tự dọn khi tài khoản bị xóa qua `AuthDAO.cleanupAllLocalStateAfterAccountDeletion`) cùng `GridView` 2 cột (`CategoryGridAdapter`, `ListViewHelper.setMeasuredHeightForGridView`) đủ 8 danh mục chuẩn DB (`thuc_an_nhanh`, `an_vat`, `bun_pho_mi_chao`, `com`, `mon_chay`, `mon_dinh_duong`, `trang_mieng`, `mon_chinh`).
   - **Trạng thái SUGGESTIONS:** Kích hoạt khi gõ vào `etSearchQuery`, ẩn Lịch sử/Danh mục/Hàng bộ lọc, debounce 350ms gọi `RecipeDAO.getSearchSuggestions` (`search_recipe_suggestions`) theo dữ liệu thật và hủy response cũ khi chuỗi thay đổi; không lưu từ khóa dở dang vào lịch sử.
   - **Trạng thái RESULTS:** Kích hoạt khi bấm IME Search, chọn gợi ý, chọn lịch sử hoặc chọn danh mục; ẩn bàn phím, hiển thị `layoutSearchFilterRow` (`FilterActivity` + chip lọc nhanh), danh sách `lvSearchResults` (`ExploreSearchAdapter`) phân trang 10 món/lần qua `search_public_recipes`, pull-to-refresh và các trạng thái loading/lỗi/thử lại/rỗng. Back/Clear từ RESULTS quay về DEFAULT; Back từ DEFAULT quay về tab gọi trước đó.

4. **ExploreFragment khôi phục & CommunityFragment tách riêng:**
   - `ExploreFragment` khôi phục vai trò khám phá công thức gốc: tiêu đề `Khám phá món ngon`, nút tìm kiếm mở `SearchActivity` (không còn autocomplete trong Explore), hàng bộ lọc + chip nhanh, header `Tất cả món ăn`, danh sách dọc `lvExploreRecipes` phân trang 10 món/lần qua `search_public_recipes` (gồm Wiki + User Public hợp lệ, không chứa News Feed cộng đồng), giữ trạng thái lọc/vị trí sau khi mở chi tiết món.
   - `CommunityFragment` tách riêng bảng tin cộng đồng: header `Cộng đồng` + mô tả + nút `+` mở `AddEditRecipeActivity`, tải bài viết User Public hợp lệ (`get_public_community_feed`, sắp xếp `published_at` giảm dần, phân trang cursor 10 bài/lần, `ExploreFeedAdapter` có avatar, tên tác giả, ngày đăng, ảnh/placeholder, tên/mô tả/meta, tim đồng bộ và footer `Xem công thức`), pull-to-refresh và trạng thái rỗng (`Chưa có bài đăng cộng đồng.` / `Thêm món`).

5. **Fix ổn định luồng Picasso Cache:**
   - Cập nhật `PicassoHelper.clearPrivateImageCache` và `invalidateImage` qua `cancelPrivateTagSafe` điều phối `picasso.cancelTag(...)` về `Looper.getMainLooper()`, khắc phục `IllegalStateException` khi `AuthDAO.logout` được gọi từ callback/background thread.

---

## 2. Danh sách file tạo mới và chỉnh sửa

### File tạo mới

| Đường dẫn | Mục đích |
|---|---|
| `Yumie/app/src/main/res/drawable/ic_nav_community.xml` | Icon tab Cộng đồng trên Bottom Navigation |
| `Yumie/app/src/main/res/drawable/ic_history.xml` | Icon lịch sử tìm kiếm trong `SearchActivity` |
| `Yumie/app/src/main/res/drawable/ic_cat_main.xml` | Icon danh mục Món chính (`mon_chinh`) |
| `Yumie/app/src/main/res/layout/item_home_favorite_card.xml` | Layout thẻ công thức đồng đều cho Favorites cuộn ngang |
| `Yumie/app/src/main/res/layout/item_search_history.xml` | Layout dòng từ khóa lịch sử kèm nút X xóa riêng |
| `Yumie/app/src/main/res/layout/item_category_grid.xml` | Layout ô danh mục trong `GridView` 2 cột ở `SearchActivity` |
| `Yumie/app/src/main/res/layout/activity_search.xml` | Giao diện 3 trạng thái của màn hình tìm kiếm độc lập |
| `Yumie/app/src/main/res/layout/fragment_community.xml` | Giao diện tab Cộng đồng (header, `+`, feed, loading/error/empty) |
| `Yumie/app/src/main/java/com/example/yumie/adapters/HomeFavoriteGridAdapter.java` | RecyclerView Adapter tính kích thước card Favorites đồng nhất (~2 thẻ/màn hình) |
| `Yumie/app/src/main/java/com/example/yumie/adapters/SearchHistoryAdapter.java` | Adapter danh sách lịch sử tìm kiếm theo tài khoản |
| `Yumie/app/src/main/java/com/example/yumie/adapters/CategoryGridAdapter.java` | Adapter đủ 8 danh mục DB cho `GridView` 2 cột |
| `Yumie/app/src/main/java/com/example/yumie/utils/SearchHistoryHelper.java` | Lưu/tải/đưa lên đầu/xóa/clear lịch sử theo từng `userId`, tối đa 10 mục |
| `Yumie/app/src/main/java/com/example/yumie/activities/SearchActivity.java` | Điều khiển state machine DEFAULT / SUGGESTIONS / RESULTS |
| `Yumie/app/src/main/java/com/example/yumie/fragments/CommunityFragment.java` | Tách logic News Feed cộng đồng Public và CTA thêm món |
| `Yumie/app/src/test/java/com/example/yumie/Phase921NavigationAndSearchTest.java` | Unit tests cho `SearchHistoryHelper`, `CategoryGridAdapter`, filter state |
| `Yumie/app/src/androidTest/java/com/example/yumie/Phase921UiNavigationInstrumentedTest.java` | Instrumentation tests 4 tab BottomNav, Home Horizontal Grid, Explore/Community & `SearchActivity` |
| `Yumie/docs/live-acceptance/phase9_2_1/live_phase921_emulator_e2e.mjs` | Script live UI E2E chạy qua ADB trên `emulator-5554` & Supabase Cloud |
| `Yumie/docs/live-acceptance/phase9_2_1/live_phase921_emulator_report.json` | Kết quả JSON chuẩn hóa của đợt chạy live UI E2E |
| `Yumie/docs/live-acceptance/phase9_2_1/screens/*.png` | 12 ảnh chụp màn hình Light Mode & Dark Mode |
| `Yumie/docs/PHASE9_2_1_UI_REFINEMENT_REPORT.md` | Báo cáo nghiệm thu chi tiết Phase 9.2.1 |

### File chỉnh sửa

| Đường dẫn | Mục đích |
|---|---|
| `Yumie/app/src/main/res/menu/menu_bottom_nav.xml` | Thay `nav_add_recipe` bằng `nav_community` (`Cộng đồng`) |
| `Yumie/app/src/main/res/values/strings.xml` | Bổ sung chuỗi cho tab Cộng đồng, SearchActivity & Explore |
| `Yumie/app/src/main/AndroidManifest.xml` | Đăng ký `SearchActivity` (`stateHidden|adjustResize`) |
| `Yumie/app/src/main/java/com/example/yumie/activities/MainActivity.java` | Quản lý 4 tab Home / Explore / Community / Profile, bỏ tab Add cũ |
| `Yumie/app/src/main/res/layout/fragment_home.xml` | Chuyển thanh tìm kiếm Home thành launcher tĩnh, bỏ `btnHomeFilter`, đổi Favorites sang `RecyclerView` |
| `Yumie/app/src/main/java/com/example/yumie/fragments/HomeFragment.java` | Gắn `GridLayoutManager` ngang cho `rvHomeFavorites` & mở `SearchActivity` |
| `Yumie/app/src/main/java/com/example/yumie/utils/ListViewHelper.java` | Bổ sung `setMeasuredHeightForGridView` cho GridView 2 cột trong ScrollView |
| `Yumie/app/src/main/java/com/example/yumie/dao/AuthDAO.java` | Gọi `SearchHistoryHelper.clearHistory(userId)` khi xóa tài khoản |
| `Yumie/app/src/main/res/layout/fragment_explore.xml` | Khôi phục bố cục Explore thuần công thức (bỏ feed & autocomplete) |
| `Yumie/app/src/main/java/com/example/yumie/fragments/ExploreFragment.java` | Khôi phục Explore dùng `search_public_recipes` phân trang & lọc giữ trạng thái |
| `Yumie/app/src/main/res/layout/item_explore_feed_post.xml` | Bổ sung chân thẻ `Xem công thức` (`tvFeedViewRecipe`) cho bảng tin cộng đồng |
| `Yumie/app/src/main/java/com/example/yumie/network/PicassoHelper.java` | Điều phối `cancelTag` an toàn về Main Looper tránh crash khi logout từ background thread |
| `Yumie/docs/FINAL_ACCEPTANCE.md` | Bổ sung kết quả nghiệm thu Phase 9.2.1 |

---

## 3. Kết quả kiểm thử (Build, Unit Test, Lint, Instrumentation, Live E2E & Hồi quy)

| Hạng mục | Lệnh / Script thực thi | Kết quả quan sát thực tế |
|---|---|---|
| Build, JVM Unit Tests & Android Lint | `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --rerun-tasks :app:lintDebug :app:installDebug :app:installDebugAndroidTest` | **`BUILD SUCCESSFUL`**, **0 lỗi Lint**, **63/63 JVM unit tests PASS** (`AddEditValidationTest`: 4, `AuthAndSessionTest`: 16, `ExampleUnitTest`: 1, `ExploreFilterTest`: 6, `FavoriteSyncTest`: 5, `Phase8ReviewFixesTest`: 10, `Phase921NavigationAndSearchTest`: 3, `Phase9RefinementAndCommunityTest`: 7, `RecipeParserAndFormatterTest`: 4, `RecommendationEngineTest`: 7) |
| Instrumentation Tests trên `emulator-5554` | `adb -s emulator-5554 shell am instrument -w com.example.yumie.test/androidx.test.runner.AndroidJUnitRunner` | **`OK (21 tests)`**, 0 lỗi (`AuthAndProfileInstrumentedTest`: 9, `ExampleInstrumentedTest`: 1, `ExploreAndRecommendationInstrumentedTest`: 4, `Phase921UiNavigationInstrumentedTest`: 4, `RecipeDaoLiveTest`: 3) |
| Live Emulator UI + Cloud E2E (`emulator-5554`) | `node Yumie\docs\live-acceptance\phase9_2_1\live_phase921_emulator_e2e.mjs` *(lưu ý: sau khi run pass, đã chỉnh thứ tự xóa trong `deleteQaUserClean` của helper dọn dẹp QA cuối file và kiểm tra cú pháp; toàn bộ APK/code app không đổi sau run)* | **`LIVE_PHASE921_EMULATOR_E2E_PASS`** — PASS 8/8 nhóm E2E: 4 tab BottomNav; Community rỗng & `+`/Back giữ tab; Explore khôi phục (`Tất cả món ăn`, cuộn phân trang 17 món, lọc `Danh mục: Bún/Phở/Mì/Cháo`, giữ bộ lọc sau Detail); Home search không nhập liệu + bỏ filter + Favorites Grid ngang đồng đều (`uniformWidthDiffPx: 0`, vuốt 3 thẻ, sync FavoritesActivity); `SearchActivity` 3 trạng thái (ẩn filter ở mặc định & gợi ý, 8 danh mục GridView, gợi ý `pho` 6 kết quả, lịch sử dedupe/đưa lên đầu/xóa 1/clear all, phân trang danh mục 20 món, Back từ Results -> Default -> Caller); Community có bài thật + upload ảnh Photo Picker + ẩn Private + sync tim Home + Public->Private biến mất; Dark Mode 4 màn hình; xóa tài khoản QA A (`404` Auth) & cách ly lịch sử tìm kiếm hoàn toàn khỏi QA B, `fatalCrashes: false` |
| Hồi quy Cloud RLS / Storage / Edge `delete-account` | `node live_phase9_cloud_final.mjs` | **16/16 checks PASS** (`admin_session_verified`, `edge_no_verify_jwt_and_reauth_security`, `012_*` Storage isolation & referenced delete lock, `010_*` Public/Private & Admin removal PT409, `edge_delete_account_with_images_cleanup`, `011_012_stale_jwt_blocked_after_completed`, `edge_server_reconciliation_auth_deleted_with_storage`) |
| Hồi quy Admin Web Live (Playwright + Cloud) | `node live_admin_web_e2e.mjs` | **7/7 checks PASS (`LIVE_ADMIN_WEB_E2E_PASS`)**, 0 page errors, 0 overflow desktop/mobile |
| Hồi quy JS Unit Tests (Admin & Migration) | `node Yumie_Admin\tests\phase4.test.cjs`, `phase4-harness.test.cjs`, `phase5.test.cjs`, `phase5-auth.test.cjs`, `node --test Yumie_Admin\tests\migrate-legacy-user-images.test.mjs` | **59/59 PASS** (`phase4`: 25, `phase4-harness`: 4, `phase5`: 24, `phase5-auth`: 4, `migrate-legacy-user-images`: 2); `edge-delete-account.test.mjs` bỏ qua kết nối Postgres local (`127.0.0.1:55481`) vì không khởi chạy instance PG local (đã xác minh live trực tiếp trên Cloud ở mục trên) |

---

## 4. Thư mục ảnh chụp màn hình Light & Dark Mode

Lưu tại `Yumie/docs/live-acceptance/phase9_2_1/screens/`:
- [01_home_favorites_horizontal_light.png](./live-acceptance/phase9_2_1/screens/01_home_favorites_horizontal_light.png) — Home với tìm kiếm không nút lọc & `Món ăn yêu thích` Grid ngang đồng đều
- [02_search_default_history_grid_light.png](./live-acceptance/phase9_2_1/screens/02_search_default_history_grid_light.png) — `SearchActivity` mặc định (lịch sử theo tài khoản + 8 danh mục GridView, không có hàng bộ lọc)
- [03_search_suggestions_light.png](./live-acceptance/phase9_2_1/screens/03_search_suggestions_light.png) — `SearchActivity` gợi ý động từ DB khi gõ (`pho`)
- [04_search_results_filter_light.png](./live-acceptance/phase9_2_1/screens/04_search_results_filter_light.png) — `SearchActivity` kết quả tìm kiếm kèm hàng bộ lọc
- [05_explore_default_light.png](./live-acceptance/phase9_2_1/screens/05_explore_default_light.png) — `ExploreFragment` mặc định (`Tất cả món ăn`, không có News Feed)
- [06_explore_filtered_light.png](./live-acceptance/phase9_2_1/screens/06_explore_filtered_light.png) — `ExploreFragment` sau khi áp dụng bộ lọc (`Bộ lọc (1)`)
- [07_community_empty_light.png](./live-acceptance/phase9_2_1/screens/07_community_empty_light.png) — `CommunityFragment` trạng thái trống (`Chưa có bài đăng cộng đồng.` / `Thêm món`)
- [08_community_populated_light.png](./live-acceptance/phase9_2_1/screens/08_community_populated_light.png) — `CommunityFragment` bảng tin Public với ảnh upload Storage và bài từ tài khoản khác
- [09a_dark_home_favorites.png](./live-acceptance/phase9_2_1/screens/09a_dark_home_favorites.png) — Dark Mode: Home Favorites Grid ngang
- [09b_dark_explore.png](./live-acceptance/phase9_2_1/screens/09b_dark_explore.png) — Dark Mode: Explore
- [09c_dark_community.png](./live-acceptance/phase9_2_1/screens/09c_dark_community.png) — Dark Mode: Community
- [09d_dark_search_default.png](./live-acceptance/phase9_2_1/screens/09d_dark_search_default.png) — Dark Mode: SearchActivity mặc định

---

## 5. Đối chiếu bảo toàn Baseline Production (`piwsivlnxrmxltcdihch`)

Truy vấn `--read-only` sau khi hoàn tất toàn bộ test và cleanup QA:
- `auth.users`: **4** (`duongngocphu134@gmail.com` Admin, `duongngocphu124@gmail.com` Google cá nhân, `yumieqaa33a10a@guerrillamailblock.com`, `yumieqab30ea8e@guerrillamailblock.com`)
- `private.admin_users`: **1**
- `public.profiles`: **4**
- `public.recipes`: **100** Wiki (`source_type='wiki'`) / **0** User (`source_type='user'`)
- `public.ingredients`: **207**
- `public.favorites`: **1** (bản ghi có sẵn của `duongngocphu124@gmail.com` trước đợt kiểm thử 9.2.1 được giữ nguyên)
- `public.user_private_details`: **0**
- `storage.objects`: **0** (không sót tệp QA mồ côi)
- `private.account_deletion_jobs`: **16** dòng `completed` (giữ nguyên toàn bộ để bảo vệ khóa JWT cũ), **0** job chưa hoàn tất.

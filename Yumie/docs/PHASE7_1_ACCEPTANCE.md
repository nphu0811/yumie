# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.1

**Mục tiêu giai đoạn:** Kết nối ứng dụng Android (Java/XML) với Supabase PostgREST API bằng `Volley`, hiển thị danh sách công thức thật `published` trên Trang chủ (`HomeFragment`) và màn hình Chi tiết công thức (`RecipeDetailActivity`).

**Trạng thái:** Hoàn thành các hạng mục đọc dữ liệu & hiển thị Phase 7.1; đã biên dịch APK debug, vượt qua unit test JVM, vượt qua instrumentation test kết nối trực tiếp Supabase trên máy ảo và kiểm tra trực quan màn hình Home & Detail.

---

## 1. Danh sách các file đã tạo mới và chỉnh sửa

### 1.1. Cấu hình project & Manifest
- [build.gradle.kts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/build.gradle.kts): Bổ sung `androidx.recyclerview:recyclerview:1.3.2`, `com.android.volley:volley:1.2.1`, `com.squareup.picasso:picasso:2.8` và `testImplementation("org.json:json:20240303")` cho JVM unit test.
- [AndroidManifest.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/AndroidManifest.xml): Khai báo quyền `android.permission.INTERNET` và `android.permission.ACCESS_NETWORK_STATE`.

### 1.2. Lớp mạng (Network)
- [SupabaseConfig.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/SupabaseConfig.java): Lưu `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `REST_BASE_URL` và hàm `buildHeaders()` trả về `apikey`, `Authorization: Bearer ...`, `Accept: application/json`. Chỉ sử dụng khóa publishable công khai, không chứa secret/`service_role`.
- [VolleySingleton.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/VolleySingleton.java): Singleton quản lý `RequestQueue` dùng chung cho toàn ứng dụng.
- [PicassoHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/PicassoHelper.java): Singleton `Picasso` cấu hình `OkHttp3Downloader` kèm header `User-Agent: YumieAndroid/1.0 (https://yumie.app; Student Project)` (khắc phục lỗi HTTP 403 của Wikimedia Commons khi chặn User-Agent mặc định `okhttp/...`) và hàm dùng chung `loadRecipeImage(Context, String, ImageView)` hiển thị placeholder trung lập khi `image_url` là `null`/rỗng hoặc lỗi tải ảnh.

### 1.3. Model dữ liệu (POJO thuần)
- [Recipe.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/Recipe.java): Thuộc tính, constructor, getter/setter cho bảng `public.recipes`; UUID dùng `String`; các cột số nullable (`prepMinutes`, `cookMinutes`, `totalMinutes`, `servings`) dùng `Integer` để giữ nguyên `null`; `mealTypes` dùng `ArrayList<String>`; giữ nguyên toàn bộ trường attribution (`sourceType`, `sourceUrl`, `sourceAuthor`, `sourceLicense`, `sourceChanges`, `imageSourceUrl`, `imageAuthor`, `imageLicense`) cùng danh sách `ingredients` và `steps`.
- [Ingredient.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/Ingredient.java): Model cho bảng `public.ingredients` (`id`, `name`, `ingredientGroup`, `createdBy`).
- [RecipeIngredient.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/RecipeIngredient.java): Model cho bảng `public.recipe_ingredients` (`id`, `recipeId`, `ingredientId`, `quantityText`, `note`, `optional`, `position`, đối tượng `ingredient`).
- [RecipeStep.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/RecipeStep.java): Model cho bảng `public.recipe_steps` (`id`, `recipeId`, `stepNumber`, `title`, `instruction`).

### 1.4. DAO & Helper hiển thị
- [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java): Gọi Supabase PostgREST REST API bằng `JsonArrayRequest` (Volley), parse JSON thành Model (`parseRecipe`, `parseRecipeIngredients`, `parseRecipeSteps`), sắp xếp nguyên liệu theo `position` tăng dần và bước chế biến theo `step_number` tăng dần, bảo toàn giá trị `null`, chuyển `VolleyError` thành thông báo tiếng Việt.
- [RecipeDisplayHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/RecipeDisplayHelper.java): Định dạng nhãn hiển thị theo Schema V2 (`formatTotalTime`, `formatPrepCookDetail`, `formatServings`, `getDifficultyLabel`, `getDishTypeLabel`, `getPrimaryMealLabel`, `resolveLicenseUrl`).

### 1.5. Adapter & Layout Item
- [HomeRecommendedAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/HomeRecommendedAdapter.java) & [item_recipe_recommended.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_recipe_recommended.xml): Thẻ món ăn cuộn ngang trong mục **Gợi ý cho bạn**.
- [HomeQuickAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/HomeQuickAdapter.java) & [item_recipe_quick.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_recipe_quick.xml): Thẻ món ăn danh sách dọc trong mục **Món ngon dưới 30 phút**.
- [RecipeIngredientAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/RecipeIngredientAdapter.java) & [item_recipe_ingredient.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_recipe_ingredient.xml): Dòng nguyên liệu kèm định lượng và ghi chú `(tùy chọn)` nếu `is_optional = true`.
- [RecipeStepAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/RecipeStepAdapter.java) & [item_recipe_step.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_recipe_step.xml): Thẻ từng bước chế biến có số thứ tự, tiêu đề bước và hướng dẫn.

### 1.6. Màn hình & Tài nguyên giao diện
- [HomeFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/HomeFragment.java) & [fragment_home.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_home.xml): Bỏ toàn bộ thẻ món mẫu cứng trong XML, thay bằng `rvRecommendedRecipes` (ngang), `rvQuickRecipes` (dọc, lọc các món có `total_minutes != null && total_minutes <= 30`), nút `Xem tất cả`/`Thu gọn`, các trạng thái Loading / Empty / Error có nút `Tải lại`, mở `RecipeDetailActivity` qua `Intent` + `Bundle` (`EXTRA_RECIPE_ID = "recipe_id"`).
- [RecipeDetailActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecipeDetailActivity.java) & [activity_recipe_detail.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/activity_recipe_detail.xml): Bỏ dữ liệu mẫu cứng, tải chi tiết thật theo `recipe_id`, gắn `rvDetailIngredients`, `rvDetailSteps`, `tvDetailTipBody`, khối `cardSourceAttribution` (tác giả, giấy phép, nội dung chuyển thể, nguồn ảnh, nút mở trình duyệt ngoài `Intent.ACTION_VIEW`), kèm trạng thái Loading và Error (Quay lại / Thử lại).
- [bg_recipe_placeholder.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/drawable/bg_recipe_placeholder.xml), [ic_recipe_placeholder_icon.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/drawable/ic_recipe_placeholder_icon.xml), [strings.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/values/strings.xml): Placeholder trung lập màu kem ấm `#FFF3E8` với biểu tượng sách công thức cố định kích thước (`240dp` canvas, `64dp` icon căn giữa để không bị phóng đại khi `centerCrop`) và các chuỗi hiển thị Phase 7.1.

### 1.7. Kiểm thử tự động
- [RecipeParserAndFormatterTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/RecipeParserAndFormatterTest.java): Unit test JVM kiểm tra parse JSON, bảo toàn `NULL`, sắp xếp nguyên liệu/bước làm, định dạng thời gian/nhãn/link giấy phép.
- [RecipeDaoLiveTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/androidTest/java/com/example/yumie/RecipeDaoLiveTest.java): Instrumentation test chạy trên thiết bị/emulator gọi trực tiếp Supabase REST API thật.

---

## 2. Cấu hình Supabase & các REST endpoint đang sử dụng

- **Project URL:** `https://piwsivlnxrmxltcdihch.supabase.co`
- **REST Base URL:** `https://piwsivlnxrmxltcdihch.supabase.co/rest/v1`
- **Headers bắt buộc trong mọi request GET:**
  - `apikey`: `SUPABASE_PUBLISHABLE_KEY`
  - `Authorization`: `Bearer <SUPABASE_PUBLISHABLE_KEY>`
  - `Accept`: `application/json`

### Các endpoint đang gọi (chỉ đọc `GET`, lọc `status=eq.published`)
1. `RecipeDAO.getPublishedRecipes(callback)`:
   `GET /rest/v1/recipes?select=...&status=eq.published&order=created_at.desc,title.asc`
2. `RecipeDAO.getNewRecipes(limit, callback)`:
   `GET /rest/v1/recipes?select=...&status=eq.published&order=created_at.desc,title.asc&limit=<limit>`
3. `RecipeDAO.getRecipeById(recipeId, callback)`:
   `GET /rest/v1/recipes?select=*,recipe_ingredients(id,recipe_id,ingredient_id,quantity_text,note,is_optional,position,ingredients(id,name,ingredient_group)),recipe_steps(id,recipe_id,step_number,title,instruction)&id=eq.<uuid>&status=eq.published`
4. `RecipeDAO.getRecipeIngredients(recipeId, callback)`:
   `GET /rest/v1/recipe_ingredients?select=id,recipe_id,ingredient_id,quantity_text,note,is_optional,position,ingredients(id,name,ingredient_group)&recipe_id=eq.<uuid>&order=position.asc`
5. `RecipeDAO.getRecipeSteps(recipeId, callback)`:
   `GET /rest/v1/recipe_steps?select=id,recipe_id,step_number,title,instruction&recipe_id=eq.<uuid>&order=step_number.asc`

---

## 3. Luồng dữ liệu từ Supabase lên Home và Detail

1. `SplashActivity` → `MainActivity` → `HomeFragment.onViewCreated()` khởi tạo `RecipeDAO`, các Adapter (`HomeRecommendedAdapter`, `HomeQuickAdapter`) và gọi `recipeDAO.getPublishedRecipes(...)`.
2. `HomeFragment` hiển thị vùng Loading (`layoutHomeLoading`). Khi Volley nhận `JSONArray` từ Supabase, `RecipeDAO.parseRecipe()` chuyển từng bản ghi thành `Recipe`, giữ nguyên `null` ở các trường số tùy chọn (`prep_minutes`, `cook_minutes`, `total_minutes`, `servings`) và `image_url`.
3. Nếu thành công và danh sách có dữ liệu:
   - `bindHeroFeaturedRecipe()` chọn món đầu tiên có `image_url` hợp lệ để hiển thị ảnh nổi bật trên Hero banner qua `PicassoHelper`.
   - `updateRecommendedSection()` hiển thị tối đa 15 món ban đầu (mở rộng lên đủ 100 món khi bấm `Xem tất cả`) cùng dòng trạng thái `Mới cập nhật từ Supabase • Đang hiển thị X/100 công thức`.
   - `updateQuickSection()` lọc các món có `totalMinutes != null && totalMinutes <= 30`, sắp xếp tăng dần theo `totalMinutes`. Các món có `totalMinutes == null` (như *Bún ốc*) không bị ép thành `0` và không lọt vào danh sách dưới 30 phút.
   - `RecipeDisplayHelper.formatTotalTime()` hiển thị `"Chưa rõ thời gian"` nếu `null`, `"Khoảng X phút"` nếu `time_is_estimate = true`, `"X phút"` nếu chính xác.
4. Khi mạng lỗi hoặc không có kết nối: `HomeFragment` không trả dữ liệu giả, ẩn nội dung danh sách và hiện `layoutHomeError` kèm nút `Tải lại`.
5. Khi người dùng chạm vào một thẻ món bất kỳ ở mục Gợi ý hoặc Món nhanh: `HomeFragment.openRecipeDetail(recipe)` truyền `recipe.getId()` qua `Intent` (`RecipeDetailActivity.EXTRA_RECIPE_ID = "recipe_id"`).
6. `RecipeDetailActivity` gọi `recipeDAO.getRecipeById(recipeId, ...)`:
   - Hiển thị ảnh thật qua `PicassoHelper` (hoặc placeholder trung lập nếu `image_url` null/lỗi).
   - Điền tiêu đề, mô tả, tag loại món & bữa ăn, thời gian chuẩn bị/nấu, độ khó, khẩu phần.
   - Gắn `RecyclerView` nguyên liệu theo `position` tăng dần và `RecyclerView` bước nấu theo `step_number` tăng dần.
   - Hiển thị thẻ Mẹo nấu ăn (ẩn nếu `tips` null/rỗng) và thẻ Nguồn công thức & bản quyền kèm nút mở URL nguồn / giấy phép bằng trình duyệt ngoài.

---

## 4. Kết quả kiểm thử đã thực hiện (sau bản sửa cuối)

| Hạng mục kiểm tra | Môi trường / Lệnh | Kết quả thực tế |
|---|---|---|
| Biên dịch APK Debug | `.\gradlew.bat :app:assembleDebug` (Android Studio JBR / JDK 21) | `BUILD SUCCESSFUL` (đã tạo `app-debug.apk`) |
| JVM Unit Tests | `.\gradlew.bat :app:testDebugUnitTest` | **5/5 PASS**, 0 failed, 0 skipped (`ExampleUnitTest`: 1; `RecipeParserAndFormatterTest`: 4) |
| Instrumentation Tests (Supabase thật) | `.\gradlew.bat :app:connectedDebugAndroidTest` trên `Medium_Phone(AVD) - 17` (Android SDK 37) | **4/4 PASS**, 0 failed, 0 skipped (`ExampleInstrumentedTest`: 1; `RecipeDaoLiveTest`: 3 — xác nhận 100 công thức `published`, `Bún ốc` `totalMinutes == null`, `Bún bung` `imageUrl == null`, `Phở bò` `totalMinutes == 445` với nguyên liệu & bước nấu có thứ tự, ID không tồn tại trả lỗi sạch không tạo dữ liệu giả) |
| Kiểm thử giao diện trực quan trên Emulator | Cài `app-debug.apk` lên `Medium_Phone`, điều hướng `SplashActivity` → `MainActivity` (`HomeFragment`) → cuộn danh sách → chạm `Trứng ốp la` → `RecipeDetailActivity` | Hiển thị ảnh thật từ Wikimedia Commons (`Bánh bột lọc`, `Trứng ốp la`, `Rau muống xào tỏi`), món chưa có ảnh (`Ba chỉ kho nấm đông cô`, `Cá hồi xào cải thìa`) dùng đúng placeholder trung lập cân đối, Chi tiết món hiển thị đủ 8 nguyên liệu, 3 bước, mẹo nấu và khối bản quyền/nguồn |

*(Lưu ý: khi chạy Gradle từ terminal nếu môi trường hệ thống trỏ `JAVA_HOME` tới JRE không có `jlink.exe`, cần chạy với Android Studio JBR hoặc JDK có đầy đủ `bin/jlink.exe`; Gradle trong Android Studio đã tự trỏ qua `gradle.properties`: `org.gradle.java.home=C:/Program Files/Android/Android Studio/jbr`.)*

---

## 5. Các phần ngoài phạm vi Phase 7.1 (để giai đoạn sau)

- Đăng ký / Đăng nhập / Phiên người dùng Supabase Auth (`SplashActivity`, `RegisterActivity`, `ProfileFragment`).
- Lưu và đồng bộ món yêu thích (`FavoritesFragment`, nút tim trên thẻ món và màn hình chi tiết).
- Tìm kiếm, lọc nâng cao ở `ExploreFragment` và logic gợi ý theo nguyên liệu/thời gian ở `WhatToCookBottomSheet` + `RecommendationResultsActivity`.
- Thêm/Sửa công thức (`AddEditRecipeActivity`) và upload ảnh lên Supabase Storage.
- Lưu cache offline / `SharedPreferences`.

---

## 6. Checklist kiểm tra thủ công cho người dùng

1. Mở thư mục `Yumie` trong Android Studio, Sync Gradle và chạy module `app` trên máy ảo hoặc điện thoại thật có Internet.
2. Ở màn hình chào (`SplashActivity`), bấm nút điều hướng vào `MainActivity`.
3. Kiểm tra Trang chủ (`Trang chủ` tab):
   - Dòng trạng thái hiển thị số lượng công thức tải từ Supabase (`15/100 công thức`).
   - Nhấn `Xem tất cả` để mở rộng lên toàn bộ `100/100 công thức`, nhấn `Thu gọn` để thu lại.
   - Cuộn xuống mục `Món ngon dưới 30 phút` xác nhận các món đều có thời gian `<= 30 phút`, các món thiếu ảnh hiện khung placeholder trung lập chứ không hiện nhầm ảnh món khác.
4. Chạm vào một món bất kỳ (ví dụ *Trứng ốp la* hoặc *Phở bò*):
   - Kiểm tra tên món, ảnh, thời gian, độ khó, khẩu phần, danh sách nguyên liệu theo đúng thứ tự, các bước chế biến đánh số 1, 2, 3...
   - Cuộn xuống cuối kiểm tra thẻ **Nguồn công thức & bản quyền** và bấm thử nút **Xem công thức gốc** / **Xem giấy phép** để xác nhận mở được bằng trình duyệt.
5. (Tùy chọn) Tắt Wi-Fi/Dữ liệu di động trên máy ảo rồi mở lại app hoặc mở chi tiết một món mới để xác nhận màn hình báo lỗi thân thiện kèm nút **Tải lại** (không tự bịa công thức giả).

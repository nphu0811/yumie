# YUMIE — PHASE 8.4: HOÀN THIỆN GIAO DIỆN & TRẢI NGHIỆM (UI/UX REFINEMENT)

**Ngày cập nhật:** 08/12/2026  
**Phạm vi:** Cải tiến luồng sử dụng thực tế trên Android Java/XML, `ListView`, `GridView`, `BaseAdapter`, `TextWatcher`, `AlertDialog`, `RadioButton`, `Switch`, `SwipeRefreshLayout`, Dark Mode đồng bộ, và giữ nguyên bảng màu/font chữ/nhận diện Yumie.

---

## 1. Bố cục Trang chủ (`HomeFragment`)

1. Thứ tự hiển thị trên [fragment_home.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_home.xml):
   - Header và avatar hồ sơ (chạm mở `ProfileFragment`).
   - Thanh tìm kiếm (chuyển sang `ExploreFragment`).
   - **Danh mục món ăn** (đưa lên trên Hero Banner): 7 nhóm cụ thể với vector icon cục bộ đồng nhất — **Thức ăn nhanh** (`ic_cat_fast_food`), **Ăn vặt** (`ic_cat_snack`), **Bún/Phở/Mì/Cháo** (`ic_cat_noodles`), **Cơm** (`ic_cat_rice`), **Món chay** (`ic_cat_vegan`), **Món dinh dưỡng** (`ic_cat_nutritious`), **Tráng miệng** (`ic_cat_dessert`).
   - Banner **"Không biết nấu gì? Để Yumie chọn giúp!"**.
   - **Món ăn yêu thích** (thay hoàn toàn section *Gợi ý cho bạn*, hiển thị tối đa 3 món từ `FavoriteDAO.loadMyFavoritesPreview(..., 3)`; bấm *Xem tất cả* mở `FavoritesActivity`).
   - **Món ngon dưới 30 phút** (`limit = 3`, loại trừ `total_minutes IS NULL` và `>= 30`; *Xem tất cả* mở Explore với bộ lọc `under_30`).
   - **Món thịt** (`limit = 3`; *Xem tất cả* mở Explore lọc theo nhóm nguyên liệu thịt/gà).
   - **Món canh** (`limit = 3`; *Xem tất cả* mở Explore `isSoupOnly`).
   - **Cộng đồng mới chia sẻ** (`limit = 3` từ `get_public_community_feed` — hiển thị khi có bài Public; *Xem tất cả* mở News Feed Explore).
2. Toàn bộ các danh sách section trên Home sử dụng `ListView` + [HomeSectionListAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/HomeSectionListAdapter.java) (`BaseAdapter`), giới hạn tải ở cấp truy vấn (`limit=3`).
3. Phân loại `100` công thức Wiki hiện có được chuẩn bị trong [009_recipe_categories_and_wiki_classification.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/009_recipe_categories_and_wiki_classification.sql), bảo toàn `meal_types`, `dish_type`, `is_soup` phục vụ `RecommendationEngine`, không đánh đồng *Thức ăn nhanh* với `< 30 phút` và không đưa tuyên bố y khoa/dinh dưỡng.

---

## 2. Bottom Navigation & `FavoritesActivity`

- Thay mục **Yêu thích** trên [menu_bottom_nav.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/menu/menu_bottom_nav.xml) thành **Thêm món** (`ic_add`) — khi chạm mở trực tiếp [AddEditRecipeActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AddEditRecipeActivity.java) rồi quay lại tab đang đứng, không tạo màn hình trung gian rỗng.
- Màn hình Yêu thích chuyển thành [FavoritesActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/FavoritesActivity.java) dùng `ListView` + [FavoritesBaseAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/FavoritesBaseAdapter.java).

---

## 3. Khám phá (`ExploreFragment`) & Bộ lọc (`FilterActivity`)

- Xóa nút Làm mới thủ công, dãy chip từ khóa phổ biến cũ, dãy chip danh mục ngang trùng lặp, bộ lọc `Có ảnh` và dòng đếm `100/100`.
- Tổ chức **3 trạng thái tách bạch** trong [ExploreFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ExploreFragment.java) với `SwipeRefreshLayout`:
  1. **Trạng thái 1 (`NEWS_FEED`):** Feed cộng đồng Public phân trang theo cursor (`published_at`, `id`, mỗi trang `10` bài), chỉ hiển thị tác giả dạng `display_name` + `avatar_url`.
  2. **Trạng thái 2 (`SUGGESTIONS`):** Khi gõ tìm kiếm, debounce `>= 350ms` truy vấn gợi ý thật từ CSDL tiếng Việt có/không dấu (`search_recipe_suggestions` + fallback client), không gợi ý giả.
  3. **Trạng thái 3 (`SEARCH_RESULTS`):** Khi nhấn Enter / chọn gợi ý / bật bộ lọc, gọi `search_public_recipes` (`offset`, `10` món/trang) với `ListView` + `BaseAdapter`, footer loading/retry giữ nguyên danh sách & vị trí cuộn, chống trùng UUID (`RecipeDAO.appendUniqueById`). Phím Back quay về News Feed trước khi thoát màn hình.
- Bổ sung [FilterActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/FilterActivity.java) kết nối nút **Bộ lọc** bên trái dãy chip lọc nhanh và đồng bộ điều kiện `AND` đa nhóm (Danh mục, Thời gian, Độ khó, Chi phí, Nhóm nguyên liệu, Chỉ món canh).

---

## 4. Trang Cá nhân (`ProfileFragment`), Giao diện Tối, Công thức của tôi & Tài khoản

- **Header [fragment_profile.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_profile.xml):** giữ avatar, tên, email, nút cờ Việt Nam bên phải (`ic_flag_vn`) mở `AlertDialog` `RadioButton` chọn ngôn ngữ **Tiếng Việt**, cùng thẻ thống kê **Số công thức** và **Số món yêu thích**.
- **Đúng 4 mục chức năng:**
  1. **Công thức của tôi** → [MyRecipesActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/MyRecipesActivity.java) (`GridView` 2 cột + `BaseAdapter`, badge `Riêng tư` / `Công khai` / `Nháp` / `Đã gỡ`).
  2. **Món ăn yêu thích** → [FavoritesActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/FavoritesActivity.java).
  3. **Thông tin tài khoản** → [AccountInfoActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AccountInfoActivity.java): Email cố định read-only; sửa Tên / Số điện thoại / Ngày sinh (`user_private_details` owner-only) với `TextWatcher` so sánh baseline gốc bật nút **Cập nhật** + `AlertDialog` `Có`/`Không`; nút **Đăng xuất** và **Xóa tài khoản** (`delete-account` Edge Function).
  4. **Giao diện** → `Switch` đổi Light / Dark Theme ([ThemeHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/ThemeHelper.java)) lưu bền vững bằng `SharedPreferences` và áp dụng ngay khi khởi động trong [YumieApplication.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/YumieApplication.java).
- Footer hiển thị cố định: `Yumie - Phiên bản 1.0.0`.

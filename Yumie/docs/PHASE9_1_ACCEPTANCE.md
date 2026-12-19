# YUMIE — PHASE 9.1: CÔNG THỨC CÁ NHÂN PUBLIC/PRIVATE, NEWS FEED CỘNG ĐỒNG & BẢO MẬT TÀI KHOẢN

**Ngày cập nhật:** 08/12/2026  
**Phạm vi:** Gỡ bỏ cơ chế duyệt trước (*Chờ duyệt*), hỗ trợ công thức **Riêng tư (`private` mặc định)** / **Công khai (`public`)** / **Nháp (`draft`)**, trang **Công thức của tôi** (`GridView` 2 cột), **News Feed Khám phá**, bảo mật ảnh riêng tư `user-recipe-images` (`PicassoHelper` xác thực Bearer + xóa cache khi thu hồi quyền/đổi tài khoản), và **Thông tin tài khoản + Xóa tài khoản** (`user_private_details`, `update_my_account_info`, Edge Function `delete-account`).

---

## 1. Luồng nghiệp vụ đã triển khai

1. **Tạo & Chỉnh sửa công thức ([AddEditRecipeActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AddEditRecipeActivity.java)):**
   - Chọn **1 trong 8 danh mục** (`mon_chinh`, `thuc_an_nhanh`, `an_vat`, `bun_pho_mi_chao`, `com`, `mon_chay`, `mon_dinh_duong`, `trang_mieng`).
   - Chọn quyền hiển thị qua `RadioGroup`: mặc định **Riêng tư (`private`)** hoặc **Công khai (`public`)**; nút **Lưu công thức** ghi `status = 'published'` (không còn `pending`), **Lưu nháp** luôn ép `visibility = 'private'`.
   - Công thức từng bị Admin gỡ (`status = 'removed'`) được mở ở chế độ chỉ đọc kèm lý do `moderation_note`, chặn sửa/tự đăng lại Công khai.
   - Đổi `Public → Private` hoặc thay ảnh tự động xóa cache ảnh riêng tư (`PicassoHelper.clearPrivateImageCache` / `invalidateImage`) và dọn ảnh cũ sau khi commit (`StorageHelper`).
2. **Chi tiết công thức ([RecipeDetailActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecipeDetailActivity.java)):**
   - Với công thức cộng đồng Công khai (`source_type = 'user'`), hiển thị chỉ tên hiển thị + ảnh đại diện + ngày chia sẻ (`get_public_recipe_author`), tuyệt đối không lộ `email`, `phone`, `birth_date`.
   - Chủ sở hữu có khối thao tác: **Sửa** (ẩn nếu `removed`), **Chuyển Công khai / Chuyển về Riêng tư** (`userSetRecipeVisibility` qua RPC `PT409`, xóa cache khi `Public → Private`), và **Xóa** (`deleteMyRecipe` + dọn Storage).
3. **Công thức của tôi ([MyRecipesActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/MyRecipesActivity.java)):**
   - Hiển thị bằng `GridView` 2 cột + [MyRecipesGridAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/MyRecipesGridAdapter.java) (`BaseAdapter`), nhãn trạng thái `Riêng tư` / `Công khai` / `Nháp` / `Đã gỡ`, thao tác Xem / Sửa / Xóa trực tiếp và tải lại trong `onResume()`.
4. **News Feed & Tìm kiếm tiếng Việt ([ExploreFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ExploreFragment.java), [RecipeDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/RecipeDAO.java)):**
   - Cursor pagination (`published_at`, `id`, mỗi trang `10`) cho bài cộng đồng Public (`get_public_community_feed`).
   - Gợi ý & tìm kiếm tiếng Việt có/không dấu qua `search_recipe_suggestions` và `search_public_recipes` (có fallback tiếng Việt không dấu trước khi chạy migration `009`–`010`).
5. **Ảnh riêng tư `user-recipe-images` ([StorageHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/StorageHelper.java), [PicassoHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/network/PicassoHelper.java)):**
   - Upload ảnh mới của user vào bucket riêng tư `user-recipe-images` (`/authenticated/...`); client tải bằng `Authorization Bearer <JWT>` + `apikey` + `Cache-Control: no-store`.
   - Tự động xóa bộ nhớ đệm ảnh riêng tư khi Logout, Delete Account, đổi phiên đăng nhập hoặc chuyển `Public → Private`.
6. **Thông tin tài khoản & Xóa tài khoản ([AccountInfoActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/AccountInfoActivity.java), [AccountInputValidator.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/AccountInputValidator.java), [AuthDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/AuthDAO.java)):**
   - Email cố định chỉ đọc; `TextWatcher` so sánh baseline gốc bật/tắt nút **Cập nhật thông tin** + hộp thoại `Có`/`Không`; lưu Tên (`profiles`) + SĐT/Ngày sinh (`user_private_details` owner-only) qua `update_my_account_info`.
   - **Đăng xuất** và **Xóa tài khoản** (`delete-account` Edge Function xác thực bằng JWT caller, dọn Storage + DB + `auth.users`).

---

## 2. Trạng thái kiểm thử Phase 9.1 (Trung thực giữa cục bộ & Cloud)

- **PostgreSQL `18.4` (`009`–`012` + Rollback):** **PASS (`exit 0`)** — đã kiểm tra RLS Private/Public/Removed, `user_save_recipe` + `PT409`, `user_set_recipe_visibility`, `update_my_account_info`, `user_private_details` owner-only, `get_public_community_feed`, `search_public_recipes` (`NULL` thời gian không khớp `< 30`), `storage.objects` bucket `user-recipe-images`.
- **Android Emulator & Build cuối:** **PASS** cho giao diện form thêm món, `MyRecipesActivity` 2 cột, `AccountInfoActivity` (`TextWatcher` baseline & read-only email), `ExploreFragment` gợi ý tiếng Việt không dấu & `FilterActivity`, `FavoritesActivity`, `HomeFragment`, Dark Mode & `AndroidJUnitRunner` (`17/17`) + `58/58` JVM unit tests.
- **Các luồng live trên Supabase Cloud phụ thuộc `009`–`012` & Edge Function (`Public/Private` live save, `get_public_community_feed` thật, tải/xem ảnh từ bucket `user-recipe-images` trên Cloud, `update_my_account_info` SĐT/ngày sinh live, `delete-account` Edge Function live):** **BLOCKED** vì migrations `009`–`012` và Edge Function chưa được chạy lên Supabase Cloud cho tới khi người dùng duyệt ([PENDING_MIGRATIONS.md](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/docs/PENDING_MIGRATIONS.md)).

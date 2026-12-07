# YUMIE ANDROID — BÁO CÁO NGHIỆM THU GIAI ĐOẠN 7.4

**Mục tiêu giai đoạn:** Triển khai chức năng Yêu thích (`public.favorites`) kết nối Supabase thật theo RLS, đồng bộ tức thì trạng thái trái tim giữa `HomeFragment`, `ExploreFragment`, `FavoritesFragment`, `RecipeDetailActivity` và màn hình kết quả gợi ý, chống nhấn đúp và cô lập bộ nhớ đệm khi đăng xuất hoặc đổi tài khoản.

---

## 1. Các thành phần đã triển khai

- [Favorite.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/models/Favorite.java): Model ánh xạ dòng `public.favorites` (`userId`, `recipeId`, `createdAt`, `recipe`).
- [FavoriteSessionCache.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/FavoriteSessionCache.java): Bộ nhớ đệm nhẹ theo `session_generation` hiện tại (tự động xóa khi đổi thế hệ phiên hoặc `clear()`), cung cấp `tryLockToggle` / `isInFlight` chống nhấn đúp liên tiếp.
- [FavoriteDAO.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/dao/FavoriteDAO.java):
  - `loadMyFavoriteIds(...)`: tải toàn bộ `recipe_id` phân trang bằng `buildUserHeaders(accessToken)`.
  - `loadMyFavorites(...)`: truy vấn kèm đối tượng `recipe:recipes(...)`, xử lý an toàn khi món đã lưu bị ẩn hoặc chưa xuất bản (`recipe = null` → tách thành `unavailableCount` hiển thị cảnh báo gọn, không sập ứng dụng).
  - `setFavorite(...)`: `POST /favorites?on_conflict=user_id,recipe_id` (`Prefer: resolution=merge-duplicates,return=minimal`) và `DELETE /favorites?user_id=eq...&recipe_id=eq...` dùng `StringRequest` tránh lỗi `ParseError` với HTTP 201/204 rỗng body, tự refresh token 1 lần nếu gặp HTTP `401`/`403`.
- [FavoriteToggleHelper.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/utils/FavoriteToggleHelper.java): Cập nhật lạc quan (optimistic UI) và hoàn tác khi mạng lỗi.
- **Đồng bộ giao diện đa màn hình:**
  - [HomeRecommendedAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/HomeRecommendedAdapter.java), [HomeQuickAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/HomeQuickAdapter.java), [ExploreRecipeAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/ExploreRecipeAdapter.java), [FavoritesAdapter.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/adapters/FavoritesAdapter.java).
  - [HomeFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/HomeFragment.java), [ExploreFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/ExploreFragment.java), [FavoritesFragment.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/fragments/FavoritesFragment.java), [RecipeDetailActivity.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/java/com/example/yumie/activities/RecipeDetailActivity.java).
  - Bổ sung `btnItemRecFavorite`/`ivItemRecFavorite`, `btnItemQuickFavorite`/`ivItemQuickFavorite`, `ivDetailFavorite`, [item_favorite_recipe.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/item_favorite_recipe.xml) và bỏ toàn bộ thẻ mẫu tĩnh trong [fragment_favorites.xml](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/main/res/layout/fragment_favorites.xml).

---

## 2. Kiểm thử đã chạy

- [FavoriteSyncTest.java](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie/app/src/test/java/com/example/yumie/FavoriteSyncTest.java): **3/3** JVM unit tests đạt (`favoriteSessionCache_isolatesSessionsByGeneration`, `favoriteSessionCache_doubleTapLockPreventsDuplicateMutation`, `parseFavoritesArray_handlesUnavailableOrUnpublishedRecipesSafely`).
- Thao tác ghi thật lên `public.favorites` trên Supabase thật: **Chưa chạy tự động** trong instrumentation do môi trường `mailer_autoconfirm = false` chưa có sẵn tài khoản thường xác minh cố định (được kiểm tra qua kịch bản thủ công trong `MANUAL_TEST_CHECKLIST.md`).

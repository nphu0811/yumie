# YUMIE ANDROID — KIẾN TRÚC TỔNG THỂ HỆ THỐNG (GIAI ĐOẠN 7.1–7.6)

## 1. Tổng quan công nghệ

- **Frontend Android:** Java & XML thuần (`findViewById()`), Volley (`VolleySingleton`), Picasso (`PicassoHelper`), `JSONObject` / `JSONArray`, `ArrayList`, `RecyclerView.Adapter`, `SharedPreferences` + `AndroidKeyStore`.
- **Backend & Database:** Supabase PostgreSQL (Schema V2 gồm 7 bảng + RLS), Supabase Auth REST API, Supabase PostgREST RPC (`001`, `002`, `005`), Supabase Storage (`003`, `006`).
- **Admin Web:** `Yumie_Admin` (HTML/CSS/JS thuần, quản trị công thức, nguyên liệu, duyệt bài, người dùng, upload ảnh).
- **Không sử dụng:** Kotlin, Jetpack Compose, Retrofit, Room/SQLite, Hilt/Dagger, MVVM, Python Backend hay AI/LLM/RAG.

---

## 2. Cấu trúc thư mục Android (`Yumie/app/src/main/java/com/example/yumie/`)

| Gói (Package) | Thành phần chính | Vai trò |
| --- | --- | --- |
| `models/` | `Recipe`, `Ingredient`, `RecipeIngredient`, `RecipeStep`, `User`, `Favorite`, `RecommendationFilter`, `RecommendationResult` | POJO ánh xạ 1-1 với bảng Supabase Schema V2 và tiêu chí gợi ý |
| `network/` | `SupabaseConfig`, `VolleySingleton`, `PicassoHelper`, `StorageHelper` | URL/headers Supabase (`anon` và `user access_token`), hàng đợi Volley hỗ trợ hủy theo tag, tải ảnh `users/<uid>/...` |
| `dao/` | `RecipeDAO`, `AuthDAO`, `ProfileDAO`, `FavoriteDAO`, `IngredientDAO` | Gọi HTTP/HTTPS REST & RPC tới Supabase bằng Volley, làm mới `refresh_token` an toàn theo `session_generation` |
| `utils/` | `SessionHelper`, `FavoriteSessionCache`, `FavoriteToggleHelper`, `RecipeDisplayHelper`, `RecipeFilterHelper`, `RecipeFormValidator`, `RecommendationEngine` | Quản lý phiên mã hóa AES-GCM, đồng bộ trái tim giữa các màn, chuẩn hóa/lọc tiếng Việt, kiểm tra form, thuật toán gợi ý |
| `adapters/` | `HomeRecommendedAdapter`, `HomeQuickAdapter`, `ExploreRecipeAdapter`, `FavoritesAdapter`, `MyRecipesAdapter`, `RecipeIngredientAdapter`, `RecipeStepAdapter`, `RecommendationResultsAdapter` | Hiển thị danh sách thẻ và chi tiết với `RecyclerView` |
| `activities/` | `SplashActivity`, `RegisterActivity`, `MainActivity`, `RecipeDetailActivity`, `AddEditRecipeActivity`, `RecommendationResultsActivity` | Điều hướng Auth + Guard phiên, chi tiết món, biểu mẫu thêm/sửa, kết quả gợi ý |
| `fragments/` | `HomeFragment`, `ExploreFragment`, `FavoritesFragment`, `ProfileFragment`, `WhatToCookBottomSheet` | 4 tab chính và bottom sheet khảo sát "Hôm nay nấu gì?" |

---

## 3. Luồng dữ liệu chính (End-to-End)

1. **Auth & Session:** `SplashActivity` / `RegisterActivity` → `AuthDAO` (`/auth/v1/signup`, `/token`, `/logout`) → `SessionHelper` (`AES-256-GCM` qua `AndroidKeyStore`, phân biệt `session_generation`) → `MainActivity` bảo vệ phiên.
2. **Duyệt & Tìm kiếm (7.1, 7.3):** `HomeFragment` & `ExploreFragment` → `RecipeDAO.getPublishedRecipes(...)` phân trang (`limit=200&offset=...`) → `RecipeFilterHelper` chuẩn hóa không dấu & lọc AND → `RecipeDetailActivity`.
3. **Yêu thích đồng bộ (7.4):** Thao tác tim trên `Home` / `Explore` / `Favorites` / `RecipeDetail` / `RecommendationResults` → `FavoriteToggleHelper` + `FavoriteDAO` (`public.favorites`) ↔ `FavoriteSessionCache` cô lập theo `session_generation`.
4. **Công thức cá nhân (7.5):** `ProfileFragment` → `RecipeDAO.getMyRecipes(...)` → `AddEditRecipeActivity` + `IngredientDAO` + `StorageHelper` (`006`) → `RecipeDAO.saveUserRecipe(...)` gọi RPC `user_save_recipe` (`005`) lưu `draft`/`pending` nguyên tử.
5. **Gợi ý món ăn (7.6):** `WhatToCookBottomSheet` → `RecommendationFilter` → `RecommendationResultsActivity` → `RecipeDAO.getPublishedRecipesForRecommendation(...)` → `RecommendationEngine` chấm điểm & giải thích minh bạch.

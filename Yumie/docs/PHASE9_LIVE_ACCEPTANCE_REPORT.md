# YUMIE — BÁO CÁO NGHIỆM THU LIVE PHASE 8.4 + 9.1 + 9.2

**Dự án Supabase Cloud:** `piwsivlnxrmxltcdihch`  
**Ngày hoàn tất:** 2026-12-08  
**Trạng thái chung:** **PASS — ĐẦY ĐỦ BẰNG CHỨNG LIVE CLOUD, EMULATOR VÀ ADMIN WEB**

---

## 1. Kiểm tra Schema, ACL & Triển khai Hotfix 011

Trước và sau khi áp dụng [hotfix_011_storage_write_guard_grants.sql](../../Yumie_Admin/sql/hotfix_011_storage_write_guard_grants.sql), kiểm tra live bằng `supabase db query --remote=piwsivlnxrmxltcdihch` ghi nhận:

- **Vấn đề phát hiện trước hotfix:** `storage.objects` do role `supabase_storage_admin` sở hữu; `private.acquire_user_write_guard()` và `private.is_account_deletion_active_now(uuid)` mới chỉ cấp `EXECUTE` cho `anon`/`authenticated`/`postgres`, dẫn đến lỗi Storage API `403 AccessDenied: permission denied for function acquire_user_write_guard`.
- **Quyền sau hotfix (Tối thiểu cần thiết):**
  - `private_schema_acl`: `{postgres=UC/postgres,authenticated=U/postgres,anon=U/postgres,service_role=U/postgres,supabase_storage_admin=U/postgres}`
  - `private.acquire_user_write_guard` (`secdef=false`): `{postgres=X/postgres,authenticated=X/postgres,anon=X/postgres,service_role=X/postgres,supabase_storage_admin=X/postgres}`
  - `private.is_account_deletion_active_now` (`secdef=true`): `{postgres=X/postgres,authenticated=X/postgres,anon=X/postgres,service_role=X/postgres,supabase_storage_admin=X/postgres}`
  - `private.admin_users` & `private.account_deletion_jobs`: giữ nguyên `{postgres=arwdDxtm/postgres}` và `rls=true`. Không mở thêm quyền đọc bảng `private.*` và không nới lỏng RLS.
- **Guard SQL `010`:** Cập nhật [010_public_private_community_recipes.sql](../../Yumie_Admin/sql/010_public_private_community_recipes.sql) kiểm tra `to_regprocedure('private.is_account_deletion_active_now(uuid)') is null` trước khi tạo hàm stub `acquire_user_write_guard()` để tránh làm mất hiệu lực khóa ghi khi chạy lại `010` trên DB đã cài `011`.

---

## 2. Kiểm thử Live Storage & Public/Private (`live_phase9_cloud_final.mjs` — 16/16 PASS)

Tất cả kiểm thử sau sử dụng các tài khoản QA disposable `@yumie-qa.local` riêng biệt:

| Nhóm kiểm thử | Kết quả live quan sát được | Trạng thái |
|---|---|---|
| Upload `user-recipe-images/users/<uid>/<uuid>.png` | Chủ sở hữu upload hợp lệ trả `200`. Upload từ `anon`, thiếu prefix `users/`, vào bucket cũ `recipe-images`, hoặc sang thư mục của tài khoản khác đều bị chặn `400`. | **PASS** |
| Đọc ảnh chưa gắn công thức & công thức Private | `owner` đọc được (`200`); `anon`, tài khoản peer và **Admin** đều bị chặn (`400`) cả ở `recipes` (`0` dòng) lẫn URL Storage `/object/authenticated/user-recipe-images/...`. | **PASS** |
| Chặn xóa ảnh đang tham chiếu (`23503` / RLS) | Batch delete `DELETE /object/user-recipe-images` trả `200 []` (`0` đối tượng bị xóa); single-object delete trả `400`; `service_role` bypass RLS chạm trigger `yumie_guard_user_recipe_image_delete` (`23503`) trả `400 "The related resource does not exist"`. Ảnh vẫn đọc được `200`. Xóa trực tiếp `recipe_ingredients` trên công thức published trả `200 []` (`1` dòng còn nguyên). | **PASS** |
| Chuyển Private -> Public | Sau `user_set_recipe_visibility('public')`, peer đọc được công thức, thấy bài trên `get_public_community_feed`, xem được tên tác giả qua `get_public_recipe_author`, và tải ảnh thành công (`200`). `anon` tải trực tiếp URL private Storage vẫn bị chặn (`400`). Favorite cô lập theo từng user. | **PASS** |
| Chuyển Public -> Private | Kiểm tra stale `updated_at` trên bài published trả `409` (`PT409`). Sau khi chủ bài chuyển về `private`: peer đọc `recipes` ra `0` dòng, biến mất khỏi Community Feed, và request kiểm chứng origin (`?cb=...` của peer và URL trực tiếp của Admin) bị chặn ngay lập tức (`400`, `cf-cache-status: BYPASS`). Chủ bài vẫn đọc `200`. | **PASS** |
| **Ghi nhận thực tế về Smart CDN** | Supabase Storage bật `x-smart-cdn: true` (`Vary: Authorization, apikey`): nếu cùng một peer JWT gọi lại đúng URL chưa bust cache chỉ vài mili-giây sau khi đã tải `200` lúc bài còn Public, Cloudflare edge POP tại `HKG` có thể trả `200` (`cf-cache-status: HIT`) cho tới khi hết TTL ngắn hạn dù Postgres RLS origin đã thu hồi quyền ngay (`400 BYPASS` với mọi user mới/URL cache-bust). | **DOCUMENTED** |
| Thay ảnh & dọn ảnh cũ | Upload `img2` -> cập nhật công thức sang `img2`: xóa `img2` đang tham chiếu bị chặn (`200 []` / `400`); xóa `img1` cũ không còn tham chiếu thành công (`200`, `1` item bị xóa) và tải lại `img1` trả `400`. `img2` vẫn đọc được `200` và tiếp tục bị chặn xóa. | **PASS** |
| Cô lập `user_private_details` & Admin gỡ bài | `update_my_account_info` chỉ chủ sở hữu đọc được (`1` dòng; peer `0`, Admin `0`). `admin_remove_public_recipe` chuyển bài sang `removed`/`private`, ẩn khỏi peer và feed (`400 BYPASS` ảnh mới), xuất hiện trong `admin_list_removed_community_recipes`, và chặn chủ sở hữu tự mở lại Công khai (`403`). | **PASS** |
| Xóa tài khoản có ảnh (`delete-account`) | Tài khoản QA sở hữu 2 ảnh (1 ảnh từ bài đã bị gỡ, 1 ảnh từ bài Private draft) gọi `delete-account` với `reauth.method='password'`: trả `200`, `removed_private_images = 2`; `auth.admin.getUserById` trả `404`, đăng nhập lại `400`; Postgres xác nhận `recipes = 0`, `profiles = 0`, `user_private_details = 0`, `storage.objects = 0`, `job_status = 'completed'`; tài khoản QA khác còn nguyên (`200`). | **PASS** |
| Chặn JWT cũ sau `completed` | Dùng access token cũ của tài khoản đã xóa để gọi `POST /storage/v1/object/user-recipe-images/...` bị chặn `400 ("Tài khoản đang trong quá trình xóa vĩnh viễn; mọi thao tác ghi đã bị khóa.")`; ghi `recipes` hoặc `user_save_recipe` bị chặn `403`. | **PASS** |
| Server Reconciliation (`auth_deleted`) | Tạo user QA mới kèm ảnh + bài, mô phỏng sự cố tại stage `auth_deleted` với `status = 'failed'`. Gọi `{ action: "reconcile" }` bằng `sb_secret_...` trả `200` (`reconciledCount: 1`, `failedCount: 0`), dọn sạch cả ảnh còn sót (`storageLeft: 0`) và khép `completed`. | **PASS** |

---

## 3. Xác minh bảo mật Edge Function `delete-account` (`--no-verify-jwt`)

Hàm [handler.ts](../../supabase/functions/delete-account/handler.ts) được deploy với `--no-verify-jwt` để tương thích với JWT ký bất đối xứng ES256 của project Supabase mới, đồng thời tự xác thực đầy đủ trong mã nguồn (`callerClient.auth.getUser()` và `isEqualSecret()` SHA-256 constant-time). Kiểm thử trực tiếp trên Cloud (`piwsivlnxrmxltcdihch`) xác nhận:

- Thiếu header `Authorization`: **401 (`UNAUTHORIZED`)**
- Gửi `anon` key làm Bearer token: **401 (`SESSION_INVALID`)**
- JWT giả mạo chữ ký (đảo byte đầu chữ ký ES256): **401 (`SESSION_INVALID`)**
- JWT hết hạn (`exp` trong quá khứ): **401 (`SESSION_INVALID`)**
- JWT đã thu hồi bằng `/auth/v1/logout`: **401 (`SESSION_INVALID`)**
- Gửi `reauth.method = 'password'` sai mật khẩu (kể cả vừa đăng nhập xong): **403 (`REAUTH_FAILED`)**
- Gửi `reauth.method = 'google'` với `id_token` giả: **403 (`REAUTH_FAILED`)**
- Gọi `{ action: "reconcile" }` khi không auth / dùng `anon` / dùng `sb_publishable_...` / dùng JWT user thường / sai header `x-yumie-reconcile-secret`: tất cả trả **403 (`RECONCILE_FORBIDDEN`)**.
- **Lưu ý vận hành Gateway đối soát:** Trên `piwsivlnxrmxltcdihch`, `SUPABASE_SERVICE_ROLE_KEY` trong runtime Edge Function là secret key dạng `sb_secret_...`. Khi gọi `curl` hoặc script tới endpoint `reconcile`, cần truyền cùng `sb_secret_...` ở cả hai header `apikey` và `Authorization: Bearer ...` (không trộn `apikey: sb_publishable_...` với `Authorization: Bearer sb_secret_...`, tránh Gateway trả `401 Conflicting API keys`).

---

## 4. Kiểm thử Android Emulator, Admin Web & Cleanup Baseline

- **Android App:** Đã khắc phục lỗi `NetworkOnMainThreadException` tại [PicassoHelper.java](../app/src/main/java/com/example/yumie/network/PicassoHelper.java) và lỗi cắt chữ nút `Chuyển Công khai` / `Chuyển về Riêng tư` tại [activity_recipe_detail.xml](../app/src/main/res/layout/activity_recipe_detail.xml). Đã build, chạy lại `60/60` JVM unit tests (`0` errors), lint (`0` errors), `17/17` instrumentation tests và `live_emulator_ui_e2e.mjs` (bao gồm chọn ảnh từ Photo Picker -> upload thật -> xem ảnh bằng `PicassoHelper` -> chuyển Công khai -> Dark Mode -> cập nhật thông tin -> xóa tài khoản & dọn sạch ảnh, `0` fatal crash trên `logcat`).
- **Admin Web:** `59/59` JS unit tests + `phase5-browser.cjs` offline PASS + `live_admin_web_e2e.mjs` (`7/7` nhóm) PASS trên Supabase Cloud.
- **Bảo toàn Baseline & Lưu vết Deletion Jobs:** Sau toàn bộ đợt kiểm thử, truy vấn `--read-only` xác nhận còn đúng **4** `auth.users` gốc, **1** `private.admin_users`, **4** `profiles`, **100** Wiki `recipes` (`user = 0`), **207** `ingredients`, **1210** `recipe_ingredients`, **351** `recipe_steps`, **0** `favorites`, **0** `user_private_details`, và **0** `storage.objects`. Bảng `private.account_deletion_jobs` giữ nguyên **13 bản ghi** `status='completed', stage='completed'` phát sinh hợp lệ từ các tài khoản QA đã xóa (`0` incomplete, `0` giao thoa với 4 tài khoản baseline) để duy trì khóa chống tái sử dụng JWT cũ và lưu vết kiểm thử kỹ thuật.

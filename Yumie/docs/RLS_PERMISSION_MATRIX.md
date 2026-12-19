# YUMIE — MA TRẬN PHÂN QUYỀN & RLS (PHASE 8.4 + 9.1 + 9.2)

Tài liệu đối chiếu các chính sách bảo mật ở mức hàng (RLS), trigger toàn vẹn, RPC và Supabase Storage được quy định trong `009`–`012`, đối chiếu kiểm thử trên **PostgreSQL 18.4** (`phase9-postgres-regression.sql` & `phase9-postgres-concurrency.cjs`).

---

## 1. Bảng `public.recipes`, `recipe_ingredients`, `recipe_steps`

| Đối tượng / Nhóm dữ liệu | `anon` (chưa đăng nhập) | Owner (User A) | User khác (User B) | Admin (`private.is_admin()`) |
| --- | --- | --- | --- | --- |
| **Wiki `published` (`public`)** | SELECT | SELECT | SELECT | SELECT / INSERT / UPDATE / DELETE (chỉ `wiki`) |
| **Wiki `draft`** | Chặn (0 dòng) | Chặn | Chặn | SELECT / INSERT / UPDATE / DELETE (`wiki` qua `admin_save_recipe`) |
| **User `published + public`** | SELECT | SELECT / UPDATE (qua `user_save_recipe` / `user_set_recipe_visibility`) / DELETE; **CHẶN sửa/xóa trực tiếp `recipe_ingredients`/`recipe_steps` (RLS + `DEFERRABLE 22023`)** | SELECT (đọc công thức + tác giả giới hạn) | SELECT (chỉ xem ở Cộng đồng) + Gỡ vi phạm qua `admin_remove_public_recipe` (`PT409`); **CHẶN sửa/xóa trực tiếp (`42501`)** |
| **User `published + private`** | Chặn | SELECT / UPDATE / DELETE (khi chuyển sang `draft` hoặc qua `user_save_recipe`); **CHẶN để `0` nguyên liệu/bước** | **Chặn (0 dòng / `42501`)** | **Chặn tuyệt đối (`0` dòng / `42501`)** |
| **User `draft` / `rejected`** | Chặn | SELECT / INSERT / UPDATE / DELETE (kể cả ghi trực tiếp nguyên liệu/bước khi ở `draft`/`rejected`) | **Chặn** | **Chặn tuyệt đối** |
| **User `removed` (đã bị gỡ)** | Chặn | SELECT (xem lý do `moderation_note`) + DELETE; **CHẶN UPDATE/tự chuyển `public` qua cả RPC và `UPDATE` trực tiếp (`42501` / RLS)** | **Chặn** | Chỉ thấy bản tóm tắt lịch sử gỡ qua `admin_list_removed_community_recipes` (không gồm bài Private) |
| **Tài khoản đang trong quy trình xóa (`011`)** | Chặn | **KHÓA TOÀN BỘ ghi DB (`yumie_00_block_*_during_deletion` -> `42501`) & Storage (`yumie_deletion_storage_*_guard`) trên mọi thiết bị/phiên** | Không ảnh hưởng User B | `service_role` thực thi sạch dữ liệu DB qua `service_collect_and_detach_account_data` |

---

## 2. Hồ sơ, Thông tin riêng & Yêu thích (`profiles`, `user_private_details`, `favorites`)

| Bảng / RPC | `anon` | Owner (User A) | User khác (User B) | Admin | Service Role (Edge Function) |
| --- | --- | --- | --- | --- | --- |
| `public.profiles` | Chặn RLS | SELECT / UPDATE `display_name`, `avatar_url` của mình | **Chặn** đọc trực tiếp; chỉ đọc `display_name + avatar_url` của bài Community Public qua `get_public_recipe_author` / `get_public_community_feed` | SELECT danh sách người dùng (`display_name`, `avatar_url`, `created_at` — không đọc email/SĐT/ngày sinh trên Cộng đồng) | Full (xóa khi xóa tài khoản) |
| `public.user_private_details` (`phone`, `birth_date`) | Chặn | SELECT / INSERT / UPDATE / DELETE dòng `user_id = auth.uid()` | **Chặn (`42501` / 0 dòng)** | **Chặn tuyệt đối** | Full (qua Cascade / Edge Function) |
| `public.update_my_account_info(...)` | Chặn | Cập nhật `display_name`, `phone`, `birth_date` (không sửa Auth `email`) | Chỉ sửa dòng của chính caller (`auth.uid()`) | Chỉ sửa dòng của chính caller | — |
| `public.favorites` | Chặn | SELECT / INSERT (`ignore-duplicates`) / DELETE của chính mình; bài Private/Removed người khác bị ẩn qua RLS | Chặn đọc/sửa/xóa của A | Chặn giả mạo của user khác | Xóa sạch khi user xóa tài khoản |

---

## 3. Supabase Storage (`storage.objects` & Buckets)

| Bucket | Mục đích & Giới hạn | Upload / Insert | Read (`SELECT`) | Update / Upsert | Delete |
| --- | --- | --- | --- | --- | --- |
| `recipe-images` (`public = true`) | Ảnh công thức Wiki (`system/...`) và tương thích đọc ảnh cũ | **Chỉ Admin** vào `system/`; user thường bị chặn tạo file mới trong `012` | Công khai cho ảnh Wiki trong `recipe-images` | Chặn ghi đè | Admin với ảnh `system/`; bảo vệ `BEFORE DELETE 23503` nếu còn tham chiếu |
| `user-recipe-images` (`public = false`, `5MB`, `jpg/png/webp`) | Ảnh món ăn cá nhân của người dùng (`users/<auth.uid()>/<uuid>.ext`) | Authenticated chỉ được insert đúng thư mục `users/<auth.uid()>/...` (`x-upsert=false`), khóa hoàn toàn khi tài khoản đang xóa (`011`) | **CHẶN `anon` hoàn toàn (`yumie_private_user_images_read_anon_guard`). Chỉ `authenticated` Owner (`users/<uid>/...`) HOẶC `authenticated` khác khi công thức đang `published + public`**; nếu đổi về `private`/`removed`/`draft`, user khác & Admin mất quyền ngay | **Chặn hoàn toàn** (`no UPDATE policy` với user thường) | Chỉ Owner xóa file của chính mình (khi không xóa tài khoản); `BEFORE DELETE` trigger ném `23503` nếu vẫn có dòng `recipes.image_url` tham chiếu; `service_role` gỡ tham chiếu DB trước khi dọn khi xóa tài khoản |

---

## 4. Cô lập thực thi Xóa tài khoản (`private.account_deletion_jobs`)

- Toàn bộ các hàm `public.service_begin_account_deletion(...)`, `public.service_collect_and_detach_account_data(...)`, `public.service_verify_deletable_image_paths(...)`, `public.service_set_deletion_job_status(...)`, `public.service_list_incomplete_deletion_jobs(...)`, `public.service_begin_reconcile_deletion_job(...)` và `public.service_reconcile_deleted_auth_jobs(...)` đều bị `REVOKE ALL FROM public, anon, authenticated` (chỉ cấp quyền cho `service_role`).
- Edge Function `delete-account` đọc danh tính duy nhất từ `callerClient.auth.getUser()` qua JWT `Authorization Bearer`, **tuyệt đối không tin `user_id` gửi từ body**. Chế độ `{ action: "reconcile" }` chỉ chấp nhận `SUPABASE_SERVICE_ROLE_KEY` hoặc header `x-yumie-reconcile-secret` (so khớp hằng số thời gian) và trả `403 RECONCILE_FORBIDDEN` đối với mọi `anon` / `authenticated` JWT kể cả Admin Web.
- Yêu cầu xác thực lại trước khi khóa & xóa vĩnh viễn (`password` qua `signInWithPassword`, hoặc `google` `id_token` + `nonce` kèm kiểm tra freshness & khớp tài khoản trước khi gọi `signInWithIdToken`); hỗ trợ thử lại an toàn trong cửa sổ `reauth_verified_until` khi lỗi mạng/Storage/Auth giữa chừng, và tự động reconciliation phía server đối với các job ở stage `db_cleaned` / `storage_cleaned` / `auth_deleted` mà không cần người dùng đăng nhập lại.
- Ngay khi `service_begin_account_deletion` bắt đầu giữ khóa `pg_advisory_xact_lock(uid)` (chống request trùng đồng thời và trả `409 DELETION_IN_PROGRESS`), trigger statement/row `yumie_00_*_during_deletion`, `private.acquire_user_write_guard()` và `yumie_deletion_storage_*_guard` tuần tự hóa mọi transaction ghi/upload chồng lấn trên cả 7 bảng DB lẫn `storage.objects` và từ chối `42501` ngay khi deletion commit. `private.is_account_deletion_active()` và `private.is_account_deletion_active_now()` giữ khóa cả khi `status = 'completed'` nhằm vô hiệu hóa mọi ghi/upload bằng JWT access token cũ chưa hết hạn sau khi tài khoản đã bị xóa.
- Ảnh trước khi xóa phải vượt qua cả regex strict namespace ở Edge Function (`users/<uid>/<uuid>.ext`, loại `system/`, `..`, placeholder `.emptyFolderPlaceholder`) và cổng kiểm tra `service_verify_deletable_image_paths` trong DB (không xóa nhầm ảnh Wiki hoặc ảnh của user khác), sau đó kiểm tra lại danh sách Storage thực tế và kiểm tra kết quả `service_set_deletion_job_status('completed')` trước khi trả về `200 deleted: true`.

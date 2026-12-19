# YUMIE — DANH SÁCH SQL MIGRATIONS, EDGE FUNCTION & TRẠNG THÁI TRIỂN KHAI

> [!NOTE]
> Toàn bộ SQL migrations (`001` → `013`), `hotfix_011`, Edge Function `delete-account` (v3, `ACTIVE`, `--no-verify-jwt`) và bộ **66 ảnh WebP Wiki** (`recipe-images/system/`) **ĐÃ ĐƯỢC TRIỂN KHAI VÀ NGHIỆM THU TRÊN SUPABASE CLOUD** (`piwsivlnxrmxltcdihch`).
> Ghi chú rollback: giữ nguyên toàn bộ `completed` rows trong `private.account_deletion_jobs` để bảo toàn cơ chế chặn JWT cũ.

---

## 1. Đã triển khai trên Supabase Cloud (`001` → `013`)

1. Schema V2 gốc (`recipes`, `ingredients`, `recipe_ingredients`, `recipe_steps`, `favorites`, `profiles`, `private.admin_users`).
2. [001_admin_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/001_admin_save_recipe_rpc.sql) — RPC `public.admin_save_recipe(...)` lưu trọn gói công thức cho Admin.
3. [002_admin_review_recipe.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/002_admin_review_recipe.sql) — RPC `public.admin_review_recipe(...)` bản Phase 5 (nâng cấp bởi `007`, và đã gỡ bỏ ở `010`).
4. [003_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/003_recipe_images_storage.sql) — Bucket công khai `recipe-images` (`system/`).
5. [004_import_wiki_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/004_import_wiki_recipes.sql) — Import `100` công thức Wiki & `207` nguyên liệu gốc (**chỉ chạy một lần khi khởi tạo; không chạy lại**).
6. [005_user_save_recipe_rpc.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/005_user_save_recipe_rpc.sql) — RPC `public.user_save_recipe(...)` bản đầu.
7. [006_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/006_user_recipe_images_storage.sql) — Policy upload `users/<uid>/...` và trigger `BEFORE DELETE 23503`.
8. [007_fix_rpc_conflict_sqlstate.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/007_fix_rpc_conflict_sqlstate.sql) — Chuẩn hóa `SQLSTATE PT409` cho xung đột lạc quan.
9. [008_social_login_profiles_and_identity_guard.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/008_social_login_profiles_and_identity_guard.sql) — Trigger OAuth `public.profiles` và `private.extract_oauth_avatar_url(jsonb)` chỉ nhận `https://`.
10. [009_recipe_categories_and_wiki_classification.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/009_recipe_categories_and_wiki_classification.sql) — Phân loại `category` cho `100` món Wiki (`68` 7 nhóm + `32` `mon_chinh`).
11. [010_public_private_community_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/010_public_private_community_recipes.sql) — `visibility`, `published_at`, `removed`, RPC tìm kiếm/feed/gỡ vi phạm.
12. [011_account_private_details_and_deletion.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/011_account_private_details_and_deletion.sql) + [hotfix_011_storage_write_guard_grants.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/hotfix_011_storage_write_guard_grants.sql) — Hồ sơ riêng tư, khóa xóa tài khoản & chặn JWT cũ sau `completed`.
13. [012_private_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/012_private_user_recipe_images_storage.sql) — Bucket riêng tư `user-recipe-images` (`public = false`).
14. [013_user_avatars_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/013_user_avatars_storage.sql) — Bucket riêng tư `user-avatars`, `avatar_customized`, `update_my_avatar()`, dọn avatar khi xóa & reconciliation.
15. Edge Function [delete-account](file:///c:/Users/admin/AndroidStudioProjects/Yumie/supabase/functions/delete-account/index.ts) v3 (`ACTIVE`, `--no-verify-jwt`) và bộ **66 ảnh WebP Wiki** (`apply-wiki-image-migration-924.mjs`).

---

## 2. Chi tiết kỹ thuật & Công cụ đối soát / Rollback (đã kiểm chứng PG18 & Cloud)

| Thứ tự | Thành phần / Đường dẫn | Phạm vi & thay đổi chính | Trạng thái PG18 cục bộ | Trạng thái Supabase Cloud |
| --- | --- | --- | --- | --- |
| **1** | [009_recipe_categories_and_wiki_classification.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/009_recipe_categories_and_wiki_classification.sql) | Thêm `public.recipes.category` với CHECK (`thuc_an_nhanh`, `an_vat`, `bun_pho_mi_chao`, `com`, `mon_chay`, `mon_dinh_duong`, `trang_mieng`, `mon_chinh`). Phân loại rõ từng món trong `100` món Wiki (`68` thuộc 7 nhóm chuyên biệt + `32` `mon_chinh`), giữ nguyên `meal_types`, `dish_type`, `is_soup`. | **PASS** | **DEPLOYED** |
| **2** | [010_public_private_community_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/010_public_private_community_recipes.sql) | Thêm `visibility` (`private` mặc định \| `public`), `published_at`, `moderation_note`, `removed_at`, `removed_by`; mở rộng `status` (`removed`). Chuyển dữ liệu **chỉ cho schema cũ** (`visibility IS NULL` hoặc `source_type='user' AND status='pending'`), giữ nguyên UUID/trạng thái khi tái chạy. Khóa sửa/xóa trực tiếp `recipe_ingredients`/`recipe_steps` khi bài không ở `draft`/`rejected` kèm `DEFERRABLE INITIALLY DEFERRED 22023`; chặn Admin & User B đọc Private/Removed; bổ sung các RPC feed/tìm kiếm/gỡ vi phạm (`PT409`). | **PASS** (kể cả tái chạy sau khi đã có Public/Private/Removed) | **DEPLOYED** |
| **3** | [011_account_private_details_and_deletion.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/011_account_private_details_and_deletion.sql) + [hotfix_011_storage_write_guard_grants.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/hotfix_011_storage_write_guard_grants.sql) | Tạo `public.user_private_details` (`phone`, `birth_date`, owner-only RLS); `update_my_account_info`; `private.account_deletion_jobs` (gồm stage `auth_deleted`) với lease lock chống trùng, `reauth_verified_until`, khóa đồng bộ transaction chồng lấn (`acquire_user_write_guard` + trigger statement/row `yumie_00_*_during_deletion` trên DB & `storage.objects`), khóa `status = 'completed'` để JWT cũ hết lực ghi/upload, và các RPC `service_*` `service_role`-only. | **PASS** (concurrency + chồng lấn TX + JWT cũ sau `completed`) | **DEPLOYED** |
| **4** | [012_private_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/012_private_user_recipe_images_storage.sql) | Tạo bucket riêng tư `user-recipe-images` (`public = false`, `5MB`, `jpg/png/webp`); kiểm tra URL theo exact scheme `https://` + host dự án; chặn `anon` và chỉ cho Owner hoặc `published + public`; chặn user upload mới vào `recipe-images`; giữ `BEFORE DELETE 23503`. | **PASS** | **DEPLOYED** |
| **5** | [013_user_avatars_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/013_user_avatars_storage.sql) | Tạo bucket riêng tư `user-avatars` (`public = false`, `2MB`, `jpg/png/webp`), `avatar_customized`, bảo vệ avatar Google Login chưa tùy chỉnh, `public.update_my_avatar()`, `BEFORE DELETE 23503`, mở rộng deletion + reconciliation cho `user-avatars`. | **PASS** | **DEPLOYED** |
| **6** | [delete-account/index.ts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/supabase/functions/delete-account/index.ts) + [handler.ts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/supabase/functions/delete-account/handler.ts) | Supabase Edge Function v3 xác thực caller qua `auth.getUser()`, bắt buộc re-auth (`password` / `google`), lease chống trùng, dọn DB + Storage (`user-recipe-images`, `recipe-images`, `user-avatars`) + Auth, hỗ trợ `{ action: "reconcile" }` server-only. | **PASS** (`edge-delete-account.test.mjs` `6/6`) | **DEPLOYED (v3, `ACTIVE`)** |
| **Inventory & Reconciliation Helpers** | [phase9_legacy_images_inventory_readonly.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/phase9_legacy_images_inventory_readonly.sql), [migrate-legacy-user-images.mjs](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/scripts/migrate-legacy-user-images.mjs), [phase9_reconcile_deletion_jobs_admin.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/phase9_reconcile_deletion_jobs_admin.sql), [apply-wiki-image-migration-924.mjs](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/scripts/apply-wiki-image-migration-924.mjs) | Kiểm kê, di chuyển ảnh, công cụ reconciliation cho Admin và script migrate 66 ảnh WebP Wiki. | **PASS** | **APPLIED** (66 WebP) |
| **Rollback Scripts** | [rollback_009_to_012.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/rollback/rollback_009_to_012.sql), `rollback_013_user_avatars.sql`, [rollback_924_wiki_images.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/rollback/rollback_924_wiki_images.sql) | Script khôi phục theo từng tầng đã kiểm thử cục bộ (fail-closed khi bucket mới còn object). | **PASS** | Sẵn sàng đối chiếu |

---

## 3. Bộ SQL 009–012 cuối cùng & Thứ tự chạy thủ công trên Supabase Cloud

> [!NOTE]
> Cả 4 tệp `009`–`012` đã được kiểm tra không chứa lệnh meta `psql` (`\ir`, `\set`...), mỗi tệp bọc giao dịch `begin; ... commit;` hoàn chỉnh để dán và chạy trực tiếp trong **Supabase Dashboard → SQL Editor**.

1. **Sao lưu (Backup) trước khi thay đổi Cloud:** thực hiện `pg_dump` / snapshot database trên Supabase Dashboard trước khi chạy bất kỳ migration hay rollback nào.
2. **Kiểm kê ảnh cũ chỉ đọc trước `012`:** Mở **Supabase Dashboard → SQL Editor** và chạy [phase9_legacy_images_inventory_readonly.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/phase9_legacy_images_inventory_readonly.sql) (truy vấn thuần `SELECT`).
   - Ghi nhận hiện trạng từ client cục bộ (không có `service_role` nên chưa xem được bài `draft`/`rejected` của toàn bộ user khác): truy vấn chỉ đọc bằng `anon`, `TEST_USER_A` và `TEST_USER_B` đều trả về **`0` công thức `source_type='user'`** và **`0` object trong `recipe-images/users/`** (cả `100` công thức Wiki đều dùng URL ngoài hoặc `null`: `59` Wikimedia URL, `41` rỗng).
   - Nếu SQL Editor cho ra **`legacy_storage_object_count > 0`**, chạy trước `node Yumie_Admin/scripts/migrate-legacy-user-images.mjs --dry-run`, rà soát kế hoạch, sau đó mới chạy `--execute --confirm --manifest <file>` (hỗ trợ `--rollback`) với `SUPABASE_URL` và `SUPABASE_SERVICE_ROLE_KEY` trong biến môi trường cục bộ.
3. **Chạy bộ SQL 009–012 cuối cùng trên SQL Editor theo đúng thứ tự:**
   1. [009_recipe_categories_and_wiki_classification.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/009_recipe_categories_and_wiki_classification.sql)
   2. [010_public_private_community_recipes.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/010_public_private_community_recipes.sql)
   3. [011_account_private_details_and_deletion.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/011_account_private_details_and_deletion.sql)
   4. [012_private_user_recipe_images_storage.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/012_private_user_recipe_images_storage.sql)
4. **Triển khai Edge Function `delete-account`:** giữ nguyên cả [index.ts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/supabase/functions/delete-account/index.ts) và [handler.ts](file:///c:/Users/admin/AndroidStudioProjects/Yumie/supabase/functions/delete-account/handler.ts) trong thư mục `supabase/functions/delete-account/` rồi triển khai bằng Supabase CLI (`supabase functions deploy delete-account`). Có thể cấu hình thêm secret `DELETE_ACCOUNT_RECONCILE_SECRET` trên Supabase Vault/Secrets nếu muốn tách riêng secret cho cron reconciliation.
5. **Nghiệm thu live sau deploy:** sau khi `009`–`012` và `delete-account` đã có mặt trên Supabase Cloud, chạy lại các kịch bản live hiện đang ở trạng thái **BLOCKED** (re-auth Google/Password xóa tài khoản thật, Public/Private News Feed thật, upload & RLS `user-recipe-images`).

---

## 4. Hướng dẫn quản trị thực hiện Reconciliation khi có job xóa tài khoản tồn đọng

> Áp dụng khi có sự cố giữa chừng (đặc biệt trường hợp `auth.admin.deleteUser` đã xóa Auth user nhưng RPC `service_set_deletion_job_status('completed')` chưa kịp ghi nhận). **Tuyệt đối không yêu cầu người dùng đăng nhập lại** vào tài khoản đã xóa.

1. **Bước 1 — Kiểm tra job tồn đọng (SQL Editor):** mở và chạy truy vấn mục (1) trong [phase9_reconcile_deletion_jobs_admin.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/phase9_reconcile_deletion_jobs_admin.sql):
   - Quan sát các cột `status`, `stage` (`db_cleaned`, `storage_cleaned`, `auth_deleted`), `last_error`, `auth_user_still_exists`, `pending_image_count`.
2. **Bước 2A — Đối soát qua Edge Function phía Server (khuyến nghị, xử lý được cả `db_cleaned`, `storage_cleaned` và `auth_deleted`):**
   - Gọi từ máy chủ quản trị / CLI nội bộ (KHÔNG gọi từ Android hay Admin Web client bằng user JWT):
     ```bash
     curl -X POST "https://piwsivlnxrmxltcdihch.supabase.co/functions/v1/delete-account" \
       -H "Authorization: Bearer $SUPABASE_SERVICE_ROLE_KEY" \
       -H "Content-Type: application/json" \
       -d '{"action":"reconcile","limit":25,"min_age_seconds":0}'
     ```
     *(Hoặc dùng header `-H "x-yumie-reconcile-secret: $DELETE_ACCOUNT_RECONCILE_SECRET"` nếu đã cấu hình secret riêng cho cron.)*
   - Kết quả thành công trả `200` dạng `{"reconciled":true,"inspected_count":...,"reconciled_count":...,"reconciled_user_ids":[...],"failed_count":0}`.
3. **Bước 2B — Đối soát thuần SQL (nếu Auth user đã xóa — `auth_user_still_exists = false` và stage là `storage_cleaned` hoặc `auth_deleted`):**
   - Chạy trực tiếp trong **Supabase Dashboard → SQL Editor** (hoặc lên lịch `pg_cron` định kỳ):
     ```sql
     select public.service_reconcile_deleted_auth_jobs(50);
     ```
   - Hàm chỉ chốt `status = 'completed', stage = 'completed'` sau khi xác nhận lại `auth.users`, dữ liệu DB (`recipes`, `favorites`, `profiles`, `user_private_details`) và `storage.objects` (`users/<uid>/%`) thực sự bằng `0`.
4. **Bước 3 — Xác minh lại:** chạy lại truy vấn mục (1) trong [phase9_reconcile_deletion_jobs_admin.sql](file:///c:/Users/admin/AndroidStudioProjects/Yumie/Yumie_Admin/sql/phase9_reconcile_deletion_jobs_admin.sql) để đảm bảo hàng đợi job tồn đọng đã sạch. Nếu còn job ở stage `locking` (lỗi xảy ra trước khi xóa DB/Auth), tài khoản Auth của user vẫn còn nguyên và access token tiếp tục bị chặn ghi cho tới khi hoàn tất hoặc xử lý thủ công theo chính sách hỗ trợ.

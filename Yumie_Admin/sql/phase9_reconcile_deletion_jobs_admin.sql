-- ============================================================================
-- YUMIE PHASE 9 — ADMIN / OPERATOR RECONCILIATION HELPER (SUPABASE SQL EDITOR)
-- ============================================================================
-- Mục đích:
--   Khi có job xóa tài khoản bị gián đoạn ở giai đoạn sau db_cleaned / storage_cleaned /
--   auth_deleted (ví dụ Auth user đã bị xóa nhưng RPC service_set_deletion_job_status('completed')
--   chưa kịp cập nhật), KHÔNG yêu cầu người dùng đăng nhập lại.
--   Quản trị viên hệ thống sử dụng script này trong SQL Editor (quyền postgres / service_role)
--   hoặc gọi Edge Function nội bộ POST /functions/v1/delete-account với {"action":"reconcile"}
--   kèm Authorization: Bearer <SUPABASE_SERVICE_ROLE_KEY> hoặc header x-yumie-reconcile-secret.
-- ============================================================================

-- 1) [CHỈ ĐỌC] Kiểm tra danh sách job xóa tài khoản chưa completed
select j.user_id,
       j.status,
       j.stage,
       j.attempt_count,
       j.last_error,
       j.lease_expires_at,
       j.locked_at,
       j.updated_at,
       exists (select 1 from auth.users u where u.id = j.user_id) as auth_user_still_exists,
       jsonb_array_length(coalesce(j.pending_image_paths, '[]'::jsonb)) as pending_image_count
from private.account_deletion_jobs j
where j.status <> 'completed'
order by j.updated_at asc;

-- 2) [SQL-ONLY RECONCILE] Đối soát & hoàn tất các job ở stage 'storage_cleaned' hoặc 'auth_deleted'
--    khi auth.users đã bị xóa và DB + Storage của user đều đã sạch:
--    (Bỏ chú thích dòng dưới để chạy trực tiếp trong SQL Editor)
-- select public.service_reconcile_deleted_auth_jobs(50);

-- 3) Lưu ý nếu mục (1) có job ở stage 'db_cleaned' hoặc vẫn còn auth_user_still_exists = true:
--    Hãy chạy reconciliation qua Edge Function để Storage API & Auth Admin dọn nốt tệp Storage / Auth user:
--      curl -X POST "https://piwsivlnxrmxltcdihch.supabase.co/functions/v1/delete-account" \
--        -H "Authorization: Bearer $SUPABASE_SERVICE_ROLE_KEY" \
--        -H "Content-Type: application/json" \
--        -d '{"action":"reconcile","limit":25,"min_age_seconds":0}'

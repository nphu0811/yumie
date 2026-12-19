-- ============================================================================
-- YUMIE — HOTFIX QUYỀN TRIGGER STORAGE & SERVICE ROLE CHO MIGRATION 011
-- ============================================================================
-- Nguyên nhân phát hiện khi kiểm thử live trên Supabase Cloud:
--   Supabase Storage API thực thi INSERT/UPDATE/DELETE trên `storage.objects` dưới role
--   `supabase_storage_admin` (với `request.jwt.claim.role` = authenticated hoặc service_role).
--   Trigger `yumie_00_stmt_lock_storage_during_deletion` (SECURITY INVOKER) gọi
--   `private.acquire_user_write_guard()` và `private.is_account_deletion_active_now(uuid)`
--   trước đó mới cấp EXECUTE cho `authenticated, anon` -> dẫn tới lỗi
--   `403 AccessDenied: permission denied for function acquire_user_write_guard`.
-- Tác động:
--   CHỈ bổ sung quyền tối thiểu (GRANT USAGE ON SCHEMA private & GRANT EXECUTE cho 2 hàm
--   acquire_user_write_guard, is_account_deletion_active_now) đối với đúng 2 role
--   `supabase_storage_admin` (chủ sở hữu/thực thi trên storage.objects) và `service_role`.
--   Không cấp quyền đọc/ghi bảng private, không thay đổi RLS, không bỏ qua khóa xóa tài khoản.
-- ============================================================================

begin;

do $$
declare
    v_role text;
begin
    foreach v_role in array array['service_role', 'supabase_storage_admin']
    loop
        if exists (select 1 from pg_roles where rolname = v_role) then
            execute format('grant usage on schema private to %I', v_role);
            execute format('grant execute on function private.acquire_user_write_guard() to %I', v_role);
            execute format('grant execute on function private.is_account_deletion_active_now(uuid) to %I', v_role);
        end if;
    end loop;
end;
$$;

commit;

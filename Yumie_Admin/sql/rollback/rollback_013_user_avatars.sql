-- ============================================================================
-- YUMIE — ROLLBACK MIGRATION 013 (USER AVATARS STORAGE & PROFILE GUARD)
-- ============================================================================
-- Lưu ý giới hạn:
-- - Không tự xóa object đã lưu trong bucket user-avatars hay reset avatar tùy chỉnh
--   nếu chưa dọn Storage; chỉ gỡ trigger/RPC/policies mới và khôi phục bản 011/012/008.
-- - Chỉ sử dụng kèm backup database & Storage snapshot trước khi chạy 013.
-- ============================================================================

begin;

drop policy if exists yumie_user_avatars_select on storage.objects;
drop policy if exists yumie_user_avatars_insert on storage.objects;
drop policy if exists yumie_user_avatars_delete on storage.objects;
drop policy if exists yumie_user_avatars_read_anon_guard on storage.objects;
drop policy if exists yumie_user_avatars_select_guard on storage.objects;
drop policy if exists yumie_user_avatars_write_anon_guard on storage.objects;
drop policy if exists yumie_user_avatars_update_anon_guard on storage.objects;
drop policy if exists yumie_user_avatars_delete_anon_guard on storage.objects;
drop policy if exists yumie_user_avatars_insert_guard on storage.objects;
drop policy if exists yumie_user_avatars_update_guard on storage.objects;
drop policy if exists yumie_user_avatars_delete_guard on storage.objects;

drop trigger if exists yumie_guard_profile_avatar_write on public.profiles;
drop function if exists public.update_my_avatar(text);
drop function if exists private.guard_profile_avatar_write();
drop function if exists private.user_avatar_unused(text);
drop function if exists private.verify_and_lock_user_avatar(text);
drop function if exists private.can_read_user_avatar(text);
drop function if exists private.is_valid_user_avatar_path(text);
drop function if exists private.extract_user_avatar_path(text);

-- Khôi phục trigger OAuth 008
create or replace function private.sync_profile_from_oauth_metadata()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_email text := nullif(to_jsonb(new) ->> 'email', '');
    v_display_name text;
    v_avatar_url text;
begin
    v_display_name := private.extract_oauth_display_name(new.raw_user_meta_data, v_email);
    v_avatar_url := private.extract_oauth_avatar_url(new.raw_user_meta_data);

    insert into public.profiles (id, display_name, avatar_url)
    values (new.id, v_display_name, v_avatar_url)
    on conflict (id) do update
    set
        avatar_url = coalesce(public.profiles.avatar_url, excluded.avatar_url),
        display_name = case
            when btrim(public.profiles.display_name) = 'Đầu bếp Yumie'
                 and btrim(excluded.display_name) <> 'Đầu bếp Yumie'
            then excluded.display_name
            else public.profiles.display_name
        end;

    return new;
end;
$$;

revoke all on function private.sync_profile_from_oauth_metadata() from public, anon, authenticated;

alter table public.profiles
    drop column if exists avatar_customized;

commit;

-- ============================================================================
-- YUMIE — SQL MIGRATION 013: USER AVATARS PRIVATE BUCKET, RLS & GOOGLE PRESERVE
-- ============================================================================
-- Mục đích (Phase 9.2.3 — Thay đổi ảnh đại diện):
-- 1. Tạo bucket RIÊNG TƯ mới 'user-avatars' (public = false, 2MB, jpg/png/webp).
-- 2. Mỗi avatar có path users/<auth.uid()>/<uuid>.(jpg|png|webp); chặn ghi đè.
-- 3. RLS SELECT trên 'user-avatars':
--    - Chủ sở hữu luôn đọc được avatar của chính mình.
--    - Người dùng khác (đã xác thực) chỉ đọc được avatar hiện hành của chủ sở hữu
--      khi chủ sở hữu có ít nhất 1 công thức published + public (Cộng đồng/Chi tiết),
--      hoặc khi người đọc là Admin. Anon bị chặn hoàn toàn.
-- 4. Bổ sung cột avatar_customized trên public.profiles và cập nhật trigger 008
--    để đăng nhập Google lại KHÔNG ghi đè avatar người dùng đã tùy chỉnh hoặc xóa.
-- 5. Bổ sung trigger guard_profile_avatar_write + RPC public.update_my_avatar()
--    chặn URL tùy ý hoặc trỏ vào avatar / ảnh công thức của tài khoản khác;
--    bổ sung bảo vệ xóa BEFORE DELETE 23503 và cập nhật delete-account + reconciliation.
-- 6. Giữ nguyên 100% các completed deletion jobs hiện có.
-- ============================================================================

begin;

-- 1. Tạo và kiểm định bucket 'user-avatars'
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('user-avatars', 'user-avatars', false, 2097152, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

do $$
begin
    if not exists (
        select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
        where n.nspname = 'storage' and c.relname = 'objects' and c.relrowsecurity
    ) then
        raise exception 'storage.objects chưa bật RLS. Dừng migration 013 để kiểm tra cấu hình.';
    end if;

    if not exists (
        select 1 from storage.buckets
        where id = 'user-avatars'
          and public = false
          and file_size_limit = 2097152
          and allowed_mime_types @> array['image/jpeg', 'image/png', 'image/webp']
          and allowed_mime_types <@ array['image/jpeg', 'image/png', 'image/webp']
    ) then
        raise exception 'Bucket user-avatars đã tồn tại với cấu hình không đúng (phải là private / 2MB / jpg-png-webp).';
    end if;
end;
$$;

-- 2. Đánh dấu avatar_customized trên public.profiles & cập nhật trigger OAuth 008
alter table public.profiles
    add column if not exists avatar_customized boolean not null default false;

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

    insert into public.profiles (id, display_name, avatar_url, avatar_customized)
    values (new.id, v_display_name, v_avatar_url, false)
    on conflict (id) do update
    set
        avatar_url = case
            when public.profiles.avatar_customized then public.profiles.avatar_url
            else coalesce(public.profiles.avatar_url, excluded.avatar_url)
        end,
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

-- 3. Trích xuất & kiểm tra đường dẫn Storage của 'user-avatars'
create or replace function private.extract_user_avatar_path(p_url text)
returns text
language plpgsql
stable
security invoker
set search_path = ''
as $$
declare
    v_clean text := btrim(coalesce(p_url, ''));
    v_host_regex text := replace(private.storage_origin_host(), '.', '\.');
    v_path text;
begin
    if v_clean = '' or position('..' in v_clean) > 0 or position('\' in v_clean) > 0
       or v_clean ~* '%2e|%2f|%5c' then
        return null;
    end if;

    if v_clean !~* (
        '^https://' || v_host_regex
        || '/storage/v1/object/(authenticated|public|sign)/user-avatars/'
    ) then
        return null;
    end if;

    v_path := nullif(
        split_part(
            split_part(
                regexp_replace(
                    v_clean,
                    '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/user-avatars/',
                    '',
                    'i'
                ),
                '?',
                1
            ),
            '#',
            1
        ),
        ''
    );

    if v_path is null or v_path ~ '^/' or position('//' in v_path) > 0 then
        return null;
    end if;
    return v_path;
end;
$$;

revoke all on function private.extract_user_avatar_path(text) from public, anon;
grant execute on function private.extract_user_avatar_path(text) to authenticated;

create or replace function private.is_valid_user_avatar_path(p_name text)
returns boolean
language plpgsql
stable
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null or p_name is null then
        return false;
    end if;

    if private.is_account_deletion_active_now(v_uid) then
        return false;
    end if;

    return p_name ~ (
        '^users/'
        || lower(v_uid::text)
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    );
end;
$$;

revoke all on function private.is_valid_user_avatar_path(text) from public, anon;
grant execute on function private.is_valid_user_avatar_path(text) to authenticated;

create or replace function private.can_read_user_avatar(p_name text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_allowed boolean := false;
begin
    if p_name is null or current_user = 'anon' or v_uid is null then
        return false;
    end if;

    if p_name !~ '^users/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$' then
        return false;
    end if;

    -- Chủ sở hữu luôn xem được avatar thuộc namespace của mình
    if p_name ~ ('^users/' || lower(v_uid::text) || '/') then
        return true;
    end if;

    -- Người dùng khác chỉ được đọc avatar hiện hành của tác giả có công thức Công khai (Cộng đồng/Chi tiết), hoặc Admin
    select exists (
        select 1
        from public.profiles p
        where p.avatar_url is not null
          and private.extract_user_avatar_path(p.avatar_url) = p_name
          and (
              coalesce(private.is_admin(), false)
              or exists (
                  select 1
                  from public.recipes r
                  where r.owner_id = p.id
                    and r.source_type = 'user'
                    and r.status = 'published'
                    and r.visibility = 'public'
              )
          )
    )
    into v_allowed;

    return coalesce(v_allowed, false);
end;
$$;

revoke all on function private.can_read_user_avatar(text) from public;
grant execute on function private.can_read_user_avatar(text) to anon, authenticated;

create or replace function private.verify_and_lock_user_avatar(p_avatar_url text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_url text := nullif(btrim(coalesce(p_avatar_url, '')), '');
    v_host_regex text := replace(private.storage_origin_host(), '.', '\.');
    v_path text;
    v_dummy uuid;
begin
    if v_clean_url is null then
        return;
    end if;

    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để cập nhật ảnh đại diện.' using errcode = '42501';
    end if;

    if private.is_account_deletion_active_now(v_uid) then
        raise exception 'Tài khoản đang trong quá trình xóa vĩnh viễn; không thể cập nhật ảnh đại diện.'
            using errcode = '42501';
    end if;

    if position('..' in v_clean_url) > 0 or position('\' in v_clean_url) > 0
       or v_clean_url ~* '%2e|%2f|%5c' then
        raise exception 'URL ảnh đại diện chứa ký tự đường dẫn không hợp lệ.' using errcode = '22023';
    end if;

    if v_clean_url !~* (
        '^https://' || v_host_regex || '/storage/v1/object/authenticated/user-avatars/'
    ) then
        raise exception 'Ảnh đại diện phải sử dụng HTTPS và bucket riêng user-avatars.'
            using errcode = '22023';
    end if;

    v_path := private.extract_user_avatar_path(v_clean_url);
    if v_path is null or v_path !~ (
        '^users/'
        || lower(v_uid::text)
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        raise exception 'Không được gắn ảnh đại diện ngoài thư mục riêng của tài khoản hiện tại.'
            using errcode = '42501';
    end if;

    if to_regclass('storage.objects') is not null
       and exists (select 1 from storage.buckets where id = 'user-avatars') then
        select o.id
        into v_dummy
        from storage.objects o
        where o.bucket_id = 'user-avatars'
          and o.name = v_path
        for update;

        if not found then
            raise exception 'Tệp ảnh đại diện không tồn tại hoặc đã bị xóa trên Storage.'
                using errcode = '22023';
        end if;
    end if;
end;
$$;

revoke all on function private.verify_and_lock_user_avatar(text) from public, anon, authenticated;
grant execute on function private.verify_and_lock_user_avatar(text) to authenticated;

create or replace function private.user_avatar_unused(p_name text)
returns boolean
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_in_use boolean := false;
begin
    if v_uid is null or p_name is null then
        return false;
    end if;

    if p_name !~ (
        '^users/'
        || lower(v_uid::text)
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        return false;
    end if;

    select exists (
        select 1
        from public.profiles p
        where p.avatar_url is not null
          and private.extract_user_avatar_path(p.avatar_url) = p_name
    )
    into v_in_use;

    return not coalesce(v_in_use, false);
end;
$$;

revoke all on function private.user_avatar_unused(text) from public, anon, authenticated;
grant execute on function private.user_avatar_unused(text) to authenticated;

-- 4. Trigger kiểm tra mọi thao tác ghi avatar_url lên public.profiles từ client
create or replace function private.guard_profile_avatar_write()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if current_user not in ('authenticated', 'anon') then
        return new;
    end if;

    if v_uid is null or new.id is distinct from v_uid then
        raise exception 'Không được sửa hồ sơ của tài khoản khác.' using errcode = '42501';
    end if;

    if tg_op = 'INSERT' or (new.avatar_url is distinct from old.avatar_url) then
        perform private.verify_and_lock_user_avatar(new.avatar_url);
        new.avatar_customized := true;
    end if;

    return new;
end;
$$;

revoke all on function private.guard_profile_avatar_write() from public, anon, authenticated;
grant execute on function private.guard_profile_avatar_write() to authenticated;

drop trigger if exists yumie_guard_profile_avatar_write on public.profiles;
create trigger yumie_guard_profile_avatar_write
    before insert or update on public.profiles
    for each row
    execute function private.guard_profile_avatar_write();

-- RPC cập nhật/xóa avatar chính thức của chủ tài khoản
create or replace function public.update_my_avatar(p_avatar_url text default null)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_url text := nullif(btrim(coalesce(p_avatar_url, '')), '');
begin
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để thay đổi ảnh đại diện.' using errcode = '42501';
    end if;

    perform private.acquire_user_write_guard();
    perform private.verify_and_lock_user_avatar(v_clean_url);

    insert into public.profiles (id, display_name, avatar_url, avatar_customized)
    values (v_uid, 'Đầu bếp Yumie', v_clean_url, true)
    on conflict (id) do update
    set avatar_url = excluded.avatar_url,
        avatar_customized = true;

    return jsonb_build_object(
        'avatar_url', v_clean_url,
        'avatar_customized', true
    );
end;
$$;

revoke all on function public.update_my_avatar(text) from public, anon;
grant execute on function public.update_my_avatar(text) to authenticated;

-- 5. Nâng cấp trigger bảo vệ ảnh đang tham chiếu trên storage.objects (cả user-avatars)
create or replace function private.guard_user_recipe_image_delete()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_in_use boolean := false;
begin
    if old.bucket_id = 'user-recipe-images'
       and old.name ~ '^users/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$' then
        select exists (
            select 1
            from public.recipes r
            where r.image_url is not null
              and private.extract_private_user_recipe_image_path(r.image_url) = old.name
        )
        into v_in_use;
    elsif old.bucket_id = 'recipe-images'
       and old.name ~ '^users/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$' then
        select exists (
            select 1
            from public.recipes r
            where r.image_url is not null
              and private.extract_recipe_image_object_path(r.image_url) = old.name
        )
        into v_in_use;
    elsif old.bucket_id = 'user-avatars'
       and old.name ~ '^users/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$' then
        select exists (
            select 1
            from public.profiles p
            where p.avatar_url is not null
              and private.extract_user_avatar_path(p.avatar_url) = old.name
        )
        into v_in_use;
    end if;

    if coalesce(v_in_use, false) then
        raise exception 'Ảnh đang được công thức hoặc hồ sơ tham chiếu; không được xóa.'
            using errcode = '23503';
    end if;
    return old;
end;
$$;

-- 6. RLS Policies cho bucket 'user-avatars' trên storage.objects
drop policy if exists yumie_user_avatars_select on storage.objects;
create policy yumie_user_avatars_select on storage.objects for select to authenticated
using (
    bucket_id = 'user-avatars'
    and private.can_read_user_avatar(name)
);

drop policy if exists yumie_user_avatars_insert on storage.objects;
create policy yumie_user_avatars_insert on storage.objects for insert to authenticated
with check (
    bucket_id = 'user-avatars'
    and private.is_valid_user_avatar_path(name)
);

drop policy if exists yumie_user_avatars_delete on storage.objects;
create policy yumie_user_avatars_delete on storage.objects for delete to authenticated
using (
    bucket_id = 'user-avatars'
    and private.user_avatar_unused(name)
);

drop policy if exists yumie_user_avatars_read_anon_guard on storage.objects;
create policy yumie_user_avatars_read_anon_guard on storage.objects as restrictive for select to anon
using (bucket_id <> 'user-avatars');

drop policy if exists yumie_user_avatars_select_guard on storage.objects;
create policy yumie_user_avatars_select_guard on storage.objects as restrictive for select to authenticated
using (
    bucket_id <> 'user-avatars'
    or private.can_read_user_avatar(name)
);

drop policy if exists yumie_user_avatars_write_anon_guard on storage.objects;
create policy yumie_user_avatars_write_anon_guard on storage.objects as restrictive for insert to anon
with check (bucket_id <> 'user-avatars');

drop policy if exists yumie_user_avatars_update_anon_guard on storage.objects;
create policy yumie_user_avatars_update_anon_guard on storage.objects as restrictive for update to anon
using (bucket_id <> 'user-avatars')
with check (bucket_id <> 'user-avatars');

drop policy if exists yumie_user_avatars_delete_anon_guard on storage.objects;
create policy yumie_user_avatars_delete_anon_guard on storage.objects as restrictive for delete to anon
using (bucket_id <> 'user-avatars');

drop policy if exists yumie_user_avatars_insert_guard on storage.objects;
create policy yumie_user_avatars_insert_guard on storage.objects as restrictive for insert to authenticated
with check (
    bucket_id <> 'user-avatars'
    or private.is_valid_user_avatar_path(name)
);

drop policy if exists yumie_user_avatars_update_guard on storage.objects;
create policy yumie_user_avatars_update_guard on storage.objects as restrictive for update to authenticated
using (bucket_id <> 'user-avatars')
with check (bucket_id <> 'user-avatars');

drop policy if exists yumie_user_avatars_delete_guard on storage.objects;
create policy yumie_user_avatars_delete_guard on storage.objects as restrictive for delete to authenticated
using (
    bucket_id <> 'user-avatars'
    or private.user_avatar_unused(name)
);

-- 7. Mở rộng quy trình xóa tài khoản & reconciliation (011) bao gồm bucket 'user-avatars'
create or replace function private.is_strict_owned_user_image(
    p_user_id uuid,
    p_bucket_id text,
    p_object_name text
)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid_pattern text;
    v_used_elsewhere boolean := false;
begin
    if p_user_id is null or p_bucket_id is null or p_object_name is null then
        return false;
    end if;

    if p_bucket_id not in ('user-recipe-images', 'recipe-images', 'user-avatars') then
        return false;
    end if;

    if position('..' in p_object_name) > 0
       or position('\' in p_object_name) > 0
       or p_object_name ~ '^/?system/' then
        return false;
    end if;

    v_uid_pattern := '^users/'
        || lower(p_user_id::text)
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$';

    if p_object_name !~ v_uid_pattern then
        return false;
    end if;

    if p_bucket_id = 'user-avatars' then
        select exists (
            select 1
            from public.profiles p
            where p.avatar_url is not null
              and p.id is distinct from p_user_id
              and private.extract_user_avatar_path(p.avatar_url) = p_object_name
        )
        into v_used_elsewhere;

        return not coalesce(v_used_elsewhere, false);
    end if;

    select exists (
        select 1
        from public.recipes r
        where r.image_url is not null
          and r.owner_id is distinct from p_user_id
          and btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/')
          and (
              (p_bucket_id = 'user-recipe-images' and (
                  coalesce(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/', ''), '?', 1), '#', 1), '') = p_object_name
              ))
              or (p_bucket_id = 'recipe-images' and (
                  coalesce(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/recipe-images/', ''), '?', 1), '#', 1), '') = p_object_name
              ))
          )
    )
    into v_used_elsewhere;

    return not coalesce(v_used_elsewhere, false);
end;
$$;

revoke all on function private.is_strict_owned_user_image(uuid, text, text) from public, anon, authenticated;

create or replace function private.collect_user_recipe_image_paths(p_user_id uuid)
returns table (
    bucket_id text,
    object_name text
)
language sql
stable
security definer
set search_path = ''
as $$
    with recipe_candidates as (
        select distinct
            case
                when btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/')
                    then 'user-recipe-images'
                when btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/(?:authenticated|public)/recipe-images/')
                    then 'recipe-images'
                else null
            end as bucket_id,
            case
                when btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/')
                    then nullif(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/', ''), '?', 1), '#', 1), '')
                when btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/(?:authenticated|public)/recipe-images/')
                    then nullif(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public)/recipe-images/', ''), '?', 1), '#', 1), '')
                else null
            end as object_name
        from public.recipes r
        where r.owner_id = p_user_id
          and r.source_type = 'user'
          and r.image_url is not null
    ),
    avatar_candidates as (
        select distinct
            'user-avatars'::text as bucket_id,
            private.extract_user_avatar_path(p.avatar_url) as object_name
        from public.profiles p
        where p.id = p_user_id
          and p.avatar_url is not null
          and private.extract_user_avatar_path(p.avatar_url) is not null
    ),
    verified_from_refs as (
        select o.bucket_id, o.name as object_name
        from (
            select bucket_id, object_name from recipe_candidates
            union
            select bucket_id, object_name from avatar_candidates
        ) c
        join storage.objects o
          on o.bucket_id = c.bucket_id
         and o.name = c.object_name
        where private.is_strict_owned_user_image(p_user_id, o.bucket_id, o.name)
    ),
    verified_from_storage as (
        select o.bucket_id, o.name as object_name
        from storage.objects o
        where o.bucket_id in ('user-recipe-images', 'recipe-images', 'user-avatars')
          and o.name like ('users/' || lower(p_user_id::text) || '/%')
          and private.is_strict_owned_user_image(p_user_id, o.bucket_id, o.name)
    )
    select bucket_id, object_name from verified_from_refs
    union
    select bucket_id, object_name from verified_from_storage;
$$;

revoke all on function private.collect_user_recipe_image_paths(uuid) from public, anon, authenticated;

create or replace function private.detach_user_recipe_images_and_delete_data(p_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.recipes
    set image_url = null
    where owner_id = p_user_id
      and source_type = 'user'
      and image_url is not null;

    update public.profiles
    set avatar_url = null
    where id = p_user_id
      and avatar_url is not null;

    update public.ingredients
    set created_by = null
    where created_by = p_user_id;

    update public.recipes
    set removed_by = null
    where removed_by = p_user_id;

    delete from public.favorites where user_id = p_user_id;
    delete from public.recipes where owner_id = p_user_id and source_type = 'user';
    delete from public.user_private_details where user_id = p_user_id;
    delete from public.profiles where id = p_user_id;
end;
$$;

revoke all on function private.detach_user_recipe_images_and_delete_data(uuid) from public, anon, authenticated;

create or replace function public.service_verify_deletable_image_paths(
    p_user_id uuid,
    p_lease_token uuid,
    p_candidates jsonb default '[]'::jsonb
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_job private.account_deletion_jobs%rowtype;
    v_approved jsonb := '[]'::jsonb;
    v_rejected jsonb := '[]'::jsonb;
    v_elem jsonb;
    v_bucket text;
    v_obj text;
    v_still_referenced boolean;
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ dịch vụ.' using errcode = '42501';
    end if;

    if p_user_id is null or p_lease_token is null then
        raise exception 'Thiếu thông tin xác minh quyền xóa ảnh.' using errcode = '22023';
    end if;

    select j.* into v_job
    from private.account_deletion_jobs j
    where j.user_id = p_user_id;

    if not found or v_job.lease_token is distinct from p_lease_token then
        raise exception 'Lease xóa tài khoản không hợp lệ.' using errcode = 'PT409';
    end if;

    if p_candidates is null or jsonb_typeof(p_candidates) <> 'array' then
        raise exception 'Danh sách đối tượng kiểm tra không hợp lệ.' using errcode = '22023';
    end if;

    for v_elem in select value from jsonb_array_elements(p_candidates)
    loop
        v_bucket := btrim(coalesce(v_elem ->> 'bucket_id', ''));
        v_obj := btrim(coalesce(v_elem ->> 'object_name', ''));

        if not private.is_strict_owned_user_image(p_user_id, v_bucket, v_obj) then
            v_rejected := v_rejected || jsonb_build_array(jsonb_build_object(
                'bucket_id', v_bucket,
                'object_name', v_obj,
                'reason', 'ownership_or_namespace_denied'
            ));
            continue;
        end if;

        if v_bucket = 'user-avatars' then
            select exists (
                select 1
                from public.profiles p
                where p.avatar_url is not null
                  and private.extract_user_avatar_path(p.avatar_url) = v_obj
            )
            into v_still_referenced;
        else
            select exists (
                select 1
                from public.recipes r
                where r.image_url is not null
                  and btrim(r.image_url) ~* ('^https://' || replace(private.storage_origin_host(), '.', '\.') || '/storage/v1/object/')
                  and (
                      (v_bucket = 'user-recipe-images' and
                          coalesce(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/', ''), '?', 1), '#', 1), '') = v_obj)
                      or (v_bucket = 'recipe-images' and
                          coalesce(split_part(split_part(regexp_replace(btrim(r.image_url), '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/recipe-images/', ''), '?', 1), '#', 1), '') = v_obj)
                  )
            )
            into v_still_referenced;
        end if;

        if coalesce(v_still_referenced, false) then
            v_rejected := v_rejected || jsonb_build_array(jsonb_build_object(
                'bucket_id', v_bucket,
                'object_name', v_obj,
                'reason', 'still_referenced'
            ));
        else
            v_approved := v_approved || jsonb_build_array(jsonb_build_object(
                'bucket_id', v_bucket,
                'object_name', v_obj
            ));
        end if;
    end loop;

    return jsonb_build_object(
        'approved_paths', v_approved,
        'rejected_paths', v_rejected
    );
end;
$$;

revoke all on function public.service_verify_deletable_image_paths(uuid, uuid, jsonb) from public, anon, authenticated;

create or replace function public.service_reconcile_deleted_auth_jobs(
    p_limit integer default 50
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_limit integer := greatest(1, least(coalesce(p_limit, 50), 200));
    v_rec record;
    v_reconciled integer := 0;
    v_ids jsonb := '[]'::jsonb;
    v_storage_leftover boolean := false;
    v_db_leftover boolean := false;
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ reconciliation hệ thống.' using errcode = '42501';
    end if;

    for v_rec in
        select j.user_id, j.stage
        from private.account_deletion_jobs j
        where j.status <> 'completed'
          and j.stage in ('storage_cleaned', 'auth_deleted')
          and (j.status = 'failed' or j.lease_expires_at is null or j.lease_expires_at <= now())
          and not exists (select 1 from auth.users u where u.id = j.user_id)
        order by j.updated_at asc, j.user_id asc
        limit v_limit
    loop
        perform pg_advisory_xact_lock(hashtextextended(v_rec.user_id::text, 0));

        v_db_leftover :=
            exists (select 1 from public.recipes r where r.owner_id = v_rec.user_id and r.source_type = 'user')
            or exists (select 1 from public.favorites f where f.user_id = v_rec.user_id)
            or exists (select 1 from public.profiles p where p.id = v_rec.user_id)
            or exists (select 1 from public.user_private_details d where d.user_id = v_rec.user_id);

        if to_regclass('storage.objects') is not null then
            select exists (
                select 1
                from storage.objects o
                where o.bucket_id in ('user-recipe-images', 'recipe-images', 'user-avatars')
                  and o.name like ('users/' || lower(v_rec.user_id::text) || '/%')
                  and private.is_strict_owned_user_image(v_rec.user_id, o.bucket_id, o.name)
            ) into v_storage_leftover;
        else
            v_storage_leftover := false;
        end if;

        if not coalesce(v_db_leftover, false) and not coalesce(v_storage_leftover, false) then
            update private.account_deletion_jobs
            set
                status = 'completed',
                stage = 'completed',
                lease_token = null,
                lease_expires_at = null,
                pending_image_paths = '[]'::jsonb,
                last_error = null,
                updated_at = now()
            where user_id = v_rec.user_id
              and status <> 'completed';

            if found then
                v_reconciled := v_reconciled + 1;
                v_ids := v_ids || jsonb_build_array(v_rec.user_id);
            end if;
        end if;
    end loop;

    return jsonb_build_object(
        'reconciled_count', v_reconciled,
        'reconciled_user_ids', v_ids
    );
end;
$$;

revoke all on function public.service_reconcile_deleted_auth_jobs(integer) from public, anon, authenticated;

-- 8. Cấp quyền tối thiểu cho Storage engine (supabase_storage_admin) và service_role
do $$
declare
    v_role text;
begin
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on function public.service_verify_deletable_image_paths(uuid, uuid, jsonb) to service_role';
        execute 'grant execute on function public.service_reconcile_deleted_auth_jobs(integer) to service_role';
    end if;

    foreach v_role in array array['service_role', 'supabase_storage_admin']
    loop
        if exists (select 1 from pg_roles where rolname = v_role) then
            execute format('grant usage on schema private to %I', v_role);
            execute format('grant execute on function private.extract_user_avatar_path(text) to %I', v_role);
            execute format('grant execute on function private.is_valid_user_avatar_path(text) to %I', v_role);
            execute format('grant execute on function private.can_read_user_avatar(text) to %I', v_role);
            execute format('grant execute on function private.user_avatar_unused(text) to %I', v_role);
            execute format('grant execute on function private.verify_and_lock_user_avatar(text) to %I', v_role);
            execute format('grant execute on function private.acquire_user_write_guard() to %I', v_role);
            execute format('grant execute on function private.is_account_deletion_active_now(uuid) to %I', v_role);
        end if;
    end loop;
end;
$$;

commit;

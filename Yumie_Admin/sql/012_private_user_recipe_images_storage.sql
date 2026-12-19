-- ============================================================================
-- YUMIE — SQL MIGRATION 012: PRIVATE USER RECIPE IMAGES BUCKET & RLS
-- ============================================================================
-- Mục đích (Phase 9.1 Bảo mật ảnh công thức cộng đồng & gia cố Pre-Deployment):
-- 1. Giữ bucket công khai 'recipe-images' cho ảnh Wiki (system/).
-- 2. Tạo bucket RIÊNG TƯ mới 'user-recipe-images' (public = false, 5MB,
--    jpeg/png/webp) cho toàn bộ ảnh công thức do người dùng tải lên.
-- 3. Chuẩn hóa & siết chặt kiểm tra URL bằng scheme (https), host chính xác
--    của dự án Supabase (private.storage_origin_host()), không userinfo/port lạ,
--    và path chính xác trước khi khóa dòng hoặc trích xuất path.
-- 4. RLS SELECT trên 'user-recipe-images':
--    - Chủ sở hữu (users/<auth.uid()>/...) luôn xem được ảnh của chính mình
--      (Draft, Private, Public, Removed).
--    - Người dùng khác CHỈ được phép xem ảnh qua endpoint xác thực nếu ảnh đó
--      đang được tham chiếu bởi một công thức ở trạng thái published + public.
--    - Admin KHÔNG xem được ảnh Private/Draft/Removed của người dùng khác.
-- 5. Chặn user upload ảnh mới vào bucket công khai 'recipe-images'; đồng thời
--    giữ trigger BEFORE DELETE 23503 bảo vệ ảnh đang tham chiếu ở cả 2 bucket.
-- ============================================================================

begin;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('user-recipe-images', 'user-recipe-images', false, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

do $$
begin
    if not exists (
        select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
        where n.nspname = 'storage' and c.relname = 'objects' and c.relrowsecurity
    ) then
        raise exception 'storage.objects chưa bật RLS. Dừng để kiểm tra cấu hình.';
    end if;

    if not exists (
        select 1 from storage.buckets
        where id = 'user-recipe-images'
          and public = false
          and file_size_limit = 5242880
          and allowed_mime_types @> array['image/jpeg', 'image/png', 'image/webp']
          and allowed_mime_types <@ array['image/jpeg', 'image/png', 'image/webp']
    ) then
        raise exception 'Bucket user-recipe-images đã tồn tại với cấu hình không đúng (phải là private / 5MB / jpg-png-webp).';
    end if;
end;
$$;

create or replace function private.storage_origin_host()
returns text
language sql
stable
set search_path = ''
as $$
    select lower(coalesce(
        nullif(btrim(current_setting('yumie.storage_host', true)), ''),
        'piwsivlnxrmxltcdihch.supabase.co'
    ));
$$;

revoke all on function private.storage_origin_host() from public, anon, authenticated;

-- Trích xuất object path từ URL của bucket user-recipe-images
-- CHỈ chấp nhận HTTPS + đúng host dự án Supabase + path chuẩn, không .. hoặc userinfo/port
create or replace function private.extract_private_user_recipe_image_path(p_url text)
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
        || '/storage/v1/object/(authenticated|public|sign)/user-recipe-images/'
    ) then
        return null;
    end if;

    v_path := nullif(
        split_part(
            split_part(
                regexp_replace(
                    v_clean,
                    '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public|sign)/user-recipe-images/',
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

revoke all on function private.extract_private_user_recipe_image_path(text) from public, anon;
grant execute on function private.extract_private_user_recipe_image_path(text) to authenticated;

-- Siết chặt cả extractor của bucket cũ 'recipe-images' theo đúng scheme + host + path
create or replace function private.extract_recipe_image_object_path(p_url text)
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
        || '/storage/v1/object/(authenticated|public)/recipe-images/'
    ) then
        return null;
    end if;

    v_path := nullif(
        split_part(
            split_part(
                regexp_replace(
                    v_clean,
                    '^https://[^/:@?#]+/storage/v1/object/(?:authenticated|public)/recipe-images/',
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

revoke all on function private.extract_recipe_image_object_path(text) from public;
grant execute on function private.extract_recipe_image_object_path(text) to authenticated;

-- Kiểm tra quyền xem ảnh trong bucket riêng tư 'user-recipe-images'
create or replace function private.can_read_private_user_recipe_image(p_name text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_is_public_recipe_img boolean;
begin
    if p_name is null or current_user = 'anon' then
        return false;
    end if;

    -- Chủ sở hữu luôn xem được ảnh thuộc thư mục users/<uid>/ của mình
    if v_uid is not null and p_name ~ (
        '^users/' || lower(v_uid::text) || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        return true;
    end if;

    -- Người khác (kể cả Admin) chỉ được xem khi ảnh đang thuộc một công thức published + public
    select exists (
        select 1
        from public.recipes r
        where r.status = 'published'
          and r.visibility = 'public'
          and r.image_url is not null
          and private.extract_private_user_recipe_image_path(r.image_url) = p_name
    )
    into v_is_public_recipe_img;

    return coalesce(v_is_public_recipe_img, false);
end;
$$;

revoke all on function private.can_read_private_user_recipe_image(text) from public;
grant execute on function private.can_read_private_user_recipe_image(text) to anon, authenticated;

-- Nâng cấp verify_and_lock_user_recipe_image: bắt buộc HTTPS + đúng host + endpoint /authenticated/user-recipe-images/
create or replace function private.verify_and_lock_user_recipe_image(p_image_url text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_url text := nullif(btrim(coalesce(p_image_url, '')), '');
    v_host_regex text := replace(private.storage_origin_host(), '.', '\.');
    v_path text;
    v_dummy uuid;
begin
    if v_clean_url is null then
        return;
    end if;

    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để gắn ảnh công thức.' using errcode = '42501';
    end if;

    if position('..' in v_clean_url) > 0 or position('\' in v_clean_url) > 0
       or v_clean_url ~* '%2e|%2f|%5c' then
        raise exception 'URL ảnh công thức chứa ký tự đường dẫn không hợp lệ.' using errcode = '22023';
    end if;

    if v_clean_url !~* (
        '^https://' || v_host_regex || '/storage/v1/object/authenticated/user-recipe-images/'
    ) then
        raise exception 'Ảnh công thức cá nhân phải sử dụng HTTPS và kho lưu trữ riêng tư Yumie (user-recipe-images).'
            using errcode = '22023';
    end if;

    v_path := private.extract_private_user_recipe_image_path(v_clean_url);
    if v_path is null or v_path !~ (
        '^users/'
        || lower(v_uid::text)
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        raise exception 'Không được gắn ảnh ngoài thư mục riêng của tài khoản hiện tại.'
            using errcode = '42501';
    end if;

    if to_regclass('storage.objects') is not null
       and exists (select 1 from storage.buckets where id = 'user-recipe-images') then
        select o.id
        into v_dummy
        from storage.objects o
        where o.bucket_id = 'user-recipe-images'
          and o.name = v_path
        for update;

        if not found then
            raise exception 'Tệp ảnh không tồn tại hoặc đã bị xóa trên Storage. Vui lòng chọn ảnh lại.'
                using errcode = '22023';
        end if;
    end if;
end;
$$;

revoke all on function private.verify_and_lock_user_recipe_image(text) from public, anon, authenticated;
grant execute on function private.verify_and_lock_user_recipe_image(text) to authenticated;

-- Cập nhật private.user_recipe_image_unused kiểm tra trên cả bucket mới và cũ
create or replace function private.user_recipe_image_unused(p_name text)
returns boolean
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_in_use boolean;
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
        from public.recipes r
        where r.image_url is not null
          and (
              private.extract_private_user_recipe_image_path(r.image_url) = p_name
              or private.extract_recipe_image_object_path(r.image_url) = p_name
          )
    )
    into v_in_use;

    return not coalesce(v_in_use, false);
end;
$$;

revoke all on function private.user_recipe_image_unused(text) from public, anon, authenticated;
grant execute on function private.user_recipe_image_unused(text) to authenticated;

-- Nâng cấp trigger BEFORE DELETE trên storage.objects bảo vệ cả 2 bucket (23503)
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
    end if;

    if coalesce(v_in_use, false) then
        raise exception 'Ảnh đang được công thức tham chiếu; không được xóa.'
            using errcode = '23503';
    end if;
    return old;
end;
$$;

-- Đảm bảo trigger bảo vệ ảnh đang tham chiếu luôn được gắn trên storage.objects
do $$
begin
    drop trigger if exists yumie_guard_user_recipe_image_delete on storage.objects;
    create trigger yumie_guard_user_recipe_image_delete
        before delete on storage.objects
        for each row
        execute function private.guard_user_recipe_image_delete();
exception
    when insufficient_privilege then
        raise exception 'Không đủ quyền duy trì trigger bảo vệ ảnh trên storage.objects.'
            using errcode = '42501';
end;
$$;

-- Policy cho bucket riêng tư user-recipe-images (chỉ authenticated; anon bị khóa hoàn toàn)
drop policy if exists yumie_private_user_images_select on storage.objects;
create policy yumie_private_user_images_select on storage.objects for select to authenticated
using (
    bucket_id = 'user-recipe-images'
    and private.can_read_private_user_recipe_image(name)
);

drop policy if exists yumie_private_user_images_insert on storage.objects;
create policy yumie_private_user_images_insert on storage.objects for insert to authenticated
with check (
    bucket_id = 'user-recipe-images'
    and private.is_valid_user_recipe_image_path(name)
);

drop policy if exists yumie_private_user_images_delete on storage.objects;
create policy yumie_private_user_images_delete on storage.objects for delete to authenticated
using (
    bucket_id = 'user-recipe-images'
    and private.user_recipe_image_unused(name)
);

-- Restrictive guards cho bucket user-recipe-images
drop policy if exists yumie_private_user_images_read_anon_guard on storage.objects;
create policy yumie_private_user_images_read_anon_guard on storage.objects as restrictive for select to anon
using (bucket_id <> 'user-recipe-images');

drop policy if exists yumie_private_user_images_select_guard on storage.objects;
create policy yumie_private_user_images_select_guard on storage.objects as restrictive for select to authenticated
using (
    bucket_id <> 'user-recipe-images'
    or private.can_read_private_user_recipe_image(name)
);

drop policy if exists yumie_private_user_images_write_anon_guard on storage.objects;
create policy yumie_private_user_images_write_anon_guard on storage.objects as restrictive for insert to anon
with check (bucket_id <> 'user-recipe-images');

drop policy if exists yumie_private_user_images_update_anon_guard on storage.objects;
create policy yumie_private_user_images_update_anon_guard on storage.objects as restrictive for update to anon
using (bucket_id <> 'user-recipe-images')
with check (bucket_id <> 'user-recipe-images');

drop policy if exists yumie_private_user_images_delete_anon_guard on storage.objects;
create policy yumie_private_user_images_delete_anon_guard on storage.objects as restrictive for delete to anon
using (bucket_id <> 'user-recipe-images');

drop policy if exists yumie_private_user_images_insert_guard on storage.objects;
create policy yumie_private_user_images_insert_guard on storage.objects as restrictive for insert to authenticated
with check (
    bucket_id <> 'user-recipe-images'
    or private.is_valid_user_recipe_image_path(name)
);

drop policy if exists yumie_private_user_images_update_guard on storage.objects;
create policy yumie_private_user_images_update_guard on storage.objects as restrictive for update to authenticated
using (bucket_id <> 'user-recipe-images')
with check (bucket_id <> 'user-recipe-images');

drop policy if exists yumie_private_user_images_delete_guard on storage.objects;
create policy yumie_private_user_images_delete_guard on storage.objects as restrictive for delete to authenticated
using (
    bucket_id <> 'user-recipe-images'
    or private.user_recipe_image_unused(name)
);

-- Chặn user thường tải ảnh mới vào bucket công khai 'recipe-images' (chỉ còn system/ của Admin)
drop policy if exists yumie_user_recipe_images_insert on storage.objects;

drop policy if exists yumie_recipe_images_insert_guard on storage.objects;
create policy yumie_recipe_images_insert_guard on storage.objects as restrictive for insert to authenticated
with check (
    bucket_id <> 'recipe-images'
    or (
        (select private.is_admin())
        and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    )
);

commit;

-- ============================================================================
-- YUMIE ANDROID — SQL MIGRATION 006 (V2): USER RECIPE IMAGES STORAGE POLICIES
-- ============================================================================
-- Rà soát & gia cố Phase 8:
-- 1. Mở rộng policy trên bucket public 'recipe-images' (đã tạo ở migration 003)
--    để người dùng thường (authenticated) tải ảnh vào đúng thư mục riêng của mình:
--    users/<auth.uid()>/<uuid>.(jpg|png|webp).
-- 2. Chuyển private.user_recipe_image_unused(text) sang SECURITY DEFINER với
--    search_path = '' và kiểm tra nghiêm ngặt danh tính + namespace của người gọi:
--    -> Kiểm tra tham chiếu trên toàn bộ public.recipes bất kể RLS, ngăn xóa
--       ảnh đang được công thức của người khác hoặc trạng thái chưa public tham chiếu,
--       không làm lộ bất kỳ dữ liệu công thức riêng tư nào (chỉ trả boolean).
--    -> Chuẩn hóa URL bỏ cả query string (?...) và fragment (#...).
-- 3. Không cho user thường overwrite ảnh đã có, kể cả ảnh chưa tham chiếu
--    (chỉ INSERT mới với x-upsert=false);
--    DELETE chỉ cho phép khi ảnh thuộc users/<auth.uid()>/... VÀ chưa được tham chiếu.
-- 4. Giữ nguyên quyền Admin cho system/<uuid>.(jpg|png|webp), giữ anon guard,
--    không thay đổi quyền của bất kỳ bucket nào khác.
-- ============================================================================

begin;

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
        where id = 'recipe-images' and public = true
    ) then
        raise exception 'Bucket recipe-images chưa tồn tại. Hãy chạy migration 003 trước migration 006.';
    end if;
end;
$$;

create or replace function private.is_valid_user_recipe_image_path(p_name text)
returns boolean
language sql
stable
security invoker
set search_path = ''
as $$
    select (select auth.uid()) is not null
        and p_name is not null
        and p_name ~ (
            '^users/'
            || (select auth.uid())::text
            || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
        );
$$;

-- Helper SECURITY DEFINER kiểm tra tham chiếu ảnh trên toàn bộ bảng public.recipes
-- (tránh bỏ sót công thức ngoài phạm vi SELECT RLS của người gọi) nhưng chỉ chấp nhận
-- đúng path users/<auth.uid()>/... và chỉ trả về boolean.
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
        || v_uid::text
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        return false;
    end if;

    select exists (
        select 1
        from public.recipes r
        where r.image_url is not null
          and split_part(
                  split_part(
                      split_part(r.image_url, '/storage/v1/object/public/recipe-images/', 2),
                      '?',
                      1
                  ),
                  '#',
                  1
              ) = p_name
    )
    into v_in_use;

    return not coalesce(v_in_use, false);
end;
$$;

-- Trigger bảo vệ chống xóa nhầm ảnh khi giao dịch lưu công thức và xóa ảnh chạy đồng thời
-- (sau khi DELETE lấy khóa dòng trên storage.objects, BEFORE DELETE trigger dùng snapshot mới nhất).
create or replace function private.guard_user_recipe_image_delete()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_in_use boolean;
begin
    if old.bucket_id = 'recipe-images'
       and old.name ~ '^users/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$' then
        select exists (
            select 1
            from public.recipes r
            where r.image_url is not null
              and split_part(
                      split_part(
                          split_part(r.image_url, '/storage/v1/object/public/recipe-images/', 2),
                          '?',
                          1
                      ),
                      '#',
                      1
                  ) = old.name
        )
        into v_in_use;

        if coalesce(v_in_use, false) then
            -- Fail the Storage transaction, rather than silently skipping one row.
            -- Storage may perform privileged metadata deletion after its RLS probe.
            raise exception 'Ảnh đang được công thức tham chiếu; không được xóa.'
                using errcode = '23503';
        end if;
    end if;
    return old;
end;
$$;

do $$
begin
    drop trigger if exists yumie_guard_user_recipe_image_delete on storage.objects;
    create trigger yumie_guard_user_recipe_image_delete
    before delete on storage.objects
    for each row
    execute function private.guard_user_recipe_image_delete();
exception
    when insufficient_privilege then
        raise exception 'Không đủ quyền cài trigger bảo vệ ảnh trên storage.objects. Migration 006 bị hủy; không được triển khai khi thiếu trigger.'
            using errcode = '42501';
end;
$$;

revoke all on function private.is_valid_user_recipe_image_path(text) from public, anon, authenticated;
grant execute on function private.is_valid_user_recipe_image_path(text) to authenticated;

revoke all on function private.user_recipe_image_unused(text) from public, anon, authenticated;
grant execute on function private.user_recipe_image_unused(text) to authenticated;

-- Permissive policies cho người dùng thường trong thư mục users/<auth.uid()>/...
drop policy if exists yumie_user_recipe_images_read on storage.objects;
create policy yumie_user_recipe_images_read on storage.objects for select to authenticated
using (
    bucket_id = 'recipe-images'
    and private.is_valid_user_recipe_image_path(name)
);

drop policy if exists yumie_user_recipe_images_insert on storage.objects;
create policy yumie_user_recipe_images_insert on storage.objects for insert to authenticated
with check (
    bucket_id = 'recipe-images'
    and private.is_valid_user_recipe_image_path(name)
);

-- Không có permissive UPDATE cho user; restrictive guard dưới đây còn chặn
-- UPDATE ngay cả khi dự án có một permissive policy khác rộng hơn.
drop policy if exists yumie_user_recipe_images_update on storage.objects;

drop policy if exists yumie_user_recipe_images_delete on storage.objects;
create policy yumie_user_recipe_images_delete on storage.objects for delete to authenticated
using (
    bucket_id = 'recipe-images'
    and private.user_recipe_image_unused(name)
);

-- Cập nhật RESTRICTIVE guards của migration 003 để cho phép Admin (system/) và Owner (users/<uid>/)
-- mà không làm suy yếu quyền khóa anon hoặc bucket khác.
drop policy if exists yumie_recipe_images_insert_guard on storage.objects;
create policy yumie_recipe_images_insert_guard on storage.objects as restrictive for insert to authenticated
with check (
    bucket_id <> 'recipe-images'
    or (
        (select private.is_admin())
        and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    )
    or private.is_valid_user_recipe_image_path(name)
);

drop policy if exists yumie_recipe_images_update_guard on storage.objects;
create policy yumie_recipe_images_update_guard on storage.objects as restrictive for update to authenticated
using (
    bucket_id <> 'recipe-images'
    or (
        (select private.is_admin())
        and private.recipe_image_unused(name)
        and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    )
)
with check (
    bucket_id <> 'recipe-images'
    or (
        (select private.is_admin())
        and private.recipe_image_unused(name)
        and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    )
);

drop policy if exists yumie_recipe_images_delete_guard on storage.objects;
create policy yumie_recipe_images_delete_guard on storage.objects as restrictive for delete to authenticated
using (
    bucket_id <> 'recipe-images'
    or private.recipe_image_unused(name)
    or private.user_recipe_image_unused(name)
);

commit;

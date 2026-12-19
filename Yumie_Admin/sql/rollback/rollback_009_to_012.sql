-- ============================================================================
-- YUMIE — ROLLBACK SCRIPT FOR MIGRATIONS 009 -> 012 (PHASE 8 RESTORE)
-- ============================================================================
-- CẢNH BÁO QUAN TRỌNG & GIỚI HẠN BẮT BUỘC ĐỌC TRƯỚC KHI CHẠY:
-- 1. BACKUP TRƯỚC KHI ROLLBACK:
--    Script này đưa schema quay về cấu trúc Phase 8 (Schema V2 + 001..008).
--    Các dữ liệu MỚI chỉ có ở Phase 9 KHÔNG THỂ tồn tại trong schema Phase 8:
--      - Bảng public.user_private_details (phone, birth_date) sẽ bị xóa.
--      - Cột recipes.category, visibility, published_at, moderation_note,
--        removed_at, removed_by sẽ bị xóa.
--      - Công thức 'published + private' PHẢI chuyển về 'draft' để giữ quyền
--        riêng tư (tránh lộ thành công khai khi bỏ cột visibility).
--      - Công thức 'removed' sẽ chuyển thành 'rejected' (nhưng mất moderation_note).
--      - GIỚI HẠN RLS PHASE 8: Ở schema Phase 8 khôi phục, policy
--        recipes_read_private_or_admin cho phép Admin đọc các bài draft/rejected.
--        Nếu không chấp nhận Admin đọc bài từng là Private, KHÔNG chạy rollback
--        khi chưa backup/tách riêng dữ liệu (chạy pg_dump trước khi nâng cấp/quay lui).
-- 2. AN TOÀN ẢNH STORAGE (FAIL-CLOSED):
--    Rollback sẽ TỪ CHỐI chạy nếu bucket 'user-recipe-images' vẫn còn object
--    hoặc còn công thức trỏ về '/user-recipe-images/'. Hãy chạy quy trình sao lưu
--    và chuyển ảnh về bucket 'recipe-images' qua Storage API trước khi rollback 012.
-- 3. KHÔI PHỤC ĐẦY ĐỦ PHASE 8:
--    Script khôi phục trọn vẹn RLS trên recipes, recipe_ingredients,
--    recipe_steps, favorites, storage.objects; trigger guard_user_recipe_write (007),
--    guard_user_recipe_image_delete (006); và các RPC user_save_recipe (007),
--    admin_save_recipe (001), admin_review_recipe (007).
-- ============================================================================

begin;

-- ----------------------------------------------------------------------------
-- BƯỚC 0: Kiểm tra an toàn trước rollback (không âm thầm làm mất ảnh hoặc URL)
-- ----------------------------------------------------------------------------
do $$
declare
    v_private_bucket_objects integer := 0;
    v_private_bucket_refs integer := 0;
    v_private_details_rows integer := 0;
    v_private_published_rows integer := 0;
    v_removed_rows integer := 0;
begin
    if to_regclass('storage.objects') is not null then
        select count(*) into v_private_bucket_objects
        from storage.objects
        where bucket_id = 'user-recipe-images';
    end if;

    if v_private_bucket_objects > 0 then
        raise exception 'Rollback 012 bị chặn: bucket user-recipe-images vẫn còn % tệp ảnh. Hãy sao lưu/di chuyển ảnh về recipe-images trước khi rollback để không mất ảnh.', v_private_bucket_objects
            using errcode = '22023';
    end if;

    select count(*) into v_private_bucket_refs
    from public.recipes
    where image_url is not null
      and image_url like '%/user-recipe-images/%';

    if v_private_bucket_refs > 0 then
        raise exception 'Rollback 012 bị chặn: còn % công thức có image_url trỏ tới /user-recipe-images/. Hãy cập nhật URL sang /recipe-images/ hoặc gỡ liên kết trước.', v_private_bucket_refs
            using errcode = '22023';
    end if;

    if to_regclass('public.user_private_details') is not null then
        select count(*) into v_private_details_rows from public.user_private_details;
    end if;

    if exists (
        select 1 from information_schema.columns
        where table_schema = 'public' and table_name = 'recipes' and column_name = 'visibility'
    ) then
        select count(*) into v_private_published_rows
        from public.recipes
        where status = 'published' and visibility = 'private';
    end if;

    select count(*) into v_removed_rows
    from public.recipes
    where status = 'removed';

    if v_private_details_rows > 0 or v_private_published_rows > 0 or v_removed_rows > 0 then
        raise warning 'Rollback Phase 9 -> Phase 8: % hồ sơ user_private_details sẽ bị xóa; % công thức published+private chuyển về draft; % công thức removed chuyển về rejected. Đảm bảo đã có bản backup đầy đủ trước thao tác này.',
            v_private_details_rows, v_private_published_rows, v_removed_rows;
    end if;
end;
$$;

-- ----------------------------------------------------------------------------
-- Rollback 012: Khôi phục policy bucket recipe-images (bản 006) & xóa bucket riêng tư
-- ----------------------------------------------------------------------------
drop trigger if exists yumie_00_stmt_lock_storage_during_deletion on storage.objects;
drop policy if exists yumie_deletion_storage_insert_guard on storage.objects;
drop policy if exists yumie_deletion_storage_update_guard on storage.objects;
drop policy if exists yumie_deletion_storage_delete_guard on storage.objects;

drop policy if exists yumie_private_user_images_select on storage.objects;
drop policy if exists yumie_private_user_images_insert on storage.objects;
drop policy if exists yumie_private_user_images_delete on storage.objects;
drop policy if exists yumie_private_user_images_read_anon_guard on storage.objects;
drop policy if exists yumie_private_user_images_select_guard on storage.objects;
drop policy if exists yumie_private_user_images_write_anon_guard on storage.objects;
drop policy if exists yumie_private_user_images_update_anon_guard on storage.objects;
drop policy if exists yumie_private_user_images_delete_anon_guard on storage.objects;
drop policy if exists yumie_private_user_images_insert_guard on storage.objects;
drop policy if exists yumie_private_user_images_update_guard on storage.objects;
drop policy if exists yumie_private_user_images_delete_guard on storage.objects;

drop function if exists private.can_read_private_user_recipe_image(text);
drop function if exists private.extract_private_user_recipe_image_path(text);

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

create or replace function private.extract_recipe_image_object_path(p_url text)
returns text
language sql
immutable
security invoker
set search_path = ''
as $$
    select nullif(
        split_part(
            split_part(
                split_part(btrim(coalesce(p_url, '')), '/storage/v1/object/public/recipe-images/', 2),
                '?',
                1
            ),
            '#',
            1
        ),
        ''
    );
$$;

revoke all on function private.extract_recipe_image_object_path(text) from public;
grant execute on function private.extract_recipe_image_object_path(text) to authenticated;

create or replace function private.verify_and_lock_user_recipe_image(p_image_url text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_url text := nullif(btrim(coalesce(p_image_url, '')), '');
    v_path text;
    v_dummy uuid;
begin
    if v_clean_url is null then
        return;
    end if;
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để gắn ảnh công thức.' using errcode = '42501';
    end if;
    if v_clean_url !~ '^https?://[^/]+/storage/v1/object/public/recipe-images/' then
        raise exception 'URL ảnh công thức phải thuộc kho lưu trữ Yumie Storage hợp lệ.' using errcode = '22023';
    end if;
    v_path := private.extract_recipe_image_object_path(v_clean_url);
    if v_path is null or v_path !~ (
        '^users/' || v_uid::text || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        raise exception 'Ảnh công thức phải nằm trong thư mục riêng của tài khoản hiện tại.' using errcode = '42501';
    end if;
    if to_regclass('storage.objects') is not null
       and exists (select 1 from storage.buckets where id = 'recipe-images') then
        select o.id into v_dummy from storage.objects o
        where o.bucket_id = 'recipe-images' and o.name = v_path for update;
        if not found then
            raise exception 'Tệp ảnh không tồn tại hoặc đã bị xóa trên Storage. Vui lòng chọn ảnh lại.' using errcode = '22023';
        end if;
    end if;
end;
$$;

revoke all on function private.verify_and_lock_user_recipe_image(text) from public, anon, authenticated;
grant execute on function private.verify_and_lock_user_recipe_image(text) to authenticated;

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
        '^users/' || v_uid::text || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        return false;
    end if;
    select exists (
        select 1 from public.recipes r
        where r.image_url is not null
          and private.extract_recipe_image_object_path(r.image_url) = p_name
    ) into v_in_use;
    return not coalesce(v_in_use, false);
end;
$$;

revoke all on function private.user_recipe_image_unused(text) from public, anon, authenticated;
grant execute on function private.user_recipe_image_unused(text) to authenticated;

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
            select 1 from public.recipes r
            where r.image_url is not null
              and private.extract_recipe_image_object_path(r.image_url) = old.name
        ) into v_in_use;
        if coalesce(v_in_use, false) then
            raise exception 'Ảnh đang được công thức tham chiếu; không được xóa.' using errcode = '23503';
        end if;
    end if;
    return old;
end;
$$;

drop policy if exists yumie_recipe_images_delete_guard on storage.objects;
create policy yumie_recipe_images_delete_guard on storage.objects as restrictive for delete to authenticated
using (
    bucket_id <> 'recipe-images'
    or private.recipe_image_unused(name)
    or private.user_recipe_image_unused(name)
);

delete from storage.buckets
where id = 'user-recipe-images'
  and not exists (select 1 from storage.objects where bucket_id = 'user-recipe-images');

-- ----------------------------------------------------------------------------
-- Rollback 011: Gỡ trigger khóa ghi, bảng thông tin riêng tư & helper xóa tài khoản
-- ----------------------------------------------------------------------------
drop trigger if exists yumie_00_stmt_lock_recipes_during_deletion on public.recipes;
drop trigger if exists yumie_00_block_recipes_during_deletion on public.recipes;
drop trigger if exists yumie_00_stmt_lock_ing_during_deletion on public.recipe_ingredients;
drop trigger if exists yumie_00_block_ing_during_deletion on public.recipe_ingredients;
drop trigger if exists yumie_00_stmt_lock_steps_during_deletion on public.recipe_steps;
drop trigger if exists yumie_00_block_steps_during_deletion on public.recipe_steps;
drop trigger if exists yumie_00_stmt_lock_favorites_during_deletion on public.favorites;
drop trigger if exists yumie_00_block_favorites_during_deletion on public.favorites;
drop trigger if exists yumie_00_stmt_lock_profiles_during_deletion on public.profiles;
drop trigger if exists yumie_00_block_profiles_during_deletion on public.profiles;
drop trigger if exists yumie_00_stmt_lock_private_details_during_deletion on public.user_private_details;
drop trigger if exists yumie_00_block_private_details_during_deletion on public.user_private_details;
drop trigger if exists yumie_00_stmt_lock_catalog_ing_during_deletion on public.ingredients;
drop trigger if exists yumie_00_block_catalog_ing_during_deletion on public.ingredients;
drop function if exists private.block_writes_stmt_during_account_deletion();
drop function if exists private.block_writes_during_account_deletion();

drop function if exists public.service_reconcile_deleted_auth_jobs(integer);
drop function if exists public.service_begin_reconcile_deletion_job(uuid, uuid);
drop function if exists public.service_list_incomplete_deletion_jobs(integer, integer);
drop function if exists public.service_set_deletion_job_status(uuid, text, text, uuid, text);
drop function if exists public.service_set_deletion_job_status(uuid, text, text);
drop function if exists public.service_verify_deletable_image_paths(uuid, uuid, jsonb);
drop function if exists public.service_collect_and_detach_account_data(uuid, uuid);
drop function if exists public.service_collect_and_detach_account_data(uuid);
drop function if exists public.service_begin_account_deletion(uuid, uuid, boolean, integer);
drop trigger if exists yumie_user_private_details_updated_at on public.user_private_details;
drop function if exists private.touch_user_private_details_updated_at();
drop table if exists public.user_private_details;
drop function if exists private.detach_user_recipe_images_and_delete_data(uuid);
drop function if exists private.collect_user_recipe_image_paths(uuid);
drop function if exists private.is_strict_owned_user_image(uuid, text, text);
drop function if exists private.is_account_deletion_active_now(uuid);
drop function if exists private.is_account_deletion_active(uuid);
drop function if exists private.storage_origin_host();
drop table if exists private.account_deletion_jobs;
drop function if exists public.update_my_account_info(text, text, date);

-- ----------------------------------------------------------------------------
-- Rollback 010: Gỡ trigger/RPC mới, chuyển an toàn dữ liệu Private & Removed,
--               khôi phục đầy đủ RLS Schema V2 + trigger/RPC bản 001 + 007
-- ----------------------------------------------------------------------------
drop trigger if exists yumie_guard_published_ingredients_integrity on public.recipe_ingredients;
drop trigger if exists yumie_guard_published_steps_integrity on public.recipe_steps;
drop trigger if exists yumie_guard_published_recipe_self_integrity on public.recipes;
drop function if exists private.enforce_published_recipe_children_integrity();
drop function if exists private.enforce_published_recipe_parent_integrity();

drop function if exists public.search_public_recipes(text, text, text, text, text, text, boolean, integer, integer);
drop function if exists public.search_recipe_suggestions(text, integer);
drop function if exists public.get_public_recipe_author(uuid);
drop function if exists public.get_public_community_feed(timestamptz, uuid, integer);
drop function if exists public.admin_list_removed_community_recipes(integer);
drop function if exists public.admin_remove_public_recipe(uuid, timestamptz, text);
drop function if exists public.user_set_recipe_visibility(uuid, text, timestamptz);

drop index if exists public.recipes_community_public_feed_idx;
drop index if exists public.recipes_public_catalog_idx;
drop index if exists public.recipes_title_norm_idx;
drop index if exists public.ingredients_name_norm_idx;
drop function if exists private.normalize_vi(text);

-- QUAN TRỌNG: Đưa mọi công thức Private hoặc Removed về trạng thái không công khai
-- TRƯỚC KHI gỡ bỏ cột visibility để không bao giờ rò rỉ Private/Removed thành Public!
do $$
begin
    if exists (
        select 1 from information_schema.columns
        where table_schema = 'public' and table_name = 'recipes' and column_name = 'visibility'
    ) then
        -- Công thức published + private -> chuyển về draft (ẩn khỏi anon & user B)
        update public.recipes
        set status = 'draft'
        where status = 'published'
          and visibility = 'private';

        -- Đề phòng bản ghi visibility = private ở trạng thái bất kỳ khác
        update public.recipes
        set status = 'draft'
        where visibility = 'private'
          and status not in ('draft', 'pending', 'rejected', 'removed');
    end if;
end;
$$;

update public.recipes
set status = 'rejected'
where status = 'removed';

-- Tháo bỏ toàn bộ RLS Phase 9 phụ thuộc các cột visibility/published_at/removed_* TRƯỚC KHI drop column
drop policy if exists recipes_read_public on public.recipes;
drop policy if exists recipes_read_private_or_admin on public.recipes;
drop policy if exists recipes_read_own on public.recipes;
drop policy if exists recipes_read_admin_wiki on public.recipes;
drop policy if exists recipes_insert_admin_wiki on public.recipes;
drop policy if exists recipes_insert_owner on public.recipes;
drop policy if exists recipes_update_admin_wiki on public.recipes;
drop policy if exists recipes_update_owner on public.recipes;
drop policy if exists recipes_delete_admin_wiki on public.recipes;
drop policy if exists recipes_delete_owner on public.recipes;

drop policy if exists recipe_ingredients_read on public.recipe_ingredients;
drop policy if exists recipe_ingredients_insert on public.recipe_ingredients;
drop policy if exists recipe_ingredients_update on public.recipe_ingredients;
drop policy if exists recipe_ingredients_delete on public.recipe_ingredients;

drop policy if exists recipe_steps_read on public.recipe_steps;
drop policy if exists recipe_steps_insert on public.recipe_steps;
drop policy if exists recipe_steps_update on public.recipe_steps;
drop policy if exists recipe_steps_delete on public.recipe_steps;

drop policy if exists favorites_read_own on public.favorites;

alter table public.recipes
    drop constraint if exists recipes_removed_audit_check,
    drop constraint if exists recipes_visibility_consistency_check,
    drop constraint if exists recipes_visibility_check,
    drop constraint if exists recipes_status_check;

alter table public.recipes
    drop column if exists visibility,
    drop column if exists published_at,
    drop column if exists moderation_note,
    drop column if exists removed_at,
    drop column if exists removed_by;

alter table public.recipes
    add constraint recipes_status_check check (status in ('draft','pending','published','rejected'));

-- Khôi phục toàn bộ RLS Schema V2 trên recipes, recipe_ingredients, recipe_steps, favorites
create policy recipes_read_public on public.recipes for select to anon, authenticated
    using (status = 'published');
create policy recipes_read_private_or_admin on public.recipes for select to authenticated
    using (owner_id = (select auth.uid()) or (select private.is_admin()));
create policy recipes_insert_admin on public.recipes for insert to authenticated
    with check ((select private.is_admin()));
create policy recipes_insert_owner_draft on public.recipes for insert to authenticated
    with check (owner_id = (select auth.uid()) and source_type = 'user' and status = 'draft');
create policy recipes_update_admin on public.recipes for update to authenticated
    using ((select private.is_admin())) with check ((select private.is_admin()));
create policy recipes_update_own_unpublished on public.recipes for update to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user' and status in ('draft','rejected'))
    with check (owner_id = (select auth.uid()) and source_type = 'user' and status in ('draft','pending'));
create policy recipes_delete_admin on public.recipes for delete to authenticated
    using ((select private.is_admin()));
create policy recipes_delete_own_draft on public.recipes for delete to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user' and status in ('draft','rejected'));

create policy recipe_ingredients_read on public.recipe_ingredients for select to anon, authenticated
    using (exists (
        select 1 from public.recipes r where r.id = recipe_id
    ));
create policy recipe_ingredients_insert on public.recipe_ingredients for insert to authenticated
    with check ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));
create policy recipe_ingredients_update on public.recipe_ingredients for update to authenticated
    using ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ))
    with check ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));
create policy recipe_ingredients_delete on public.recipe_ingredients for delete to authenticated
    using ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));

create policy recipe_steps_read on public.recipe_steps for select to anon, authenticated
    using (exists (
        select 1 from public.recipes r where r.id = recipe_id
    ));
create policy recipe_steps_insert on public.recipe_steps for insert to authenticated
    with check ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));
create policy recipe_steps_update on public.recipe_steps for update to authenticated
    using ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ))
    with check ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));
create policy recipe_steps_delete on public.recipe_steps for delete to authenticated
    using ((select private.is_admin()) or exists (
        select 1 from public.recipes r
        where r.id = recipe_id and r.owner_id = (select auth.uid())
          and r.source_type = 'user' and r.status in ('draft','rejected')
    ));

-- Bảo đảm Favorites hoạt động đúng V2 & không lộ công thức không có quyền đọc
create policy favorites_read_own on public.favorites for select to authenticated
    using (
        user_id = (select auth.uid())
        and exists (select 1 from public.recipes r where r.id = recipe_id)
    );
drop policy if exists favorites_insert_own on public.favorites;
create policy favorites_insert_own on public.favorites for insert to authenticated
    with check (
        user_id = (select auth.uid())
        and exists (select 1 from public.recipes r where r.id = recipe_id)
    );
drop policy if exists favorites_delete_own on public.favorites;
create policy favorites_delete_own on public.favorites for delete to authenticated
    using (user_id = (select auth.uid()));

-- Gỡ bỏ chữ ký 010 của user_save_recipe & admin_save_recipe
drop function if exists public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb, text, text
);
drop function if exists public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb, text
);
drop function if exists private.acquire_user_write_guard();

-- Khôi phục private.guard_user_recipe_write bản Phase 8 (007)
create or replace function private.guard_user_recipe_write()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_img text;
    v_path text;
begin
    if current_user not in ('authenticated', 'anon') then
        return new;
    end if;

    if coalesce(private.is_admin(), false) then
        return new;
    end if;

    if v_uid is null then
        raise exception 'Yêu cầu xác thực để ghi công thức.' using errcode = '42501';
    end if;

    if new.owner_id is distinct from v_uid or new.source_type is distinct from 'user' then
        raise exception 'Không được thay đổi chủ sở hữu hoặc nguồn công thức.' using errcode = '42501';
    end if;

    if new.status not in ('draft', 'pending') then
        raise exception 'Người dùng thường không có quyền tự xuất bản công thức.' using errcode = '42501';
    end if;

    if tg_op = 'UPDATE' then
        if old.owner_id is distinct from v_uid or old.source_type is distinct from 'user'
           or old.status not in ('draft', 'rejected') then
            raise exception 'Chỉ được chỉnh sửa công thức cá nhân ở trạng thái Nháp hoặc Bị từ chối.'
                using errcode = '42501';
        end if;
    end if;

    v_clean_img := nullif(btrim(coalesce(new.image_url, '')), '');
    if v_clean_img is not null then
        if tg_op = 'INSERT' or v_clean_img is distinct from nullif(btrim(coalesce(old.image_url, '')), '') then
            if v_clean_img !~ '^https?://[^/]+/storage/v1/object/public/recipe-images/' then
                raise exception 'URL ảnh công thức phải thuộc kho lưu trữ Yumie Storage hợp lệ.'
                    using errcode = '22023';
            end if;
            v_path := private.extract_recipe_image_object_path(v_clean_img);
            if v_path is null or v_path !~ (
                '^users/'
                || v_uid::text
                || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
            ) then
                raise exception 'Không được gắn ảnh ngoài thư mục riêng của tài khoản hiện tại.'
                    using errcode = '42501';
            end if;
            perform private.verify_and_lock_user_recipe_image(v_clean_img);
        end if;
    end if;

    if new.status = 'pending' then
        perform 1 from public.recipe_ingredients where recipe_id = new.id;
        if not found then
            raise exception 'Công thức gửi duyệt phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = new.id;
        if not found then
            raise exception 'Công thức gửi duyệt phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    return new;
end;
$$;

-- Khôi phục public.user_save_recipe bản Phase 8 (18 tham số, SQLSTATE PT409)
create or replace function public.user_save_recipe(
    p_recipe_id uuid default null,
    p_expected_updated_at timestamptz default null,
    p_title text default '',
    p_description text default null,
    p_image_url text default null,
    p_prep_minutes integer default null,
    p_cook_minutes integer default null,
    p_servings integer default null,
    p_difficulty text default 'de',
    p_meal_types text[] default array['trua']::text[],
    p_dish_type text default 'mon_man',
    p_is_soup boolean default false,
    p_cost_level text default 'vua',
    p_tips text default null,
    p_time_is_estimate boolean default false,
    p_status text default 'draft',
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_recipe_id uuid;
    v_existing_owner uuid;
    v_existing_source_type text;
    v_existing_status text;
    v_existing_updated_at timestamptz;
    v_existing_image_url text;
    v_final_updated_at timestamptz;
    v_target_status text := lower(btrim(coalesce(p_status, 'draft')));
    v_clean_title text := btrim(coalesce(p_title, ''));
    v_clean_image_url text := nullif(btrim(coalesce(p_image_url, '')), '');
    v_ing jsonb;
    v_step jsonb;
    v_ing_id uuid;
    v_ing_name text;
    v_ing_group text;
    v_qty_text text;
    v_step_instruction text;
    v_pos integer := 0;
    v_step_num integer := 0;
begin
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để lưu công thức cá nhân.' using errcode = '42501';
    end if;

    if v_target_status not in ('draft', 'pending') then
        raise exception 'Người dùng chỉ được lưu nháp (draft) hoặc gửi duyệt (pending).' using errcode = '42501';
    end if;

    if char_length(v_clean_title) < 2 then
        raise exception 'Tên món ăn phải có ít nhất 2 ký tự.' using errcode = '22023';
    end if;

    if p_ingredients is null or jsonb_typeof(p_ingredients) <> 'array' then
        raise exception 'Danh sách nguyên liệu phải là mảng JSON hợp lệ.' using errcode = '22023';
    end if;

    if p_steps is null or jsonb_typeof(p_steps) <> 'array' then
        raise exception 'Danh sách bước chế biến phải là mảng JSON hợp lệ.' using errcode = '22023';
    end if;

    if jsonb_array_length(p_ingredients) > 100 or jsonb_array_length(p_steps) > 100 then
        raise exception 'Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.' using errcode = '22023';
    end if;

    if v_target_status = 'pending' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức gửi duyệt phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức gửi duyệt phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
    end if;

    if p_expected_updated_at is null then
        v_recipe_id := coalesce(p_recipe_id, gen_random_uuid());
        if v_clean_image_url is not null then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;
        begin
            insert into public.recipes (
                id, owner_id, title, description, image_url,
                prep_minutes, cook_minutes, servings, difficulty,
                meal_types, dish_type, is_soup, cost_level,
                tips, time_is_estimate, source_type, status
            )
            values (
                v_recipe_id, v_uid, v_clean_title,
                nullif(btrim(coalesce(p_description, '')), ''), v_clean_image_url,
                p_prep_minutes, p_cook_minutes, p_servings,
                nullif(btrim(coalesce(p_difficulty, '')), ''), p_meal_types,
                coalesce(nullif(btrim(coalesce(p_dish_type, '')), ''), 'mon_man'),
                coalesce(p_is_soup, false),
                nullif(btrim(coalesce(p_cost_level, '')), ''),
                nullif(btrim(coalesce(p_tips, '')), ''),
                coalesce(p_time_is_estimate, false), 'user', 'draft'
            );
        exception
            when unique_violation then
                raise exception 'Công thức với mã thao tác này đã tồn tại trên máy chủ. Vui lòng đối chiếu và tải lại dữ liệu trước khi lưu tiếp.'
                    using errcode = 'PT409';
        end;
    else
        if p_recipe_id is null then
            raise exception 'Thiếu mã công thức cần cập nhật.' using errcode = '22023';
        end if;

        select r.owner_id, r.source_type, r.status, r.updated_at, r.image_url
        into v_existing_owner, v_existing_source_type, v_existing_status, v_existing_updated_at, v_existing_image_url
        from public.recipes r
        where r.id = p_recipe_id
        for update;

        if not found then
            raise exception 'Không tìm thấy công thức cần chỉnh sửa hoặc công thức đã bị xóa.' using errcode = 'P0002';
        end if;

        if v_existing_owner is distinct from v_uid or v_existing_source_type <> 'user' then
            raise exception 'Bạn không có quyền chỉnh sửa công thức này.' using errcode = '42501';
        end if;

        if v_existing_status not in ('draft', 'rejected') then
            raise exception 'Chỉ được chỉnh sửa công thức đang ở trạng thái Nháp hoặc Bị từ chối.' using errcode = '42501';
        end if;

        if v_existing_updated_at is distinct from p_expected_updated_at then
            raise exception 'Công thức đã thay đổi kể từ lúc bạn mở biểu mẫu. Vui lòng tải lại dữ liệu mới nhất.' using errcode = 'PT409';
        end if;

        if v_clean_image_url is not null
           and v_clean_image_url is distinct from nullif(btrim(coalesce(v_existing_image_url, '')), '') then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;

        v_recipe_id := p_recipe_id;
        delete from public.recipe_ingredients where recipe_id = v_recipe_id;
        delete from public.recipe_steps where recipe_id = v_recipe_id;

        update public.recipes
        set
            title = v_clean_title,
            description = nullif(btrim(coalesce(p_description, '')), ''),
            image_url = v_clean_image_url,
            prep_minutes = p_prep_minutes,
            cook_minutes = p_cook_minutes,
            servings = p_servings,
            difficulty = nullif(btrim(coalesce(p_difficulty, '')), ''),
            meal_types = p_meal_types,
            dish_type = coalesce(nullif(btrim(coalesce(p_dish_type, '')), ''), 'mon_man'),
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = 'draft'
        where id = v_recipe_id;
    end if;

    for v_ing in select value from jsonb_array_elements(p_ingredients)
    loop
        v_pos := v_pos + 1;
        v_ing_id := nullif(btrim(coalesce(v_ing ->> 'ingredient_id', '')), '')::uuid;
        v_ing_name := regexp_replace(btrim(coalesce(v_ing ->> 'ingredient_name', '')), '\s+', ' ', 'g');
        v_qty_text := btrim(coalesce(v_ing ->> 'quantity_text', ''));
        v_ing_group := coalesce(nullif(btrim(coalesce(v_ing ->> 'ingredient_group', '')), ''), 'khac');

        if v_qty_text = '' then
            raise exception 'Định lượng nguyên liệu thứ % không được để trống.', v_pos using errcode = '22023';
        end if;
        if v_ing_group not in ('trung','thit','ca','rau','dau_hu','ca_chua','ga','mi_bun','khac') then
            v_ing_group := 'khac';
        end if;

        if v_ing_id is null then
            if char_length(v_ing_name) < 2 or char_length(v_ing_name) > 80 then
                raise exception 'Tên nguyên liệu mới thứ % phải từ 2 đến 80 ký tự.', v_pos using errcode = '22023';
            end if;
            select i.id into v_ing_id
            from public.ingredients i
            where lower(regexp_replace(btrim(i.name), '\s+', ' ', 'g')) = lower(v_ing_name)
            limit 1;
            if v_ing_id is null then
                insert into public.ingredients (name, ingredient_group, created_by)
                values (v_ing_name, v_ing_group, v_uid)
                on conflict do nothing
                returning id into v_ing_id;
                if v_ing_id is null then
                    select i.id into v_ing_id
                    from public.ingredients i
                    where lower(regexp_replace(btrim(i.name), '\s+', ' ', 'g')) = lower(v_ing_name)
                    limit 1;
                end if;
            end if;
        end if;

        insert into public.recipe_ingredients (
            recipe_id, ingredient_id, quantity_text, note, is_optional, position
        )
        values (
            v_recipe_id, v_ing_id, v_qty_text,
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false), v_pos
        );
    end loop;

    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        v_step_instruction := btrim(coalesce(v_step ->> 'instruction', ''));
        if char_length(v_step_instruction) < 10 then
            raise exception 'Bước thứ % phải mô tả tối thiểu 10 ký tự.', v_step_num using errcode = '22023';
        end if;
        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values (
            v_recipe_id, v_step_num,
            nullif(btrim(coalesce(v_step ->> 'title', '')), ''), v_step_instruction
        );
    end loop;

    if v_target_status = 'pending' then
        update public.recipes set status = 'pending' where id = v_recipe_id;
    end if;

    select r.updated_at, r.status
    into v_final_updated_at, v_target_status
    from public.recipes r where r.id = v_recipe_id;

    return jsonb_build_object(
        'id', v_recipe_id,
        'updated_at', v_final_updated_at,
        'status', v_target_status
    );
end;
$$;

revoke all on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
) from public, anon, authenticated;

grant execute on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
) to authenticated;

-- Khôi phục public.admin_save_recipe bản Phase 4/8 (25 tham số)
create or replace function public.admin_save_recipe(
    p_recipe_id uuid default null,
    p_title text default '',
    p_description text default null,
    p_image_url text default null,
    p_prep_minutes integer default null,
    p_cook_minutes integer default null,
    p_servings integer default null,
    p_difficulty text default null,
    p_meal_types text[] default array['trua', 'toi']::text[],
    p_dish_type text default 'mon_man',
    p_is_soup boolean default false,
    p_cost_level text default null,
    p_tips text default null,
    p_time_is_estimate boolean default false,
    p_source_type text default 'user',
    p_status text default 'draft',
    p_source_url text default null,
    p_source_author text default null,
    p_source_license text default null,
    p_source_changes text default null,
    p_image_source_url text default null,
    p_image_author text default null,
    p_image_license text default null,
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_recipe_id uuid;
    v_owner_id uuid;
    v_existing_owner uuid;
    v_existing_source_type text;
    v_ing jsonb;
    v_step jsonb;
    v_pos integer := 0;
    v_step_num integer := 0;
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.' using errcode = '42501';
    end if;
    if p_ingredients is null or jsonb_typeof(p_ingredients) <> 'array' then
        raise exception 'Danh sách nguyên liệu phải là mảng JSON hợp lệ.' using errcode = '22023';
    end if;
    if p_steps is null or jsonb_typeof(p_steps) <> 'array' then
        raise exception 'Danh sách bước chế biến phải là mảng JSON hợp lệ.' using errcode = '22023';
    end if;
    if p_source_type is null or p_source_type not in ('wiki', 'user') then
        raise exception 'Nguồn công thức không hợp lệ.' using errcode = '22023';
    end if;
    if p_status is null or p_status not in ('draft', 'pending', 'published', 'rejected') then
        raise exception 'Trạng thái công thức không hợp lệ.' using errcode = '22023';
    end if;
    if jsonb_array_length(p_ingredients) > 100 or jsonb_array_length(p_steps) > 100 then
        raise exception 'Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.' using errcode = '22023';
    end if;
    if p_status = 'published' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
    end if;

    if p_recipe_id is null then
        if p_source_type = 'wiki' then
            v_owner_id := null;
        else
            v_owner_id := (select auth.uid());
        end if;
    else
        select r.owner_id, r.source_type
        into v_existing_owner, v_existing_source_type
        from public.recipes r
        where r.id = p_recipe_id
        for update;
        if not found then
            raise exception 'Không tìm thấy công thức cần cập nhật.' using errcode = 'P0002';
        end if;
        if p_source_type is distinct from v_existing_source_type then
            raise exception 'Không được thay đổi nguồn của công thức đã tạo.' using errcode = '22023';
        end if;
        v_owner_id := v_existing_owner;
    end if;

    if p_recipe_id is null then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            v_owner_id, btrim(coalesce(p_title, '')),
            nullif(btrim(coalesce(p_description, '')), ''),
            nullif(btrim(coalesce(p_image_url, '')), ''),
            p_prep_minutes, p_cook_minutes, p_servings,
            nullif(btrim(coalesce(p_difficulty, '')), ''), p_meal_types, p_dish_type,
            coalesce(p_is_soup, false),
            nullif(btrim(coalesce(p_cost_level, '')), ''),
            nullif(btrim(coalesce(p_tips, '')), ''),
            coalesce(p_time_is_estimate, false), p_source_type, p_status,
            nullif(btrim(coalesce(p_source_url, '')), ''),
            nullif(btrim(coalesce(p_source_author, '')), ''),
            nullif(btrim(coalesce(p_source_license, '')), ''),
            nullif(btrim(coalesce(p_source_changes, '')), ''),
            nullif(btrim(coalesce(p_image_source_url, '')), ''),
            nullif(btrim(coalesce(p_image_author, '')), ''),
            nullif(btrim(coalesce(p_image_license, '')), '')
        )
        returning id into v_recipe_id;
    else
        update public.recipes
        set
            title = btrim(coalesce(p_title, '')),
            description = nullif(btrim(coalesce(p_description, '')), ''),
            image_url = nullif(btrim(coalesce(p_image_url, '')), ''),
            prep_minutes = p_prep_minutes,
            cook_minutes = p_cook_minutes,
            servings = p_servings,
            difficulty = nullif(btrim(coalesce(p_difficulty, '')), ''),
            meal_types = p_meal_types,
            dish_type = p_dish_type,
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = p_status,
            source_url = nullif(btrim(coalesce(p_source_url, '')), ''),
            source_author = nullif(btrim(coalesce(p_source_author, '')), ''),
            source_license = nullif(btrim(coalesce(p_source_license, '')), ''),
            source_changes = nullif(btrim(coalesce(p_source_changes, '')), ''),
            image_source_url = nullif(btrim(coalesce(p_image_source_url, '')), ''),
            image_author = nullif(btrim(coalesce(p_image_author, '')), ''),
            image_license = nullif(btrim(coalesce(p_image_license, '')), '')
        where id = p_recipe_id
        returning id into v_recipe_id;

        if v_recipe_id is null then
            raise exception 'Không tìm thấy công thức cần cập nhật.' using errcode = 'P0002';
        end if;
        delete from public.recipe_ingredients where recipe_id = v_recipe_id;
        delete from public.recipe_steps where recipe_id = v_recipe_id;
    end if;

    for v_ing in select value from jsonb_array_elements(p_ingredients)
    loop
        v_pos := v_pos + 1;
        insert into public.recipe_ingredients (
            recipe_id, ingredient_id, quantity_text, note, is_optional, position
        )
        values (
            v_recipe_id, (v_ing ->> 'ingredient_id')::uuid,
            btrim(coalesce(v_ing ->> 'quantity_text', '')),
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false), v_pos
        );
    end loop;

    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values (
            v_recipe_id, v_step_num,
            nullif(btrim(coalesce(v_step ->> 'title', '')), ''),
            btrim(coalesce(v_step ->> 'instruction', ''))
        );
    end loop;

    return v_recipe_id;
end;
$$;

revoke all on function public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb
) from public, anon, authenticated;

grant execute on function public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb
) to authenticated;

-- Khôi phục public.admin_review_recipe bản Phase 8 (007, SQLSTATE PT409)
create or replace function public.admin_review_recipe(
    p_recipe_id uuid,
    p_decision text,
    p_expected_updated_at timestamptz
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_recipe public.recipes%rowtype;
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.' using errcode = '42501';
    end if;
    if p_decision is null or p_decision not in ('published', 'rejected') then
        raise exception 'Quyết định duyệt không hợp lệ.' using errcode = '22023';
    end if;

    select r.* into v_recipe from public.recipes r where r.id = p_recipe_id for update;
    if not found then
        raise exception 'Không tìm thấy công thức.' using errcode = 'P0002';
    end if;
    if v_recipe.status <> 'pending' or p_expected_updated_at is null
       or v_recipe.updated_at is distinct from p_expected_updated_at then
        raise exception 'Công thức đã thay đổi hoặc đã được xử lý. Vui lòng tải lại.' using errcode = 'PT409';
    end if;

    if p_decision = 'published' then
        perform 1 from public.recipe_ingredients where recipe_id = p_recipe_id for share;
        if not found then
            raise exception 'Công thức xuất bản phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = p_recipe_id for share;
        if not found then
            raise exception 'Công thức xuất bản phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
    end if;

    update public.recipes set status = p_decision where id = p_recipe_id;
    return p_recipe_id;
end;
$$;

revoke all on function public.admin_review_recipe(uuid, text, timestamptz) from public, anon, authenticated;
grant execute on function public.admin_review_recipe(uuid, text, timestamptz) to authenticated;

-- ----------------------------------------------------------------------------
-- Rollback 009: Xóa cột category & index
-- ----------------------------------------------------------------------------
drop index if exists public.recipes_category_idx;
alter table public.recipes
    drop constraint if exists recipes_category_check,
    drop column if exists category;

commit;

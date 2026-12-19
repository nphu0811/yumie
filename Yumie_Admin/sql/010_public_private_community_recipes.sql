-- ============================================================================
-- YUMIE — SQL MIGRATION 010: PUBLIC / PRIVATE COMMUNITY RECIPES,
-- COMMUNITY NEWS FEED, VIETNAMESE SEARCH & ADMIN MODERATION (NO PRE-APPROVAL)
-- ============================================================================
-- Mục đích (Phase 9.1 + Phase 9.2 + Phase 8.4 Explore/Search):
-- 1. Bỏ cơ chế duyệt trước (pre-approval):
--    - Thêm visibility ('private' mặc định | 'public'), published_at,
--      moderation_note, removed_at, removed_by trên public.recipes.
--    - Mở rộng status ('draft', 'pending', 'published', 'rejected', 'removed').
--    - Chuyển dữ liệu hiện có an toàn:
--        * Wiki published -> published + public (published_at = created_at)
--        * User published -> published + public (published_at = updated_at/created_at)
--        * User pending   -> published + private (published_at = null)
--        * Draft/Rejected -> giữ nguyên status + private (published_at = null)
-- 2. Siết RLS tuyệt đối cho Private / Removed / Admin:
--    - User khác VÀ Admin bị chặn đọc/sửa/xóa công thức Private/Draft/Rejected/Removed.
--    - Admin chỉ tạo/sửa/xóa công thức Wiki (source_type = 'wiki'), bị chặn sửa
--      hoặc xóa công thức cộng đồng; chỉ gỡ công thức Public vi phạm qua
--      RPC admin_remove_public_recipe (PT409 optimistic lock).
--    - Chủ sở hữu bị chặn tự mở lại Công khai đối với công thức đã bị 'removed'.
-- 3. Bổ sung helper chuẩn hóa tiếng Việt có/không dấu + RPC:
--    - get_public_community_feed (chỉ Community Public, keyset cursor, không lộ
--      email/SĐT/ngày sinh)
--    - get_public_recipe_author (tên + avatar công khai của món Community Public)
--    - search_recipe_suggestions (gợi ý thật từ tên món & nguyên liệu công khai)
--    - search_public_recipes (tìm Wiki + Community Public, AND nhiều nhóm bộ lọc,
--      NULL total_minutes không bao giờ coi là 0)
--    - admin_remove_public_recipe & admin_list_removed_community_recipes
--    - Xóa RPC duyệt cũ public.admin_review_recipe.
-- ============================================================================

begin;

-- 1. Mở rộng cột và ràng buộc trên public.recipes
alter table public.recipes
    add column if not exists visibility text,
    add column if not exists published_at timestamptz,
    add column if not exists moderation_note text,
    add column if not exists removed_at timestamptz,
    add column if not exists removed_by uuid references auth.users(id) on delete set null;

-- Gỡ check constraint status cũ một cách an toàn bất kể tên tự sinh
do $$
declare
    v_conname text;
begin
    for v_conname in
        select c.conname
        from pg_constraint c
        where c.conrelid = 'public.recipes'::regclass
          and c.contype = 'c'
          and pg_get_constraintdef(c.oid) like '%status%'
          and c.conname not like '%visibility%'
          and c.conname not like '%removed%'
          and c.conname not like '%wiki%'
    loop
        execute format('alter table public.recipes drop constraint if exists %I', v_conname);
    end loop;
end;
$$;

alter table public.recipes
    drop constraint if exists recipes_status_check;
alter table public.recipes
    add constraint recipes_status_check check (
        status in ('draft', 'pending', 'published', 'rejected', 'removed')
    );

-- Di chuyển dữ liệu CHỈ cho bản ghi thuộc schema cũ (visibility IS NULL) hoặc pending cũ.
-- Chạy lại migration trên dữ liệu đã nâng cấp sẽ giữ nguyên visibility, published_at,
-- trạng thái Private / Removed, UUID và toàn bộ dữ liệu liên quan.
update public.recipes
set
    status = case
        when source_type = 'user' and status = 'pending' then 'published'
        else status
    end,
    visibility = case
        when source_type = 'user' and status = 'pending' then 'private'
        when visibility is not null then visibility
        when status = 'published' then 'public'
        else 'private'
    end,
    published_at = case
        when source_type = 'user' and status = 'pending' then null
        when visibility is not null then published_at
        when status = 'published' then coalesce(
            published_at,
            case when source_type = 'wiki' then created_at else coalesce(updated_at, created_at) end,
            now()
        )
        else null
    end
where visibility is null
   or (source_type = 'user' and status = 'pending');

-- Chỉ sửa bản ghi thực sự bị lệch ràng buộc nhất quán (không đụng bản ghi hợp lệ để tránh đổi updated_at / published_at)
update public.recipes
set
    visibility = case
        when status <> 'published' then 'private'
        else coalesce(visibility, 'private')
    end,
    published_at = case
        when coalesce(visibility, 'private') = 'public' and status = 'published'
            then coalesce(published_at, created_at, now())
        else null
    end
where visibility is null
   or (visibility = 'public' and (status <> 'published' or published_at is null))
   or (visibility = 'private' and published_at is not null)
   or (status <> 'published' and visibility <> 'private');

alter table public.recipes
    alter column visibility set default 'private';
alter table public.recipes
    alter column visibility set not null;

alter table public.recipes
    drop constraint if exists recipes_visibility_check;
alter table public.recipes
    add constraint recipes_visibility_check check (visibility in ('private', 'public'));

alter table public.recipes
    drop constraint if exists recipes_visibility_consistency_check;
alter table public.recipes
    add constraint recipes_visibility_consistency_check check (
        (visibility = 'public' and status = 'published' and published_at is not null)
        or (visibility = 'private' and published_at is null)
    );

alter table public.recipes
    drop constraint if exists recipes_removed_audit_check;
alter table public.recipes
    add constraint recipes_removed_audit_check check (
        status <> 'removed' or visibility = 'private'
    );

-- 2. Hàm chuẩn hóa tiếng Việt (thuần SQL, không phụ thuộc extension ngoài)
create or replace function private.normalize_vi(p_text text)
returns text
language sql
immutable
security invoker
set search_path = ''
as $$
    select regexp_replace(
        btrim(
            translate(
                lower(coalesce(p_text, '')),
                'àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ',
                'aaaaaaaaaaaaaaaaaeeeeeeeeeeeiiiiiooooooooooooooooouuuuuuuuuuuyyyyyd'
            )
        ),
        '\s+',
        ' ',
        'g'
    );
$$;

revoke all on function private.normalize_vi(text) from public;
grant usage on schema private to anon, authenticated;
grant execute on function private.normalize_vi(text) to anon, authenticated;

-- Chỉ mục phục vụ News Feed, lọc công khai và tìm kiếm không dấu
create index if not exists recipes_community_public_feed_idx
    on public.recipes (published_at desc, id desc)
    where source_type = 'user' and status = 'published' and visibility = 'public';

create index if not exists recipes_public_catalog_idx
    on public.recipes (status, visibility, category, dish_type, total_minutes);

create index if not exists recipes_title_norm_idx
    on public.recipes (private.normalize_vi(title));

create index if not exists ingredients_name_norm_idx
    on public.ingredients (private.normalize_vi(name));

-- 3. Cập nhật trigger guard_user_recipe_write cho quy trình Public/Private & chặn tự gỡ Removed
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
    v_prev_status text;
    v_prev_vis text;
begin
    if current_user not in ('authenticated', 'anon') then
        return new;
    end if;

    -- Cho phép Admin thao tác CHỈ với Wiki; từ chối trực tiếp mọi ghi đè của Admin lên món user
    if coalesce(private.is_admin(), false) then
        if new.source_type is distinct from 'wiki' then
            raise exception 'Admin chỉ được quản lý công thức Wiki; không được sửa công thức của người dùng.'
                using errcode = '42501';
        end if;
        if tg_op = 'UPDATE' and old.source_type is distinct from 'wiki' then
            raise exception 'Admin chỉ được quản lý công thức Wiki; công thức cộng đồng chỉ được gỡ vi phạm qua RPC chuyên biệt.'
                using errcode = '42501';
        end if;
        if new.status = 'published' then
            new.visibility := 'public';
            new.published_at := coalesce(new.published_at, case when tg_op = 'UPDATE' then old.published_at else null end, now());
        else
            new.visibility := 'private';
            new.published_at := null;
        end if;
        return new;
    end if;

    if v_uid is null then
        raise exception 'Yêu cầu xác thực để ghi công thức.' using errcode = '42501';
    end if;

    if new.owner_id is distinct from v_uid or new.source_type is distinct from 'user' then
        raise exception 'Không được thay đổi chủ sở hữu hoặc nguồn công thức.' using errcode = '42501';
    end if;

    if new.status not in ('draft', 'published') then
        raise exception 'Trạng thái công thức cá nhân không hợp lệ.' using errcode = '42501';
    end if;

    if new.visibility not in ('private', 'public') then
        raise exception 'Chế độ hiển thị công thức phải là private hoặc public.' using errcode = '22023';
    end if;

    if tg_op = 'UPDATE' then
        v_prev_status := old.status;
        v_prev_vis := old.visibility;
        if old.owner_id is distinct from v_uid or old.source_type is distinct from 'user' then
            raise exception 'Bạn không có quyền chỉnh sửa công thức này.' using errcode = '42501';
        end if;
        if v_prev_status = 'removed' then
            raise exception 'Công thức đã bị gỡ do vi phạm nên không thể chỉnh sửa hoặc đăng lại Công khai.'
                using errcode = '42501';
        end if;
        -- Chủ sở hữu không thể tự sửa dấu vết kiểm duyệt
        new.moderation_note := old.moderation_note;
        new.removed_at := old.removed_at;
        new.removed_by := old.removed_by;
    else
        new.moderation_note := null;
        new.removed_at := null;
        new.removed_by := null;
    end if;

    -- Nhất quán status/visibility/published_at
    if new.status = 'draft' then
        new.visibility := 'private';
        new.published_at := null;
    elsif new.visibility = 'public' then
        if tg_op = 'UPDATE' and v_prev_status = 'published' and v_prev_vis = 'public' and old.published_at is not null then
            new.published_at := old.published_at;
        else
            new.published_at := coalesce(new.published_at, now());
        end if;
    else
        new.published_at := null;
    end if;

    v_clean_img := nullif(btrim(coalesce(new.image_url, '')), '');
    if v_clean_img is not null then
        if tg_op = 'INSERT' or v_clean_img is distinct from nullif(btrim(coalesce(old.image_url, '')), '') then
            perform private.verify_and_lock_user_recipe_image(v_clean_img);
        end if;
    end if;

    if new.status = 'published' then
        perform 1 from public.recipe_ingredients where recipe_id = new.id;
        if not found then
            raise exception 'Công thức hoàn chỉnh phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = new.id;
        if not found then
            raise exception 'Công thức hoàn chỉnh phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    return new;
end;
$$;

-- 4. Cập nhật RLS trên recipes, recipe_ingredients, recipe_steps, favorites
drop policy if exists recipes_read_public on public.recipes;
drop policy if exists recipes_read_private_or_admin on public.recipes;
drop policy if exists recipes_read_own on public.recipes;
drop policy if exists recipes_read_admin_wiki on public.recipes;
drop policy if exists recipes_insert_admin on public.recipes;
drop policy if exists recipes_insert_owner_draft on public.recipes;
drop policy if exists recipes_insert_admin_wiki on public.recipes;
drop policy if exists recipes_insert_owner on public.recipes;
drop policy if exists recipes_update_admin on public.recipes;
drop policy if exists recipes_update_own_unpublished on public.recipes;
drop policy if exists recipes_update_admin_wiki on public.recipes;
drop policy if exists recipes_update_owner on public.recipes;
drop policy if exists recipes_delete_admin on public.recipes;
drop policy if exists recipes_delete_own_draft on public.recipes;
drop policy if exists recipes_delete_admin_wiki on public.recipes;
drop policy if exists recipes_delete_owner on public.recipes;

-- Công thức Public (Wiki hoặc Community Public) -> mọi người đều đọc được
create policy recipes_read_public on public.recipes for select to anon, authenticated
    using (status = 'published' and visibility = 'public');

-- Công thức cá nhân của chính chủ -> chỉ chủ sở hữu đọc được (kể cả Private/Draft/Rejected/Removed)
create policy recipes_read_own on public.recipes for select to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user');

-- Admin chỉ đọc thêm Wiki chưa xuất bản (Draft Wiki); KHÔNG được đọc Private/Draft/Rejected/Removed của user
create policy recipes_read_admin_wiki on public.recipes for select to authenticated
    using ((select private.is_admin()) and source_type = 'wiki');

create policy recipes_insert_admin_wiki on public.recipes for insert to authenticated
    with check ((select private.is_admin()) and source_type = 'wiki');

create policy recipes_insert_owner on public.recipes for insert to authenticated
    with check (
        owner_id = (select auth.uid())
        and source_type = 'user'
        and status in ('draft', 'published')
        and visibility in ('private', 'public')
    );

create policy recipes_update_admin_wiki on public.recipes for update to authenticated
    using ((select private.is_admin()) and source_type = 'wiki')
    with check ((select private.is_admin()) and source_type = 'wiki');

-- Giữ SELECT/FOR UPDATE thấy được dòng 'removed' của chính chủ để trigger/RPC trả lỗi 42501 rõ ràng thay vì P0002
create policy recipes_update_owner on public.recipes for update to authenticated
    using (
        owner_id = (select auth.uid())
        and source_type = 'user'
    )
    with check (
        owner_id = (select auth.uid())
        and source_type = 'user'
        and status in ('draft', 'published')
        and visibility in ('private', 'public')
    );

create policy recipes_delete_admin_wiki on public.recipes for delete to authenticated
    using ((select private.is_admin()) and source_type = 'wiki');

create policy recipes_delete_owner on public.recipes for delete to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user');

-- recipe_ingredients & recipe_steps:
-- - Người dùng chỉ được ghi trực tiếp khi công thức ở trạng thái draft/rejected (cùng khuôn khổ an toàn như V2);
--   cập nhật công thức published thực hiện qua transaction RPC user_save_recipe.
-- - Admin chỉ được thao tác trực tiếp trên công thức Wiki.
-- - Trigger ràng buộc DEFERRABLE INITIALLY DEFERRED chặn mọi giao dịch làm công thức đã xuất bản mất hết nguyên liệu/bước.
drop policy if exists recipe_ingredients_read on public.recipe_ingredients;
drop policy if exists recipe_ingredients_insert on public.recipe_ingredients;
drop policy if exists recipe_ingredients_update on public.recipe_ingredients;
drop policy if exists recipe_ingredients_delete on public.recipe_ingredients;

create policy recipe_ingredients_read on public.recipe_ingredients for select to anon, authenticated
    using (exists (
        select 1 from public.recipes r where r.id = recipe_id
    ));

create policy recipe_ingredients_insert on public.recipe_ingredients for insert to authenticated
    with check (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

create policy recipe_ingredients_update on public.recipe_ingredients for update to authenticated
    using (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ))
    with check (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

create policy recipe_ingredients_delete on public.recipe_ingredients for delete to authenticated
    using (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

drop policy if exists recipe_steps_read on public.recipe_steps;
drop policy if exists recipe_steps_insert on public.recipe_steps;
drop policy if exists recipe_steps_update on public.recipe_steps;
drop policy if exists recipe_steps_delete on public.recipe_steps;

create policy recipe_steps_read on public.recipe_steps for select to anon, authenticated
    using (exists (
        select 1 from public.recipes r where r.id = recipe_id
    ));

create policy recipe_steps_insert on public.recipe_steps for insert to authenticated
    with check (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

create policy recipe_steps_update on public.recipe_steps for update to authenticated
    using (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ))
    with check (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

create policy recipe_steps_delete on public.recipe_steps for delete to authenticated
    using (exists (
        select 1 from public.recipes r
        where r.id = recipe_id
          and (
              ((select private.is_admin()) and r.source_type = 'wiki')
              or (r.owner_id = (select auth.uid()) and r.source_type = 'user' and r.status in ('draft', 'rejected'))
          )
    ));

-- Trigger bảo toàn toàn vẹn: không công thức published nào được phép mất hết nguyên liệu hoặc bước làm
-- sau khi kết thúc giao dịch (cho phép RPC xóa+chèn lại trong 1 transaction, chặn xóa trực tiếp qua Data API).
create or replace function private.enforce_published_recipe_children_integrity()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_target_id uuid;
    v_status text;
begin
    for v_target_id in
        select distinct cid
        from (values (case when tg_op in ('DELETE', 'UPDATE') then old.recipe_id else null end),
                     (case when tg_op in ('INSERT', 'UPDATE') then new.recipe_id else null end)) as t(cid)
        where cid is not null
    loop
        select r.status into v_status
        from public.recipes r
        where r.id = v_target_id;

        if v_status = 'published' then
            if not exists (select 1 from public.recipe_ingredients ri where ri.recipe_id = v_target_id) then
                raise exception 'Công thức đã xuất bản phải có ít nhất một nguyên liệu.'
                    using errcode = '22023';
            end if;
            if not exists (select 1 from public.recipe_steps rs where rs.recipe_id = v_target_id) then
                raise exception 'Công thức đã xuất bản phải có ít nhất một bước chế biến.'
                    using errcode = '22023';
            end if;
        end if;
    end loop;
    return null;
end;
$$;

revoke all on function private.enforce_published_recipe_children_integrity() from public, anon, authenticated;

drop trigger if exists yumie_guard_published_ingredients_integrity on public.recipe_ingredients;
create constraint trigger yumie_guard_published_ingredients_integrity
    after insert or update or delete on public.recipe_ingredients
    deferrable initially deferred
    for each row
    execute function private.enforce_published_recipe_children_integrity();

drop trigger if exists yumie_guard_published_steps_integrity on public.recipe_steps;
create constraint trigger yumie_guard_published_steps_integrity
    after insert or update or delete on public.recipe_steps
    deferrable initially deferred
    for each row
    execute function private.enforce_published_recipe_children_integrity();

create or replace function private.enforce_published_recipe_parent_integrity()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_curr_status text;
begin
    select r.status into v_curr_status
    from public.recipes r
    where r.id = new.id;

    if not found or v_curr_status <> 'published' then
        return null;
    end if;

    if not exists (select 1 from public.recipe_ingredients ri where ri.recipe_id = new.id) then
        raise exception 'Công thức đã xuất bản phải có ít nhất một nguyên liệu.'
            using errcode = '22023';
    end if;
    if not exists (select 1 from public.recipe_steps rs where rs.recipe_id = new.id) then
        raise exception 'Công thức đã xuất bản phải có ít nhất một bước chế biến.'
            using errcode = '22023';
    end if;
    return null;
end;
$$;

revoke all on function private.enforce_published_recipe_parent_integrity() from public, anon, authenticated;

drop trigger if exists yumie_guard_published_recipe_self_integrity on public.recipes;
create constraint trigger yumie_guard_published_recipe_self_integrity
    after insert or update on public.recipes
    deferrable initially deferred
    for each row
    execute function private.enforce_published_recipe_parent_integrity();

-- Favorites: ẩn công thức không còn quyền xem (Private/Removed của người khác)
drop policy if exists favorites_read_own on public.favorites;
create policy favorites_read_own on public.favorites for select to authenticated
    using (
        user_id = (select auth.uid())
        and exists (
            select 1 from public.recipes r where r.id = recipe_id
        )
    );

-- 5. Gỡ bỏ hoàn toàn RPC duyệt công thức cũ
drop function if exists public.admin_review_recipe(uuid, text, timestamptz);

-- Hỗ trợ khóa đồng bộ chia sẻ theo auth.uid() cho các RPC và DML người dùng
-- (được migration 011 nâng cấp bổ sung kiểm tra trạng thái xóa tài khoản; không ghi đè hạ cấp nếu 011 đã chạy)
do $$
begin
    if to_regprocedure('private.is_account_deletion_active_now(uuid)') is null then
        execute $fn$
            create or replace function private.acquire_user_write_guard()
            returns void
            language plpgsql
            security invoker
            set search_path = ''
            as $inner$
            declare
                v_uid uuid := (select auth.uid());
            begin
                if (current_user in ('authenticated', 'anon')
                    or coalesce(current_setting('request.jwt.claim.role', true), '') in ('authenticated', 'anon'))
                   and v_uid is not null then
                    perform pg_advisory_xact_lock_shared(hashtextextended(v_uid::text, 0));
                end if;
            end;
            $inner$;
        $fn$;
        execute 'revoke all on function private.acquire_user_write_guard() from public, anon';
        execute 'grant execute on function private.acquire_user_write_guard() to authenticated, anon';
    end if;
end;
$$;

-- 6. Cập nhật user_save_recipe (hỗ trợ p_category & p_visibility, bỏ pending, giữ PT409)
drop function if exists public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
);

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
    p_status text default 'published',
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb,
    p_category text default 'mon_chinh',
    p_visibility text default 'private'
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
    v_existing_visibility text;
    v_existing_published_at timestamptz;
    v_existing_updated_at timestamptz;
    v_existing_image_url text;
    v_final_updated_at timestamptz;
    v_final_published_at timestamptz;
    v_raw_status text := lower(btrim(coalesce(p_status, 'published')));
    v_target_status text;
    v_target_visibility text := lower(btrim(coalesce(p_visibility, 'private')));
    v_target_category text := lower(btrim(coalesce(p_category, 'mon_chinh')));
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
        raise exception 'Bạn cần đăng nhập để lưu công thức cá nhân.'
            using errcode = '42501';
    end if;

    perform private.acquire_user_write_guard();

    -- Hỗ trợ tương thích ngược nếu client cũ gửi 'pending' -> chuyển thành published + private
    if v_raw_status = 'pending' then
        v_target_status := 'published';
        v_target_visibility := 'private';
    elsif v_raw_status in ('draft', 'published') then
        v_target_status := v_raw_status;
    else
        raise exception 'Trạng thái lưu công thức không hợp lệ (chỉ hỗ trợ draft hoặc published).'
            using errcode = '22023';
    end if;

    if v_target_visibility not in ('private', 'public') then
        raise exception 'Chế độ hiển thị không hợp lệ (chỉ hỗ trợ private hoặc public).'
            using errcode = '22023';
    end if;

    if v_target_status = 'draft' then
        v_target_visibility := 'private';
    end if;

    if v_target_category not in (
        'thuc_an_nhanh', 'an_vat', 'bun_pho_mi_chao', 'com',
        'mon_chay', 'mon_dinh_duong', 'trang_mieng', 'mon_chinh'
    ) then
        raise exception 'Danh mục món ăn không hợp lệ.'
            using errcode = '22023';
    end if;

    if char_length(v_clean_title) < 2 then
        raise exception 'Tên món ăn phải có ít nhất 2 ký tự.'
            using errcode = '22023';
    end if;

    if p_ingredients is null or jsonb_typeof(p_ingredients) <> 'array' then
        raise exception 'Danh sách nguyên liệu phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    if p_steps is null or jsonb_typeof(p_steps) <> 'array' then
        raise exception 'Danh sách bước chế biến phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    if jsonb_array_length(p_ingredients) > 100 or jsonb_array_length(p_steps) > 100 then
        raise exception 'Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.'
            using errcode = '22023';
    end if;

    if v_target_status = 'published' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức hoàn chỉnh phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;
        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức hoàn chỉnh phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    if p_expected_updated_at is null then
        -- TẠO MỚI (IDEMPOTENT THEO UUID DO CLIENT TẠO TRƯỚC)
        v_recipe_id := coalesce(p_recipe_id, gen_random_uuid());

        if v_clean_image_url is not null then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;

        begin
            insert into public.recipes (
                id, owner_id, title, description, image_url,
                prep_minutes, cook_minutes, servings, difficulty,
                meal_types, dish_type, category, is_soup, cost_level,
                tips, time_is_estimate, source_type, status, visibility, published_at
            )
            values (
                v_recipe_id,
                v_uid,
                v_clean_title,
                nullif(btrim(coalesce(p_description, '')), ''),
                v_clean_image_url,
                p_prep_minutes,
                p_cook_minutes,
                p_servings,
                nullif(btrim(coalesce(p_difficulty, '')), ''),
                p_meal_types,
                coalesce(nullif(btrim(coalesce(p_dish_type, '')), ''), 'mon_man'),
                v_target_category,
                coalesce(p_is_soup, false),
                nullif(btrim(coalesce(p_cost_level, '')), ''),
                nullif(btrim(coalesce(p_tips, '')), ''),
                coalesce(p_time_is_estimate, false),
                'user',
                'draft',
                'private',
                null
            );
        exception
            when unique_violation then
                raise exception 'Công thức với mã thao tác này đã tồn tại trên máy chủ. Vui lòng đối chiếu và tải lại dữ liệu trước khi lưu tiếp.'
                    using errcode = 'PT409';
        end;
        v_existing_published_at := null;
        v_existing_visibility := 'private';
        v_existing_status := 'draft';
    else
        -- CẬP NHẬT VỚI OPTIMISTIC CONCURRENCY CHECK (p_expected_updated_at)
        if p_recipe_id is null then
            raise exception 'Thiếu mã công thức cần cập nhật.'
                using errcode = '22023';
        end if;

        select r.owner_id, r.source_type, r.status, r.visibility, r.published_at, r.updated_at, r.image_url
        into v_existing_owner, v_existing_source_type, v_existing_status, v_existing_visibility,
             v_existing_published_at, v_existing_updated_at, v_existing_image_url
        from public.recipes r
        where r.id = p_recipe_id
        for update;

        if not found then
            raise exception 'Không tìm thấy công thức cần chỉnh sửa hoặc công thức đã bị xóa.'
                using errcode = 'P0002';
        end if;

        if v_existing_owner is distinct from v_uid or v_existing_source_type <> 'user' then
            raise exception 'Bạn không có quyền chỉnh sửa công thức này.'
                using errcode = '42501';
        end if;

        if v_existing_status = 'removed' then
            raise exception 'Công thức đã bị gỡ do vi phạm nên không thể chỉnh sửa hoặc đăng lại Công khai.'
                using errcode = '42501';
        end if;

        if v_existing_updated_at is distinct from p_expected_updated_at then
            raise exception 'Công thức đã thay đổi kể từ lúc bạn mở biểu mẫu. Vui lòng tải lại dữ liệu mới nhất.'
                using errcode = 'PT409';
        end if;

        if v_clean_image_url is not null
           and v_clean_image_url is distinct from nullif(btrim(coalesce(v_existing_image_url, '')), '') then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;

        v_recipe_id := p_recipe_id;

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
            category = v_target_category,
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = 'draft',
            visibility = 'private',
            published_at = null
        where id = v_recipe_id;

        delete from public.recipe_ingredients where recipe_id = v_recipe_id;
        delete from public.recipe_steps where recipe_id = v_recipe_id;
    end if;

    -- Chèn danh sách nguyên liệu theo position 1..N
    for v_ing in select value from jsonb_array_elements(p_ingredients)
    loop
        v_pos := v_pos + 1;
        v_ing_id := nullif(btrim(coalesce(v_ing ->> 'ingredient_id', '')), '')::uuid;
        v_ing_name := regexp_replace(btrim(coalesce(v_ing ->> 'ingredient_name', '')), '\s+', ' ', 'g');
        v_qty_text := btrim(coalesce(v_ing ->> 'quantity_text', ''));
        v_ing_group := coalesce(nullif(btrim(coalesce(v_ing ->> 'ingredient_group', '')), ''), 'khac');

        if v_qty_text = '' then
            raise exception 'Định lượng nguyên liệu thứ % không được để trống.', v_pos
                using errcode = '22023';
        end if;

        if v_ing_group not in ('trung','thit','ca','rau','dau_hu','ca_chua','ga','mi_bun','khac') then
            v_ing_group := 'khac';
        end if;

        if v_ing_id is null then
            if char_length(v_ing_name) < 2 or char_length(v_ing_name) > 80 then
                raise exception 'Tên nguyên liệu mới thứ % phải từ 2 đến 80 ký tự.', v_pos
                    using errcode = '22023';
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
            v_recipe_id,
            v_ing_id,
            v_qty_text,
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false),
            v_pos
        );
    end loop;

    -- Chèn danh sách bước nấu theo step_number 1..M
    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        v_step_instruction := btrim(coalesce(v_step ->> 'instruction', ''));
        if char_length(v_step_instruction) < 10 then
            raise exception 'Bước thứ % phải mô tả tối thiểu 10 ký tự.', v_step_num
                using errcode = '22023';
        end if;

        insert into public.recipe_steps (
            recipe_id, step_number, title, instruction
        )
        values (
            v_recipe_id,
            v_step_num,
            nullif(btrim(coalesce(v_step ->> 'title', '')), ''),
            v_step_instruction
        );
    end loop;

    if v_target_status = 'published' then
        if v_target_visibility = 'public' then
            v_final_published_at := coalesce(
                case when v_existing_status = 'published' and v_existing_visibility = 'public'
                     then v_existing_published_at else null end,
                now()
            );
        else
            v_final_published_at := null;
        end if;

        update public.recipes
        set
            status = 'published',
            visibility = v_target_visibility,
            published_at = v_final_published_at
        where id = v_recipe_id;
    end if;

    select r.updated_at, r.status, r.visibility, r.published_at, r.category
    into v_final_updated_at, v_target_status, v_target_visibility, v_final_published_at, v_target_category
    from public.recipes r
    where r.id = v_recipe_id;

    return jsonb_build_object(
        'id', v_recipe_id,
        'updated_at', v_final_updated_at,
        'status', v_target_status,
        'visibility', v_target_visibility,
        'published_at', v_final_published_at,
        'category', v_target_category
    );
end;
$$;

revoke all on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb, text, text
) from public, anon, authenticated;

grant execute on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb, text, text
) to authenticated;

-- 7. RPC đổi nhanh Public / Private cho chủ sở hữu (có PT409 concurrency check)
create or replace function public.user_set_recipe_visibility(
    p_recipe_id uuid,
    p_visibility text,
    p_expected_updated_at timestamptz default null
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_vis text := lower(btrim(coalesce(p_visibility, '')));
    v_rec public.recipes%rowtype;
    v_new_status text;
    v_new_pub timestamptz;
    v_new_upd timestamptz;
begin
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để thay đổi chế độ hiển thị.' using errcode = '42501';
    end if;

    perform private.acquire_user_write_guard();

    if p_recipe_id is null or v_vis not in ('private', 'public') then
        raise exception 'Tham số chuyển chế độ hiển thị không hợp lệ.' using errcode = '22023';
    end if;

    select r.* into v_rec
    from public.recipes r
    where r.id = p_recipe_id
    for update;

    if not found then
        raise exception 'Không tìm thấy công thức.' using errcode = 'P0002';
    end if;
    if v_rec.owner_id is distinct from v_uid or v_rec.source_type <> 'user' then
        raise exception 'Bạn không có quyền thay đổi công thức này.' using errcode = '42501';
    end if;
    if v_rec.status = 'removed' then
        raise exception 'Công thức đã bị gỡ do vi phạm nên không thể đăng lại Công khai.'
            using errcode = '42501';
    end if;
    if p_expected_updated_at is not null and v_rec.updated_at is distinct from p_expected_updated_at then
        raise exception 'Công thức đã thay đổi trên thiết bị khác. Vui lòng tải lại.'
            using errcode = 'PT409';
    end if;

    if v_vis = 'public' then
        if char_length(btrim(coalesce(v_rec.title, ''))) < 2 then
            raise exception 'Tên món ăn phải có ít nhất 2 ký tự trước khi Công khai.' using errcode = '22023';
        end if;
        perform 1 from public.recipe_ingredients where recipe_id = p_recipe_id;
        if not found then
            raise exception 'Công thức Công khai phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = p_recipe_id;
        if not found then
            raise exception 'Công thức Công khai phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
        v_new_status := 'published';
        v_new_pub := coalesce(v_rec.published_at, now());
    else
        v_new_status := case when v_rec.status in ('draft', 'rejected') then v_rec.status else 'published' end;
        v_new_pub := null;
    end if;

    update public.recipes
    set
        status = v_new_status,
        visibility = v_vis,
        published_at = v_new_pub
    where id = p_recipe_id
    returning updated_at into v_new_upd;

    return jsonb_build_object(
        'id', p_recipe_id,
        'status', v_new_status,
        'visibility', v_vis,
        'published_at', v_new_pub,
        'updated_at', v_new_upd
    );
end;
$$;

revoke all on function public.user_set_recipe_visibility(uuid, text, timestamptz) from public, anon, authenticated;
grant execute on function public.user_set_recipe_visibility(uuid, text, timestamptz) to authenticated;

-- 8. Cập nhật admin_save_recipe (CHỈ cho phép source_type='wiki', bổ sung p_category)
drop function if exists public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb
);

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
    p_source_type text default 'wiki',
    p_status text default 'draft',
    p_source_url text default null,
    p_source_author text default null,
    p_source_license text default null,
    p_source_changes text default null,
    p_image_source_url text default null,
    p_image_author text default null,
    p_image_license text default null,
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb,
    p_category text default 'mon_chinh'
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_recipe_id uuid;
    v_existing_source_type text;
    v_existing_published_at timestamptz;
    v_target_visibility text;
    v_target_published_at timestamptz;
    v_target_category text := lower(btrim(coalesce(p_category, 'mon_chinh')));
    v_ing jsonb;
    v_step jsonb;
    v_pos integer := 0;
    v_step_num integer := 0;
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.' using errcode = '42501';
    end if;

    if p_source_type is distinct from 'wiki' then
        raise exception 'Admin chỉ được tạo và chỉnh sửa công thức Wiki. Công thức cộng đồng chỉ được xem hoặc gỡ vi phạm.'
            using errcode = '42501';
    end if;

    if p_status is null or p_status not in ('draft', 'published') then
        raise exception 'Trạng thái công thức Wiki không hợp lệ.' using errcode = '22023';
    end if;

    if v_target_category not in (
        'thuc_an_nhanh', 'an_vat', 'bun_pho_mi_chao', 'com',
        'mon_chay', 'mon_dinh_duong', 'trang_mieng', 'mon_chinh'
    ) then
        raise exception 'Danh mục món ăn không hợp lệ.' using errcode = '22023';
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

    if p_status = 'published' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
    end if;

    v_target_visibility := case when p_status = 'published' then 'public' else 'private' end;

    if p_recipe_id is null then
        v_target_published_at := case when p_status = 'published' then now() else null end;
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, category, is_soup, cost_level,
            tips, time_is_estimate, source_type, status, visibility, published_at,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            null,
            btrim(coalesce(p_title, '')),
            nullif(btrim(coalesce(p_description, '')), ''),
            nullif(btrim(coalesce(p_image_url, '')), ''),
            p_prep_minutes,
            p_cook_minutes,
            p_servings,
            nullif(btrim(coalesce(p_difficulty, '')), ''),
            p_meal_types,
            p_dish_type,
            v_target_category,
            coalesce(p_is_soup, false),
            nullif(btrim(coalesce(p_cost_level, '')), ''),
            nullif(btrim(coalesce(p_tips, '')), ''),
            coalesce(p_time_is_estimate, false),
            'wiki',
            p_status,
            v_target_visibility,
            v_target_published_at,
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
        select r.source_type, r.published_at
        into v_existing_source_type, v_existing_published_at
        from public.recipes r
        where r.id = p_recipe_id
        for update;

        if not found then
            raise exception 'Không tìm thấy công thức cần cập nhật.' using errcode = 'P0002';
        end if;
        if v_existing_source_type is distinct from 'wiki' then
            raise exception 'Admin không được phép chỉnh sửa công thức cộng đồng.' using errcode = '42501';
        end if;

        v_target_published_at := case when p_status = 'published' then coalesce(v_existing_published_at, now()) else null end;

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
            category = v_target_category,
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = p_status,
            visibility = v_target_visibility,
            published_at = v_target_published_at,
            source_url = nullif(btrim(coalesce(p_source_url, '')), ''),
            source_author = nullif(btrim(coalesce(p_source_author, '')), ''),
            source_license = nullif(btrim(coalesce(p_source_license, '')), ''),
            source_changes = nullif(btrim(coalesce(p_source_changes, '')), ''),
            image_source_url = nullif(btrim(coalesce(p_image_source_url, '')), ''),
            image_author = nullif(btrim(coalesce(p_image_author, '')), ''),
            image_license = nullif(btrim(coalesce(p_image_license, '')), '')
        where id = p_recipe_id
        returning id into v_recipe_id;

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
            v_recipe_id,
            (v_ing ->> 'ingredient_id')::uuid,
            btrim(coalesce(v_ing ->> 'quantity_text', '')),
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false),
            v_pos
        );
    end loop;

    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        insert into public.recipe_steps (
            recipe_id, step_number, title, instruction
        )
        values (
            v_recipe_id,
            v_step_num,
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
    text, text, text, jsonb, jsonb, text
) from public, anon, authenticated;

grant execute on function public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb, text
) to authenticated;

-- 9. Admin gỡ công thức cộng đồng Public vi phạm (PT409 optimistic lock)
create or replace function public.admin_remove_public_recipe(
    p_recipe_id uuid,
    p_expected_updated_at timestamptz,
    p_reason text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_admin_id uuid := (select auth.uid());
    v_recipe public.recipes%rowtype;
    v_clean_reason text := left(nullif(btrim(coalesce(p_reason, '')), ''), 300);
    v_new_updated_at timestamptz;
    v_removed_at timestamptz := now();
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Chỉ tài khoản quản trị mới có quyền gỡ công thức cộng đồng.'
            using errcode = '42501';
    end if;

    if p_recipe_id is null then
        raise exception 'Thiếu mã công thức cần gỡ.' using errcode = '22023';
    end if;

    select r.* into v_recipe
    from public.recipes r
    where r.id = p_recipe_id
    for update;

    if not found then
        raise exception 'Không tìm thấy công thức.' using errcode = 'P0002';
    end if;

    if v_recipe.source_type <> 'user' then
        raise exception 'Chỉ được gỡ công thức do cộng đồng đăng tải.' using errcode = '42501';
    end if;

    -- Không tiết lộ hay tác động công thức Private; chỉ gỡ được bài đang Public
    if v_recipe.status <> 'published' or v_recipe.visibility <> 'public' then
        raise exception 'Công thức không ở trạng thái Công khai hoặc đã thay đổi trước đó.'
            using errcode = 'PT409';
    end if;

    if p_expected_updated_at is null or v_recipe.updated_at is distinct from p_expected_updated_at then
        raise exception 'Công thức đã thay đổi trước khi thao tác gỡ hoàn tất. Vui lòng tải lại.'
            using errcode = 'PT409';
    end if;

    update public.recipes
    set
        status = 'removed',
        visibility = 'private',
        published_at = null,
        moderation_note = coalesce(v_clean_reason, 'Vi phạm tiêu chuẩn cộng đồng Yumie.'),
        removed_at = v_removed_at,
        removed_by = v_admin_id
    where id = p_recipe_id
    returning updated_at into v_new_updated_at;

    return jsonb_build_object(
        'id', p_recipe_id,
        'status', 'removed',
        'visibility', 'private',
        'removed_at', v_removed_at,
        'updated_at', v_new_updated_at
    );
end;
$$;

revoke all on function public.admin_remove_public_recipe(uuid, timestamptz, text) from public, anon, authenticated;
grant execute on function public.admin_remove_public_recipe(uuid, timestamptz, text) to authenticated;

-- Danh sách lịch sử gỡ công thức vi phạm cho Admin Web (KHÔNG trả về công thức Private người dùng tự ẩn)
create or replace function public.admin_list_removed_community_recipes(
    p_limit integer default 50
)
returns table (
    id uuid,
    title text,
    moderation_note text,
    removed_at timestamptz,
    author_display_name text
)
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_limit integer := least(greatest(coalesce(p_limit, 50), 1), 100);
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.' using errcode = '42501';
    end if;

    return query
    select
        r.id,
        r.title,
        r.moderation_note,
        r.removed_at,
        coalesce(nullif(btrim(p.display_name), ''), 'Người dùng Yumie') as author_display_name
    from public.recipes r
    left join public.profiles p on p.id = r.owner_id
    where r.source_type = 'user'
      and r.status = 'removed'
      and r.removed_at is not null
    order by r.removed_at desc, r.id desc
    limit v_limit;
end;
$$;

revoke all on function public.admin_list_removed_community_recipes(integer) from public, anon, authenticated;
grant execute on function public.admin_list_removed_community_recipes(integer) to authenticated;

-- 10. News Feed cộng đồng Public (Cursor pagination, chỉ Public community, không lộ dữ liệu nhạy cảm)
create or replace function public.get_public_community_feed(
    p_cursor_published_at timestamptz default null,
    p_cursor_id uuid default null,
    p_limit integer default 10
)
returns table (
    id uuid,
    owner_id uuid,
    title text,
    description text,
    image_url text,
    prep_minutes integer,
    cook_minutes integer,
    total_minutes integer,
    servings integer,
    difficulty text,
    meal_types text[],
    dish_type text,
    category text,
    is_soup boolean,
    cost_level text,
    time_is_estimate boolean,
    source_type text,
    status text,
    visibility text,
    published_at timestamptz,
    created_at timestamptz,
    updated_at timestamptz,
    author_display_name text,
    author_avatar_url text
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        r.id,
        r.owner_id,
        r.title,
        r.description,
        r.image_url,
        r.prep_minutes,
        r.cook_minutes,
        r.total_minutes,
        r.servings,
        r.difficulty,
        r.meal_types,
        r.dish_type,
        r.category,
        r.is_soup,
        r.cost_level,
        r.time_is_estimate,
        r.source_type,
        r.status,
        r.visibility,
        r.published_at,
        r.created_at,
        r.updated_at,
        coalesce(nullif(btrim(p.display_name), ''), 'Đầu bếp Yumie') as author_display_name,
        case
            when p.avatar_url ~* '^https://\S+$' then p.avatar_url
            else null
        end as author_avatar_url
    from public.recipes r
    left join public.profiles p on p.id = r.owner_id
    where r.source_type = 'user'
      and r.status = 'published'
      and r.visibility = 'public'
      and r.published_at is not null
      and (
          p_cursor_published_at is null
          or (r.published_at, r.id) < (p_cursor_published_at, coalesce(p_cursor_id, 'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid))
      )
    order by r.published_at desc, r.id desc
    limit least(greatest(coalesce(p_limit, 10), 1), 20);
$$;

revoke all on function public.get_public_community_feed(timestamptz, uuid, integer) from public;
grant execute on function public.get_public_community_feed(timestamptz, uuid, integer) to anon, authenticated;

-- Lấy tên & avatar công khai của một công thức cộng đồng đang Public (phục vụ màn Chi tiết)
create or replace function public.get_public_recipe_author(p_recipe_id uuid)
returns table (
    author_display_name text,
    author_avatar_url text
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        coalesce(nullif(btrim(p.display_name), ''), 'Đầu bếp Yumie') as author_display_name,
        case
            when p.avatar_url ~* '^https://\S+$' then p.avatar_url
            else null
        end as author_avatar_url
    from public.recipes r
    left join public.profiles p on p.id = r.owner_id
    where r.id = p_recipe_id
      and r.source_type = 'user'
      and r.status = 'published'
      and r.visibility = 'public';
$$;

revoke all on function public.get_public_recipe_author(uuid) from public;
grant execute on function public.get_public_recipe_author(uuid) to anon, authenticated;

-- 11. Gợi ý tìm kiếm theo dữ liệu thật (5..8 từ khóa từ tên món & nguyên liệu công khai)
create or replace function public.search_recipe_suggestions(
    p_query text default '',
    p_limit integer default 8
)
returns table (
    suggestion text,
    suggestion_type text
)
language sql
stable
security invoker
set search_path = ''
as $$
    with norm as (
        select private.normalize_vi(p_query) as q
    ),
    recipe_candidates as (
        select distinct on (private.normalize_vi(r.title))
            r.title as suggestion,
            'recipe'::text as suggestion_type,
            case when private.normalize_vi(r.title) like (n.q || '%') then 0 else 1 end as rank_bucket,
            r.title as sort_key
        from public.recipes r, norm n
        where n.q <> ''
          and r.status = 'published'
          and r.visibility = 'public'
          and private.normalize_vi(r.title) like ('%' || n.q || '%')
        order by private.normalize_vi(r.title), length(r.title)
    ),
    ingredient_candidates as (
        select distinct on (private.normalize_vi(i.name))
            i.name as suggestion,
            'ingredient'::text as suggestion_type,
            case when private.normalize_vi(i.name) like (n.q || '%') then 0 else 1 end as rank_bucket,
            i.name as sort_key
        from public.ingredients i, norm n
        where n.q <> ''
          and private.normalize_vi(i.name) like ('%' || n.q || '%')
          and exists (
              select 1
              from public.recipe_ingredients ri
              join public.recipes r on r.id = ri.recipe_id
              where ri.ingredient_id = i.id
                and r.status = 'published'
                and r.visibility = 'public'
          )
        order by private.normalize_vi(i.name), length(i.name)
    ),
    combined as (
        select suggestion, suggestion_type, rank_bucket, 0 as source_pri, sort_key from recipe_candidates
        union all
        select suggestion, suggestion_type, rank_bucket, 1 as source_pri, sort_key from ingredient_candidates
    )
    select c.suggestion, c.suggestion_type
    from combined c
    order by c.rank_bucket, c.source_pri, c.sort_key
    limit least(greatest(coalesce(p_limit, 8), 1), 10);
$$;

revoke all on function public.search_recipe_suggestions(text, integer) from public;
grant execute on function public.search_recipe_suggestions(text, integer) to anon, authenticated;

-- 12. Tìm kiếm + Lọc phân trang phía server trên toàn bộ công thức công khai (Wiki + Community Public)
create or replace function public.search_public_recipes(
    p_query text default null,
    p_category text default null,
    p_time_filter text default null,
    p_difficulty text default null,
    p_cost_level text default null,
    p_ingredient_group text default null,
    p_is_soup boolean default null,
    p_limit integer default 10,
    p_offset integer default 0
)
returns table (
    id uuid,
    owner_id uuid,
    title text,
    description text,
    image_url text,
    prep_minutes integer,
    cook_minutes integer,
    total_minutes integer,
    servings integer,
    difficulty text,
    meal_types text[],
    dish_type text,
    category text,
    is_soup boolean,
    cost_level text,
    time_is_estimate boolean,
    source_type text,
    status text,
    visibility text,
    published_at timestamptz,
    created_at timestamptz,
    updated_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
    with params as (
        select
            private.normalize_vi(p_query) as q,
            nullif(btrim(coalesce(p_category, '')), '') as cat,
            nullif(btrim(coalesce(p_time_filter, '')), '') as tf,
            nullif(btrim(coalesce(p_difficulty, '')), '') as diff,
            nullif(btrim(coalesce(p_cost_level, '')), '') as cost,
            nullif(btrim(coalesce(p_ingredient_group, '')), '') as ing_grp
    )
    select
        r.id,
        r.owner_id,
        r.title,
        r.description,
        r.image_url,
        r.prep_minutes,
        r.cook_minutes,
        r.total_minutes,
        r.servings,
        r.difficulty,
        r.meal_types,
        r.dish_type,
        r.category,
        r.is_soup,
        r.cost_level,
        r.time_is_estimate,
        r.source_type,
        r.status,
        r.visibility,
        r.published_at,
        r.created_at,
        r.updated_at
    from public.recipes r, params pm
    where r.status = 'published'
      and r.visibility = 'public'
      and (
          pm.q = ''
          or private.normalize_vi(r.title) like ('%' || pm.q || '%')
          or exists (
              select 1
              from public.recipe_ingredients ri
              join public.ingredients i on i.id = ri.ingredient_id
              where ri.recipe_id = r.id
                and private.normalize_vi(i.name) like ('%' || pm.q || '%')
          )
      )
      and (
          pm.cat is null
          or pm.cat = 'all'
          or (pm.cat = 'mon_chay' and (r.category = 'mon_chay' or r.dish_type = 'mon_chay'))
          or (pm.cat = 'canh' and (r.is_soup = true or r.dish_type = 'mon_nuoc'))
          or (pm.cat not in ('mon_chay', 'canh') and r.category = pm.cat)
      )
      and (
          pm.tf is null
          or (pm.tf = 'under_30' and r.total_minutes is not null and r.total_minutes < 30)
          or (pm.tf = '30_60' and r.total_minutes is not null and r.total_minutes between 30 and 60)
          or (pm.tf = 'over_60' and r.total_minutes is not null and r.total_minutes > 60)
      )
      and (pm.diff is null or r.difficulty = pm.diff)
      and (pm.cost is null or r.cost_level = pm.cost)
      and (p_is_soup is null or r.is_soup = p_is_soup)
      and (
          pm.ing_grp is null
          or exists (
              select 1
              from public.recipe_ingredients ri
              join public.ingredients i on i.id = ri.ingredient_id
              where ri.recipe_id = r.id
                and i.ingredient_group = pm.ing_grp
          )
      )
    order by coalesce(r.published_at, r.created_at) desc, r.id desc
    limit least(greatest(coalesce(p_limit, 10), 1), 30)
    offset greatest(coalesce(p_offset, 0), 0);
$$;

revoke all on function public.search_public_recipes(text, text, text, text, text, text, boolean, integer, integer) from public;
grant execute on function public.search_public_recipes(text, text, text, text, text, text, boolean, integer, integer) to anon, authenticated;

commit;

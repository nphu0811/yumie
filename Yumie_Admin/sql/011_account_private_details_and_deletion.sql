-- ============================================================================
-- YUMIE — SQL MIGRATION 011: ACCOUNT PRIVATE DETAILS (OWNER-ONLY) &
-- LEASE-LOCKED, REAUTH-PROTECTED, RETRY-SAFE ACCOUNT DELETION SUPPORT
-- ============================================================================
-- Mục đích:
-- 1. Lưu SĐT & ngày sinh tùy chọn trong public.user_private_details (owner-only RLS).
-- 2. RPC public.update_my_account_info cập nhật display_name, phone, birth_date;
--    từ chối mọi ghi mới nếu tài khoản đang trong quá trình xóa.
-- 3. Khóa ghi & upload đa thiết bị qua private.account_deletion_jobs +
--    private.is_account_deletion_active(): ngay khi xóa tài khoản bắt đầu, mọi
--    phiên/thiết bị khác của tài khoản đều bị chặn INSERT/UPDATE/DELETE trên
--    DB và Storage.
-- 4. Quy trình xóa an toàn dựa trên lease token (chống request trùng đồng thời),
--    bảo lưu pending_image_paths để phục hồi khi lỗi giữa chừng, kiểm tra nghiêm
--    ngặt chủ sở hữu & tham chiếu ảnh trước khi xóa (chống dựa vào image_url thô),
--    và dọn sạch mọi khóa ngoại tới auth.users.
-- ============================================================================

begin;

create table if not exists public.user_private_details (
    user_id uuid primary key references auth.users(id) on delete cascade,
    phone text check (phone is null or btrim(phone) ~ '^[0-9+\s().-]{6,20}$'),
    birth_date date check (
        birth_date is null
        or (birth_date >= date '1900-01-01' and birth_date <= current_date)
    ),
    updated_at timestamptz not null default now()
);

alter table public.user_private_details enable row level security;
revoke all on table public.user_private_details from public, anon, authenticated;
grant select, insert, update, delete on table public.user_private_details to authenticated;

create or replace function private.touch_user_private_details_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at := now();
    return new;
end;
$$;

revoke all on function private.touch_user_private_details_updated_at() from public, anon, authenticated;

drop trigger if exists yumie_user_private_details_updated_at on public.user_private_details;
create trigger yumie_user_private_details_updated_at
    before update on public.user_private_details
    for each row execute function private.touch_user_private_details_updated_at();

-- Bảng theo dõi trạng thái xóa tài khoản (không FK cascade vào auth.users để lưu trạng thái completed / recovery)
create table if not exists private.account_deletion_jobs (
    user_id uuid primary key,
    status text not null default 'pending',
    stage text not null default 'locking',
    lease_token uuid,
    lease_expires_at timestamptz,
    reauth_verified_until timestamptz,
    pending_image_paths jsonb not null default '[]'::jsonb,
    attempt_count integer not null default 1,
    last_error text,
    locked_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table private.account_deletion_jobs
    add column if not exists stage text not null default 'locking',
    add column if not exists lease_token uuid,
    add column if not exists lease_expires_at timestamptz,
    add column if not exists reauth_verified_until timestamptz,
    add column if not exists pending_image_paths jsonb not null default '[]'::jsonb,
    add column if not exists attempt_count integer not null default 1,
    add column if not exists locked_at timestamptz not null default now();

alter table private.account_deletion_jobs
    drop constraint if exists account_deletion_jobs_status_check;
alter table private.account_deletion_jobs
    add constraint account_deletion_jobs_status_check
        check (status in ('pending', 'db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed', 'failed'));

alter table private.account_deletion_jobs
    drop constraint if exists account_deletion_jobs_stage_check;
alter table private.account_deletion_jobs
    add constraint account_deletion_jobs_stage_check
        check (stage in ('locking', 'db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed'));

alter table private.account_deletion_jobs enable row level security;
revoke all on table private.account_deletion_jobs from public, anon, authenticated;

-- Kiểm tra tài khoản đang bị khóa để xóa vĩnh viễn (hoặc đã completed nhưng access token cũ chưa hết hạn) -> chặn toàn bộ thao tác ghi mới trên mọi thiết bị
create or replace function private.is_account_deletion_active(
    p_uid uuid default null
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(p_uid, (select auth.uid())) is not null and exists (
        select 1
        from private.account_deletion_jobs j
        where j.user_id = coalesce(p_uid, (select auth.uid()))
          and j.status in ('pending', 'db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed', 'failed')
    );
$$;

revoke all on function private.is_account_deletion_active(uuid) from public, anon;
grant execute on function private.is_account_deletion_active(uuid) to authenticated, anon;

-- Phiên bản VOLATILE luôn lấy snapshot mới nhất sau khi chờ advisory lock đồng bộ
create or replace function private.is_account_deletion_active_now(
    p_uid uuid default null
)
returns boolean
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
    v_target uuid := coalesce(p_uid, (select auth.uid()));
begin
    if v_target is null then
        return false;
    end if;
    return exists (
        select 1
        from private.account_deletion_jobs j
        where j.user_id = v_target
          and j.status in ('pending', 'db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed', 'failed')
    );
end;
$$;

revoke all on function private.is_account_deletion_active_now(uuid) from public, anon;
grant execute on function private.is_account_deletion_active_now(uuid) to authenticated, anon;

-- Khóa đồng bộ chia sẻ theo auth.uid() trước mọi DML/RPC/Upload để loại bỏ race với transaction xóa tài khoản
create or replace function private.acquire_user_write_guard()
returns void
language plpgsql
volatile
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if (current_user in ('authenticated', 'anon')
        or coalesce(current_setting('request.jwt.claim.role', true), '') in ('authenticated', 'anon'))
       and v_uid is not null then
        perform pg_advisory_xact_lock_shared(hashtextextended(v_uid::text, 0));
        if private.is_account_deletion_active_now(v_uid) then
            raise exception 'Tài khoản đang trong quá trình xóa vĩnh viễn; mọi thao tác ghi đã bị khóa.'
                using errcode = '42501';
        end if;
    end if;
end;
$$;

revoke all on function private.acquire_user_write_guard() from public, anon;
grant execute on function private.acquire_user_write_guard() to authenticated, anon;

-- Supabase Storage Server / Service Role chạy statement & row trigger trên
-- storage.objects và public.* dưới các role nội bộ (vẫn giữ JWT claim của caller nếu có),
-- nên chỉ cấp quyền tối thiểu USAGE trên schema private và EXECUTE 2 hàm guard.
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

-- Chính sách owner-only cho user_private_details (kèm khóa khi đang xóa tài khoản)
drop policy if exists user_private_details_read_own on public.user_private_details;
drop policy if exists user_private_details_insert_own on public.user_private_details;
drop policy if exists user_private_details_update_own on public.user_private_details;
drop policy if exists user_private_details_delete_own on public.user_private_details;

create policy user_private_details_read_own on public.user_private_details
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy user_private_details_insert_own on public.user_private_details
    for insert to authenticated
    with check (
        user_id = (select auth.uid())
        and not (select private.is_account_deletion_active((select auth.uid())))
    );

create policy user_private_details_update_own on public.user_private_details
    for update to authenticated
    using (
        user_id = (select auth.uid())
        and not (select private.is_account_deletion_active((select auth.uid())))
    )
    with check (
        user_id = (select auth.uid())
        and not (select private.is_account_deletion_active((select auth.uid())))
    );

create policy user_private_details_delete_own on public.user_private_details
    for delete to authenticated
    using (
        user_id = (select auth.uid())
        and not (select private.is_account_deletion_active((select auth.uid())))
    );

-- Trigger STATEMENT-level giữ khóa chia sẻ trước khi khóa/quét dòng để tránh race & deadlock với deletion job
create or replace function private.block_writes_stmt_during_account_deletion()
returns trigger
language plpgsql
volatile
security invoker
set search_path = ''
as $$
begin
    perform private.acquire_user_write_guard();
    return null;
end;
$$;

revoke all on function private.block_writes_stmt_during_account_deletion() from public, anon, authenticated;

-- Trigger ROW-level bảo vệ lớp hai cho toàn bộ thao tác ghi khi tài khoản đang xóa (đa thiết bị)
create or replace function private.block_writes_during_account_deletion()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if (current_user in ('authenticated', 'anon')
        or coalesce(current_setting('request.jwt.claim.role', true), '') in ('authenticated', 'anon'))
       and v_uid is not null
       and private.is_account_deletion_active_now(v_uid) then
        raise exception 'Tài khoản đang trong quá trình xóa vĩnh viễn; mọi thao tác ghi đã bị khóa.'
            using errcode = '42501';
    end if;
    if tg_op = 'DELETE' then
        return old;
    end if;
    return new;
end;
$$;

revoke all on function private.block_writes_during_account_deletion() from public, anon, authenticated;

drop trigger if exists yumie_00_stmt_lock_recipes_during_deletion on public.recipes;
create trigger yumie_00_stmt_lock_recipes_during_deletion
    before insert or update or delete on public.recipes
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_recipes_during_deletion on public.recipes;
create trigger yumie_00_block_recipes_during_deletion
    before insert or update or delete on public.recipes
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_ing_during_deletion on public.recipe_ingredients;
create trigger yumie_00_stmt_lock_ing_during_deletion
    before insert or update or delete on public.recipe_ingredients
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_ing_during_deletion on public.recipe_ingredients;
create trigger yumie_00_block_ing_during_deletion
    before insert or update or delete on public.recipe_ingredients
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_steps_during_deletion on public.recipe_steps;
create trigger yumie_00_stmt_lock_steps_during_deletion
    before insert or update or delete on public.recipe_steps
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_steps_during_deletion on public.recipe_steps;
create trigger yumie_00_block_steps_during_deletion
    before insert or update or delete on public.recipe_steps
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_favorites_during_deletion on public.favorites;
create trigger yumie_00_stmt_lock_favorites_during_deletion
    before insert or update or delete on public.favorites
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_favorites_during_deletion on public.favorites;
create trigger yumie_00_block_favorites_during_deletion
    before insert or update or delete on public.favorites
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_profiles_during_deletion on public.profiles;
create trigger yumie_00_stmt_lock_profiles_during_deletion
    before insert or update or delete on public.profiles
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_profiles_during_deletion on public.profiles;
create trigger yumie_00_block_profiles_during_deletion
    before insert or update or delete on public.profiles
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_private_details_during_deletion on public.user_private_details;
create trigger yumie_00_stmt_lock_private_details_during_deletion
    before insert or update or delete on public.user_private_details
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_private_details_during_deletion on public.user_private_details;
create trigger yumie_00_block_private_details_during_deletion
    before insert or update or delete on public.user_private_details
    for each row execute function private.block_writes_during_account_deletion();

drop trigger if exists yumie_00_stmt_lock_catalog_ing_during_deletion on public.ingredients;
create trigger yumie_00_stmt_lock_catalog_ing_during_deletion
    before insert or update or delete on public.ingredients
    for each statement execute function private.block_writes_stmt_during_account_deletion();

drop trigger if exists yumie_00_block_catalog_ing_during_deletion on public.ingredients;
create trigger yumie_00_block_catalog_ing_during_deletion
    before insert or update or delete on public.ingredients
    for each row execute function private.block_writes_during_account_deletion();

-- Khóa cả thao tác ghi/upload/xóa trên storage.objects (cả policy lẫn statement-trigger chống race transaction)
do $$
begin
    if to_regclass('storage.objects') is not null then
        execute 'drop trigger if exists yumie_00_stmt_lock_storage_during_deletion on storage.objects';
        execute 'create trigger yumie_00_stmt_lock_storage_during_deletion before insert or update or delete on storage.objects for each statement execute function private.block_writes_stmt_during_account_deletion()';

        execute 'drop policy if exists yumie_deletion_storage_insert_guard on storage.objects';
        execute 'create policy yumie_deletion_storage_insert_guard on storage.objects as restrictive for insert to authenticated with check (not private.is_account_deletion_active_now((select auth.uid())))';

        execute 'drop policy if exists yumie_deletion_storage_update_guard on storage.objects';
        execute 'create policy yumie_deletion_storage_update_guard on storage.objects as restrictive for update to authenticated using (not private.is_account_deletion_active_now((select auth.uid()))) with check (not private.is_account_deletion_active_now((select auth.uid())))';

        execute 'drop policy if exists yumie_deletion_storage_delete_guard on storage.objects';
        execute 'create policy yumie_deletion_storage_delete_guard on storage.objects as restrictive for delete to authenticated using (not private.is_account_deletion_active_now((select auth.uid())))';
    end if;
end;
$$;

create or replace function public.update_my_account_info(
    p_display_name text,
    p_phone text default null,
    p_birth_date date default null
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_name text := regexp_replace(btrim(coalesce(p_display_name, '')), '\s+', ' ', 'g');
    v_phone text := nullif(btrim(coalesce(p_phone, '')), '');
begin
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để cập nhật thông tin tài khoản.' using errcode = '42501';
    end if;

    perform private.acquire_user_write_guard();

    if char_length(v_name) < 1 or char_length(v_name) > 80 then
        raise exception 'Tên hiển thị phải từ 1 đến 80 ký tự.' using errcode = '22023';
    end if;

    if v_phone is not null and v_phone !~ '^[0-9+\s().-]{6,20}$' then
        raise exception 'Số điện thoại không hợp lệ (chỉ gồm 6–20 ký tự số, khoảng trắng, +, -, (, )).'
            using errcode = '22023';
    end if;

    if p_birth_date is not null and (p_birth_date < date '1900-01-01' or p_birth_date > current_date) then
        raise exception 'Ngày sinh phải nằm trong khoảng từ 1900-01-01 đến hôm nay.'
            using errcode = '22023';
    end if;

    insert into public.profiles (id, display_name)
    values (v_uid, v_name)
    on conflict (id) do update
    set display_name = excluded.display_name;

    insert into public.user_private_details (user_id, phone, birth_date)
    values (v_uid, v_phone, p_birth_date)
    on conflict (user_id) do update
    set phone = excluded.phone,
        birth_date = excluded.birth_date;

    return jsonb_build_object(
        'display_name', v_name,
        'phone', v_phone,
        'birth_date', p_birth_date
    );
end;
$$;

revoke all on function public.update_my_account_info(text, text, date) from public, anon, authenticated;
grant execute on function public.update_my_account_info(text, text, date) to authenticated;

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

-- Kiểm tra nghiêm ngặt quyền sở hữu và tham chiếu trước khi cho phép xóa 1 object trong Storage:
-- 1) Đúng bucket cho phép ('user-recipe-images' hoặc 'recipe-images')
-- 2) Thuộc namespace users/<p_user_id>/<uuid>.(jpg|png|webp), tuyệt đối KHÔNG phải system/ hay .. hay user khác
-- 3) Thực sự tồn tại trong storage.objects (nếu kiểm tra từ DB)
-- 4) Không còn bất kỳ công thức Wiki hay công thức của người dùng khác tham chiếu tới ảnh này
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

    if p_bucket_id not in ('user-recipe-images', 'recipe-images') then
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

-- Thu thập CHỈ các object thực sự tồn tại trong storage.objects và vượt qua kiểm tra sở hữu nghiêm ngặt;
-- KHÔNG tin tưởng image_url một cách mù quáng (nếu image_url trỏ system/ hoặc user khác -> luôn bỏ qua).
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
    verified_from_recipes as (
        select o.bucket_id, o.name as object_name
        from recipe_candidates c
        join storage.objects o
          on o.bucket_id = c.bucket_id
         and o.name = c.object_name
        where private.is_strict_owned_user_image(p_user_id, o.bucket_id, o.name)
    ),
    verified_from_storage as (
        select o.bucket_id, o.name as object_name
        from storage.objects o
        where o.bucket_id in ('user-recipe-images', 'recipe-images')
          and o.name like ('users/' || lower(p_user_id::text) || '/%')
          and private.is_strict_owned_user_image(p_user_id, o.bucket_id, o.name)
    )
    select bucket_id, object_name from verified_from_recipes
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
    -- Gỡ liên kết ảnh của user trước khi xóa công thức để trigger 23503 cho phép dọn Storage của chính user
    update public.recipes
    set image_url = null
    where owner_id = p_user_id
      and source_type = 'user'
      and image_url is not null;

    -- Dọn toàn bộ khóa ngoại trỏ về auth.users(id) (bao gồm các FK ON DELETE SET NULL)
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

-- Giai đoạn 0 (Edge Function service_role): Khởi tạo / lấy lease xóa tài khoản, chống request trùng đồng thời
-- và giữ quyền khôi phục an toàn khi có lỗi mạng giữa các giai đoạn.
create or replace function public.service_begin_account_deletion(
    p_user_id uuid,
    p_lease_token uuid,
    p_reauth_verified boolean default false,
    p_reauth_ttl_seconds integer default 600
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_job private.account_deletion_jobs%rowtype;
    v_ttl integer := greatest(60, least(coalesce(p_reauth_ttl_seconds, 600), 900));
    v_reauth_until timestamptz;
    v_now timestamptz := now();
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ dịch vụ.' using errcode = '42501';
    end if;

    if p_user_id is null or p_lease_token is null then
        raise exception 'Thiếu thông tin phiên xóa tài khoản.' using errcode = '22023';
    end if;

    perform pg_advisory_xact_lock(hashtextextended(p_user_id::text, 0));

    select j.* into v_job
    from private.account_deletion_jobs j
    where j.user_id = p_user_id
    for update;

    if found then
        if v_job.status = 'completed' or v_job.stage = 'completed' then
            return jsonb_build_object(
                'action', 'already_completed',
                'stage', 'completed',
                'status', 'completed',
                'pending_image_paths', '[]'::jsonb
            );
        end if;

        if v_job.status in ('pending', 'db_cleaned', 'storage_cleaned', 'auth_deleted')
           and v_job.lease_expires_at is not null
           and v_job.lease_expires_at > v_now then
            return jsonb_build_object(
                'action', 'in_progress',
                'stage', v_job.stage,
                'status', v_job.status
            );
        end if;

        if not coalesce(p_reauth_verified, false)
           and (v_job.reauth_verified_until is null or v_job.reauth_verified_until <= v_now) then
            return jsonb_build_object(
                'action', 'reauth_required',
                'stage', v_job.stage,
                'status', v_job.status
            );
        end if;

        v_reauth_until := case
            when coalesce(p_reauth_verified, false) then v_now + make_interval(secs => v_ttl)
            else v_job.reauth_verified_until
        end;

        update private.account_deletion_jobs
        set
            status = case when stage = 'locking' then 'pending' else stage end,
            lease_token = p_lease_token,
            lease_expires_at = v_now + interval '120 seconds',
            reauth_verified_until = v_reauth_until,
            attempt_count = attempt_count + 1,
            last_error = null,
            updated_at = v_now
        where user_id = p_user_id
        returning * into v_job;

        return jsonb_build_object(
            'action', 'proceed',
            'stage', v_job.stage,
            'status', v_job.status,
            'pending_image_paths', coalesce(v_job.pending_image_paths, '[]'::jsonb),
            'attempt_count', v_job.attempt_count
        );
    end if;

    if not coalesce(p_reauth_verified, false) then
        return jsonb_build_object(
            'action', 'reauth_required',
            'stage', 'locking',
            'status', 'none'
        );
    end if;

    insert into private.account_deletion_jobs (
        user_id, status, stage, lease_token, lease_expires_at,
        reauth_verified_until, pending_image_paths, attempt_count,
        last_error, locked_at, created_at, updated_at
    )
    values (
        p_user_id, 'pending', 'locking', p_lease_token, v_now + interval '120 seconds',
        v_now + make_interval(secs => v_ttl), '[]'::jsonb, 1,
        null, v_now, v_now, v_now
    )
    returning * into v_job;

    return jsonb_build_object(
        'action', 'proceed',
        'stage', v_job.stage,
        'status', v_job.status,
        'pending_image_paths', '[]'::jsonb,
        'attempt_count', 1
    );
end;
$$;

revoke all on function public.service_begin_account_deletion(uuid, uuid, boolean, integer) from public, anon, authenticated;

-- Thu thập danh sách ảnh đã xác thực sở hữu, bảo lưu vào job, gỡ liên kết & xóa toàn bộ dữ liệu DB của user.
-- Hỗ trợ chạy nối tiếp nếu đang phục hồi từ stage db_cleaned/storage_cleaned.
create or replace function public.service_collect_and_detach_account_data(
    p_user_id uuid,
    p_lease_token uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_job private.account_deletion_jobs%rowtype;
    v_paths jsonb;
    v_merged_paths jsonb;
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ dịch vụ.' using errcode = '42501';
    end if;

    if p_user_id is null then
        raise exception 'Thiếu user_id cần xóa.' using errcode = '22023';
    end if;

    perform pg_advisory_xact_lock(hashtextextended(p_user_id::text, 0));

    select j.* into v_job
    from private.account_deletion_jobs j
    where j.user_id = p_user_id
    for update;

    if not found then
        if p_lease_token is not null then
            raise exception 'Không tìm thấy job xóa tài khoản để thực thi.' using errcode = 'P0002';
        end if;
        insert into private.account_deletion_jobs (
            user_id, status, stage, lease_token, lease_expires_at,
            pending_image_paths, attempt_count, last_error, locked_at, created_at, updated_at
        )
        values (
            p_user_id, 'pending', 'locking', null, now() + interval '120 seconds',
            '[]'::jsonb, 1, null, now(), now(), now()
        )
        returning * into v_job;
    elsif p_lease_token is not null and v_job.lease_token is distinct from p_lease_token then
        raise exception 'Tác vụ xóa tài khoản đang được phiên khác nắm giữ.' using errcode = 'PT409';
    end if;

    if v_job.stage in ('db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed') then
        select coalesce(
            jsonb_agg(distinct jsonb_build_object('bucket_id', item.bucket_id, 'object_name', item.object_name)),
            '[]'::jsonb
        )
        into v_merged_paths
        from (
            select p.bucket_id, p.object_name
            from private.collect_user_recipe_image_paths(p_user_id) p
            union
            select (elem ->> 'bucket_id') as bucket_id, (elem ->> 'object_name') as object_name
            from jsonb_array_elements(coalesce(v_job.pending_image_paths, '[]'::jsonb)) elem
            where private.is_strict_owned_user_image(
                p_user_id,
                elem ->> 'bucket_id',
                elem ->> 'object_name'
            )
        ) item
        where item.bucket_id is not null and item.object_name is not null;

        update private.account_deletion_jobs
        set
            pending_image_paths = coalesce(v_merged_paths, '[]'::jsonb),
            lease_expires_at = now() + interval '120 seconds',
            updated_at = now()
        where user_id = p_user_id;

        return jsonb_build_object(
            'stage', v_job.stage,
            'image_paths', coalesce(v_merged_paths, '[]'::jsonb)
        );
    end if;

    select coalesce(
        jsonb_agg(jsonb_build_object('bucket_id', p.bucket_id, 'object_name', p.object_name)),
        '[]'::jsonb
    )
    into v_paths
    from private.collect_user_recipe_image_paths(p_user_id) p
    where p.bucket_id is not null and p.object_name is not null;

    update private.account_deletion_jobs
    set
        pending_image_paths = coalesce(v_paths, '[]'::jsonb),
        lease_expires_at = now() + interval '120 seconds',
        updated_at = now()
    where user_id = p_user_id;

    perform private.detach_user_recipe_images_and_delete_data(p_user_id);

    update private.account_deletion_jobs
    set
        status = 'db_cleaned',
        stage = 'db_cleaned',
        lease_expires_at = now() + interval '120 seconds',
        updated_at = now()
    where user_id = p_user_id;

    return jsonb_build_object(
        'stage', 'db_cleaned',
        'image_paths', coalesce(v_paths, '[]'::jsonb)
    );
end;
$$;

revoke all on function public.service_collect_and_detach_account_data(uuid, uuid) from public, anon, authenticated;

-- Cổng kiểm tra cuối cùng trước khi Edge Function xóa object trên Storage:
-- chỉ trả về những object hợp lệ thuộc namespace người dùng và không còn bất kỳ công thức nào tham chiếu.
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

create or replace function public.service_set_deletion_job_status(
    p_user_id uuid,
    p_status text,
    p_error text default null,
    p_lease_token uuid default null,
    p_stage text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_job private.account_deletion_jobs%rowtype;
    v_next_stage text;
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ dịch vụ.' using errcode = '42501';
    end if;

    if p_user_id is null
       or p_status not in ('pending', 'storage_cleaned', 'db_cleaned', 'auth_deleted', 'completed', 'failed') then
        raise exception 'Tham số trạng thái job xóa tài khoản không hợp lệ.' using errcode = '22023';
    end if;

    if p_stage is not null and p_stage not in ('locking', 'db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed') then
        raise exception 'Tham số giai đoạn xóa tài khoản không hợp lệ.' using errcode = '22023';
    end if;

    select j.* into v_job
    from private.account_deletion_jobs j
    where j.user_id = p_user_id
    for update;

    if not found then
        if p_lease_token is not null then
            raise exception 'Không tìm thấy job xóa tài khoản cần cập nhật.' using errcode = 'P0002';
        end if;
        insert into private.account_deletion_jobs (
            user_id, status, stage, last_error, created_at, updated_at
        )
        values (
            p_user_id, p_status, coalesce(p_stage, case when p_status in ('db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed') then p_status else 'locking' end),
            p_error, now(), now()
        )
        returning * into v_job;
    else
        if p_lease_token is not null and v_job.lease_token is distinct from p_lease_token then
            raise exception 'Lease xóa tài khoản không khớp để cập nhật trạng thái.' using errcode = 'PT409';
        end if;

        v_next_stage := coalesce(
            p_stage,
            case
                when p_status in ('db_cleaned', 'storage_cleaned', 'auth_deleted', 'completed') then p_status
                else v_job.stage
            end
        );

        update private.account_deletion_jobs
        set
            status = p_status,
            stage = v_next_stage,
            last_error = left(p_error, 500),
            lease_expires_at = case
                when p_status in ('completed', 'failed') then null
                else now() + interval '120 seconds'
            end,
            pending_image_paths = case
                when p_status in ('storage_cleaned', 'completed') then '[]'::jsonb
                else pending_image_paths
            end,
            updated_at = now()
        where user_id = p_user_id
        returning * into v_job;
    end if;

    return jsonb_build_object(
        'user_id', v_job.user_id,
        'status', v_job.status,
        'stage', v_job.stage,
        'updated_at', v_job.updated_at
    );
end;
$$;

revoke all on function public.service_set_deletion_job_status(uuid, text, text, uuid, text) from public, anon, authenticated;

-- Liệt kê các job xóa tài khoản đã đi qua bước dọn DB/Storage nhưng chưa xác nhận completed
-- (dành riêng cho tiến trình reconciliation phía server, không mở cho user thường)
create or replace function public.service_list_incomplete_deletion_jobs(
    p_limit integer default 25,
    p_min_age_seconds integer default 0
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_limit integer := greatest(1, least(coalesce(p_limit, 25), 100));
    v_min_age integer := greatest(0, least(coalesce(p_min_age_seconds, 0), 86400));
    v_items jsonb := '[]'::jsonb;
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ reconciliation hệ thống.' using errcode = '42501';
    end if;

    select coalesce(
        jsonb_agg(
            jsonb_build_object(
                'user_id', t.user_id,
                'status', t.status,
                'stage', t.stage,
                'pending_image_paths', coalesce(t.pending_image_paths, '[]'::jsonb),
                'attempt_count', t.attempt_count,
                'last_error', t.last_error,
                'updated_at', t.updated_at
            )
            order by t.updated_at asc, t.user_id asc
        ),
        '[]'::jsonb
    )
    into v_items
    from (
        select j.user_id, j.status, j.stage, j.pending_image_paths, j.attempt_count, j.last_error, j.updated_at
        from private.account_deletion_jobs j
        where j.status <> 'completed'
          and j.stage in ('db_cleaned', 'storage_cleaned', 'auth_deleted')
          and (j.status = 'failed' or j.lease_expires_at is null or j.lease_expires_at <= now())
          and j.updated_at <= now() - make_interval(secs => v_min_age)
        order by j.updated_at asc, j.user_id asc
        limit v_limit
    ) t;

    return v_items;
end;
$$;

revoke all on function public.service_list_incomplete_deletion_jobs(integer, integer) from public, anon, authenticated;

-- Cấp lease reconciliation phía server cho các job đã qua bước db_cleaned (không yêu cầu người dùng đăng nhập lại)
create or replace function public.service_begin_reconcile_deletion_job(
    p_user_id uuid,
    p_lease_token uuid
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_job private.account_deletion_jobs%rowtype;
    v_now timestamptz := now();
begin
    if current_user in ('anon', 'authenticated')
       or coalesce(current_setting('request.jwt.claim.role', true), '') in ('anon', 'authenticated') then
        raise exception 'Không có quyền thực thi tác vụ reconciliation hệ thống.' using errcode = '42501';
    end if;

    if p_user_id is null or p_lease_token is null then
        raise exception 'Thiếu thông tin reconciliation.' using errcode = '22023';
    end if;

    perform pg_advisory_xact_lock(hashtextextended(p_user_id::text, 0));

    select j.* into v_job
    from private.account_deletion_jobs j
    where j.user_id = p_user_id
    for update;

    if not found then
        return jsonb_build_object('action', 'not_found');
    end if;

    if v_job.status = 'completed' or v_job.stage = 'completed' then
        return jsonb_build_object('action', 'already_completed', 'stage', 'completed', 'status', 'completed');
    end if;

    if v_job.stage not in ('db_cleaned', 'storage_cleaned', 'auth_deleted') then
        return jsonb_build_object('action', 'not_eligible', 'stage', v_job.stage, 'status', v_job.status);
    end if;

    if v_job.status in ('pending', 'db_cleaned', 'storage_cleaned', 'auth_deleted')
       and v_job.lease_expires_at is not null
       and v_job.lease_expires_at > v_now then
        return jsonb_build_object('action', 'in_progress', 'stage', v_job.stage, 'status', v_job.status);
    end if;

    update private.account_deletion_jobs
    set
        status = v_job.stage,
        lease_token = p_lease_token,
        lease_expires_at = v_now + interval '120 seconds',
        attempt_count = attempt_count + 1,
        last_error = null,
        updated_at = v_now
    where user_id = p_user_id
    returning * into v_job;

    return jsonb_build_object(
        'action', 'proceed',
        'user_id', v_job.user_id,
        'stage', v_job.stage,
        'status', v_job.status,
        'pending_image_paths', coalesce(v_job.pending_image_paths, '[]'::jsonb),
        'attempt_count', v_job.attempt_count
    );
end;
$$;

revoke all on function public.service_begin_reconcile_deletion_job(uuid, uuid) from public, anon, authenticated;

-- Reconciliation thuần SQL (chạy qua pg_cron/service_role) cho job mà Auth user + DB + Storage đã sạch nhưng chưa chốt completed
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
                where o.bucket_id in ('user-recipe-images', 'recipe-images')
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

do $$
begin
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on function public.service_begin_account_deletion(uuid, uuid, boolean, integer) to service_role';
        execute 'grant execute on function public.service_collect_and_detach_account_data(uuid, uuid) to service_role';
        execute 'grant execute on function public.service_verify_deletable_image_paths(uuid, uuid, jsonb) to service_role';
        execute 'grant execute on function public.service_set_deletion_job_status(uuid, text, text, uuid, text) to service_role';
        execute 'grant execute on function public.service_list_incomplete_deletion_jobs(integer, integer) to service_role';
        execute 'grant execute on function public.service_begin_reconcile_deletion_job(uuid, uuid) to service_role';
        execute 'grant execute on function public.service_reconcile_deleted_auth_jobs(integer) to service_role';
    end if;
end;
$$;

commit;

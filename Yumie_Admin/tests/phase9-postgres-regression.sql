-- ============================================================================
-- YUMIE PHASE 8.4 + 9.1 + 9.2 — POSTGRESQL 18 MIGRATION, RLS & ROLLBACK TEST
-- Chạy trên PostgreSQL 18.4 với đầy đủ V2 schema + migrations 001..012
-- (bao gồm 100 công thức Wiki từ 004) + kiểm thử Rollback 009..012.
-- ============================================================================
\set ON_ERROR_STOP on

do $$ begin
  if not exists (select 1 from pg_roles where rolname = 'anon') then create role anon; end if;
  if not exists (select 1 from pg_roles where rolname = 'authenticated') then create role authenticated; end if;
end $$;

grant usage on schema public to anon, authenticated;

create schema auth;
create table auth.users(
    id uuid primary key,
    email text,
    raw_user_meta_data jsonb default '{}'::jsonb
);
create function auth.uid() returns uuid language sql stable as
  $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
grant usage on schema auth to anon, authenticated;
grant execute on function auth.uid() to anon, authenticated;

create schema storage;
create table storage.buckets(
    id text primary key,
    name text,
    public boolean,
    file_size_limit bigint,
    allowed_mime_types text[]
);
create table storage.objects(
    id uuid primary key default gen_random_uuid(),
    bucket_id text references storage.buckets(id),
    name text not null,
    unique(bucket_id, name)
);
alter table storage.objects enable row level security;
grant usage on schema storage to anon, authenticated;
grant select, insert, update, delete on storage.objects to anon, authenticated;
create policy fixture_broad_access on storage.objects for all to anon, authenticated using (true) with check (true);

\ir fixtures/yumie_schema_v2_admin.sql
\ir ../sql/001_admin_save_recipe_rpc.sql
\ir ../sql/002_admin_review_recipe.sql
\ir ../sql/003_recipe_images_storage.sql
\ir ../sql/004_import_wiki_recipes.sql
\ir ../sql/005_user_save_recipe_rpc.sql
\ir ../sql/006_user_recipe_images_storage.sql
\ir ../sql/007_fix_rpc_conflict_sqlstate.sql
\ir ../sql/008_social_login_profiles_and_identity_guard.sql

-- Tạo người dùng kiểm thử trước khi chạy 009..012
insert into auth.users(id, email, raw_user_meta_data) values
  ('10000000-0000-4000-8000-000000000001', 'admin-qa@yumie.local', '{"display_name":"Admin Yumie"}'),
  ('20000000-0000-4000-8000-000000000002', 'user-a@yumie.local', '{"display_name":"Đầu bếp A","avatar_url":"https://example.com/a.jpg"}'),
  ('30000000-0000-4000-8000-000000000003', 'user-b@yumie.local', '{"display_name":"Đầu bếp B","avatar_url":"https://example.com/b.jpg"}'),
  ('40000000-0000-4000-8000-000000000004', 'user-del@yumie.local', '{"display_name":"Tài khoản Tạm Xóa"}');

insert into private.admin_users(user_id) values ('10000000-0000-4000-8000-000000000001');

-- Seed các công thức legacy trước 010 (published, pending, draft, rejected) để kiểm thử chuyển đổi dữ liệu
insert into public.recipes(id, owner_id, title, source_type, status, prep_minutes, cook_minutes, difficulty, cost_level)
values
  ('88880000-0000-4000-8000-000000000001', '20000000-0000-4000-8000-000000000002', 'Bún chả gia truyền (Legacy Public)', 'user', 'published', 15, 20, 'de', 'vua'),
  ('88880000-0000-4000-8000-000000000002', '20000000-0000-4000-8000-000000000002', 'Canh bí đỏ (Legacy Pending)', 'user', 'pending', 10, 15, 'de', 'thap'),
  ('88880000-0000-4000-8000-000000000003', '20000000-0000-4000-8000-000000000002', 'Món nháp cũ (Legacy Draft)', 'user', 'draft', null, null, null, null);

insert into public.recipe_ingredients(recipe_id, ingredient_id, quantity_text, position)
select '88880000-0000-4000-8000-000000000001', id, '200g', 1 from public.ingredients where name = 'Thịt ba chỉ' limit 1;
insert into public.recipe_ingredients(recipe_id, ingredient_id, quantity_text, position)
select '88880000-0000-4000-8000-000000000002', id, '100g', 1 from public.ingredients where name = 'Hành lá' limit 1;

insert into public.recipe_steps(recipe_id, step_number, instruction) values
  ('88880000-0000-4000-8000-000000000001', 1, 'Ướp thịt với nước mắm ngon rồi nướng trên than hoa.'),
  ('88880000-0000-4000-8000-000000000002', 1, 'Đun sôi nước dùng rồi cho nguyên liệu vào nấu chín.');

-- Chạy 4 migrations mới 009 -> 012
\ir ../sql/009_recipe_categories_and_wiki_classification.sql
\ir ../sql/010_public_private_community_recipes.sql
\ir ../sql/011_account_private_details_and_deletion.sql
\ir ../sql/012_private_user_recipe_images_storage.sql

-- ============================================================================
-- TEST 1: Kiểm tra 100 Wiki categories + Legacy data migration (009 & 010)
-- ============================================================================
do $$
declare
    v_wiki_total int;
    v_cat_check int;
    v_bánh_mì_bò_kho text;
    v_canh_ca_chua text;
    v_pending_mig record;
    v_pub_mig record;
begin
    select count(*) into v_wiki_total from public.recipes where source_type = 'wiki' and status = 'published' and visibility = 'public' and published_at is not null;
    if v_wiki_total <> 100 then
        raise exception 'Kỳ vọng 100 Wiki Public, nhận %', v_wiki_total;
    end if;

    select count(*) into v_cat_check from public.recipes where source_type = 'wiki' and category is null;
    if v_cat_check <> 0 then
        raise exception 'Còn Wiki bị NULL category';
    end if;

    select category into v_bánh_mì_bò_kho from public.recipes where title = 'Bánh mì bò kho';
    select category into v_canh_ca_chua from public.recipes where title = 'Canh cà chua trứng';
    if v_bánh_mì_bò_kho <> 'thuc_an_nhanh' then
        raise exception 'Bánh mì bò kho (85p) phải là thuc_an_nhanh, nhận %', v_bánh_mì_bò_kho;
    end if;
    if v_canh_ca_chua <> 'mon_dinh_duong' then
        raise exception 'Canh cà chua trứng (16p) không được nhầm sang thuc_an_nhanh, nhận %', v_canh_ca_chua;
    end if;

    select status, visibility, published_at into v_pub_mig from public.recipes where id = '88880000-0000-4000-8000-000000000001';
    if v_pub_mig.status <> 'published' or v_pub_mig.visibility <> 'public' or v_pub_mig.published_at is null then
        raise exception 'Legacy published migration failed';
    end if;

    select status, visibility, published_at into v_pending_mig from public.recipes where id = '88880000-0000-4000-8000-000000000002';
    if v_pending_mig.status <> 'published' or v_pending_mig.visibility <> 'private' or v_pending_mig.published_at is not null then
        raise exception 'Legacy pending phải chuyển sang published+private, nhận %/%', v_pending_mig.status, v_pending_mig.visibility;
    end if;

    if to_regprocedure('public.admin_review_recipe(uuid,text,timestamptz)') is not null then
        raise exception 'admin_review_recipe vẫn còn tồn tại!';
    end if;
end $$;

-- ============================================================================
-- TEST 2: User A tạo món Private mặc định với ảnh trong user-recipe-images
-- ============================================================================
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

-- User KHÔNG được upload vào bucket public recipe-images nữa
do $$
begin
    begin
        insert into storage.objects(bucket_id, name) values
          ('recipe-images', 'users/20000000-0000-4000-8000-000000000002/99990000-0000-4000-8000-000000000001.jpg');
        raise exception 'Expected RLS error when regular user inserts into public recipe-images!';
    exception when insufficient_privilege then null;
    end;
end $$;

insert into storage.objects(bucket_id, name) values
  ('user-recipe-images', 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg');

select public.user_save_recipe(
  '99990000-0000-4000-8000-000000000010'::uuid,
  null,
  'Bún đậu hũ sốt me',
  'Món riêng tư của A',
  'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg?v=1',
  10, 15, 2, 'de', array['trua']::text[], 'mon_chay', false, 'thap', 'Mẹo giữ giòn', false,
  'published',
  '[{"ingredient_name":"Đậu hũ","ingredient_group":"dau_hu","quantity_text":"2 bìa","is_optional":false}]'::jsonb,
  '[{"title":"Rán đậu","instruction":"Chiên vàng đều các mặt đậu hũ rồi rưới sốt me chua ngọt."}]'::jsonb,
  'mon_chay',
  'private'
) as a_priv_res \gset

select set_config('yumie.a_priv_upd', (:'a_priv_res'::jsonb ->> 'updated_at'), false);

-- Lưu thêm 1 công thức published+private thuần Phase 9 (published_at IS NULL) để kiểm thử tái chạy 010 & rollback
select public.user_save_recipe(
  '99990000-0000-4000-8000-000000000011'::uuid,
  null,
  'Canh chua cá lóc riêng tư',
  'Món gia đình giữ riêng tư',
  null,
  10, 20, 3, 'de', array['trua']::text[], 'mon_nuoc', true, 'vua', null, false,
  'published',
  '[{"ingredient_name":"Cá lóc","ingredient_group":"ca","quantity_text":"300g","is_optional":false}]'::jsonb,
  '[{"title":"Nấu canh","instruction":"Đun sôi nước me và cà chua rồi thả cá lóc vào nấu chín."}]'::jsonb,
  'mon_chinh',
  'private'
) as a_priv2_res \gset

-- Lưu SĐT & ngày sinh owner-only (User A)
select public.update_my_account_info('Đầu bếp A Pro', '0901234567', date '1998-05-20');

-- Đảm bảo owner KHÔNG thể xóa trực tiếp nguyên liệu/bước làm của bài published (RLS)
do $$
declare
    v_del_ing int;
    v_del_step int;
begin
    with d as (
        delete from public.recipe_ingredients where recipe_id = '99990000-0000-4000-8000-000000000010' returning recipe_id
    )
    select count(*) into v_del_ing from d;
    with d as (
        delete from public.recipe_steps where recipe_id = '99990000-0000-4000-8000-000000000010' returning recipe_id
    )
    select count(*) into v_del_step from d;
    if v_del_ing <> 0 or v_del_step <> 0 then
        raise exception 'Owner không được phép xóa nguyên liệu/bước trực tiếp khi bài đang published!';
    end if;
end $$;

-- Đảm bảo ảnh đang tham chiếu không thể bị xóa: 0 dòng dưới RLS authenticated VÀ 23503 ở trigger khi bypass RLS
do $$
declare
    v_del_cnt int;
begin
    with del as (
        delete from storage.objects
        where bucket_id = 'user-recipe-images'
          and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg'
        returning id
    )
    select count(*) into v_del_cnt from del;
    if v_del_cnt <> 0 then
        raise exception 'Ảnh đang tham chiếu bị authenticated xóa qua RLS!';
    end if;
end $$;

reset role;
do $$
begin
    begin
        delete from storage.objects
        where bucket_id = 'user-recipe-images'
          and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg';
        raise exception 'Expected 23503 trigger when deleting referenced private image as owner/storage!';
    exception when sqlstate '23503' then null;
    end;
end $$;
set role authenticated;

-- ============================================================================
-- TEST 3: User B & Admin BỊ CHẶN hoàn toàn khỏi Private recipe, ảnh & private details của A
-- ============================================================================
reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;

do $$
declare
    v_cnt int;
begin
    select count(*) into v_cnt from public.recipes where id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'User B đọc được món Private của A!'; end if;

    select count(*) into v_cnt from public.recipe_ingredients where recipe_id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'User B đọc được nguyên liệu món Private của A!'; end if;

    select count(*) into v_cnt from public.recipe_steps where recipe_id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'User B đọc được bước làm món Private của A!'; end if;

    select count(*) into v_cnt from public.get_public_community_feed(null, null, 20) where id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'News Feed lộ món Private!'; end if;

    select count(*) into v_cnt from public.search_public_recipes('đậu hũ sốt me', null, null, null, null, null, null, 20, 0) where id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'Search lộ món Private!'; end if;

    select count(*) into v_cnt from storage.objects where bucket_id = 'user-recipe-images' and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg';
    if v_cnt <> 0 then raise exception 'User B xem được ảnh Private trong Storage!'; end if;

    select count(*) into v_cnt from public.user_private_details where user_id = '20000000-0000-4000-8000-000000000002';
    if v_cnt <> 0 then raise exception 'User B đọc được SĐT/ngày sinh của A!'; end if;

    -- User B cố favor món Private -> RLS check fails
    begin
        insert into public.favorites(user_id, recipe_id) values ('30000000-0000-4000-8000-000000000003', '99990000-0000-4000-8000-000000000010');
        raise exception 'User B được phép lưu yêu thích món Private của A!';
    exception when insufficient_privilege then null;
    end;
end $$;

-- Kiểm tra Admin CŨNG bị chặn đọc Private recipe, Storage Private image & private details
reset role;
select set_config('request.jwt.claim.sub', '10000000-0000-4000-8000-000000000001', false);
set role authenticated;

do $$
declare
    v_cnt int;
begin
    select count(*) into v_cnt from public.recipes where id = '99990000-0000-4000-8000-000000000010';
    if v_cnt <> 0 then raise exception 'Admin đọc được món Private của User A!'; end if;

    select count(*) into v_cnt from storage.objects where bucket_id = 'user-recipe-images' and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg';
    if v_cnt <> 0 then raise exception 'Admin xem được ảnh Private của User A!'; end if;

    select count(*) into v_cnt from public.user_private_details where user_id = '20000000-0000-4000-8000-000000000002';
    if v_cnt <> 0 then raise exception 'Admin đọc được SĐT/ngày sinh của User A!'; end if;

    -- Admin thử gọi admin_save_recipe cho món cộng đồng -> PHẢI 42501
    begin
        perform public.admin_save_recipe(
            '88880000-0000-4000-8000-000000000001', 'Bún chả bị admin sửa', null, null, 15, 20, 2, 'de',
            array['trua']::text[], 'mon_man', false, 'vua', null, false, 'user', 'published',
            null, null, null, null, null, null, null, '[]'::jsonb, '[]'::jsonb, 'mon_chinh'
        );
        raise exception 'Admin không được phép gọi admin_save_recipe cho món user!';
    exception when sqlstate '42501' then null;
    end;
end $$;

-- ============================================================================
-- TEST 4: User A chuyển Private -> Public; News Feed & User B truy cập được ảnh;
-- Chế độ Tìm kiếm + Gợi ý + Lọc + Pagination
-- ============================================================================
reset role;
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

select pg_sleep(0.02);
select public.user_set_recipe_visibility(
    '99990000-0000-4000-8000-000000000010'::uuid,
    'public',
    current_setting('yumie.a_priv_upd')::timestamptz
) as a_pub_res \gset
select set_config('yumie.a_pub_upd', (:'a_pub_res'::jsonb ->> 'updated_at'), false);

-- Nháp chưa hoàn chỉnh KHÔNG được bật sang Public
do $$
begin
    begin
        perform public.user_set_recipe_visibility('88880000-0000-4000-8000-000000000003'::uuid, 'public', null);
        raise exception 'Expected error when publishing incomplete draft!';
    exception when sqlstate '22023' then null;
    end;
end $$;

-- User B kiểm tra News Feed, Storage SELECT khi Public, Search có/không dấu & NULL != 0
reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;

do $$
declare
    v_feed_wiki_cnt int;
    v_feed_pub_cnt int;
    v_img_cnt int;
    v_sugg_cnt int;
    v_search_unaccent int;
    v_search_null_time int;
    v_search_multi_and int;
    v_author record;
begin
    select count(*) into v_feed_wiki_cnt from public.get_public_community_feed(null, null, 20) where source_type = 'wiki';
    if v_feed_wiki_cnt <> 0 then raise exception 'News Feed KHÔNG được chứa 100 món Wiki!'; end if;

    select count(*) into v_feed_pub_cnt from public.get_public_community_feed(null, null, 20);
    if v_feed_pub_cnt <> 2 then raise exception 'News Feed kỳ vọng 2 món community Public, nhận %', v_feed_pub_cnt; end if;

    select * into v_author from public.get_public_recipe_author('99990000-0000-4000-8000-000000000010');
    if v_author.author_display_name <> 'Đầu bếp A Pro' then
        raise exception 'Author name sai: %', v_author.author_display_name;
    end if;

    select count(*) into v_img_cnt from storage.objects where bucket_id = 'user-recipe-images' and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg';
    if v_img_cnt <> 1 then raise exception 'User B phải đọc được ảnh khi công thức Public!'; end if;

    select count(*) into v_sugg_cnt from public.search_recipe_suggestions('bun bo', 8);
    if v_sugg_cnt = 0 then raise exception 'search_recipe_suggestions("bun bo") trả về 0!'; end if;

    select count(*) into v_search_unaccent from public.search_public_recipes('bun dau hu sot me', 'mon_chay', 'under_30', 'de', 'thap', 'dau_hu', false, 10, 0);
    if v_search_unaccent <> 1 then raise exception 'search_public_recipes AND filter failed: %', v_search_unaccent; end if;

    -- Món có total_minutes IS NULL (ví dụ Bánh tráng trộn, Bánh chưng) KHÔNG ĐƯỢC khớp under_30!
    select count(*) into v_search_null_time
    from public.search_public_recipes(null, null, 'under_30', null, null, null, null, 30, 0)
    where title in ('Bánh chưng', 'Bánh tráng trộn', 'Xôi mặn');
    if v_search_null_time <> 0 then raise exception 'NULL total_minutes bị lọt vào under_30!'; end if;

    select count(*) into v_search_multi_and
    from public.search_public_recipes('pho bo', 'bun_pho_mi_chao', 'over_60', 'kho', 'cao', 'thit', true, 10, 0);
    if v_search_multi_and <> 1 then raise exception 'search_public_recipes phở bò failed: %', v_search_multi_and; end if;
end $$;

-- ============================================================================
-- TEST 5: Admin gỡ món Public vi phạm (PT409 optimistic lock + Owner không tự mở lại)
-- ============================================================================
reset role;
select set_config('request.jwt.claim.sub', '10000000-0000-4000-8000-000000000001', false);
set role authenticated;

do $$
declare
    v_removed_cnt int;
    v_img_cnt_after int;
begin
    -- Stale expected_updated_at -> PT409
    begin
        perform public.admin_remove_public_recipe('99990000-0000-4000-8000-000000000010'::uuid, current_setting('yumie.a_priv_upd')::timestamptz, 'Spam');
        raise exception 'Expected PT409 on stale updated_at in admin_remove_public_recipe!';
    exception when sqlstate 'PT409' then null;
    end;

    -- Gỡ hợp lệ
    perform public.admin_remove_public_recipe(
        '99990000-0000-4000-8000-000000000010'::uuid,
        current_setting('yumie.a_pub_upd')::timestamptz,
        'Thông tin không phù hợp cộng đồng'
    );

    -- Sau khi gỡ, Admin KHÔNG còn thấy ảnh Private đó nữa & danh sách đã gỡ có 1 mục
    select count(*) into v_img_cnt_after from storage.objects where bucket_id = 'user-recipe-images' and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg';
    if v_img_cnt_after <> 0 then raise exception 'Admin vẫn xem được ảnh sau khi gỡ về Private!'; end if;

    select count(*) into v_removed_cnt from public.admin_list_removed_community_recipes(50);
    if v_removed_cnt <> 1 then raise exception 'admin_list_removed_community_recipes kỳ vọng 1, nhận %', v_removed_cnt; end if;
end $$;

-- Owner A bị CHẶN tự bật lại Public hoặc sửa trực tiếp bài đã removed (qua RPC hoặc UPDATE bảng)
reset role;
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

do $$
begin
    begin
        perform public.user_set_recipe_visibility('99990000-0000-4000-8000-000000000010'::uuid, 'public', null);
        raise exception 'Owner bị cấm tự khôi phục bài đã removed qua visibility RPC!';
    exception when sqlstate '42501' then null;
    end;

    begin
        update public.recipes
        set status = 'published', visibility = 'public'
        where id = '99990000-0000-4000-8000-000000000010';
        raise exception 'Owner bị cấm tự mở lại bài đã removed qua UPDATE trực tiếp!';
    exception when insufficient_privilege then null;
    end;
end $$;

-- ============================================================================
-- TEST 5B: Tái chạy migration 010 sau khi đã có Public, Private & Removed
-- ============================================================================
reset role;
create temp table yumie_snapshot_before_rerun as
select id, owner_id, source_type, status, visibility, published_at, updated_at, moderation_note, removed_at, removed_by
from public.recipes
where id in (
    '88880000-0000-4000-8000-000000000001',
    '88880000-0000-4000-8000-000000000002',
    '88880000-0000-4000-8000-000000000003',
    '99990000-0000-4000-8000-000000000010',
    '99990000-0000-4000-8000-000000000011'
);

\ir ../sql/010_public_private_community_recipes.sql

do $$
declare
    v_diff_cnt int;
begin
    select count(*) into v_diff_cnt
    from yumie_snapshot_before_rerun b
    join public.recipes a on a.id = b.id
    where a.owner_id is distinct from b.owner_id
       or a.source_type is distinct from b.source_type
       or a.status is distinct from b.status
       or a.visibility is distinct from b.visibility
       or a.published_at is distinct from b.published_at
       or a.updated_at is distinct from b.updated_at
       or a.moderation_note is distinct from b.moderation_note
       or a.removed_at is distinct from b.removed_at
       or a.removed_by is distinct from b.removed_by;
    if v_diff_cnt <> 0 then
        raise exception 'Tái chạy migration 010 đã ghi đè trạng thái/visibility/published_at của % bản ghi!', v_diff_cnt;
    end if;
end $$;
drop table yumie_snapshot_before_rerun;

-- ============================================================================
-- TEST 5C: Favorites không rò rỉ Private/Removed, Pagination cursor & Strict 012 URL
-- ============================================================================
-- Kiểm tra trình trích xuất URL bucket 012 chặn http/host giả/traversal/port
do $$
begin
    if private.extract_private_user_recipe_image_path(
        'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg?v=2'
    ) <> 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000001.jpg' then
        raise exception '012 valid URL extraction failed!';
    end if;

    if private.extract_private_user_recipe_image_path(
        'http://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg'
    ) is not null
    or private.extract_private_user_recipe_image_path(
        'https://piwsivlnxrmxltcdihch.supabase.co.evil.com/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg'
    ) is not null
    or private.extract_private_user_recipe_image_path(
        'https://evil@piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg'
    ) is not null
    or private.extract_private_user_recipe_image_path(
        'https://piwsivlnxrmxltcdihch.supabase.co:8443/storage/v1/object/authenticated/user-recipe-images/users/u/a.jpg'
    ) is not null
    or private.extract_private_user_recipe_image_path(
        'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/u/../b.jpg'
    ) is not null
    or private.extract_private_user_recipe_image_path(
        'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/u/%2e%2e/b.jpg'
    ) is not null then
        raise exception '012 accepted spoofed or unsafe Storage URL!';
    end if;
end $$;

-- Anonymous bị chặn khỏi user-recipe-images (ngay cả khi còn stale claim GUC)
reset role;
set role anon;
do $$
declare
    v_anon_imgs int;
begin
    select count(*) into v_anon_imgs from storage.objects where bucket_id = 'user-recipe-images';
    if v_anon_imgs <> 0 then raise exception 'Anon đọc được bucket riêng tư user-recipe-images!'; end if;
    begin
        insert into storage.objects(bucket_id, name) values ('user-recipe-images', 'users/anon/evil.jpg');
        raise exception 'Anon được upload vào user-recipe-images!';
    exception when insufficient_privilege then null;
    end;
end $$;

-- User B favorite món Public của User A -> khi A chuyển Private, User B không còn thấy món qua favorites
reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;
insert into public.favorites(user_id, recipe_id)
values ('30000000-0000-4000-8000-000000000003', '88880000-0000-4000-8000-000000000001');

do $$
declare v_cnt int;
begin
    select count(*) into v_cnt
    from public.favorites f join public.recipes r on r.id = f.recipe_id
    where f.user_id = '30000000-0000-4000-8000-000000000003'
      and r.id = '88880000-0000-4000-8000-000000000001';
    if v_cnt <> 1 then raise exception 'User B phải thấy bài Public đã favorite!'; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;
select public.user_set_recipe_visibility('88880000-0000-4000-8000-000000000001'::uuid, 'private', null);

reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;
do $$
declare v_cnt int;
begin
    select count(*) into v_cnt
    from public.favorites f join public.recipes r on r.id = f.recipe_id
    where f.user_id = '30000000-0000-4000-8000-000000000003'
      and r.id = '88880000-0000-4000-8000-000000000001';
    if v_cnt <> 0 then raise exception 'Món chuyển Private bị rò rỉ trong danh sách Yêu thích của User B!'; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;
select public.user_set_recipe_visibility('88880000-0000-4000-8000-000000000001'::uuid, 'public', null);

-- Cursor pagination & tie-breaker không trùng lặp (12 món cùng lúc + 1 món gốc = 13 món)
reset role;
do $$
declare
    i int;
    v_rid uuid;
    v_ts timestamptz := now() - interval '1 hour';
begin
    for i in 1..12 loop
        v_rid := ('99990000-0000-4000-8000-' || lpad((100 + i)::text, 12, '0'))::uuid;
        insert into public.recipes(id, owner_id, title, source_type, status, visibility, published_at, category)
        values (v_rid, '20000000-0000-4000-8000-000000000002', 'Món phân trang #' || i, 'user', 'published', 'public', v_ts, 'mon_chinh');
        insert into public.recipe_ingredients(recipe_id, ingredient_id, quantity_text, position)
        select v_rid, id, '100g', 1 from public.ingredients limit 1;
        insert into public.recipe_steps(recipe_id, step_number, instruction)
        values (v_rid, 1, 'Chế biến món phân trang đạt độ dài tối thiểu.');
    end loop;
end $$;

select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;
do $$
declare
    v_page1_cnt int;
    v_page2_cnt int;
    v_overlap_cnt int;
    v_last_ts timestamptz;
    v_last_id uuid;
begin
    create temp table p1_ids on commit drop as
    select id, published_at from public.get_public_community_feed(null, null, 10);
    select count(*) into v_page1_cnt from p1_ids;
    if v_page1_cnt <> 10 then raise exception 'Cursor page 1 kỳ vọng 10, nhận %', v_page1_cnt; end if;

    select published_at, id into v_last_ts, v_last_id
    from p1_ids order by published_at asc, id asc limit 1;

    create temp table p2_ids on commit drop as
    select id, published_at from public.get_public_community_feed(v_last_ts, v_last_id, 10);
    select count(*) into v_page2_cnt from p2_ids;
    if v_page2_cnt <> 3 then raise exception 'Cursor page 2 kỳ vọng 3, nhận %', v_page2_cnt; end if;

    select count(*) into v_overlap_cnt from p1_ids join p2_ids using (id);
    if v_overlap_cnt <> 0 then raise exception 'Phát hiện % bản ghi trùng giữa Page 1 và Page 2!', v_overlap_cnt; end if;
end $$;

reset role;
delete from public.recipes where id between '99990000-0000-4000-8000-000000000101'::uuid and '99990000-0000-4000-8000-000000000112'::uuid;

-- ============================================================================
-- TEST 6: Xóa tài khoản (011) với 2 tài khoản độc lập, lease, khóa ghi đa thiết bị & lọc sở hữu ảnh
-- ============================================================================
reset role;
select set_config('request.jwt.claim.sub', '40000000-0000-4000-8000-000000000004', false);
set role authenticated;

do $$
begin
    -- User thường KHÔNG được gọi service RPCs
    begin
        perform public.service_begin_account_deletion('40000000-0000-4000-8000-000000000004'::uuid, gen_random_uuid(), true, 600);
        raise exception 'Authenticated user không được phép gọi service_begin_account_deletion!';
    exception when insufficient_privilege then null;
    end;
    begin
        perform public.service_collect_and_detach_account_data('40000000-0000-4000-8000-000000000004'::uuid, null);
        raise exception 'Authenticated user không được phép gọi service_collect_and_detach_account_data!';
    exception when insufficient_privilege then null;
    end;
    begin
        perform public.service_verify_deletable_image_paths('40000000-0000-4000-8000-000000000004'::uuid, gen_random_uuid(), '[]'::jsonb);
        raise exception 'Authenticated user không được phép gọi service_verify_deletable_image_paths!';
    exception when insufficient_privilege then null;
    end;
end $$;

reset role;
-- Seed dữ liệu cho Tài khoản Tạm Xóa (DelUser = 4000...004) VÀ Tài khoản B (3000...003) vẫn giữ hoạt động
insert into storage.objects(bucket_id, name) values
  ('user-recipe-images', 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000001.jpg'),
  ('user-recipe-images', 'users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000001.jpg'),
  ('recipe-images', 'system/wiki-hero.jpg');

insert into public.recipes(id, owner_id, title, source_type, status, visibility, image_url)
values
  ('77770000-0000-4000-8000-000000000001', '40000000-0000-4000-8000-000000000004', 'Món hợp lệ chuẩn bị xóa', 'user', 'draft', 'private',
   'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000001.jpg'),
  ('77770000-0000-4000-8000-000000000002', '40000000-0000-4000-8000-000000000004', 'Món trỏ nhầm ảnh system/UserB', 'user', 'draft', 'private',
   'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/system/wiki-hero.jpg'),
  ('77770000-0000-4000-8000-000000000003', '40000000-0000-4000-8000-000000000004', 'Món trỏ nhầm ảnh UserB', 'user', 'draft', 'private',
   'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000001.jpg'),
  ('66660000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000003', 'Món riêng tư của B', 'user', 'draft', 'private',
   'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000001.jpg');

insert into public.user_private_details(user_id, phone, birth_date)
values ('40000000-0000-4000-8000-000000000004', '0988888888', date '1999-01-01');

insert into public.ingredients(name, ingredient_group, created_by)
values ('Gia vị riêng DelUser', 'khac', '40000000-0000-4000-8000-000000000004');

-- Bước 1: service_begin_account_deletion cấp lease & kích hoạt khóa đa thiết bị + chặn request trùng
do $$
declare
    v_lease_1 uuid := '55550000-0000-4000-8000-000000000001';
    v_lease_2 uuid := '55550000-0000-4000-8000-000000000002';
    v_begin1 jsonb;
    v_begin2 jsonb;
begin
    v_begin1 := public.service_begin_account_deletion('40000000-0000-4000-8000-000000000004'::uuid, v_lease_1, true, 600);
    if v_begin1 ->> 'action' <> 'proceed' then
        raise exception 'Kỳ vọng action=proceed, nhận %', v_begin1;
    end if;

    v_begin2 := public.service_begin_account_deletion('40000000-0000-4000-8000-000000000004'::uuid, v_lease_2, true, 600);
    if v_begin2 ->> 'action' <> 'in_progress' then
        raise exception 'Request trùng đồng thời phải nhận in_progress, nhận %', v_begin2;
    end if;

    if not private.is_account_deletion_active('40000000-0000-4000-8000-000000000004'::uuid) then
        raise exception 'is_account_deletion_active phải trả về true cho DelUser!';
    end if;
    if private.is_account_deletion_active('30000000-0000-4000-8000-000000000003'::uuid) then
        raise exception 'is_account_deletion_active KHÔNG được khóa User B!';
    end if;
end $$;

-- Bước 2: Giả lập phiên khác của DelUser cố ghi dữ liệu hoặc upload/xóa Storage -> PHẢI bị chặn hết!
reset role;
select set_config('request.jwt.claim.sub', '40000000-0000-4000-8000-000000000004', false);
set role authenticated;

do $$
begin
    begin
        insert into public.recipes(owner_id, title, source_type, status, visibility)
        values ('40000000-0000-4000-8000-000000000004', 'Món lách khi đang xóa', 'user', 'draft', 'private');
        raise exception 'Phiên khác không được phép tạo công thức khi tài khoản đang xóa!';
    exception when sqlstate '42501' then null;
    end;

    begin
        perform public.update_my_account_info('Đổi tên khi đang xóa', '0901112223', date '1995-01-01');
        raise exception 'Không được cập nhật account info khi tài khoản đang xóa!';
    exception when sqlstate '42501' then null;
    end;

    begin
        insert into public.favorites(user_id, recipe_id)
        values ('40000000-0000-4000-8000-000000000004', '88880000-0000-4000-8000-000000000001');
        raise exception 'Không được thêm favorite khi tài khoản đang xóa!';
    exception when sqlstate '42501' or insufficient_privilege then null;
    end;

    begin
        insert into storage.objects(bucket_id, name)
        values ('user-recipe-images', 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000099.jpg');
        raise exception 'Không được upload Storage mới khi tài khoản đang xóa!';
    exception when insufficient_privilege then null;
    end;
end $$;

-- User B (không bị xóa) vẫn lưu công thức bình thường
reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;
select public.user_save_recipe(
  '66660000-0000-4000-8000-000000000002'::uuid,
  null,
  'Canh rau của B',
  null, null, 5, 10, 2, 'de', array['trua']::text[], 'mon_chay', true, 'thap', null, false,
  'draft', '[]'::jsonb, '[]'::jsonb, 'mon_chinh', 'private'
) as b_draft_res \gset
delete from public.recipes where id = '66660000-0000-4000-8000-000000000002';

-- Bước 3: Service dọn DB, xác minh quyền sở hữu ảnh (chặn system/ và UserB), hoàn tất job & xóa auth.users
reset role;
do $$
declare
    v_lease_1 uuid := '55550000-0000-4000-8000-000000000001';
    v_res jsonb;
    v_verify jsonb;
    v_status_res jsonb;
    v_cnt int;
    v_ing_owner uuid;
    v_candidates jsonb;
begin
    v_res := public.service_collect_and_detach_account_data('40000000-0000-4000-8000-000000000004'::uuid, v_lease_1);
    if jsonb_array_length(v_res -> 'image_paths') <> 1 then
        raise exception 'Kỳ vọng đúng 1 ảnh hợp lệ của DelUser (loại system/ và UserB), nhận %', v_res -> 'image_paths';
    end if;

    v_candidates := jsonb_build_array(
        jsonb_build_object('bucket_id', 'user-recipe-images', 'object_name', 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000001.jpg'),
        jsonb_build_object('bucket_id', 'recipe-images', 'object_name', 'system/wiki-hero.jpg'),
        jsonb_build_object('bucket_id', 'user-recipe-images', 'object_name', 'users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000001.jpg'),
        jsonb_build_object('bucket_id', 'user-recipe-images', 'object_name', 'users/40000000-0000-4000-8000-000000000004/../evil.jpg')
    );
    v_verify := public.service_verify_deletable_image_paths('40000000-0000-4000-8000-000000000004'::uuid, v_lease_1, v_candidates);
    if jsonb_array_length(v_verify -> 'approved_paths') <> 1
       or jsonb_array_length(v_verify -> 'rejected_paths') <> 3 then
        raise exception 'service_verify_deletable_image_paths lọc sai: %', v_verify;
    end if;

    select created_by into v_ing_owner from public.ingredients where name = 'Gia vị riêng DelUser';
    if v_ing_owner is not null then
        raise exception 'ingredients.created_by của DelUser chưa được set NULL!';
    end if;

    delete from storage.objects
    where bucket_id = 'user-recipe-images'
      and name = 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000001.jpg';

    v_status_res := public.service_set_deletion_job_status(
        '40000000-0000-4000-8000-000000000004'::uuid,
        'completed',
        null,
        v_lease_1,
        'completed'
    );
    if v_status_res ->> 'status' <> 'completed' or v_status_res ->> 'stage' <> 'completed' then
        raise exception 'service_set_deletion_job_status trả về sai: %', v_status_res;
    end if;

    delete from auth.users where id = '40000000-0000-4000-8000-000000000004';
    select count(*) into v_cnt from public.recipes where owner_id = '40000000-0000-4000-8000-000000000004';
    if v_cnt <> 0 then raise exception 'Account recipes not deleted!'; end if;

    -- Đảm bảo User B và system/ vẫn còn nguyên
    select count(*) into v_cnt from public.recipes where id = '66660000-0000-4000-8000-000000000001';
    if v_cnt <> 1 then raise exception 'Công thức của User B bị ảnh hưởng khi xóa DelUser!'; end if;
    select count(*) into v_cnt from storage.objects where bucket_id = 'recipe-images' and name = 'system/wiki-hero.jpg';
    if v_cnt <> 1 then raise exception 'Ảnh system/wiki-hero.jpg bị xóa nhầm!'; end if;
    select count(*) into v_cnt from storage.objects where bucket_id = 'user-recipe-images' and name = 'users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000001.jpg';
    if v_cnt <> 1 then raise exception 'Ảnh của User B bị xóa nhầm!'; end if;
end $$;

-- ============================================================================
-- TEST 6B: Access token (JWT) cũ của tài khoản đã xóa (status = 'completed')
--          KHÔNG thể tiếp tục ghi DB hoặc upload Storage trong thời gian token chưa hết hạn
-- ============================================================================
reset role;
select set_config('request.jwt.claim.sub', '40000000-0000-4000-8000-000000000004', false);
set role authenticated;

do $$
begin
    if not private.is_account_deletion_active('40000000-0000-4000-8000-000000000004'::uuid)
       or not private.is_account_deletion_active_now('40000000-0000-4000-8000-000000000004'::uuid) then
        raise exception 'is_account_deletion_active* phải giữ true khi status = completed!';
    end if;

    begin
        insert into storage.objects(bucket_id, name)
        values ('user-recipe-images', 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000888.jpg');
        raise exception 'JWT cũ sau khi completed KHÔNG được phép upload ảnh mới!';
    exception when sqlstate '42501' or insufficient_privilege then null;
    end;

    begin
        perform public.user_save_recipe(
            '77770000-0000-4000-8000-000000000888'::uuid, null, 'Món lách JWT cũ', null, null,
            5, 10, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
            'draft', '[]'::jsonb, '[]'::jsonb, 'mon_chinh', 'private'
        );
        raise exception 'JWT cũ sau khi completed KHÔNG được phép gọi user_save_recipe!';
    exception when sqlstate '42501' then null;
    end;

    begin
        insert into public.recipes(id, owner_id, title, source_type, status, visibility)
        values ('77770000-0000-4000-8000-000000000889', '40000000-0000-4000-8000-000000000004', 'Ghi thẳng sau completed', 'user', 'draft', 'private');
        raise exception 'JWT cũ sau khi completed KHÔNG được phép INSERT recipes!';
    exception when sqlstate '42501' or insufficient_privilege then null;
    end;

    begin
        perform public.update_my_account_info('Tên ma sau completed', '0909999999', date '1999-01-01');
        raise exception 'JWT cũ sau khi completed KHÔNG được phép cập nhật account info!';
    exception when sqlstate '42501' then null;
    end;

    begin
        insert into public.favorites(user_id, recipe_id)
        values ('40000000-0000-4000-8000-000000000004', '88880000-0000-4000-8000-000000000001');
        raise exception 'JWT cũ sau khi completed KHÔNG được phép INSERT favorites!';
    exception when sqlstate '42501' or insufficient_privilege then null;
    end;
end $$;

-- ============================================================================
-- TEST 6C: Mô phỏng Supabase Storage Server (role supabase_storage_admin + JWT claim)
--          cấp quyền chạy statement trigger acquire_user_write_guard mà vẫn khóa user đã/đang xóa
-- ============================================================================
reset role;
do $$
begin
    if not exists (select 1 from pg_roles where rolname = 'supabase_storage_admin') then
        create role supabase_storage_admin bypassrls;
    end if;
    if not exists (select 1 from pg_roles where rolname = 'service_role') then
        create role service_role bypassrls;
    end if;
end $$;
grant usage on schema storage to supabase_storage_admin, service_role;
grant select, insert, update, delete on storage.objects to supabase_storage_admin, service_role;
grant usage on schema auth to supabase_storage_admin, service_role;
grant execute on function auth.uid() to supabase_storage_admin, service_role;

\ir ../sql/hotfix_011_storage_write_guard_grants.sql

-- User B hợp lệ upload dưới role supabase_storage_admin + claim authenticated -> PHẢI thành công
select set_config('request.jwt.claim.role', 'authenticated', false);
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role supabase_storage_admin;
insert into storage.objects(bucket_id, name)
values ('user-recipe-images', 'users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000099.png');

-- DelUser (completed) upload dưới supabase_storage_admin + claim authenticated -> PHẢI bị chặn 42501
reset role;
select set_config('request.jwt.claim.role', 'authenticated', false);
select set_config('request.jwt.claim.sub', '40000000-0000-4000-8000-000000000004', false);
set role supabase_storage_admin;
do $$
begin
    begin
        insert into storage.objects(bucket_id, name)
        values ('user-recipe-images', 'users/40000000-0000-4000-8000-000000000004/50000000-0000-4000-8000-000000000999.png');
        raise exception 'supabase_storage_admin với JWT user đã xóa KHÔNG được phép INSERT!';
    exception when sqlstate '42501' then null;
    end;
end $$;

-- service_role dọn object của User B dưới supabase_storage_admin -> PHẢI thành công (không lỗi ACL)
reset role;
select set_config('request.jwt.claim.role', 'service_role', false);
select set_config('request.jwt.claim.sub', '', false);
set role supabase_storage_admin;
delete from storage.objects
where bucket_id = 'user-recipe-images'
  and name = 'users/30000000-0000-4000-8000-000000000003/60000000-0000-4000-8000-000000000099.png';
reset role;
select set_config('request.jwt.claim.role', '', false);

reset role;
do $$
declare
    v_leaked_objs int;
    v_leaked_recs int;
begin
    select count(*) into v_leaked_objs from storage.objects
    where bucket_id = 'user-recipe-images' and name like 'users/40000000-0000-4000-8000-000000000004/%';
    select count(*) into v_leaked_recs from public.recipes
    where owner_id = '40000000-0000-4000-8000-000000000004';
    if v_leaked_objs <> 0 or v_leaked_recs <> 0 then
        raise exception 'Phát hiện dữ liệu rò rỉ từ JWT cũ sau completed: objs=% recs=%', v_leaked_objs, v_leaked_recs;
    end if;
end $$;

-- ============================================================================
-- TEST 7: Rollback 009 -> 012 + Giữ nguyên an toàn trạng thái Private & Removed
-- ============================================================================
delete from public.recipes where id = '66660000-0000-4000-8000-000000000001';
update public.recipes set image_url = null where image_url like '%user-recipe-images%';
delete from storage.objects where bucket_id = 'user-recipe-images';

\ir ../sql/rollback/rollback_009_to_012.sql

do $$
declare
    v_priv_after text;
    v_rem_after text;
    v_pub_after text;
begin
    if exists (select 1 from storage.buckets where id = 'user-recipe-images') then
        raise exception 'Rollback thất bại: bucket user-recipe-images vẫn tồn tại!';
    end if;
    if exists (select 1 from information_schema.columns where table_schema = 'public' and table_name = 'recipes' and column_name = 'category') then
        raise exception 'Rollback thất bại: cột category vẫn tồn tại!';
    end if;
    if to_regclass('public.user_private_details') is not null then
        raise exception 'Rollback thất bại: user_private_details vẫn tồn tại!';
    end if;

    -- Công thức published+private (9999...011) PHẢI trở thành draft; KHÔNG được công khai!
    select status into v_priv_after from public.recipes where id = '99990000-0000-4000-8000-000000000011';
    if v_priv_after <> 'draft' then
        raise exception 'Rollback đã công khai nhầm bài Private! status=%', v_priv_after;
    end if;

    -- Công thức removed (9999...010) PHẢI trở thành rejected; KHÔNG được công khai!
    select status into v_rem_after from public.recipes where id = '99990000-0000-4000-8000-000000000010';
    if v_rem_after <> 'rejected' then
        raise exception 'Rollback không chuyển removed -> rejected! status=%', v_rem_after;
    end if;

    -- Công thức published+public hợp lệ (8888...001) giữ nguyên published
    select status into v_pub_after from public.recipes where id = '88880000-0000-4000-8000-000000000001';
    if v_pub_after <> 'published' then
        raise exception 'Rollback làm mất bài Public hợp lệ! status=%', v_pub_after;
    end if;
end $$;

-- ============================================================================
-- TEST 8: Ma trận truy cập SAU ROLLBACK (Anonymous, User A, User B, Admin)
-- ============================================================================
-- 8.1 Anonymous sau rollback
reset role;
select set_config('request.jwt.claim.sub', '', false);
set role anon;
do $$
declare
    v_cnt int;
begin
    select count(*) into v_cnt from public.recipes where id in ('99990000-0000-4000-8000-000000000011', '99990000-0000-4000-8000-000000000010');
    if v_cnt <> 0 then raise exception 'Anon nhìn thấy bài Private-turned-draft hoặc Removed-turned-rejected sau rollback!'; end if;

    select count(*) into v_cnt from public.recipes where id = '88880000-0000-4000-8000-000000000001';
    if v_cnt <> 1 then raise exception 'Anon không đọc được bài Public hợp lệ sau rollback!'; end if;

    begin
        perform public.admin_review_recipe('88880000-0000-4000-8000-000000000001'::uuid, 'published', now());
        raise exception 'Anon không được phép gọi admin_review_recipe sau rollback!';
    exception when insufficient_privilege then null;
    end;
end $$;

-- 8.2 User B (không phải chủ bài) sau rollback: bị chặn hoàn toàn khỏi draft/rejected & ảnh chưa published
reset role;
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
set role authenticated;
do $$
declare
    v_cnt int;
begin
    select count(*) into v_cnt from public.recipes where id in ('99990000-0000-4000-8000-000000000011', '99990000-0000-4000-8000-000000000010', '88880000-0000-4000-8000-000000000003');
    if v_cnt <> 0 then raise exception 'User B đọc được bài draft/rejected của A sau rollback!'; end if;

    select count(*) into v_cnt from public.recipe_ingredients where recipe_id in ('99990000-0000-4000-8000-000000000011', '99990000-0000-4000-8000-000000000010');
    if v_cnt <> 0 then raise exception 'User B đọc được recipe_ingredients của A sau rollback!'; end if;

    select count(*) into v_cnt from public.recipe_steps where recipe_id in ('99990000-0000-4000-8000-000000000011', '99990000-0000-4000-8000-000000000010');
    if v_cnt <> 0 then raise exception 'User B đọc được recipe_steps của A sau rollback!'; end if;

    select count(*) into v_cnt from public.favorites where user_id = '30000000-0000-4000-8000-000000000003' and recipe_id = '88880000-0000-4000-8000-000000000001';
    if v_cnt <> 1 then raise exception 'Favorite của User B vào bài Public bị mất sau rollback!'; end if;

    begin
        update public.recipes set title = 'B phá' where id = '88880000-0000-4000-8000-000000000001';
    exception when insufficient_privilege then null;
    end;
end $$;

-- 8.3 User A (Chủ sở hữu) sau rollback: dùng lại được user_save_recipe 18 tham số & gửi pending, bị chặn gọi Admin RPC
reset role;
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

select public.user_save_recipe(
  '99990000-0000-4000-8000-000000000012'::uuid,
  null,
  'Món gửi duyệt sau rollback',
  null, null, 10, 15, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
  'pending',
  '[{"ingredient_name":"Thịt ba chỉ","ingredient_group":"thit","quantity_text":"200g"}]'::jsonb,
  '[{"instruction":"Kho thịt với nước mắm trong 15 phút cho săn lại."}]'::jsonb
) as rollback_pending_res \gset
select set_config('yumie.rb_pending_upd', (:'rollback_pending_res'::jsonb ->> 'updated_at'), false);

do $$
declare
    v_cnt int;
begin
    select count(*) into v_cnt from public.recipes where id in ('99990000-0000-4000-8000-000000000011', '99990000-0000-4000-8000-000000000010');
    if v_cnt <> 2 then raise exception 'User A không thấy bài của chính mình sau rollback!'; end if;

    begin
        perform public.admin_review_recipe('99990000-0000-4000-8000-000000000012'::uuid, 'published', current_setting('yumie.rb_pending_upd')::timestamptz);
        raise exception 'User A không được phép gọi admin_review_recipe!';
    exception when sqlstate '42501' then null;
    end;
end $$;

-- 8.4 Admin sau rollback: dùng lại admin_review_recipe (PT409 khi stale) & admin_save_recipe 25 tham số
reset role;
select set_config('request.jwt.claim.sub', '10000000-0000-4000-8000-000000000001', false);
set role authenticated;

do $$
declare
    v_wiki public.recipes%rowtype;
    v_approved text;
begin
    begin
        perform public.admin_review_recipe('99990000-0000-4000-8000-000000000012'::uuid, 'published', now() - interval '1 day');
        raise exception 'Expected PT409 on stale updated_at in restored admin_review_recipe!';
    exception when sqlstate 'PT409' then null;
    end;

    perform public.admin_review_recipe('99990000-0000-4000-8000-000000000012'::uuid, 'published', current_setting('yumie.rb_pending_upd')::timestamptz);
    select status into v_approved from public.recipes where id = '99990000-0000-4000-8000-000000000012';
    if v_approved <> 'published' then raise exception 'admin_review_recipe không xuất bản được bài sau rollback!'; end if;

    select * into v_wiki from public.recipes where source_type = 'wiki' limit 1;
    perform public.admin_save_recipe(
        v_wiki.id, 'Wiki Test Sau Rollback', 'Mô tả test rollback', null,
        10, 20, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
        'wiki', 'published',
        v_wiki.source_url, v_wiki.source_author, v_wiki.source_license, v_wiki.source_changes,
        v_wiki.image_source_url, v_wiki.image_author, v_wiki.image_license,
        (select jsonb_agg(jsonb_build_object('ingredient_id', ri.ingredient_id, 'quantity_text', ri.quantity_text, 'is_optional', ri.is_optional)) from public.recipe_ingredients ri where ri.recipe_id = v_wiki.id),
        (select jsonb_agg(jsonb_build_object('title', rs.title, 'instruction', rs.instruction)) from public.recipe_steps rs where rs.recipe_id = v_wiki.id)
    );
end $$;

\echo 'PHASE9_SQL_REGRESSION_AND_ROLLBACK_PASS'

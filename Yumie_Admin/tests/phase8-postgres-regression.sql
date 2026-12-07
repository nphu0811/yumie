-- ============================================================================
-- YUMIE PHASE 8 — REPRODUCIBLE POSTGRESQL 18 MIGRATION, RLS & CONCURRENCY TEST
-- Khởi tạo fixture Supabase Auth + Storage, nạp V2 schema + migrations 001..006
-- và kiểm chứng toàn bộ SQLSTATE, số bản ghi trước/sau, không coi 0-row RLS DELETE
-- là exception.
-- ============================================================================
\set ON_ERROR_STOP on

do $$ begin
  if not exists (select 1 from pg_roles where rolname = 'anon') then create role anon; end if;
  if not exists (select 1 from pg_roles where rolname = 'authenticated') then create role authenticated; end if;
end $$;
create schema auth;
create table auth.users(id uuid primary key, email text, raw_user_meta_data jsonb default '{}'::jsonb);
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
-- Broad fixture policy to prove migration 003/006 RESTRICTIVE guards hold
create policy fixture_broad_access on storage.objects for all to anon, authenticated using (true) with check (true);

\ir fixtures/yumie_schema_v2_admin.sql
\ir ../sql/001_admin_save_recipe_rpc.sql
\ir ../sql/002_admin_review_recipe.sql
\ir ../sql/003_recipe_images_storage.sql
\ir ../sql/005_user_save_recipe_rpc.sql
\ir ../sql/006_user_recipe_images_storage.sql
\ir ../sql/007_fix_rpc_conflict_sqlstate.sql
\ir ../sql/008_social_login_profiles_and_identity_guard.sql

-- Bucket khác không bị ảnh hưởng
insert into storage.buckets(id, name, public) values ('other-bucket', 'other-bucket', false);

insert into auth.users(id) values
  ('10000000-0000-4000-8000-000000000001'), -- Admin
  ('20000000-0000-4000-8000-000000000002'), -- User A
  ('30000000-0000-4000-8000-000000000003'); -- User B
insert into private.admin_users(user_id) values ('10000000-0000-4000-8000-000000000001');
insert into public.ingredients(id, name, ingredient_group) values
  ('aaaaaaaa-0000-4000-8000-000000000001', 'Trứng gà', 'trung');

-- ============================================================================
-- TEST GROUP 1: User A idempotent create + query-string image + Storage lock
-- ============================================================================
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

insert into storage.objects(bucket_id, name) values
  ('recipe-images', 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg');

-- Transaction 1a: Create draft
select public.user_save_recipe(
  '99990000-0000-4000-8000-000000000001'::uuid,
  null,
  'Trứng chiên idempotent',
  'Mô tả P8',
  'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg?v=123#frag',
  5, 10, 2, 'de', array['sang']::text[], 'mon_man', false, 'thap', 'Mẹo nhỏ', false,
  'draft',
  '[{"ingredient_name":"  Hành   tím P8 ","ingredient_group":"rau","quantity_text":"2 củ","is_optional":false}]'::jsonb,
  '[{"title":"Sơ chế","instruction":"Băm nhỏ hành tím và đánh tan trứng cùng gia vị."}]'::jsonb
) as created_res \gset

-- Lưu updated_at cũ vào session config để dùng giữa các transaction riêng biệt
select set_config('yumie.t1_updated_at', :'created_res'::jsonb ->> 'updated_at', false);

-- Transaction 1b: Duplicate CREATE với cùng UUID & p_expected_updated_at = NULL -> PHẢI PT409 (HTTP 409 Conflict)
do $$
declare
  v_client_id uuid := '99990000-0000-4000-8000-000000000001';
  v_count_before int;
  v_count_after int;
begin
  select count(*) into v_count_before from public.recipes where owner_id = '20000000-0000-4000-8000-000000000002';
  begin
    perform public.user_save_recipe(
      v_client_id, null, 'Trứng chiên trùng', null, null,
      5, 5, 1, 'de', array['sang']::text[], 'mon_man', false, 'thap', null, false,
      'draft', '[]'::jsonb, '[]'::jsonb
    );
    raise exception 'Expected SQLSTATE PT409 on duplicate client UUID create!';
  exception when sqlstate 'PT409' then null;
  end;
  select count(*) into v_count_after from public.recipes where owner_id = '20000000-0000-4000-8000-000000000002';
  if v_count_before <> v_count_after then
    raise exception 'Duplicate row was created!';
  end if;
end $$;

-- Đảm bảo now() tiến lên ít nhất 1 microsecond/millisecond giữa các transaction
select pg_sleep(0.02);

-- Transaction 1c: Update hợp lệ dùng đúng updated_at + kiểm tra khử trùng lặp tên nguyên liệu
do $$
declare
  v_client_id uuid := '99990000-0000-4000-8000-000000000001';
  v_t1 timestamptz := current_setting('yumie.t1_updated_at')::timestamptz;
  v_ing_cnt int;
begin
  perform public.user_save_recipe(
    v_client_id, v_t1,
    'Trứng chiên cập nhật', 'Mô tả mới',
    'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg?v=123#frag',
    6, 12, 2, 'de', array['sang','trua']::text[], 'mon_man', false, 'thap', null, false,
    'draft',
    '[{"ingredient_name":"hành tím p8","ingredient_group":"rau","quantity_text":"3 củ","is_optional":false}]'::jsonb,
    '[{"instruction":"Bước một có độ dài lớn hơn mười ký tự hợp lệ."}]'::jsonb
  );
  select count(*) into v_ing_cnt from public.ingredients where lower(regexp_replace(btrim(name), '\s+', ' ', 'g')) = 'hành tím p8';
  if v_ing_cnt <> 1 then
    raise exception 'Ingredient normalization failed, count=%', v_ing_cnt;
  end if;
end $$;

-- Transaction 1d: Dùng lại updated_at cũ (v_t1) sau khi Transaction 1c đã commit -> PHẢI lỗi PT409 + ảnh vẫn không thể xóa
do $$
declare
  v_client_id uuid := '99990000-0000-4000-8000-000000000001';
  v_t1 timestamptz := current_setting('yumie.t1_updated_at')::timestamptz;
  v_deleted_cnt int;
begin
  begin
    perform public.user_save_recipe(
      v_client_id, v_t1,
      'Ghi đè cũ', null, null, 5, 5, 1, 'de', array['sang']::text[], 'mon_man', false, 'thap', null, false,
      'draft', '[]'::jsonb, '[]'::jsonb
    );
    raise exception 'Expected SQLSTATE PT409 on stale updated_at!';
  exception when sqlstate 'PT409' then null;
  end;

  with del as (
    delete from storage.objects
    where bucket_id = 'recipe-images'
      and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg'
    returning id
  )
  select count(*) into v_deleted_cnt from del;
  if v_deleted_cnt <> 0 then
    raise exception 'Referenced image with query string was wrongly deleted! count=%', v_deleted_cnt;
  end if;
end $$;

-- ============================================================================
-- TEST GROUP 2: Cross-user reference & RLS boundary (User B vs User A & Admin)
-- ============================================================================
-- Chèn một công thức của User B (trên quyền superuser tạm chỉ để mô phỏng scenario
-- ảnh của User A bị một công thức khác nằm ngoài RLS SELECT của User A tham chiếu)
reset role;
insert into public.recipes(id, owner_id, title, source_type, status, image_url)
values (
  '99990000-0000-4000-8000-000000000099',
  '30000000-0000-4000-8000-000000000003',
  'Món ẩn của User B',
  'user',
  'draft',
  'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000009.png?t=9'
);

-- User A upload đúng 000000000009.png rồi gắn/thử xóa trong khi User B đang tham chiếu trong draft ẩn:
-- Với SECURITY INVOKER cũ, User A KHÔNG thấy draft của User B nên sẽ xóa nhầm ảnh.
-- Với SECURITY DEFINER mới, private.user_recipe_image_unused(...) phải trả FALSE và chặn xóa!
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
set role authenticated;

insert into storage.objects(bucket_id, name) values
  ('recipe-images', 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000009.png');

do $$
declare
  v_unused boolean;
  v_del_cnt int;
  v_visible_to_a int;
begin
  select count(*) into v_visible_to_a from public.recipes where id = '99990000-0000-4000-8000-000000000099';
  if v_visible_to_a <> 0 then
    raise exception 'RLS leak: User A can read User B private draft!';
  end if;

  select private.user_recipe_image_unused('users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000009.png')
  into v_unused;
  if v_unused is distinct from false then
    raise exception 'SECURITY DEFINER unused check failed: expected false when cross-user private draft references image!';
  end if;

  with del as (
    delete from storage.objects
    where bucket_id = 'recipe-images'
      and name = 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000009.png'
    returning id
  )
  select count(*) into v_del_cnt from del;
  if v_del_cnt <> 0 then
    raise exception 'User A deleted cross-user referenced image!';
  end if;
end $$;

-- User B cố tình gắn ảnh của User A qua Data API trực tiếp hoặc qua RPC đều bị chặn SQLSTATE 42501
select set_config('request.jwt.claim.sub', '30000000-0000-4000-8000-000000000003', false);
do $$
declare
  v_b_recipes_before int;
  v_b_recipes_after int;
  v_del_a_cnt int;
begin
  select count(*) into v_b_recipes_before from public.recipes where owner_id = '30000000-0000-4000-8000-000000000003';

  -- Direct Data API insert referencing User A image
  begin
    insert into public.recipes(owner_id, title, source_type, status, image_url)
    values (
      '30000000-0000-4000-8000-000000000003',
      'Trộm URL ảnh',
      'user',
      'draft',
      'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg'
    );
    raise exception 'Expected SQLSTATE 42501 on direct Data API cross-user image insert!';
  exception when sqlstate '42501' then null;
  end;

  -- Direct Data API insert attempting status='published' -> SQLSTATE 42501
  begin
    insert into public.recipes(owner_id, title, source_type, status)
    values ('30000000-0000-4000-8000-000000000003', 'Tự publish', 'user', 'published');
    raise exception 'Expected SQLSTATE 42501 on direct published insert!';
  exception when sqlstate '42501' then null;
  end;

  -- Direct Data API insert attempting empty pending -> SQLSTATE 22023
  begin
    insert into public.recipes(owner_id, title, source_type, status)
    values ('30000000-0000-4000-8000-000000000003', 'Tự pending rỗng', 'user', 'pending');
    raise exception 'Expected SQLSTATE 22023 on direct empty pending insert!';
  exception when sqlstate '22023' then null;
  end;

  -- User B DELETE công thức của User A -> 0 rows returned (no false exception!)
  with del as (
    delete from public.recipes where id = '99990000-0000-4000-8000-000000000001' returning id
  )
  select count(*) into v_del_a_cnt from del;
  if v_del_a_cnt <> 0 then
    raise exception 'User B deleted User A recipe!';
  end if;

  -- User B ghi vào bucket khác ('other-bucket') không bị ảnh hưởng
  insert into storage.objects(bucket_id, name) values ('other-bucket', 'hello.txt');
  delete from storage.objects where bucket_id = 'other-bucket' and name = 'hello.txt';

  select count(*) into v_b_recipes_after from public.recipes where owner_id = '30000000-0000-4000-8000-000000000003';
  if v_b_recipes_before <> v_b_recipes_after then
    raise exception 'Recipe count mismatch for User B';
  end if;
end $$;

-- ============================================================================
-- TEST GROUP 3: DELETE draft -> pending block -> delete unused image -> Admin review
-- ============================================================================
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
do $$
declare
  v_row recipes%rowtype;
  v_del_pending int;
  v_del_valid int;
  v_img_unused text := 'users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000077.webp';
begin
  select * into v_row from public.recipes where id = '99990000-0000-4000-8000-000000000001';
  perform public.user_save_recipe(
    v_row.id, v_row.updated_at, v_row.title, null, v_row.image_url,
    5, 10, 2, 'de', array['sang']::text[], 'mon_man', false, 'thap', null, false,
    'pending',
    '[{"ingredient_id":"aaaaaaaa-0000-4000-8000-000000000001","quantity_text":"2 quả"}]'::jsonb,
    '[{"instruction":"Bước hướng dẫn gửi duyệt hợp lệ trên mười ký tự."}]'::jsonb
  );

  -- Khi đã chuyển sang pending, DELETE bằng user_id phải trả về 0 dòng
  with del as (
    delete from public.recipes where id = v_row.id returning id
  )
  select count(*) into v_del_pending from del;
  if v_del_pending <> 0 then
    raise exception 'Pending recipe was deleted by owner!';
  end if;

  -- Tạo một bản nháp khác và xóa thành công (trả về 1 dòng)
  perform public.user_save_recipe(
    '99990000-0000-4000-8000-000000000002', null, 'Nháp để xóa', null, null,
    5, 5, 1, 'de', array['trua']::text[], 'mon_man', false, 'thap', null, false,
    'draft', '[]'::jsonb, '[]'::jsonb
  );
  with del as (
    delete from public.recipes where id = '99990000-0000-4000-8000-000000000002' returning id
  )
  select count(*) into v_del_valid from del;
  if v_del_valid <> 1 then
    raise exception 'Valid draft delete returned %, expected 1!', v_del_valid;
  end if;

  -- Ảnh unused riêng của User A xóa thành công (1 dòng)
  insert into storage.objects(bucket_id, name) values ('recipe-images', v_img_unused);
  with del as (
    delete from storage.objects where bucket_id = 'recipe-images' and name = v_img_unused returning id
  )
  select count(*) into v_del_valid from del;
  if v_del_valid <> 1 then
    raise exception 'Unused user image delete returned %, expected 1!', v_del_valid;
  end if;
end $$;

-- Admin kiểm tra xem pending của User A và duyệt thành công, sau đó phiên Admin thứ 2 dùng updated_at cũ phải nhận PT409
select set_config('request.jwt.claim.sub', '10000000-0000-4000-8000-000000000001', false);
do $$
declare
  v_updated timestamptz;
  v_status text;
begin
  insert into storage.objects(bucket_id, name) values ('recipe-images', 'system/70000000-0000-4000-8000-000000000007.jpg');
  select updated_at into v_updated from public.recipes where id = '99990000-0000-4000-8000-000000000001';
  perform public.admin_review_recipe('99990000-0000-4000-8000-000000000001', 'published', v_updated);
  select status into v_status from public.recipes where id = '99990000-0000-4000-8000-000000000001';
  if v_status <> 'published' then
    raise exception 'Admin publish failed';
  end if;

  begin
    perform public.admin_review_recipe('99990000-0000-4000-8000-000000000001', 'rejected', v_updated);
    raise exception 'Expected SQLSTATE PT409 on second concurrent admin_review_recipe!';
  exception when sqlstate 'PT409' then null;
  end;

  select status into v_status from public.recipes where id = '99990000-0000-4000-8000-000000000001';
  if v_status <> 'published' then
    raise exception 'Conflicting second admin review overwrote status to %!', v_status;
  end if;
end $$;

-- Phase 8.1: UPDATE must be denied even for unused own images and when an
-- unrelated broad permissive policy exists (fixture_broad_access above).
select set_config('request.jwt.claim.sub', '20000000-0000-4000-8000-000000000002', false);
do $$
declare n int;
begin
  insert into storage.objects(bucket_id,name) values
    ('recipe-images','users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000081.jpg');
  with changed as (update storage.objects set name=name where bucket_id='recipe-images'
    and name='users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000081.jpg' returning id)
  select count(*) into n from changed;
  if n <> 0 then raise exception 'Unused own image overwrite allowed!'; end if;
  begin
    insert into public.recipes(owner_id,title,source_type,status,image_url) values
      ('20000000-0000-4000-8000-000000000002','Missing image','user','draft',
       'https://example.supabase.co/storage/v1/object/public/recipe-images/users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000082.jpg');
    raise exception 'Direct write accepted missing image!';
  exception when sqlstate '22023' then null; end;
end $$;
reset role;
-- Privileged Storage metadata deletion must abort, not silently skip a row.
do $$ begin
  begin
    delete from storage.objects where bucket_id='recipe-images'
      and name='users/20000000-0000-4000-8000-000000000002/40000000-0000-4000-8000-000000000004.jpg';
    raise exception 'Privileged deletion did not abort!';
  exception when sqlstate '23503' then null; end;
end $$;

-- ============================================================================
-- TEST GROUP 4: Migration 008 OAuth Profile Metadata, Missing Email & No Dup
-- ============================================================================
insert into auth.users(id, email, raw_user_meta_data) values
  ('40000000-0000-4000-8000-000000000010', 'google.tester@gmail.com',
   '{"full_name":"Nguyễn Google","picture":"https://lh3.googleusercontent.com/a/test123","email_verified":true}'::jsonb),
  ('40000000-0000-4000-8000-000000000011', null,
   '{"name":"Trần Facebook","picture":{"data":{"url":"https://platform-lookaside.fbsbx.com/avatar.jpg"}}}'::jsonb),
  ('40000000-0000-4000-8000-000000000012', null,
   '{"picture":"javascript:alert(1)"}'::jsonb),
  ('40000000-0000-4000-8000-000000000013', 'http.avatar@gmail.com',
   '{"name":"Http Avatar","avatar_url":"http://insecure.example.com/avatar.jpg"}'::jsonb);

do $$
declare
  v_p public.profiles%rowtype;
  v_cnt int;
begin
  select * into v_p from public.profiles where id = '40000000-0000-4000-8000-000000000010';
  if v_p.display_name <> 'Nguyễn Google' or v_p.avatar_url <> 'https://lh3.googleusercontent.com/a/test123' then
    raise exception 'Google profile metadata mismatch: %, %', v_p.display_name, v_p.avatar_url;
  end if;

  select * into v_p from public.profiles where id = '40000000-0000-4000-8000-000000000011';
  if v_p.display_name <> 'Trần Facebook' or v_p.avatar_url <> 'https://platform-lookaside.fbsbx.com/avatar.jpg' then
    raise exception 'Facebook missing-email profile mismatch: %, %', v_p.display_name, v_p.avatar_url;
  end if;

  select * into v_p from public.profiles where id = '40000000-0000-4000-8000-000000000012';
  if v_p.display_name <> 'Đầu bếp Yumie' or v_p.avatar_url is not null then
    raise exception 'Fallback/unsafe avatar check failed: %, %', v_p.display_name, v_p.avatar_url;
  end if;

  select * into v_p from public.profiles where id = '40000000-0000-4000-8000-000000000013';
  if v_p.display_name <> 'Http Avatar' or v_p.avatar_url is not null then
    raise exception 'Non-HTTPS avatar URL should be rejected: %, %', v_p.display_name, v_p.avatar_url;
  end if;

  -- Simulate identity link updating existing user metadata without duplicating profile or overwriting custom display_name
  update public.profiles set display_name = 'Bếp trưởng A' where id = '20000000-0000-4000-8000-000000000002';
  update auth.users
  set raw_user_meta_data = '{"full_name":"Tên Mới Google","avatar_url":"https://lh3.googleusercontent.com/a/linked"}'::jsonb
  where id = '20000000-0000-4000-8000-000000000002';

  select count(*) into v_cnt from public.profiles where id = '20000000-0000-4000-8000-000000000002';
  select * into v_p from public.profiles where id = '20000000-0000-4000-8000-000000000002';
  if v_cnt <> 1 or v_p.display_name <> 'Bếp trưởng A' or v_p.avatar_url <> 'https://lh3.googleusercontent.com/a/linked' then
    raise exception 'Linked account profile sync failed: cnt=%, name=%, avatar=%', v_cnt, v_p.display_name, v_p.avatar_url;
  end if;
end $$;

select 'PHASE8_SQL_REGRESSION_PASS' as result;

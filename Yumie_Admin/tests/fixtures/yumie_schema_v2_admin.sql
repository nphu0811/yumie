-- ============================================================================
-- YUMIE v2 - ANDROID + ADMIN WEB + SUPABASE
-- Schema-only. NO mock recipes, NO seed, NO demo accounts.
-- Run ONCE on a NEW Supabase project in SQL Editor (postgres / database owner).
-- This file replaces yumie_supabase_schema.sql. Do NOT run both.
-- ============================================================================

begin;

-- A. Private membership table: not an exposed REST resource.
create schema if not exists private;
revoke all on schema private from public, anon, authenticated;
grant usage on schema private to authenticated; -- only so RLS can call private.is_admin()

create table private.admin_users (
    user_id uuid primary key references auth.users(id) on delete cascade,
    assigned_at timestamptz not null default now()
);
alter table private.admin_users enable row level security;
revoke all on private.admin_users from public, anon, authenticated;

-- This RLS helper checks ONLY the signed-in user's own admin membership.
-- SECURITY DEFINER reads private.admin_users even though clients cannot.
create function private.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from private.admin_users a
        where a.user_id = (select auth.uid())
    );
$$;
revoke all on function private.is_admin() from public, anon, authenticated;
grant execute on function private.is_admin() to authenticated;


-- Only the current user can ask whether THEY are an Admin.
-- Admin Web can call supabase.rpc('my_admin_status') after Supabase Auth login.
create function public.my_admin_status()
returns boolean
language sql
stable
set search_path = ''
as $$
    select private.is_admin();
$$;
revoke all on function public.my_admin_status() from public, anon, authenticated;
grant execute on function public.my_admin_status() to authenticated;

-- B. Public application data.
-- Passwords/emails/authentication sessions are managed by Supabase Auth.
create table public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text not null default 'Đầu bếp Yumie'
        check (char_length(btrim(display_name)) between 1 and 80),
    avatar_url text,
    created_at timestamptz not null default now()
);

create table public.recipes (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid references auth.users(id) on delete cascade,
    title text not null check (char_length(btrim(title)) between 2 and 150),
    description text,
    image_url text,
    prep_minutes integer check (prep_minutes between 0 and 480),
    cook_minutes integer check (cook_minutes between 0 and 1440),
    total_minutes integer generated always as (
        case when prep_minutes is not null and cook_minutes is not null
             then prep_minutes + cook_minutes else null end
    ) stored,
    servings integer check (servings between 1 and 30),
    difficulty text check (difficulty in ('de', 'trung_binh', 'kho')),
    meal_types text[] not null default array['trua', 'toi']::text[]
        check (cardinality(meal_types) > 0 and
               meal_types <@ array['sang','trua','toi']::text[]),
    dish_type text not null default 'mon_man'
        check (dish_type in ('mon_man','mon_nuoc','mon_chay','khac')),
    is_soup boolean not null default false,
    cost_level text check (cost_level in ('thap','vua','cao')),
    tips text,
    time_is_estimate boolean not null default false,
    source_type text not null default 'user'
        check (source_type in ('wiki','user')),
    status text not null default 'draft'
        check (status in ('draft','pending','published','rejected')),
    -- Catalog attribution for Wikibooks/Wikipedia imports:
    source_url text,
    source_author text,
    source_license text,
    source_changes text,
    image_source_url text,
    image_author text,
    image_license text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    -- Only admin may insert source_type='wiki' (RLS below).
    -- A user-generated recipe always has an owner.
    constraint recipes_source_owner_check check (
       (source_type = 'wiki' and owner_id is null)
       or (source_type = 'user' and owner_id is not null)
    ),
    -- Wiki recipes must have verifiable attribution BEFORE publication.
    constraint recipes_published_wiki_attribution_check check (
       source_type <> 'wiki' or status <> 'published'
       or (nullif(btrim(source_url),'') is not null
           and nullif(btrim(source_license),'') is not null)
    ),
    constraint recipes_wiki_image_attribution_check check (
       source_type <> 'wiki' or image_url is null
       or (nullif(btrim(image_source_url),'') is not null
           and nullif(btrim(image_license),'') is not null)
    )
);
create unique index recipes_source_url_unique
    on public.recipes (source_url) where source_url is not null;
create index recipes_visible_filters_idx on public.recipes(status, dish_type, total_minutes);
create index recipes_owner_idx on public.recipes(owner_id);
create index recipes_meal_types_idx on public.recipes using gin(meal_types);

create table public.ingredients (
    id uuid primary key default gen_random_uuid(),
    name text not null check (char_length(btrim(name)) between 2 and 100),
    ingredient_group text not null default 'khac'
        check (ingredient_group in (
           'trung','thit','ca','rau','dau_hu','ca_chua','ga','mi_bun','khac'
        )),
    created_by uuid references auth.users(id) on delete set null
);
create unique index ingredients_normalized_name_idx
    on public.ingredients(lower(btrim(name)));

create table public.recipe_ingredients (
    id uuid primary key default gen_random_uuid(),
    recipe_id uuid not null references public.recipes(id) on delete cascade,
    ingredient_id uuid not null references public.ingredients(id),
    quantity_text text not null check (char_length(btrim(quantity_text)) between 1 and 100),
    note text,
    is_optional boolean not null default false,
    position integer not null check (position between 1 and 100),
    unique(recipe_id, position)
);
create index recipe_ingredients_recipe_idx on public.recipe_ingredients(recipe_id);
create index recipe_ingredients_ingredient_idx on public.recipe_ingredients(ingredient_id);

create table public.recipe_steps (
    id uuid primary key default gen_random_uuid(),
    recipe_id uuid not null references public.recipes(id) on delete cascade,
    step_number integer not null check (step_number between 1 and 100),
    title text,
    instruction text not null check (char_length(btrim(instruction)) >= 10),
    unique(recipe_id, step_number)
);
create index recipe_steps_recipe_idx on public.recipe_steps(recipe_id);

create table public.favorites (
    user_id uuid not null references auth.users(id) on delete cascade,
    recipe_id uuid not null references public.recipes(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, recipe_id)
);
create index favorites_recipe_idx on public.favorites(recipe_id);

-- C. Automatic profile row, on successful Supabase Auth signup.
-- User can update display_name/avatar_url later from the Android app.
create function private.create_profile_for_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (id, display_name)
    values (
        new.id,
        coalesce(
            nullif(left(btrim(new.raw_user_meta_data ->> 'display_name'), 80), ''),
            'Đầu bếp Yumie'
        )
    )
    on conflict (id) do nothing;
    return new;
end;
$$;
revoke all on function private.create_profile_for_new_user() from public, anon, authenticated;
create trigger yumie_on_auth_user_created
    after insert on auth.users
    for each row execute function private.create_profile_for_new_user();

-- D. Automatically update recipe timestamps.
create function private.touch_recipe_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at := now();
    return new;
end;
$$;
revoke all on function private.touch_recipe_updated_at() from public, anon, authenticated;
create trigger yumie_recipe_updated_at
    before update on public.recipes
    for each row execute function private.touch_recipe_updated_at();

-- E. Grants + RLS: Supabase Data API stays enabled; automatic API grants are OFF.
alter table public.profiles enable row level security;
alter table public.recipes enable row level security;
alter table public.ingredients enable row level security;
alter table public.recipe_ingredients enable row level security;
alter table public.recipe_steps enable row level security;
alter table public.favorites enable row level security;

revoke all on table
    public.profiles, public.recipes, public.ingredients,
    public.recipe_ingredients, public.recipe_steps, public.favorites
from anon, authenticated;

grant select on public.recipes, public.ingredients,
    public.recipe_ingredients, public.recipe_steps to anon, authenticated;
grant insert, update, delete on public.recipes,
    public.recipe_ingredients, public.recipe_steps to authenticated;
grant insert, update, delete on public.ingredients to authenticated;
grant select, insert, update on public.profiles to authenticated;
grant select, insert, delete on public.favorites to authenticated;

-- Profiles: owners can edit their own details; admin may read profiles.
create policy profiles_read on public.profiles for select to authenticated
    using (id = (select auth.uid()) or (select private.is_admin()));
create policy profiles_insert on public.profiles for insert to authenticated
    with check (id = (select auth.uid()));
create policy profiles_update on public.profiles for update to authenticated
    using (id = (select auth.uid()))
    with check (id = (select auth.uid()));

-- Recipes: published = everyone can read; owners = read own regardless of status;
-- admin = read/manage all. Non-admin users may write draft/pending only.
create policy recipes_read_public on public.recipes for select to anon, authenticated
    using (status = 'published');
create policy recipes_read_private_or_admin on public.recipes for select to authenticated
    using (owner_id = (select auth.uid()) or (select private.is_admin()));

create policy recipes_insert_admin on public.recipes for insert to authenticated
    with check ((select private.is_admin()));
create policy recipes_insert_owner_draft on public.recipes for insert to authenticated
    with check (owner_id = (select auth.uid())
                and source_type = 'user' and status = 'draft');

create policy recipes_update_admin on public.recipes for update to authenticated
    using ((select private.is_admin()))
    with check ((select private.is_admin()));
create policy recipes_update_own_unpublished on public.recipes for update to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user'
           and status in ('draft','rejected'))
    with check (owner_id = (select auth.uid()) and source_type = 'user'
                and status in ('draft','pending'));

create policy recipes_delete_admin on public.recipes for delete to authenticated
    using ((select private.is_admin()));
create policy recipes_delete_own_draft on public.recipes for delete to authenticated
    using (owner_id = (select auth.uid()) and source_type = 'user'
           and status in ('draft','rejected'));

-- Ingredient directory: public read. Users can add their OWN missing terms.
-- Only admin may modify/remove shared terms afterwards.
create policy ingredients_read_all on public.ingredients for select to anon, authenticated
    using (true);
create policy ingredients_insert_admin on public.ingredients for insert to authenticated
    with check ((select private.is_admin()));
create policy ingredients_insert_own on public.ingredients for insert to authenticated
    with check (created_by = (select auth.uid()));
create policy ingredients_update_admin on public.ingredients for update to authenticated
    using ((select private.is_admin())) with check ((select private.is_admin()));
create policy ingredients_delete_admin on public.ingredients for delete to authenticated
    using ((select private.is_admin()));

-- Linked ingredients are visible if the parent recipe is visible.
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

create policy favorites_read_own on public.favorites for select to authenticated
    using (user_id = (select auth.uid()));
create policy favorites_insert_own on public.favorites for insert to authenticated
    with check (user_id = (select auth.uid()) and exists (
        select 1 from public.recipes r where r.id = recipe_id
    ));
create policy favorites_delete_own on public.favorites for delete to authenticated
    using (user_id = (select auth.uid()));

commit;

-- ============================================================================
-- AFTER RUNNING, check with the SQL Editor:
-- select table_schema, table_name from information_schema.tables
-- where (table_schema='public' and table_name in
--     ('profiles','recipes','ingredients','recipe_ingredients','recipe_steps','favorites'))
--    or (table_schema='private' and table_name='admin_users')
-- order by table_schema, table_name;
-- select count(*) as recipes_count from public.recipes;  -- should be 0
--
-- BOOTSTRAP THE FIRST ADMIN ONLY AFTER SIGNUP IN SUPABASE AUTH:
-- Run MANUALLY in SQL Editor; replace with your real admin email (do not share it).
-- INSERT INTO private.admin_users (user_id)
-- SELECT id FROM auth.users WHERE email = 'your-admin-email@example.com'
-- ON CONFLICT (user_id) DO NOTHING;
--
-- Validate from SQL Editor:
-- SELECT count(*) AS number_of_admins FROM private.admin_users;
--
-- IMPORTANT:
-- * Never publish the Supabase database password, secret key, or service_role key.
-- * Test RLS as anon, ordinary user, and admin through actual clients before launch.
-- * Supabase Storage buckets and Storage RLS are intentionally NOT configured yet.
-- * Data import needs to match recipes.status='published' and source attribution.
-- ============================================================================

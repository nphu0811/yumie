-- PROPOSAL: inspect before running manually in Supabase SQL Editor.
-- No recipe/schema/RLS changes. Configures ONE new public image bucket and its policies.
-- Public means all files (including draft images) can be viewed using their public URL.
-- Objects must be deleted with the Storage API, never DELETE FROM storage.objects.
begin;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('recipe-images', 'recipe-images', true, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

do $$
begin
    if not exists (
        select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
        where n.nspname = 'storage' and c.relname = 'objects' and c.relrowsecurity
    ) then
        raise exception 'storage.objects chưa bật RLS. Dừng để kiểm tra cấu hình; migration không thay đổi RLS hiện tại.';
    end if;
    if not exists (select 1 from storage.buckets where id = 'recipe-images' and public = true
                   and file_size_limit = 5242880 and allowed_mime_types @> array['image/jpeg', 'image/png', 'image/webp']
                   and allowed_mime_types <@ array['image/jpeg', 'image/png', 'image/webp']) then
        raise exception 'Bucket recipe-images đã tồn tại với cấu hình khác. Kiểm tra thủ công; migration không ghi đè cấu hình.';
    end if;
end;
$$;

-- Recognize only our canonical UUID paths. No user-supplied SQL or project URL needed.
create or replace function private.recipe_image_unused(p_name text)
returns boolean
language sql
stable
security invoker
set search_path = ''
as $$
    select coalesce(private.is_admin(), false) and not exists (
        select 1 from public.recipes r
        where split_part(split_part(r.image_url, '/storage/v1/object/public/recipe-images/', 2), '?', 1) = p_name
    );
$$;
revoke all on function private.recipe_image_unused(text) from public, anon, authenticated;
grant execute on function private.recipe_image_unused(text) to authenticated;

drop policy if exists yumie_recipe_images_read on storage.objects;
create policy yumie_recipe_images_read on storage.objects for select to authenticated
using (bucket_id = 'recipe-images' and (select private.is_admin()));

drop policy if exists yumie_recipe_images_insert on storage.objects;
create policy yumie_recipe_images_insert on storage.objects for insert to authenticated
with check (bucket_id = 'recipe-images' and (select private.is_admin())
            and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$');

drop policy if exists yumie_recipe_images_update on storage.objects;
create policy yumie_recipe_images_update on storage.objects for update to authenticated
using (bucket_id = 'recipe-images' and private.recipe_image_unused(name))
with check (bucket_id = 'recipe-images' and private.recipe_image_unused(name)
            and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$');

drop policy if exists yumie_recipe_images_delete on storage.objects;
create policy yumie_recipe_images_delete on storage.objects for delete to authenticated
using (bucket_id = 'recipe-images' and private.recipe_image_unused(name));

-- Restrictive guards keep broader existing permissive policies from granting writes here.
-- Other buckets keep their current behavior. Public-download URLs bypass SELECT RLS only.
drop policy if exists yumie_recipe_images_anon_guard on storage.objects;
create policy yumie_recipe_images_anon_guard on storage.objects as restrictive for all to anon
using (bucket_id <> 'recipe-images') with check (bucket_id <> 'recipe-images');

drop policy if exists yumie_recipe_images_insert_guard on storage.objects;
create policy yumie_recipe_images_insert_guard on storage.objects as restrictive for insert to authenticated
with check (bucket_id <> 'recipe-images' or ((select private.is_admin())
            and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'));

drop policy if exists yumie_recipe_images_update_guard on storage.objects;
create policy yumie_recipe_images_update_guard on storage.objects as restrictive for update to authenticated
using (bucket_id <> 'recipe-images' or private.recipe_image_unused(name))
with check (bucket_id <> 'recipe-images' or (private.recipe_image_unused(name)
            and name ~ '^system/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'));

drop policy if exists yumie_recipe_images_delete_guard on storage.objects;
create policy yumie_recipe_images_delete_guard on storage.objects as restrictive for delete to authenticated
using (bucket_id <> 'recipe-images' or private.recipe_image_unused(name));

commit;

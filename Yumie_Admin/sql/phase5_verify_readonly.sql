-- Read-only verification after manually reviewing/running migrations 002 and 003.
select n.nspname, p.proname, pg_get_function_identity_arguments(p.oid) as arguments,
       p.prosecdef as security_definer, p.proconfig,
       has_function_privilege('anon', p.oid, 'execute') as anon_execute,
       has_function_privilege('authenticated', p.oid, 'execute') as authenticated_execute
from pg_proc p join pg_namespace n on n.oid = p.pronamespace
where (n.nspname = 'public' and p.proname in ('admin_save_recipe', 'admin_review_recipe'))
   or (n.nspname = 'private' and p.proname = 'recipe_image_unused');

select id, name, public, file_size_limit, allowed_mime_types
from storage.buckets where id = 'recipe-images';

select c.relname, c.relrowsecurity from pg_class c
join pg_namespace n on n.oid = c.relnamespace
where n.nspname = 'storage' and c.relname = 'objects';

select policyname, permissive, roles, cmd, qual, with_check
from pg_policies where schemaname = 'storage' and tablename = 'objects'
order by policyname;

-- Expected: new functions SECURITY INVOKER, anon_execute false, authenticated true;
-- public bucket, max 5242880 bytes, JPEG/PNG/WebP only; object RLS true.
-- Inspect ALL storage policies, including broader policies from other features.
-- This metadata check does not replace testing signed-in Admin/non-Admin clients.

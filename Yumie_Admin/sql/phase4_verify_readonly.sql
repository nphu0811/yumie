-- Read-only inspection in Supabase SQL Editor. No DDL/DML, no schema changes.
-- Does NOT prove that an actual authenticated non-Admin is denied by the RPC.
select
    p.oid::regprocedure as signature,
    pg_get_function_identity_arguments(p.oid) as identity_arguments,
    p.pronargs as parameter_count,
    p.proargnames as parameter_names,
    p.prosecdef as security_definer_must_be_false,
    p.proconfig as function_settings,
    has_function_privilege('anon', p.oid, 'EXECUTE') as anon_execute_must_be_false,
    has_function_privilege('authenticated', p.oid, 'EXECUTE') as authenticated_execute
from pg_proc p
join pg_namespace n on n.oid = p.pronamespace
where n.nspname = 'public' and p.proname = 'admin_save_recipe';

select pg_get_functiondef(p.oid) as deployed_function_definition
from pg_proc p
join pg_namespace n on n.oid = p.pronamespace
where n.nspname = 'public' and p.proname = 'admin_save_recipe';

select conrelid::regclass as table_name, conname, pg_get_constraintdef(oid) as definition
from pg_constraint
where connamespace = 'public'::regnamespace
  and conrelid in ('public.recipes'::regclass, 'public.recipe_ingredients'::regclass,
                  'public.recipe_steps'::regclass, 'public.ingredients'::regclass)
order by table_name, conname;

select schemaname, tablename, policyname, roles, cmd, qual, with_check
from pg_policies
where schemaname = 'public'
  and tablename in ('recipes', 'recipe_ingredients', 'recipe_steps', 'ingredients')
order by tablename, policyname;

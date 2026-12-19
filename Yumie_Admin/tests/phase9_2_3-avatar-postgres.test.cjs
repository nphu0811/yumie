// Real PostgreSQL 18 integration & RLS tests for Migration 013 (Phase 9.2.3 User Avatars)
// Uses isolated local database yumie_phase9_2_3_avatar on 127.0.0.1:55481. Zero Cloud writes.
'use strict';

const path = require('node:path');
const assert = require('node:assert/strict');
const { spawnSync } = require('node:child_process');

const PSQL = 'C:/Program Files/PostgreSQL/18/bin/psql.exe';
const PG_BASE = ['-X', '-q', '-At', '-h', '127.0.0.1', '-p', '55481', '-U', 'yumie_qa', '-v', 'ON_ERROR_STOP=1', '-v', 'VERBOSITY=verbose'];
const DB = 'yumie_phase9_2_3_avatar';
const TESTS_DIR = __dirname;
const SQL_DIR = path.resolve(TESTS_DIR, '..', 'sql');
const PSQL_ENV = { ...process.env, PGCLIENTENCODING: 'UTF8' };

const ADMIN_UID = '10000000-0000-4000-8000-000000000001';
const USER_A = '20000000-0000-4000-8000-000000000002';
const USER_B = '30000000-0000-4000-8000-000000000003';
const GOOGLE_USER = '40000000-0000-4000-8000-000000000004';
const OLD_COMPLETED_JOB_UID = '50000000-0000-4000-8000-000000000099';

function runPsql(dbName, sql) {
  return spawnSync(PSQL, [...PG_BASE, '-d', dbName], { input: sql, encoding: 'utf8', env: PSQL_ENV });
}

function query(sql) {
  const r = runPsql(DB, sql);
  if (r.status !== 0) {
    throw new Error(`psql failed (${r.status}): ${r.stderr}\n${r.stdout}`);
  }
  return r.stdout.trim();
}

function runFile(filePath) {
  return spawnSync(PSQL, [...PG_BASE, '-d', DB, '-f', filePath], {
    cwd: TESTS_DIR,
    encoding: 'utf8',
    env: PSQL_ENV
  });
}

function setupDb() {
  const drop = runPsql('postgres', `DROP DATABASE IF EXISTS ${DB} WITH (FORCE);`);
  assert.equal(drop.status, 0, drop.stderr);
  const create = runPsql('postgres', `CREATE DATABASE ${DB};`);
  assert.equal(create.status, 0, create.stderr);

  const boot = runPsql(DB, `
    do $$ begin
      if not exists (select 1 from pg_roles where rolname = 'anon') then create role anon; end if;
      if not exists (select 1 from pg_roles where rolname = 'authenticated') then create role authenticated; end if;
    end $$;
    grant usage on schema public to anon, authenticated;
    create schema auth;
    create table auth.users(id uuid primary key, email text, raw_user_meta_data jsonb default '{}'::jsonb);
    create function auth.uid() returns uuid language sql stable as
      $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
    grant usage on schema auth to anon, authenticated;
    grant execute on function auth.uid() to anon, authenticated;
    create schema storage;
    create table storage.buckets(id text primary key, name text, public boolean, file_size_limit bigint, allowed_mime_types text[]);
    create table storage.objects(id uuid primary key default gen_random_uuid(), bucket_id text references storage.buckets(id), name text not null, unique(bucket_id, name));
    alter table storage.objects enable row level security;
    grant usage on schema storage to anon, authenticated;
    grant select, insert, update, delete on storage.objects to anon, authenticated;
  `);
  assert.equal(boot.status, 0, boot.stderr);

  for (const file of [
    path.join(TESTS_DIR, 'fixtures', 'yumie_schema_v2_admin.sql'),
    path.join(SQL_DIR, '001_admin_save_recipe_rpc.sql'),
    path.join(SQL_DIR, '002_admin_review_recipe.sql'),
    path.join(SQL_DIR, '003_recipe_images_storage.sql'),
    path.join(SQL_DIR, '004_import_wiki_recipes.sql'),
    path.join(SQL_DIR, '005_user_save_recipe_rpc.sql'),
    path.join(SQL_DIR, '006_user_recipe_images_storage.sql'),
    path.join(SQL_DIR, '007_fix_rpc_conflict_sqlstate.sql'),
    path.join(SQL_DIR, '008_social_login_profiles_and_identity_guard.sql'),
    path.join(SQL_DIR, '009_recipe_categories_and_wiki_classification.sql'),
    path.join(SQL_DIR, '010_public_private_community_recipes.sql'),
    path.join(SQL_DIR, '011_account_private_details_and_deletion.sql'),
    path.join(SQL_DIR, '012_private_user_recipe_images_storage.sql'),
    path.join(SQL_DIR, '013_user_avatars_storage.sql')
  ]) {
    const r = runFile(file);
    assert.equal(r.status, 0, `Migration failed (${path.basename(file)}): ${r.stderr}`);
  }

  query(`
    insert into auth.users(id, email, raw_user_meta_data) values
      ('${ADMIN_UID}', 'admin@yumie.local', '{"display_name":"Admin"}'),
      ('${USER_A}', 'usera@yumie.local', '{"display_name":"Chef A"}'),
      ('${USER_B}', 'userb@yumie.local', '{"display_name":"Chef B"}');
    insert into private.admin_users(user_id) values ('${ADMIN_UID}');
    insert into private.account_deletion_jobs(user_id, status, stage) values ('${OLD_COMPLETED_JOB_UID}', 'completed', 'completed');
  `);
}

function runAs(uid, role, sql) {
  const res = runPsql(DB, `
    begin;
    select set_config('request.jwt.claim.sub', '${uid}', true);
    select set_config('request.jwt.claim.role', '${role}', true);
    set local role ${role};
    ${sql}
    commit;
  `);
  const lines = (res.stdout || '').trim().split(/\r?\n/).filter(Boolean);
  return {
    ...res,
    lastLine: lines.length > 0 ? lines[lines.length - 1].trim() : ''
  };
}

(function main() {
  setupDb();

  // 1. Verify private bucket configuration
  const bucketRow = query(`select public || ':' || file_size_limit || ':' || array_to_string(allowed_mime_types, ',') from storage.buckets where id='user-avatars';`);
  assert.equal(bucketRow, 'false:2097152:image/jpeg,image/png,image/webp');

  const pathA1 = `users/${USER_A}/11111111-1111-4111-8111-111111111111.jpg`;
  const pathA2 = `users/${USER_A}/22222222-2222-4222-8222-222222222222.webp`;
  const pathB1 = `users/${USER_B}/33333333-3333-4333-8333-333333333333.jpg`;
  const urlA1 = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/${pathA1}`;
  const urlA2 = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/${pathA2}`;

  // 2. Owner upload & update_my_avatar + reject arbitrary / cross-user / recipe URLs
  assert.equal(runAs(USER_A, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathA1}');`).status, 0);
  assert.equal(runAs(USER_A, 'authenticated', `select public.update_my_avatar('${urlA1}');`).status, 0);
  assert.equal(query(`select avatar_url || ':' || avatar_customized from public.profiles where id='${USER_A}';`), `${urlA1}:true`);

  // Reject arbitrary external URL via direct UPDATE and RPC
  assert.notEqual(runAs(USER_A, 'authenticated', `update public.profiles set avatar_url='https://evil.com/pwn.jpg' where id='${USER_A}';`).status, 0);
  assert.notEqual(runAs(USER_A, 'authenticated', `select public.update_my_avatar('https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${pathA1}');`).status, 0);

  // User B cannot upload to A's namespace, cannot overwrite (plain UPDATE updates 0 rows; upsert ON CONFLICT fails 42501), cannot attach A's avatar URL, cannot delete A's avatar
  assert.equal(runAs(USER_B, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathB1}');`).status, 0);
  assert.notEqual(runAs(USER_B, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathA2}');`).status, 0);
  const aUpdAttempt = runAs(USER_A, 'authenticated', `update storage.objects set name='${pathA2}' where bucket_id='user-avatars' and name='${pathA1}';`);
  assert.equal(aUpdAttempt.status, 0);
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`), '1');
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA2}';`), '0');
  assert.notEqual(runAs(USER_A, 'authenticated', `
    insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathA1}')
    on conflict (bucket_id, name) do update set name = excluded.name;
  `).status, 0);
  assert.notEqual(runAs(USER_B, 'authenticated', `select public.update_my_avatar('${urlA1}');`).status, 0);
  assert.equal(runAs(USER_B, 'authenticated', `delete from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`).status, 0);
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`), '1');

  // 3. Peer visibility policy: hidden when user A has NO public recipes; visible once user A has published+public recipe; hidden when old avatar retired
  assert.equal(query(`select count(*) from (select 1 where (select set_config('request.jwt.claim.sub', '${USER_B}', true)) is not null) s;`), '1');
  const bReadsAWhilePrivate = runAs(USER_B, 'authenticated', `select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`);
  assert.equal(bReadsAWhilePrivate.lastLine, '0');

  // Anon blocked completely
  const anonReadsA = runAs('', 'anon', `select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`);
  assert.equal(anonReadsA.lastLine, '0');

  // Cannot delete active referenced avatar (authenticated DELETE removes 0 rows via RLS; direct delete triggers 23503)
  assert.equal(runAs(USER_A, 'authenticated', `delete from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`).status, 0);
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`), '1');
  assert.throws(() => query(`delete from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`), /23503/);

  // Publish a public recipe for User A -> User B can read User A's active avatar ONLY
  assert.equal(runAs(USER_A, 'authenticated', `
    select public.user_save_recipe(
      '88880000-0000-4000-8000-000000000001'::uuid, null, 'Món cộng đồng test avatar', null, null,
      5, 10, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Trứng gà","ingredient_group":"trung","quantity_text":"2 quả"}]'::jsonb,
      '[{"instruction":"Chiên trứng vàng đều hai mặt."}]'::jsonb,
      'mon_chinh', 'public'
    );
  `).status, 0);
  const bReadsAWhenPublic = runAs(USER_B, 'authenticated', `select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`);
  assert.equal(bReadsAWhenPublic.lastLine, '1');

  // Rotate avatar to pathA2 -> old pathA1 becomes invisible to B and deletable by A
  assert.equal(runAs(USER_A, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathA2}');`).status, 0);
  assert.equal(runAs(USER_A, 'authenticated', `select public.update_my_avatar('${urlA2}');`).status, 0);
  const bReadsRetiredA1 = runAs(USER_B, 'authenticated', `select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`);
  assert.equal(bReadsRetiredA1.lastLine, '0');
  const bReadsNewA2 = runAs(USER_B, 'authenticated', `select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA2}';`);
  assert.equal(bReadsNewA2.lastLine, '1');

  assert.equal(runAs(USER_A, 'authenticated', `delete from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`).status, 0);
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-avatars' and name='${pathA1}';`), '0');

  // 4. Google OAuth re-login MUST NOT overwrite customized or explicitly deleted avatars
  query(`
    insert into auth.users(id, email, raw_user_meta_data)
    values ('${GOOGLE_USER}', 'g@yumie.local', '{"display_name":"Google Chef","picture":"https://lh3.googleusercontent.com/initial"}');
  `);
  assert.equal(query(`select avatar_url || ':' || avatar_customized from public.profiles where id='${GOOGLE_USER}';`),
    'https://lh3.googleusercontent.com/initial:false');

  // Simulate custom avatar upload for Google user, then Google re-login metadata sync
  const pathG = `users/${GOOGLE_USER}/44444444-4444-4444-8444-444444444444.jpg`;
  const urlG = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/${pathG}`;
  assert.equal(runAs(GOOGLE_USER, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${pathG}');`).status, 0);
  assert.equal(runAs(GOOGLE_USER, 'authenticated', `select public.update_my_avatar('${urlG}');`).status, 0);
  query(`update auth.users set raw_user_meta_data = '{"display_name":"Google Chef","picture":"https://lh3.googleusercontent.com/new_google_pic"}'::jsonb where id='${GOOGLE_USER}';`);
  assert.equal(query(`select coalesce(avatar_url, 'NULL') || ':' || avatar_customized from public.profiles where id='${GOOGLE_USER}';`),
    `${urlG}:true`);

  // Simulate user explicitly deleting avatar, then Google re-login metadata sync -> must stay NULL!
  assert.equal(runAs(GOOGLE_USER, 'authenticated', `select public.update_my_avatar(null);`).status, 0);
  query(`update auth.users set raw_user_meta_data = '{"display_name":"Google Chef","picture":"https://lh3.googleusercontent.com/newer_google_pic"}'::jsonb where id='${GOOGLE_USER}';`);
  assert.equal(query(`select coalesce(avatar_url, 'NULL') || ':' || avatar_customized from public.profiles where id='${GOOGLE_USER}';`),
    'NULL:true');

  // 5. Stale JWT after account deletion blocked from uploading to user-avatars; existing completed job preserved
  const stalePath = `users/${OLD_COMPLETED_JOB_UID}/99999999-9999-4999-8999-999999999999.jpg`;
  const staleUpload = runAs(OLD_COMPLETED_JOB_UID, 'authenticated', `insert into storage.objects(bucket_id, name) values ('user-avatars', '${stalePath}');`);
  assert.notEqual(staleUpload.status, 0);
  assert.match(staleUpload.stderr, /42501/);
  assert.equal(query(`select status from private.account_deletion_jobs where user_id='${OLD_COMPLETED_JOB_UID}';`), 'completed');

  // 6. Verify rollback_013 executes cleanly
  const rb = runFile(path.join(SQL_DIR, 'rollback', 'rollback_013_user_avatars.sql'));
  assert.equal(rb.status, 0, rb.stderr);
  assert.equal(query(`select count(*) from information_schema.columns where table_schema='public' and table_name='profiles' and column_name='avatar_customized';`), '0');

  console.log(JSON.stringify({ status: 'PASS', suite: 'phase9_2_3_avatar_postgres_and_rollback' }));
})();

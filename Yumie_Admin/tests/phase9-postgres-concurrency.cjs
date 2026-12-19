// Real PostgreSQL 18 concurrency, locking, deferrable integrity & fail-closed rollback tests.
// Uses isolated local database yumie_phase9_conc only. Zero Supabase Cloud writes.
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { spawn, spawnSync } = require('node:child_process');

const PSQL = 'C:/Program Files/PostgreSQL/18/bin/psql.exe';
const PG_BASE = ['-X', '-q', '-At', '-h', '127.0.0.1', '-p', '55481', '-U', 'yumie_qa', '-v', 'ON_ERROR_STOP=1'];
const DB = 'yumie_phase9_conc';
const TESTS_DIR = __dirname;
const SQL_DIR = path.resolve(TESTS_DIR, '..', 'sql');

const ADMIN_UID = '10000000-0000-4000-8000-000000000001';
const USER_A = '20000000-0000-4000-8000-000000000002';
const USER_B = '30000000-0000-4000-8000-000000000003';
const DEL_USER = '40000000-0000-4000-8000-000000000004';

const PSQL_ENV = { ...process.env, PGCLIENTENCODING: 'UTF8' };

function queryDb(dbName, sql) {
  const r = spawnSync(PSQL, [...PG_BASE, '-d', dbName], {
    input: sql,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  if (r.status !== 0) {
    throw new Error(`psql failed (${r.status}): ${r.stderr}\n${r.stdout}`);
  }
  return r.stdout.trim();
}

function runFile(dbName, filePath) {
  const r = spawnSync(PSQL, [...PG_BASE, '-d', dbName, '-f', filePath], {
    cwd: TESTS_DIR,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  return r;
}

function query(sql) {
  return queryDb(DB, sql);
}

function spawnSession(extraArgs = []) {
  const p = spawn(PSQL, [...PG_BASE, '-d', DB, ...extraArgs], {
    stdio: ['pipe', 'pipe', 'pipe'],
    env: PSQL_ENV
  });
  p.stdout.setEncoding('utf8');
  p.stderr.setEncoding('utf8');
  let output = '';
  let errors = '';
  p.stdout.on('data', (s) => { output += s; });
  p.stderr.on('data', (s) => { errors += s; });
  const closed = new Promise((resolve) => p.on('close', (code) => resolve({ code, output, errors })));
  return {
    p,
    send(sql) {
      p.stdin.write(sql + '\n');
    },
    end() {
      p.stdin.end();
      return closed;
    },
    async waitForMarker(marker, timeoutMs = 10000) {
      const deadline = Date.now() + timeoutMs;
      while (!output.includes(marker)) {
        if (Date.now() > deadline) {
          throw new Error(`Timeout waiting for ${marker}. stdout=${output} stderr=${errors}`);
        }
        await new Promise((r) => setTimeout(r, 40));
      }
    },
    getOutput: () => output,
    getErrors: () => errors
  };
}

function setupFreshDb() {
  queryDb('postgres', `DROP DATABASE IF EXISTS ${DB} WITH (FORCE);`);
  queryDb('postgres', `CREATE DATABASE ${DB};`);

  const bootstrapSql = `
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
  `;
  query(bootstrapSql);

  const fixtureFiles = [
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
    path.join(SQL_DIR, '012_private_user_recipe_images_storage.sql')
  ];
  for (const file of fixtureFiles) {
    const res = runFile(DB, file);
    if (res.status !== 0) {
      throw new Error(`Migration failed (${path.basename(file)}): ${res.stderr}\n${res.stdout}`);
    }
  }

  query(`
    insert into auth.users(id, email, raw_user_meta_data) values
      ('${ADMIN_UID}', 'admin@yumie.local', '{"display_name":"Admin"}'),
      ('${USER_A}', 'usera@yumie.local', '{"display_name":"Chef A"}'),
      ('${USER_B}', 'userb@yumie.local', '{"display_name":"Chef B"}'),
      ('${DEL_USER}', 'deluser@yumie.local', '{"display_name":"Del User"}');
    insert into private.admin_users(user_id) values ('${ADMIN_UID}');
  `);
}

async function testPrivateImageDeleteWait23503() {
  const objectName = `users/${USER_A}/40000000-0000-4000-8000-000000000701.jpg`;
  const imageUrl = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${objectName}`;
  const recipeId = '99990000-0000-4000-8000-000000000701';

  query(`insert into storage.objects(bucket_id, name) values ('user-recipe-images', '${objectName}');`);

  const writer = spawnSession();
  writer.send(`begin; select set_config('request.jwt.claim.sub', '${USER_A}', false); set role authenticated;`);
  writer.send(`
    select public.user_save_recipe(
      '${recipeId}'::uuid, null, 'Món khóa ảnh riêng tư', null, '${imageUrl}',
      5, 10, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Thịt ba chỉ","ingredient_group":"thit","quantity_text":"150g"}]'::jsonb,
      '[{"instruction":"Kho thịt vừa ăn trong 10 phút."}]'::jsonb,
      'mon_chinh', 'private'
    );
  `);
  writer.send("select 'LOCK_READY';");
  await writer.waitForMarker('LOCK_READY');

  const deleter = spawnSession(['-v', 'VERBOSITY=verbose']);
  deleter.send(`set application_name = 'yumie9_private_deleter'; delete from storage.objects where bucket_id = 'user-recipe-images' and name = '${objectName}';`);
  const delDone = deleter.end();

  let blocked = false;
  for (let i = 0; i < 80; i++) {
    const waitCnt = query("select count(*) from pg_stat_activity where application_name = 'yumie9_private_deleter' and wait_event_type = 'Lock';");
    if (waitCnt === '1') {
      blocked = true;
      break;
    }
    await new Promise((r) => setTimeout(r, 40));
  }

  writer.send('commit;');
  const wRes = await writer.end();
  assert.equal(wRes.code, 0, wRes.errors);

  const dRes = await delDone;
  assert.equal(blocked, true, 'Storage DELETE must block on private image row lock');
  assert.notEqual(dRes.code, 0);
  assert.match(dRes.errors, /23503/);
  assert.equal(query(`select count(*) from storage.objects where bucket_id='user-recipe-images' and name='${objectName}';`), '1');
  console.log(JSON.stringify({ test: 'PRIVATE_IMAGE_ROW_LOCK_23503', status: 'PASS', blockedOnLock: true }));
}

async function testConcurrentPt409VisibilityVsAdminRemove() {
  const recipeId = '99990000-0000-4000-8000-000000000702';
  const createdJson = query(`
    select set_config('request.jwt.claim.sub', '${USER_A}', false);
    set role authenticated;
    select public.user_save_recipe(
      '${recipeId}'::uuid, null, 'Món tranh chấp PT409', null, null,
      10, 15, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Trứng gà","ingredient_group":"trung","quantity_text":"2 quả"}]'::jsonb,
      '[{"instruction":"Chiên trứng thơm ngon trên lửa vừa."}]'::jsonb,
      'mon_chinh', 'public'
    )::text;
  `).split(/\r?\n/).pop();
  const created = JSON.parse(createdJson);

  const s1 = spawnSession();
  s1.send(`begin; select set_config('request.jwt.claim.sub', '${ADMIN_UID}', false); set role authenticated;`);
  s1.send(`select public.admin_remove_public_recipe('${recipeId}'::uuid, '${created.updated_at}'::timestamptz, 'Spam');`);
  s1.send("select 'ADMIN_LOCKED';");
  await s1.waitForMarker('ADMIN_LOCKED');

  const s2 = spawnSession(['-v', 'VERBOSITY=verbose']);
  s2.send(`select set_config('request.jwt.claim.sub', '${USER_A}', false); set role authenticated;`);
  s2.send(`select public.user_set_recipe_visibility('${recipeId}'::uuid, 'private', '${created.updated_at}'::timestamptz);`);
  const s2Done = s2.end();

  await new Promise((r) => setTimeout(r, 150));
  s1.send('commit;');
  const s1Res = await s1.end();
  assert.equal(s1Res.code, 0, s1Res.errors);

  const s2Res = await s2Done;
  assert.notEqual(s2Res.code, 0);
  assert.match(s2Res.errors, /42501|PT409/);
  assert.equal(query(`select status from public.recipes where id = '${recipeId}';`), 'removed');
  console.log(JSON.stringify({ test: 'CONCURRENT_ADMIN_REMOVE_VS_OWNER', status: 'PASS', sqlstate: '42501_OR_PT409' }));

  // Concurrent Owner A user_set_recipe_visibility vs Owner A user_save_recipe -> strictly PT409
  const recipeId2 = '99990000-0000-4000-8000-000000000704';
  const created2Json = query(`
    select set_config('request.jwt.claim.sub', '${USER_A}', false);
    set role authenticated;
    select public.user_save_recipe(
      '${recipeId2}'::uuid, null, 'Món tranh chấp hai tab PT409', null, null,
      10, 15, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Trứng gà","ingredient_group":"trung","quantity_text":"2 quả"}]'::jsonb,
      '[{"instruction":"Chiên trứng thơm ngon trên lửa vừa."}]'::jsonb,
      'mon_chinh', 'public'
    )::text;
  `).split(/\r?\n/).pop();
  const created2 = JSON.parse(created2Json);

  const t1 = spawnSession();
  t1.send(`begin; select set_config('request.jwt.claim.sub', '${USER_A}', false); set role authenticated;`);
  t1.send(`select public.user_set_recipe_visibility('${recipeId2}'::uuid, 'private', '${created2.updated_at}'::timestamptz);`);
  t1.send("select 'TAB1_LOCKED';");
  await t1.waitForMarker('TAB1_LOCKED');

  const t2 = spawnSession(['-v', 'VERBOSITY=verbose']);
  t2.send(`select set_config('request.jwt.claim.sub', '${USER_A}', false); set role authenticated;`);
  t2.send(`
    select public.user_save_recipe(
      '${recipeId2}'::uuid, '${created2.updated_at}'::timestamptz, 'Món tab 2 ghi đè', null, null,
      10, 15, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Trứng gà","ingredient_group":"trung","quantity_text":"3 quả"}]'::jsonb,
      '[{"instruction":"Chiên trứng ở tab 2 với hành lá."}]'::jsonb,
      'mon_chinh', 'public'
    );
  `);
  const t2Done = t2.end();

  await new Promise((r) => setTimeout(r, 150));
  t1.send('commit;');
  const t1Res = await t1.end();
  assert.equal(t1Res.code, 0, t1Res.errors);

  const t2Res = await t2Done;
  assert.notEqual(t2Res.code, 0);
  assert.match(t2Res.errors, /PT409/);
  assert.equal(query(`select visibility from public.recipes where id = '${recipeId2}';`), 'private');
  console.log(JSON.stringify({ test: 'CONCURRENT_OWNER_TABS_PT409', status: 'PASS', sqlstate: 'PT409', visibilityAfter: 'private' }));
}

async function testDeferrableCommitTimeChildrenIntegrity22023() {
  const recipeId = '99990000-0000-4000-8000-000000000703';
  query(`
    select set_config('request.jwt.claim.sub', '${USER_A}', false);
    set role authenticated;
    select public.user_save_recipe(
      '${recipeId}'::uuid, null, 'Món kiểm tra deferrable', null, null,
      10, 10, 2, 'de', array['sang']::text[], 'mon_man', false, 'thap', null, false,
      'published',
      '[{"ingredient_name":"Cà chua","ingredient_group":"ca_chua","quantity_text":"2 trái"}]'::jsonb,
      '[{"instruction":"Xào cà chua chín mềm với hành phi."}]'::jsonb,
      'mon_dinh_duong', 'public'
    );
  `);

  const badTx = spawnSession(['-v', 'VERBOSITY=verbose']);
  badTx.send(`begin; delete from public.recipe_ingredients where recipe_id = '${recipeId}'; commit;`);
  const res = await badTx.end();
  assert.notEqual(res.code, 0);
  assert.match(res.errors, /22023/);
  assert.equal(query(`select count(*) from public.recipe_ingredients where recipe_id = '${recipeId}';`), '1');
  console.log(JSON.stringify({ test: 'DEFERRABLE_PUBLISHED_INTEGRITY_22023', status: 'PASS', sqlstate: '22023' }));
}

async function testConcurrentAccountDeletionLeaseAndWriteBlock() {
  const delObj = `users/${DEL_USER}/50000000-0000-4000-8000-000000000777.jpg`;
  const delUrl = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${delObj}`;
  query(`
    insert into storage.objects(bucket_id, name) values ('user-recipe-images', '${delObj}');
    insert into public.recipes(id, owner_id, title, source_type, status, visibility, image_url)
    values ('77770000-0000-4000-8000-000000000777', '${DEL_USER}', 'Món xóa đồng thời', 'user', 'draft', 'private', '${delUrl}');
  `);

  const lease1 = '55550000-0000-4000-8000-000000000701';
  const lease2 = '55550000-0000-4000-8000-000000000702';

  const s1 = spawnSession();
  s1.send(`begin; select public.service_begin_account_deletion('${DEL_USER}'::uuid, '${lease1}'::uuid, true, 600);`);
  s1.send("select 'ADVISORY_HELD';");
  await s1.waitForMarker('ADVISORY_HELD');

  const s2 = spawnSession();
  s2.send(`select public.service_begin_account_deletion('${DEL_USER}'::uuid, '${lease2}'::uuid, true, 600);`);
  const s2Done = s2.end();

  await new Promise((r) => setTimeout(r, 150));
  s1.send('commit;');
  const s1Res = await s1.end();
  assert.equal(s1Res.code, 0, s1Res.errors);
  assert.equal(JSON.parse(s1Res.output.split(/\r?\n/).find((l) => l.startsWith('{'))).action, 'proceed');

  const s2Res = await s2Done;
  assert.equal(s2Res.code, 0, s2Res.errors);
  assert.equal(JSON.parse(s2Res.output.trim()).action, 'in_progress');

  // Phiên trên thiết bị thứ hai bị chặn ghi & upload
  const rogue = spawnSession(['-v', 'VERBOSITY=verbose']);
  rogue.send(`
    select set_config('request.jwt.claim.sub', '${DEL_USER}', false);
    set role authenticated;
    insert into public.recipes(owner_id, title, source_type, status, visibility)
    values ('${DEL_USER}', 'Món lén ghi', 'user', 'draft', 'private');
  `);
  const rogueRes = await rogue.end();
  assert.notEqual(rogueRes.code, 0);
  assert.match(rogueRes.errors, /42501/);

  const rogueUpload = spawnSession(['-v', 'VERBOSITY=verbose']);
  rogueUpload.send(`
    select set_config('request.jwt.claim.sub', '${DEL_USER}', false);
    set role authenticated;
    insert into storage.objects(bucket_id, name)
    values ('user-recipe-images', 'users/${DEL_USER}/50000000-0000-4000-8000-000000000778.jpg');
  `);
  const upRes = await rogueUpload.end();
  assert.notEqual(upRes.code, 0);

  console.log(JSON.stringify({ test: 'CONCURRENT_DELETION_LEASE_AND_LOCK', status: 'PASS', secondRequestAction: 'in_progress' }));
}

async function testOverlappingTransactionsWriteUploadVsDeletion() {
  // Overlapping Case A: Client write + storage upload starts BEFORE deletion, stays uncommitted ->
  // deletion must WAIT on advisory lock until client commits, then collect & delete 100% of overlapping writes/uploads!
  const overlapUserA = '40000000-0000-4000-8000-000000000011';
  const overlapImgA = `users/${overlapUserA}/50000000-0000-4000-8000-000000000801.jpg`;
  const overlapUrlA = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${overlapImgA}`;
  const overlapRecA = '77770000-0000-4000-8000-000000000801';
  const leaseA = '55550000-0000-4000-8000-000000000801';

  query(`
    insert into auth.users(id, email) values ('${overlapUserA}', 'overlap1@yumie.local') on conflict (id) do nothing;
  `);

  const writeFirst = spawnSession();
  writeFirst.send(`
    begin;
    select set_config('request.jwt.claim.sub', '${overlapUserA}', false);
    set role authenticated;
    insert into storage.objects(bucket_id, name) values ('user-recipe-images', '${overlapImgA}');
    select public.user_save_recipe(
      '${overlapRecA}'::uuid, null, 'Món upload trước khi xóa commit', null, '${overlapUrlA}',
      5, 10, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'published',
      '[{"ingredient_name":"Trứng gà","ingredient_group":"trung","quantity_text":"2 quả"}]'::jsonb,
      '[{"instruction":"Chiên trứng vàng đều hai mặt."}]'::jsonb,
      'mon_chinh', 'private'
    );
    select 'OVERLAP_A_WRITE_HOLDING';
  `);
  await writeFirst.waitForMarker('OVERLAP_A_WRITE_HOLDING');

  const delA = spawnSession(['-v', 'VERBOSITY=verbose']);
  delA.send(`
    set application_name = 'yumie9_overlap_del_a';
    select public.service_begin_account_deletion('${overlapUserA}'::uuid, '${leaseA}'::uuid, true, 600);
  `);
  const delADone = delA.end();

  let delBlockedOnAdvisory = false;
  for (let i = 0; i < 80; i++) {
    const cnt = query("select count(*) from pg_stat_activity where application_name = 'yumie9_overlap_del_a' and wait_event_type = 'Lock' and wait_event = 'advisory';");
    if (cnt === '1') {
      delBlockedOnAdvisory = true;
      break;
    }
    await new Promise((r) => setTimeout(r, 35));
  }
  assert.equal(delBlockedOnAdvisory, true, 'Deletion begin MUST wait for active in-flight write/upload transaction');

  writeFirst.send('commit;');
  const writeFirstRes = await writeFirst.end();
  assert.equal(writeFirstRes.code, 0, writeFirstRes.errors);

  const delARes = await delADone;
  assert.equal(delARes.code, 0, delARes.errors);
  assert.equal(JSON.parse(delARes.output.split(/\r?\n/).find((l) => l.startsWith('{'))).action, 'proceed');

  const collectA = JSON.parse(query(`select public.service_collect_and_detach_account_data('${overlapUserA}'::uuid, '${leaseA}'::uuid)::text;`));
  assert.equal(collectA.image_paths.some((x) => x.object_name === overlapImgA), true, 'Deletion must see and collect image uploaded by overlapping TX');
  assert.equal(query(`select count(*) from public.recipes where owner_id = '${overlapUserA}';`), '0');
  query(`delete from storage.objects where bucket_id = 'user-recipe-images' and name = '${overlapImgA}';`);
  query(`select public.service_set_deletion_job_status('${overlapUserA}'::uuid, 'completed', null, '${leaseA}'::uuid, 'completed');`);
  query(`delete from auth.users where id = '${overlapUserA}';`);

  // Overlapping Case B: Deletion begins & holds exclusive advisory lock UNCOMMITTED ->
  // overlapping storage upload, RPC save, and direct recipe UPDATE started concurrently must WAIT,
  // see committed deletion lock immediately upon commit, and ALL fail with 42501 (no deadlocks, no committed leaks)!
  const overlapUserB = '40000000-0000-4000-8000-000000000012';
  const existingRecB = '77770000-0000-4000-8000-000000000802';
  const sneakyImgB = `users/${overlapUserB}/50000000-0000-4000-8000-000000000802.jpg`;
  const leaseB = '55550000-0000-4000-8000-000000000802';

  query(`
    insert into auth.users(id, email) values ('${overlapUserB}', 'overlap2@yumie.local') on conflict (id) do nothing;
    insert into public.recipes(id, owner_id, title, source_type, status, visibility)
    values ('${existingRecB}', '${overlapUserB}', 'Món gốc B', 'user', 'draft', 'private');
  `);

  const delB = spawnSession();
  delB.send(`
    begin;
    select public.service_begin_account_deletion('${overlapUserB}'::uuid, '${leaseB}'::uuid, true, 600);
    select 'OVERLAP_B_DEL_HOLDING';
  `);
  await delB.waitForMarker('OVERLAP_B_DEL_HOLDING');

  const opUpload = spawnSession(['-v', 'VERBOSITY=verbose']);
  opUpload.send(`
    set application_name = 'yumie9_overlap_up_b';
    select set_config('request.jwt.claim.sub', '${overlapUserB}', false);
    set role authenticated;
    insert into storage.objects(bucket_id, name) values ('user-recipe-images', '${sneakyImgB}');
  `);
  const opUploadDone = opUpload.end();

  const opRpc = spawnSession(['-v', 'VERBOSITY=verbose']);
  opRpc.send(`
    set application_name = 'yumie9_overlap_rpc_b';
    select set_config('request.jwt.claim.sub', '${overlapUserB}', false);
    set role authenticated;
    select public.user_save_recipe(
      '77770000-0000-4000-8000-000000000803'::uuid, null, 'Món chen ngang RPC', null, null,
      5, 10, 2, 'de', array['trua']::text[], 'mon_man', false, 'vua', null, false,
      'draft', '[]'::jsonb, '[]'::jsonb, 'mon_chinh', 'private'
    );
  `);
  const opRpcDone = opRpc.end();

  const opUpdate = spawnSession(['-v', 'VERBOSITY=verbose']);
  opUpdate.send(`
    set application_name = 'yumie9_overlap_upd_b';
    select set_config('request.jwt.claim.sub', '${overlapUserB}', false);
    set role authenticated;
    update public.recipes set title = 'Bị sửa lén lúc xóa' where id = '${existingRecB}';
  `);
  const opUpdateDone = opUpdate.end();

  let allThreeBlocked = false;
  for (let i = 0; i < 80; i++) {
    const blockedCnt = query(`
      select count(*)
      from pg_stat_activity
      where application_name in ('yumie9_overlap_up_b', 'yumie9_overlap_rpc_b', 'yumie9_overlap_upd_b')
        and wait_event_type = 'Lock'
        and wait_event = 'advisory';
    `);
    if (blockedCnt === '3') {
      allThreeBlocked = true;
      break;
    }
    await new Promise((r) => setTimeout(r, 35));
  }
  assert.equal(allThreeBlocked, true, 'All 3 overlapping write/upload transactions MUST block on advisory lock');

  delB.send('commit;');
  const delBRes = await delB.end();
  assert.equal(delBRes.code, 0, delBRes.errors);

  const [upBRes, rpcBRes, updBRes] = await Promise.all([opUploadDone, opRpcDone, opUpdateDone]);
  for (const [name, r] of [['upload', upBRes], ['rpc_save', rpcBRes], ['direct_update', updBRes]]) {
    assert.notEqual(r.code, 0, `${name} must be rejected after overlapping deletion commit`);
    assert.match(r.errors, /42501/, `${name} expected 42501, got: ${r.errors}`);
    assert.doesNotMatch(r.errors, /40P01/, `${name} encountered unexpected deadlock`);
  }

  assert.equal(query(`select count(*) from storage.objects where bucket_id = 'user-recipe-images' and name = '${sneakyImgB}';`), '0');
  assert.equal(query(`select count(*) from public.recipes where owner_id = '${overlapUserB}';`), '1');
  assert.equal(query(`select title from public.recipes where id = '${existingRecB}';`), 'Món gốc B');

  query(`select public.service_collect_and_detach_account_data('${overlapUserB}'::uuid, '${leaseB}'::uuid);`);
  query(`select public.service_set_deletion_job_status('${overlapUserB}'::uuid, 'completed', null, '${leaseB}'::uuid, 'completed');`);
  query(`delete from auth.users where id = '${overlapUserB}';`);

  console.log(JSON.stringify({
    test: 'OVERLAPPING_TX_WRITE_UPLOAD_VS_DELETION',
    status: 'PASS',
    writeFirstCleaned100Pct: true,
    deletionFirstAll3BlockedAndDenied42501: true
  }));
}

function testFailClosedRollbackWhenPrivateBucketNonEmpty() {
  const rbRes = runFile(DB, path.join(SQL_DIR, 'rollback', 'rollback_009_to_012.sql'));
  assert.notEqual(rbRes.status, 0, 'Rollback must abort when user-recipe-images is non-empty');
  assert.match(rbRes.stderr, /user-recipe-images/);
  assert.equal(query("select count(*) from storage.buckets where id = 'user-recipe-images';"), '1');
  assert.equal(query("select count(*) from information_schema.columns where table_schema='public' and table_name='recipes' and column_name='visibility';"), '1');
  console.log(JSON.stringify({ test: 'FAIL_CLOSED_ROLLBACK_NONEMPTY_BUCKET', status: 'PASS', abortedCleanly: true }));
}

(async () => {
  setupFreshDb();
  await testPrivateImageDeleteWait23503();
  await testConcurrentPt409VisibilityVsAdminRemove();
  await testDeferrableCommitTimeChildrenIntegrity22023();
  await testConcurrentAccountDeletionLeaseAndWriteBlock();
  await testOverlappingTransactionsWriteUploadVsDeletion();
  testFailClosedRollbackWhenPrivateBucketNonEmpty();
  console.log('PHASE9_CONCURRENCY_AND_FAILCLOSED_PASS');
})().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});

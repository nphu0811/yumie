/**
 * Real HTTP + PostgreSQL 18 Integration Tests for Supabase Edge Function `delete-account`.
 *
 * - Runs a real local HTTP server executing `supabase/functions/delete-account/handler.ts` directly.
 * - Backs all RPCs and database state against an isolated real PostgreSQL 18 database (`yumie_phase9_edge`).
 * - Simulates Supabase Auth & Storage API layers (including `.emptyFolderPlaceholder` and injectable faults).
 * - Does NOT deploy to Supabase Cloud or touch production users/data.
 */

import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import { test, before, after } from 'node:test';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

import {
  createDeleteAccountHandler,
  filterVerifiedUserPaths,
  isStrictOwnedUserObjectPath
} from '../../supabase/functions/delete-account/handler.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const TESTS_DIR = __dirname;
const SQL_DIR = path.resolve(TESTS_DIR, '..', 'sql');

const PSQL = 'C:/Program Files/PostgreSQL/18/bin/psql.exe';
const PG_BASE = ['-X', '-q', '-At', '-h', '127.0.0.1', '-p', '55481', '-U', 'yumie_qa', '-v', 'ON_ERROR_STOP=1'];
const PSQL_ENV = { ...process.env, PGCLIENTENCODING: 'UTF8' };
const DB = 'yumie_phase9_edge';

function pgSql(sql, dbName = DB) {
  const res = spawnSync(PSQL, [...PG_BASE, '-d', dbName], {
    input: sql,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  if (res.status !== 0) {
    throw new Error(`PG failed: ${res.stderr}\n${res.stdout}`);
  }
  return res.stdout.trim();
}

function pgFile(filePath, dbName = DB) {
  const res = spawnSync(PSQL, [...PG_BASE, '-d', dbName, '-f', filePath], {
    cwd: TESTS_DIR,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  if (res.status !== 0) {
    throw new Error(`PG file failed (${path.basename(filePath)}): ${res.stderr}\n${res.stdout}`);
  }
}

function b64urlJson(obj) {
  return Buffer.from(JSON.stringify(obj), 'utf8').toString('base64url');
}

function makeFakeJwt(payload) {
  return `${b64urlJson({ alg: 'RS256', typ: 'JWT' })}.${b64urlJson(payload)}.fake-sig`;
}

function sqlLit(val) {
  if (val === null || val === undefined) return 'null';
  return `'${String(val).replace(/'/g, "''")}'`;
}

function createHarness() {
  let nowSec = 1_780_000_000;
  const users = new Map();
  const passwords = new Map();
  const tokenToUid = new Map();
  const bucketObjects = {
    'user-recipe-images': new Map(),
    'recipe-images': new Map(),
    'user-avatars': new Map()
  };

  const faults = {
    storageRemovePrivateFailCount: 0,
    storageRemoveLegacyFailCount: 0,
    storageRemoveAvatarFailCount: 0,
    authDeleteFailCount: 0,
    rpcFailOnceOn: null,
    beginDelayMs: 0
  };
  let signInWithIdTokenCalls = 0;

  async function callPgRpc(fnName, params = {}) {
    if (faults.rpcFailOnceOn && faults.rpcFailOnceOn.fn === fnName) {
      if (!faults.rpcFailOnceOn.status || params.p_status === faults.rpcFailOnceOn.status) {
        faults.rpcFailOnceOn = null;
        return { data: null, error: { message: 'Injected Postgres RPC fault', code: 'XX000' } };
      }
    }

    if (fnName === 'service_begin_account_deletion') {
      if (faults.beginDelayMs > 0) {
        await new Promise((r) => setTimeout(r, faults.beginDelayMs));
      }
      const out = pgSql(`
        select public.service_begin_account_deletion(
          ${sqlLit(params.p_user_id)}::uuid,
          ${sqlLit(params.p_lease_token)}::uuid,
          ${params.p_reauth_verified ? 'true' : 'false'},
          ${Number(params.p_reauth_ttl_seconds ?? 600)}
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_collect_and_detach_account_data') {
      const out = pgSql(`
        select public.service_collect_and_detach_account_data(
          ${sqlLit(params.p_user_id)}::uuid,
          ${sqlLit(params.p_lease_token)}::uuid
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_verify_deletable_image_paths') {
      const jsonStr = JSON.stringify(params.p_candidates || []);
      const out = pgSql(`
        select public.service_verify_deletable_image_paths(
          ${sqlLit(params.p_user_id)}::uuid,
          ${sqlLit(params.p_lease_token)}::uuid,
          ${sqlLit(jsonStr)}::jsonb
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_set_deletion_job_status') {
      const out = pgSql(`
        select public.service_set_deletion_job_status(
          ${sqlLit(params.p_user_id)}::uuid,
          ${sqlLit(params.p_status)},
          ${sqlLit(params.p_error ?? null)},
          ${sqlLit(params.p_lease_token ?? null)}::uuid,
          ${sqlLit(params.p_stage ?? null)}
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_list_incomplete_deletion_jobs') {
      const out = pgSql(`
        select public.service_list_incomplete_deletion_jobs(
          ${Number(params.p_limit ?? 25)},
          ${Number(params.p_min_age_seconds ?? 0)}
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_begin_reconcile_deletion_job') {
      const out = pgSql(`
        select public.service_begin_reconcile_deletion_job(
          ${sqlLit(params.p_user_id)}::uuid,
          ${sqlLit(params.p_lease_token)}::uuid
        )::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    if (fnName === 'service_reconcile_deleted_auth_jobs') {
      const out = pgSql(`
        select public.service_reconcile_deleted_auth_jobs(${Number(params.p_limit ?? 50)})::text;
      `);
      return { data: JSON.parse(out), error: null };
    }

    throw new Error(`Unexpected RPC: ${fnName}`);
  }

  const handler = createDeleteAccountHandler({
    getConfig: () => ({
      supabaseUrl: 'https://piwsivlnxrmxltcdihch.supabase.co',
      anonKey: 'anon-key-test',
      serviceRoleKey: 'service-role-test',
      reconcileSecret: 'reconcile-secret-test'
    }),
    nowSeconds: () => nowSec,
    logError: () => {},
    createCallerClient: (_url, _key, authHeader) => ({
      auth: {
        async getUser() {
          const token = authHeader.replace(/^Bearer\s+/i, '').trim();
          const uid = tokenToUid.get(token);
          const user = uid ? users.get(uid) : null;
          if (!user) {
            return { data: { user: null }, error: { message: 'Invalid JWT' } };
          }
          return { data: { user }, error: null };
        }
      }
    }),
    createAnonClient: () => ({
      auth: {
        async signInWithPassword({ email, password }) {
          for (const [uid, rec] of users.entries()) {
            if ((rec.email || '').toLowerCase() === email.toLowerCase() && passwords.get(uid) === password) {
              return { data: { user: rec }, error: null };
            }
          }
          return { data: { user: null }, error: { message: 'Invalid login credentials' } };
        },
        async signInWithIdToken({ provider, token }) {
          signInWithIdTokenCalls++;
          if (provider !== 'google') {
            return { data: { user: null }, error: { message: 'Unsupported' } };
          }
          const payloadStr = Buffer.from(token.split('.')[1], 'base64url').toString('utf8');
          const payload = JSON.parse(payloadStr);
          for (const rec of users.values()) {
            if (
              (rec.email && payload.email && rec.email.toLowerCase() === String(payload.email).toLowerCase()) ||
              (rec.identities || []).some((id) => id.provider === 'google' && id.identity_data?.sub === payload.sub)
            ) {
              return { data: { user: rec }, error: null };
            }
          }
          return { data: { user: null }, error: { message: 'No matching Google user' } };
        }
      }
    }),
    createAdminClient: () => ({
      storage: {
        from(bucketId) {
          return {
            async list(prefix, { limit, offset }) {
              const bucket = bucketObjects[bucketId];
              if (!bucket) return { data: [], error: null };
              const entries = [];
              // Always return a Supabase folder placeholder to prove handler ignores it
              if (offset === 0) {
                entries.push({ name: '.emptyFolderPlaceholder', id: null });
              }
              for (const objName of bucket.keys()) {
                if (objName.startsWith(prefix + '/')) {
                  entries.push({
                    name: objName.slice(prefix.length + 1),
                    id: bucket.get(objName)
                  });
                }
              }
              return { data: entries.slice(offset, offset + limit), error: null };
            },
            async remove(paths) {
              if (bucketId === 'user-recipe-images' && faults.storageRemovePrivateFailCount > 0) {
                faults.storageRemovePrivateFailCount--;
                return { error: { message: 'Injected private Storage failure' } };
              }
              if (bucketId === 'recipe-images' && faults.storageRemoveLegacyFailCount > 0) {
                faults.storageRemoveLegacyFailCount--;
                return { error: { message: 'Injected legacy Storage failure' } };
              }
              if (bucketId === 'user-avatars' && faults.storageRemoveAvatarFailCount > 0) {
                faults.storageRemoveAvatarFailCount--;
                return { error: { message: 'Injected avatar Storage failure' } };
              }
              for (const p of paths) {
                bucketObjects[bucketId].delete(p);
                pgSql(`delete from storage.objects where bucket_id=${sqlLit(bucketId)} and name=${sqlLit(p)};`);
              }
              return { data: paths, error: null };
            }
          };
        }
      },
      rpc: callPgRpc,
      auth: {
        admin: {
          async getUserById(userId) {
            return { data: { user: users.get(userId) ?? null }, error: null };
          },
          async deleteUser(userId) {
            if (faults.authDeleteFailCount > 0) {
              faults.authDeleteFailCount--;
              return { error: { message: 'Injected Auth admin deleteUser error' } };
            }
            if (!users.has(userId)) {
              return { error: { message: 'User not found', status: 404 } };
            }
            users.delete(userId);
            pgSql(`delete from auth.users where id=${sqlLit(userId)}::uuid;`);
            return { data: {}, error: null };
          }
        }
      }
    })
  });

  return {
    handler,
    faults,
    getNow: () => nowSec,
    setNow: (v) => { nowSec = v; },
    getSignInWithIdTokenCalls: () => signInWithIdTokenCalls,
    resetSignInWithIdTokenCalls: () => { signInWithIdTokenCalls = 0; },
    addUser(user, token, password = null) {
      users.set(user.id, user);
      tokenToUid.set(token, user.id);
      if (password !== null) passwords.set(user.id, password);
      pgSql(`insert into auth.users(id, email) values (${sqlLit(user.id)}::uuid, ${sqlLit(user.email || null)}) on conflict (id) do nothing;`);
    },
    putStorageObject(bucketId, name) {
      const id = crypto.randomUUID();
      bucketObjects[bucketId].set(name, id);
      pgSql(`insert into storage.objects(bucket_id, name) values (${sqlLit(bucketId)}, ${sqlLit(name)}) on conflict (bucket_id, name) do nothing;`);
    },
    hasStorageObject(bucketId, name) {
      return bucketObjects[bucketId].has(name) &&
        pgSql(`select count(*) from storage.objects where bucket_id=${sqlLit(bucketId)} and name=${sqlLit(name)};`) === '1';
    }
  };
}

let server;
let baseUrl;
let harness;

function setupFreshEdgeDb() {
  pgSql(`DROP DATABASE IF EXISTS ${DB} WITH (FORCE);`, 'postgres');
  pgSql(`CREATE DATABASE ${DB};`, 'postgres');

  pgSql(`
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
    pgFile(file);
  }
}

async function httpCall(method, headers = {}, body = undefined) {
  const res = await fetch(baseUrl, {
    method,
    headers,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body)
  });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { json = null; }
  return { status: res.status, json, text };
}

function assertSanitizedError(bodyText) {
  const lower = String(bodyText || '').toLowerCase();
  assert.ok(!lower.includes('account_deletion_jobs'), 'Error body leaked internal table name');
  assert.ok(!lower.includes('postgresql') && !lower.includes('xx000'), 'Error body leaked PG internal error');
  assert.ok(!lower.includes('service_role'), 'Error body leaked role name');
}

before(async () => {
  setupFreshEdgeDb();
  harness = createHarness();
  server = http.createServer(async (req, res) => {
    try {
      const chunks = [];
      for await (const c of req) chunks.push(c);
      const bodyBuf = Buffer.concat(chunks);
      const headers = new Headers();
      for (const [k, v] of Object.entries(req.headers)) {
        if (Array.isArray(v)) headers.set(k, v.join(', '));
        else if (typeof v === 'string') headers.set(k, v);
      }
      const webReq = new Request(`http://127.0.0.1${req.url || '/'}`, {
        method: req.method,
        headers,
        body: req.method === 'GET' || req.method === 'HEAD' || req.method === 'OPTIONS' ? undefined : bodyBuf
      });
      const webRes = await harness.handler(webReq);
      res.statusCode = webRes.status;
      webRes.headers.forEach((v, k) => res.setHeader(k, v));
      const respText = await webRes.text();
      res.end(respText);
    } catch (err) {
      res.statusCode = 500;
      res.setHeader('Content-Type', 'application/json');
      res.end(JSON.stringify({ error: String(err?.message || err) }));
    }
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  baseUrl = `http://127.0.0.1:${addr.port}/functions/v1/delete-account`;
});

after(async () => {
  if (server) {
    await new Promise((resolve) => server.close(resolve));
  }
});

test('path ownership helper rejects system/, traversal, wrong UID, and allows strict user paths', () => {
  const uid = 'aaaaaaaa-1111-4111-8111-111111111111';
  assert.equal(isStrictOwnedUserObjectPath(uid, 'user-recipe-images', `users/${uid}/bbbbbbbb-2222-4222-8222-222222222222.webp`), true);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'user-avatars', `users/${uid}/bbbbbbbb-2222-4222-8222-222222222222.jpg`), true);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'recipe-images', `users/${uid}/bbbbbbbb-2222-4222-8222-222222222222.jpg`), true);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'recipe-images', 'system/wiki-cover.jpg'), false);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'user-recipe-images', `users/${uid}/../other.jpg`), false);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'user-recipe-images', 'users/cccccccc-3333-4333-8333-333333333333/bbbbbbbb-2222-4222-8222-222222222222.jpg'), false);
  assert.equal(isStrictOwnedUserObjectPath(uid, 'other-bucket', `users/${uid}/bbbbbbbb-2222-4222-8222-222222222222.jpg`), false);
  const filtered = filterVerifiedUserPaths(uid, [
    { bucket_id: 'user-recipe-images', object_name: `users/${uid}/bbbbbbbb-2222-4222-8222-222222222222.jpg` },
    { bucket_id: 'recipe-images', object_name: 'system/hero.jpg' }
  ]);
  assert.equal(filtered.length, 1);
});

test('HTTP validation & JWT verification: rejects GET, missing auth, forged JWT', async () => {
  const optRes = await httpCall('OPTIONS');
  assert.equal(optRes.status, 200);

  const getRes = await httpCall('GET', { Authorization: 'Bearer some-tok' });
  assert.equal(getRes.status, 405);

  const noAuth = await httpCall('POST', { 'Content-Type': 'application/json' }, {});
  assert.equal(noAuth.status, 401);
  assert.equal(noAuth.json.code, 'UNAUTHORIZED');

  const forgedJwt = await httpCall('POST', { Authorization: 'Bearer forged-token', 'Content-Type': 'application/json' }, {});
  assert.equal(forgedJwt.status, 401);
  assert.equal(forgedJwt.json.code, 'SESSION_INVALID');

  const badJson = await httpCall('POST', { Authorization: 'Bearer forged-token', 'Content-Type': 'application/json' }, '{not-json');
  assert.equal(badJson.status, 400);
});

test('Two independent QA accounts: password reauth, ignores spoofed body.user_id, mid-stage retry, preserves other user & system/', async () => {
  const uidPwd = 'aaaaaaaa-1000-4000-8000-000000000001';
  const uidGoogle = 'aaaaaaaa-2000-4000-8000-000000000002';
  const tokPwd = 'jwt-pwd-user-1';
  const tokGoogle = 'jwt-google-user-2';

  harness.addUser(
    { id: uidPwd, email: 'qa-pwd@yumie.local', identities: [{ provider: 'email', id: uidPwd }] },
    tokPwd,
    'StrongPass!123'
  );
  harness.addUser(
    {
      id: uidGoogle,
      email: 'qa-google@gmail.com',
      identities: [{ provider: 'google', id: 'g-sub-999', identity_data: { sub: 'g-sub-999', email: 'qa-google@gmail.com' } }]
    },
    tokGoogle
  );

  // Storage objects for both accounts + system/
  const pwdPrivImg = `users/${uidPwd}/11111111-1111-4111-8111-111111111111.webp`;
  const pwdLegacyImg = `users/${uidPwd}/22222222-2222-4222-8222-222222222222.jpg`;
  const googlePrivImg = `users/${uidGoogle}/33333333-3333-4333-8333-333333333333.jpg`;
  const systemImg = 'system/wiki-sample.jpg';

  harness.putStorageObject('user-recipe-images', pwdPrivImg);
  harness.putStorageObject('recipe-images', pwdLegacyImg);
  harness.putStorageObject('user-recipe-images', googlePrivImg);
  harness.putStorageObject('recipe-images', systemImg);

  pgSql(`
    insert into public.recipes(id, owner_id, title, source_type, status, visibility, image_url) values
      ('90000000-0000-4000-8000-000000000001', '${uidPwd}', 'Món của QA Pwd', 'user', 'draft', 'private',
       'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${pwdPrivImg}'),
      ('90000000-0000-4000-8000-000000000002', '${uidPwd}', 'Món QA Pwd tham chiếu system', 'user', 'draft', 'private',
       'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images/${systemImg}'),
      ('90000000-0000-4000-8000-000000000003', '${uidGoogle}', 'Món của QA Google', 'user', 'draft', 'private',
       'https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-recipe-images/${googlePrivImg}');
  `);

  // 1) Missing reauth -> 403 REAUTH_REQUIRED
  const noReauth = await httpCall('POST', { Authorization: `Bearer ${tokPwd}`, 'Content-Type': 'application/json' }, {
    user_id: uidGoogle // spoof attempt
  });
  assert.equal(noReauth.status, 403);
  assert.equal(noReauth.json.code, 'REAUTH_REQUIRED');

  // 2) Wrong password -> 403 REAUTH_FAILED
  const wrongPwd = await httpCall('POST', { Authorization: `Bearer ${tokPwd}`, 'Content-Type': 'application/json' }, {
    user_id: uidGoogle,
    reauth: { method: 'password', password: 'wrong' }
  });
  assert.equal(wrongPwd.status, 403);
  assert.equal(wrongPwd.json.code, 'REAUTH_FAILED');

  // 3) Valid password + spoofed body.user_id = uidGoogle + injected Storage removal fault ->
  // must target uidPwd ONLY, clean DB, fail safely with retryable=true & sanitized message
  harness.faults.storageRemovePrivateFailCount = 1;
  const step1 = await httpCall('POST', { Authorization: `Bearer ${tokPwd}`, 'Content-Type': 'application/json' }, {
    user_id: uidGoogle,
    reauth: { method: 'password', password: 'StrongPass!123' }
  });
  assert.equal(step1.status, 500);
  assert.equal(step1.json.code, 'CLEANUP_INCOMPLETE');
  assert.equal(step1.json.retryable, true);
  assertSanitizedError(step1.text);

  // uidPwd's DB data is deleted, locking job is failed & active, while uidGoogle & system/ remain untouched!
  assert.equal(pgSql(`select count(*) from public.recipes where owner_id='${uidPwd}';`), '0');
  assert.equal(pgSql(`select count(*) from public.recipes where owner_id='${uidGoogle}';`), '1');
  assert.equal(harness.hasStorageObject('user-recipe-images', googlePrivImg), true);
  assert.equal(harness.hasStorageObject('recipe-images', systemImg), true);

  // 4) Retry with empty body (relies on valid reauth_verified_until window), ALSO inject Auth deleteUser failure once
  harness.faults.authDeleteFailCount = 1;
  const step2 = await httpCall('POST', { Authorization: `Bearer ${tokPwd}`, 'Content-Type': 'application/json' }, {});
  assert.equal(step2.status, 500);
  assert.equal(step2.json.retryable, true);
  assertSanitizedError(step2.text);
  // Storage images for uidPwd are now gone!
  assert.equal(harness.hasStorageObject('user-recipe-images', pwdPrivImg), false);
  assert.equal(harness.hasStorageObject('recipe-images', pwdLegacyImg), false);

  // 5) Retry again: succeeds cleanly with 200 deleted:true
  const step3 = await httpCall('POST', { Authorization: `Bearer ${tokPwd}`, 'Content-Type': 'application/json' }, {});
  assert.equal(step3.status, 200);
  assert.equal(step3.json.deleted, true);
  assert.equal(step3.json.user_id, uidPwd);
  assert.equal(pgSql(`select status from private.account_deletion_jobs where user_id='${uidPwd}';`), 'completed');
  // Stale still-unexpired access token for uidPwd CANNOT write DB rows or upload images even after job='completed'
  assert.equal(pgSql(`select private.is_account_deletion_active('${uidPwd}'::uuid) and private.is_account_deletion_active_now('${uidPwd}'::uuid);`), 't');
  const staleJwtWriteRes = spawnSync(PSQL, [...PG_BASE, '-d', DB], {
    input: `
      select set_config('request.jwt.claim.sub', '${uidPwd}', false);
      set role authenticated;
      insert into storage.objects(bucket_id, name)
      values ('user-recipe-images', 'users/${uidPwd}/99999999-9999-4999-8999-999999999999.jpg');
    `,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  assert.notEqual(staleJwtWriteRes.status, 0);
  // System image & QA Google account untouched!
  assert.equal(harness.hasStorageObject('recipe-images', systemImg), true);
  assert.equal(harness.hasStorageObject('user-recipe-images', googlePrivImg), true);
});

test('Failed completion RPC enters auth_deleted stage and server reconciliation completes without re-login; blocked for regular/anon callers', async () => {
  const uidRpcFail = 'aaaaaaaa-3000-4000-8000-000000000003';
  const tokRpcFail = 'jwt-rpc-fail-user-3';
  harness.addUser(
    { id: uidRpcFail, email: 'qa-rpcfail@yumie.local', identities: [{ provider: 'email', id: uidRpcFail }] },
    tokRpcFail,
    'RpcFailPass!123'
  );

  // Also add an ordinary active caller + three extra edge deletion job states:
  // 1) db_cleaned with remaining Storage file + Auth user still present
  // 2) storage_cleaned with Auth user still present
  // 3) locking-only (NOT eligible for server reconciliation — must NOT delete user)
  const uidRegularCaller = 'aaaaaaaa-3000-4000-8000-000000000009';
  const tokRegularCaller = 'jwt-regular-caller';
  harness.addUser(
    { id: uidRegularCaller, email: 'regular-caller@yumie.local', identities: [{ provider: 'email', id: uidRegularCaller }] },
    tokRegularCaller,
    'RegPass!123'
  );

  const uidDbCleaned = 'aaaaaaaa-3000-4000-8000-000000000004';
  const uidStorageCleaned = 'aaaaaaaa-3000-4000-8000-000000000005';
  const uidLockingOnly = 'aaaaaaaa-3000-4000-8000-000000000006';
  harness.addUser({ id: uidDbCleaned, email: 'dbclean@yumie.local' }, 'tok-unused-4', 'Pass4!123');
  harness.addUser({ id: uidStorageCleaned, email: 'stclean@yumie.local' }, 'tok-unused-5', 'Pass5!123');
  harness.addUser({ id: uidLockingOnly, email: 'locking@yumie.local' }, 'tok-unused-6', 'Pass6!123');

  const leftoverObj = `users/${uidDbCleaned}/44444444-4444-4444-8444-444444444444.webp`;
  harness.putStorageObject('user-recipe-images', leftoverObj);

  pgSql(`
    insert into private.account_deletion_jobs(user_id, status, stage, pending_image_paths, attempt_count, last_error)
    values
      ('${uidDbCleaned}', 'failed', 'db_cleaned', '[{"bucket_id":"user-recipe-images","object_name":"${leftoverObj}"}]'::jsonb, 1, 'STORAGE_REMOVE_PRIVATE_FAILED'),
      ('${uidStorageCleaned}', 'failed', 'storage_cleaned', '[]'::jsonb, 1, 'AUTH_DELETE_FAILED'),
      ('${uidLockingOnly}', 'failed', 'locking', '[]'::jsonb, 1, 'EARLY_ABORT');
  `);

  // Step 1: deleteUser succeeds, then service_set_deletion_job_status('completed') fails -> must return 500 and persist stage='auth_deleted'
  harness.faults.rpcFailOnceOn = { fn: 'service_set_deletion_job_status', status: 'completed' };
  const res = await httpCall('POST', { Authorization: `Bearer ${tokRpcFail}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'password', password: 'RpcFailPass!123' }
  });
  assert.equal(res.status, 500);
  assert.equal(res.json.deleted, false);
  assert.equal(res.json.code, 'CLEANUP_INCOMPLETE');
  assertSanitizedError(res.text);
  assert.equal(pgSql(`select status || ':' || stage || ':' || coalesce(last_error, '') from private.account_deletion_jobs where user_id='${uidRpcFail}';`),
    'failed:auth_deleted:JOB_COMPLETE_UPDATE_FAILED');

  // Deleted user cannot re-authenticate via caller token anymore (Auth user already gone) -> 401
  const userRetry = await httpCall('POST', { Authorization: `Bearer ${tokRpcFail}`, 'Content-Type': 'application/json' }, {});
  assert.equal(userRetry.status, 401);

  // Security check: anonymous, anon-key, and ordinary authenticated users CANNOT invoke { action: 'reconcile' }
  for (const [label, hdrs] of [
    ['no-auth', { 'Content-Type': 'application/json' }],
    ['anon-key', { Authorization: 'Bearer anon-key-test', 'Content-Type': 'application/json' }],
    ['regular-user-jwt', { Authorization: `Bearer ${tokRegularCaller}`, 'Content-Type': 'application/json' }],
    ['wrong-secret', { 'x-yumie-reconcile-secret': 'wrong-secret', 'Content-Type': 'application/json' }]
  ]) {
    const blocked = await httpCall('POST', hdrs, { action: 'reconcile' });
    assert.equal(blocked.status, 403, `Expected 403 for ${label}, got ${blocked.status}`);
    assert.equal(blocked.json.code, 'RECONCILE_FORBIDDEN');
  }

  // Ordinary authenticated SQL role CANNOT execute reconcile RPCs directly
  const privRes = spawnSync(PSQL, [...PG_BASE, '-d', DB], {
    input: `
      select set_config('request.jwt.claim.sub', '${uidRegularCaller}', false);
      set role authenticated;
      select public.service_list_incomplete_deletion_jobs(10, 0);
    `,
    encoding: 'utf8',
    env: PSQL_ENV
  });
  assert.notEqual(privRes.status, 0);

  // Server reconciliation using service_role Bearer key completes uidRpcFail (without user login!), uidDbCleaned, and uidStorageCleaned; skips locking-only!
  const recRes = await httpCall('POST', { Authorization: 'Bearer service-role-test', 'Content-Type': 'application/json' }, {
    action: 'reconcile',
    limit: 25,
    min_age_seconds: 0
  });
  assert.equal(recRes.status, 200);
  assert.equal(recRes.json.reconciled, true);
  assert.equal(recRes.json.reconciled_count, 3);
  assert.equal(recRes.json.failed_count, 0);

  assert.equal(pgSql(`select status || ':' || stage from private.account_deletion_jobs where user_id='${uidRpcFail}';`), 'completed:completed');
  assert.equal(pgSql(`select status || ':' || stage from private.account_deletion_jobs where user_id='${uidDbCleaned}';`), 'completed:completed');
  assert.equal(pgSql(`select status || ':' || stage from private.account_deletion_jobs where user_id='${uidStorageCleaned}';`), 'completed:completed');
  assert.equal(harness.hasStorageObject('user-recipe-images', leftoverObj), false);
  assert.equal(pgSql(`select count(*) from auth.users where id in ('${uidRpcFail}', '${uidDbCleaned}', '${uidStorageCleaned}');`), '0');

  // locking-only job and active regular user must NOT be touched by reconciliation
  assert.equal(pgSql(`select stage from private.account_deletion_jobs where user_id='${uidLockingOnly}';`), 'locking');
  assert.equal(pgSql(`select count(*) from auth.users where id in ('${uidLockingOnly}', '${uidRegularCaller}');`), '2');

  // Also verify SQL-only cron reconciliation RPC (x-yumie-reconcile-secret path + direct PG helper)
  const uidSqlRec = 'aaaaaaaa-3000-4000-8000-000000000007';
  pgSql(`
    insert into private.account_deletion_jobs(user_id, status, stage, pending_image_paths, attempt_count, last_error)
    values ('${uidSqlRec}', 'failed', 'auth_deleted', '[]'::jsonb, 1, 'SQL_TEST_GAP');
  `);
  const sqlRecOut = JSON.parse(pgSql(`select public.service_reconcile_deleted_auth_jobs(20)::text;`));
  assert.equal(sqlRecOut.reconciled_count, 1);
  assert.equal(pgSql(`select status || ':' || stage from private.account_deletion_jobs where user_id='${uidSqlRec}';`), 'completed:completed');

  // Verify x-yumie-reconcile-secret header path returns 200 cleanly when queue is empty
  const secretRecRes = await httpCall('POST', { 'x-yumie-reconcile-secret': 'reconcile-secret-test', 'Content-Type': 'application/json' }, {
    action: 'reconcile'
  });
  assert.equal(secretRecRes.status, 200);
  assert.equal(secretRecRes.json.reconciled, true);
  assert.equal(secretRecRes.json.reconciled_count, 0);
});

test('Google Login account: checks nonce, token age, mismatched Google pre-check, concurrent duplicate 409, and completes', async () => {
  const uidGoogle = 'aaaaaaaa-2000-4000-8000-000000000002';
  const tokGoogle = 'jwt-google-user-2';
  const rawNonce = 'raw-nonce-test-value-12345';
  const hashedNonce = crypto.createHash('sha256').update(rawNonce, 'utf8').digest('hex');

  // 1) Wrong nonce -> 403 REAUTH_NONCE_MISMATCH
  const badNonceTok = makeFakeJwt({
    sub: 'g-sub-999',
    email: 'qa-google@gmail.com',
    email_verified: true,
    nonce: 'deadbeef',
    iat: harness.getNow() - 10
  });
  const resBadNonce = await httpCall('POST', { Authorization: `Bearer ${tokGoogle}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'google', id_token: badNonceTok, nonce: rawNonce }
  });
  assert.equal(resBadNonce.status, 403);
  assert.equal(resBadNonce.json.code, 'REAUTH_NONCE_MISMATCH');

  // 2) Stale iat (> 600s) -> 403 REAUTH_EXPIRED
  const expiredTok = makeFakeJwt({
    sub: 'g-sub-999',
    email: 'qa-google@gmail.com',
    email_verified: true,
    nonce: hashedNonce,
    iat: harness.getNow() - 700
  });
  const resExpired = await httpCall('POST', { Authorization: `Bearer ${tokGoogle}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'google', id_token: expiredTok, nonce: rawNonce }
  });
  assert.equal(resExpired.status, 403);
  assert.equal(resExpired.json.code, 'REAUTH_EXPIRED');

  // 3) Wrong Google account chosen -> 403 REAUTH_MISMATCH BEFORE calling signInWithIdToken
  harness.resetSignInWithIdTokenCalls();
  const alienGoogleTok = makeFakeJwt({
    sub: 'g-sub-ALIEN',
    email: 'stranger@gmail.com',
    email_verified: true,
    nonce: hashedNonce,
    iat: harness.getNow() - 15
  });
  const resAlien = await httpCall('POST', { Authorization: `Bearer ${tokGoogle}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'google', id_token: alienGoogleTok, nonce: rawNonce }
  });
  assert.equal(resAlien.status, 403);
  assert.equal(resAlien.json.code, 'REAUTH_MISMATCH');
  assert.equal(harness.getSignInWithIdTokenCalls(), 0, 'Must reject wrong Google account BEFORE calling signInWithIdToken');

  // 4) Valid Google ID token + concurrent duplicate HTTP requests -> one 200 deleted:true, one 409 DELETION_IN_PROGRESS
  const validGoogleTok = makeFakeJwt({
    sub: 'g-sub-999',
    email: 'qa-google@gmail.com',
    email_verified: true,
    nonce: hashedNonce,
    iat: harness.getNow() - 5
  });
  harness.faults.beginDelayMs = 200;
  const p1 = httpCall('POST', { Authorization: `Bearer ${tokGoogle}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'google', id_token: validGoogleTok, nonce: rawNonce }
  });
  // Wait briefly so p1 acquires DB row lock & lease in service_begin_account_deletion
  await new Promise((r) => setTimeout(r, 80));
  harness.faults.beginDelayMs = 0;
  const p2 = httpCall('POST', { Authorization: `Bearer ${tokGoogle}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'google', id_token: validGoogleTok, nonce: rawNonce }
  });

  const [r1, r2] = await Promise.all([p1, p2]);
  const statuses = [r1.status, r2.status].sort((a, b) => a - b);
  assert.deepEqual(statuses, [200, 409]);
  const conflict = r1.status === 409 ? r1 : r2;
  assert.ok(['DELETION_IN_PROGRESS', 'ALREADY_COMPLETED'].includes(conflict.json.code), `Unexpected 409 code: ${conflict.json.code}`);
  assert.equal(harness.hasStorageObject('user-recipe-images', `users/${uidGoogle}/33333333-3333-4333-8333-333333333333.jpg`), false);
});

test('Phase 9.2.3: delete-account and server reconciliation clean user-avatars without touching peer avatars or completed jobs', async () => {
  const uidOwner = 'aaaaaaaa-4000-4000-8000-000000000010';
  const uidPeer = 'aaaaaaaa-4000-4000-8000-000000000011';
  const uidReconcileAvatar = 'aaaaaaaa-4000-4000-8000-000000000012';
  const uidHistoricalCompleted = 'aaaaaaaa-4000-4000-8000-000000000013';

  const tokOwner = 'jwt-avatar-owner-10';
  harness.addUser(
    { id: uidOwner, email: 'avatar-owner@yumie.local', identities: [{ provider: 'email', id: uidOwner }] },
    tokOwner,
    'AvatarPass!123'
  );
  harness.addUser(
    { id: uidPeer, email: 'avatar-peer@yumie.local', identities: [{ provider: 'email', id: uidPeer }] },
    'jwt-avatar-peer-11',
    'PeerPass!123'
  );
  harness.addUser(
    { id: uidReconcileAvatar, email: 'avatar-rec@yumie.local', identities: [{ provider: 'email', id: uidReconcileAvatar }] },
    'jwt-avatar-rec-12',
    'RecPass!123'
  );

  // Preserve historical completed job row
  pgSql(`
    insert into private.account_deletion_jobs(user_id, status, stage, pending_image_paths, attempt_count, last_error)
    values ('${uidHistoricalCompleted}', 'completed', 'completed', '[]'::jsonb, 1, null);
  `);

  const ownerAvatar = `users/${uidOwner}/55555555-5555-4555-8555-555555555551.jpg`;
  const ownerOldAvatar = `users/${uidOwner}/55555555-5555-4555-8555-555555555552.webp`;
  const peerAvatar = `users/${uidPeer}/66666666-6666-4666-8666-666666666661.jpg`;
  const recAvatar = `users/${uidReconcileAvatar}/77777777-7777-4777-8777-777777777771.jpg`;

  harness.putStorageObject('user-avatars', ownerAvatar);
  harness.putStorageObject('user-avatars', ownerOldAvatar);
  harness.putStorageObject('user-avatars', peerAvatar);
  harness.putStorageObject('user-avatars', recAvatar);

  const ownerAvatarUrl = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/${ownerAvatar}`;
  const peerAvatarUrl = `https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/authenticated/user-avatars/${peerAvatar}`;
  pgSql(`
    insert into public.profiles(id, display_name, avatar_url, avatar_customized) values
      ('${uidOwner}'::uuid, 'Owner Avatar', '${ownerAvatarUrl}', true),
      ('${uidPeer}'::uuid, 'Peer Avatar', '${peerAvatarUrl}', true)
    on conflict (id) do update set avatar_url = excluded.avatar_url, avatar_customized = true;
  `);

  const completedBefore = pgSql(`select count(*) from private.account_deletion_jobs where user_id='${uidHistoricalCompleted}' and status='completed';`);
  assert.equal(completedBefore, '1');

  // 1) Active user deletes account -> both current and stale user-avatars objects must be cleaned, peer untouched
  const delRes = await httpCall('POST', { Authorization: `Bearer ${tokOwner}`, 'Content-Type': 'application/json' }, {
    reauth: { method: 'password', password: 'AvatarPass!123' }
  });
  assert.equal(delRes.status, 200);
  assert.equal(delRes.json.deleted, true);
  assert.equal(delRes.json.removed_avatar_images, 2);
  assert.equal(harness.hasStorageObject('user-avatars', ownerAvatar), false);
  assert.equal(harness.hasStorageObject('user-avatars', ownerOldAvatar), false);
  assert.equal(harness.hasStorageObject('user-avatars', peerAvatar), true);

  // 2) Interrupted job at stage='auth_deleted' with leftover user-avatars object gets cleaned via reconciliation
  pgSql(`
    delete from auth.users where id = '${uidReconcileAvatar}'::uuid;
    insert into private.account_deletion_jobs(user_id, status, stage, pending_image_paths, attempt_count, last_error)
    values ('${uidReconcileAvatar}', 'failed', 'auth_deleted', '[{"bucket_id":"user-avatars","object_name":"${recAvatar}"}]'::jsonb, 1, 'AVATAR_TIMEOUT');
  `);

  const recRes = await httpCall('POST', { Authorization: 'Bearer service-role-test', 'Content-Type': 'application/json' }, {
    action: 'reconcile',
    limit: 25,
    min_age_seconds: 0
  });
  assert.equal(recRes.status, 200);
  assert.equal(recRes.json.reconciled, true);
  assert.ok(recRes.json.reconciled_user_ids.includes(uidReconcileAvatar));
  assert.equal(harness.hasStorageObject('user-avatars', recAvatar), false);
  assert.equal(pgSql(`select status || ':' || stage from private.account_deletion_jobs where user_id='${uidReconcileAvatar}';`), 'completed:completed');

  // Historical completed job preserved & peer avatar intact
  assert.equal(pgSql(`select status from private.account_deletion_jobs where user_id='${uidHistoricalCompleted}';`), 'completed');
  assert.equal(harness.hasStorageObject('user-avatars', peerAvatar), true);
});

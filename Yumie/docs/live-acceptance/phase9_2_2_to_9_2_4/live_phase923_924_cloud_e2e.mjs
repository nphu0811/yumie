import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import { execFileSync } from 'node:child_process';

const PROJECT_REF = 'piwsivlnxrmxltcdihch';
const SUPABASE_URL = `https://${PROJECT_REF}.supabase.co`;
const REST = `${SUPABASE_URL}/rest/v1`;
const AUTH = `${SUPABASE_URL}/auth/v1`;
const STORAGE = `${SUPABASE_URL}/storage/v1`;
const FN_URL = `${SUPABASE_URL}/functions/v1/delete-account`;
const ADMIN_EMAIL = (process.env.YUMIE_ADMIN_EMAIL || '<ADMIN_EMAIL_FROM_ENV>');
const OUT_REPORT =
  '.\\live_phase923_924_cloud_e2e_report.json';

const PNG_1X1 = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aK1QAAAAASUVORK5CYII=',
  'base64'
);

function loadProjectKeys() {
  const raw = execFileSync(
    'npx.cmd',
    ['--yes', 'supabase', 'projects', 'api-keys', `--remote=${PROJECT_REF}`, '--reveal', '--output', 'json'],
    { encoding: 'utf8', env: { ...process.env, NPM_CONFIG_UPDATE_NOTIFIER: 'false' }, stdio: ['ignore', 'pipe', 'pipe'], shell: true }
  );
  const arr = JSON.parse(raw.slice(raw.indexOf('[')));
  const anon = arr.find((k) => k.id === 'anon' || k.name === 'anon')?.api_key;
  const service = arr.find((k) => k.id === 'service_role' || k.name === 'service_role')?.api_key;
  const publishable = arr.find((k) => k.type === 'publishable')?.api_key || anon;
  const secret = arr.find((k) => k.type === 'secret')?.api_key || service;
  if (!anon || !service || !secret) throw new Error('Missing Supabase keys');
  return { anon, service, publishable, secret };
}

function getCliDbConn() {
  const dryOut = execFileSync(
    'npx.cmd',
    ['--yes', 'supabase', 'db', 'dump', `--remote=${PROJECT_REF}`, '--dry-run'],
    { encoding: 'utf8', env: { ...process.env, NPM_CONFIG_UPDATE_NOTIFIER: 'false' }, stdio: ['ignore', 'pipe', 'pipe'], shell: true }
  );
  const pick = (k) => {
    const m = dryOut.match(new RegExp(`export ${k}="([^"]+)"`));
    if (!m) throw new Error(`Missing ${k}`);
    return m[1];
  };
  return {
    PGHOST: pick('PGHOST'),
    PGPORT: pick('PGPORT'),
    PGUSER: pick('PGUSER'),
    PGPASSWORD: pick('PGPASSWORD'),
    PGDATABASE: pick('PGDATABASE'),
  };
}

function queryPgJson(db, sql) {
  const out = execFileSync(
    'C:\\Program Files\\PostgreSQL\\18\\bin\\psql.exe',
    ['-h', db.PGHOST, '-p', db.PGPORT, '-U', db.PGUSER, '-d', db.PGDATABASE, '-X', '-q', '-t', '-A', '-v', 'ON_ERROR_STOP=1', '-c', `SET ROLE postgres; ${sql}`],
    { encoding: 'utf8', env: { ...process.env, PGSSLMODE: 'require', PGPASSWORD: db.PGPASSWORD }, stdio: ['ignore', 'pipe', 'pipe'] }
  );
  return JSON.parse(out.trim().split('\n').pop());
}

async function httpJson(url, { method = 'GET', headers = {}, body } = {}) {
  const resp = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body),
  });
  const text = await resp.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: resp.status, ok: resp.ok, data, raw: text };
}

function authHeaders(apiKey, bearer = apiKey, extra = {}) {
  return { apikey: apiKey, Authorization: `Bearer ${bearer}`, 'Content-Type': 'application/json', ...extra };
}

async function createQaUser(keys, label, extraMeta = {}) {
  const email = `qa_${label}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@yumie-qa.local`;
  const password = `QaPass!${crypto.randomBytes(8).toString('hex')}9`;
  const created = await httpJson(`${AUTH}/admin/users`, {
    method: 'POST',
    headers: authHeaders(keys.service),
    body: {
      email,
      password,
      email_confirm: true,
      user_metadata: { display_name: `QA ${label}`, ...extraMeta },
    },
  });
  assert.equal(created.status, 200, `createQaUser ${label} failed: ${created.status} ${created.raw}`);
  const signIn = await httpJson(`${AUTH}/token?grant_type=password`, {
    method: 'POST',
    headers: authHeaders(keys.anon, keys.anon),
    body: { email, password },
  });
  assert.equal(signIn.status, 200, `signIn ${label} failed: ${signIn.status}`);
  return {
    id: created.data.id,
    email,
    password,
    jwt: signIn.data.access_token,
  };
}

async function getAdminJwt(keys) {
  const gen = await httpJson(`${AUTH}/admin/generate_link`, {
    method: 'POST',
    headers: authHeaders(keys.service),
    body: { type: 'magiclink', email: ADMIN_EMAIL },
  });
  const hashed = gen.data?.hashed_token || gen.data?.properties?.hashed_token;
  const ver = await httpJson(`${AUTH}/verify`, {
    method: 'POST',
    headers: authHeaders(keys.anon, keys.anon),
    body: { type: 'magiclink', token_hash: hashed },
  });
  assert.equal(ver.status, 200, 'admin magiclink failed');
  return ver.data.access_token;
}

async function safeDeleteQaUser(keys, uid) {
  if (!uid) return;
  // Clean QA recipes/images/profiles via service-role Storage & Admin Auth so zero non-deleted QA records remain
  for (const bucket of ['user-avatars', 'user-recipe-images']) {
    const ls = await httpJson(`${STORAGE}/object/list/${bucket}`, {
      method: 'POST',
      headers: authHeaders(keys.service),
      body: { prefix: `users/${uid}/`, limit: 100 },
    });
    if (Array.isArray(ls.data) && ls.data.length > 0) {
      const paths = ls.data.map((o) => `users/${uid}/${o.name}`);
      await httpJson(`${STORAGE}/object/${bucket}`, {
        method: 'DELETE',
        headers: authHeaders(keys.service),
        body: { prefixes: paths },
      });
    }
  }
  await httpJson(`${AUTH}/admin/users/${uid}`, {
    method: 'DELETE',
    headers: authHeaders(keys.service),
  }).catch(() => {});
}

async function main() {
  const keys = loadProjectKeys();
  const db = getCliDbConn();
  const report = { executed_at: new Date().toISOString(), results: {} };
  const record = (name, ok, detail) => {
    report.results[name] = { status: ok ? 'PASS' : 'FAIL', detail };
    console.log(`[${ok ? 'PASS' : 'FAIL'}] ${name}: ${JSON.stringify(detail)}`);
    if (!ok) throw new Error(`Live Cloud E2E check failed: ${name}`);
  };

  let qaA = null;
  let qaB = null;
  let qaGoogle = null;
  let qaDel = null;
  let qaRec = null;
  let adminJwt = null;

  try {
    adminJwt = await getAdminJwt(keys);
    const ingRes = await httpJson(`${REST}/ingredients?select=id&limit=1`, { headers: authHeaders(keys.anon, keys.anon) });
    const ingId = ingRes.data[0].id;

    // 1. Edge Function delete-account v3 live JWT verification & reconcile RBAC (even with --no-verify-jwt)
    qaA = await createQaUser(keys, 'av_a');
    qaB = await createQaUser(keys, 'av_b');

    const fnNoAuth = await httpJson(FN_URL, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: {} });
    const fnBadJwt = await httpJson(FN_URL, {
      method: 'POST',
      headers: authHeaders(keys.anon, 'not.a.real.jwt'),
      body: { reauth: { method: 'password', password: 'x' } },
    });
    const fnAnonRec = await httpJson(FN_URL, {
      method: 'POST',
      headers: authHeaders(keys.anon, keys.anon),
      body: { action: 'reconcile' },
    });
    const fnUserRec = await httpJson(FN_URL, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { action: 'reconcile' },
    });
    const fnBadSec = await httpJson(FN_URL, {
      method: 'POST',
      headers: { 'x-yumie-reconcile-secret': 'bad-secret', 'Content-Type': 'application/json' },
      body: { action: 'reconcile' },
    });
    record(
      'edge_v3_internal_jwt_and_reconcile_guards',
      fnNoAuth.status === 401 &&
        fnBadJwt.status === 401 &&
        fnAnonRec.status === 403 &&
        fnUserRec.status === 403 &&
        fnBadSec.status === 403,
      {
        fnNoAuth: fnNoAuth.status,
        fnBadJwt: fnBadJwt.status,
        fnAnonRec: fnAnonRec.status,
        fnUserRec: fnUserRec.status,
        fnBadSec: fnBadSec.status,
      }
    );

    // 2. Bucket limits + Avatar Owner Isolation + Community author visibility + Guardrails
    const rejectSvg = await httpJson(`${STORAGE}/object/user-avatars/users/${qaA.id}/${crypto.randomUUID()}.png`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/svg+xml' },
      body: '<svg xmlns="http://www.w3.org/2000/svg"></svg>',
    });
    const bigBuf = Buffer.alloc(2 * 1024 * 1024 + 1024, 0x41);
    const rejectTooBig = await httpJson(`${STORAGE}/object/user-avatars/users/${qaA.id}/${crypto.randomUUID()}.png`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/png' },
      body: bigBuf,
    });
    const avKey1 = `users/${qaA.id}/${crypto.randomUUID()}.png`;
    const avUrl1 = `${STORAGE}/object/authenticated/user-avatars/${avKey1}`;
    const upAv1 = await httpJson(`${STORAGE}/object/user-avatars/${avKey1}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/png', 'x-upsert': 'false' },
      body: PNG_1X1,
    });
    const rpcSetAv1 = await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { p_avatar_url: avUrl1 },
    });

    // Reject peer overwrite/upload, arbitrary URL, other user's avatar URL, and anon/peer read while qaA has 0 public recipes
    const peerWriteA = await httpJson(`${STORAGE}/object/user-avatars/users/${qaA.id}/${crypto.randomUUID()}.png`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    const peerSpoofUrl = await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaB.jwt),
      body: { p_avatar_url: avUrl1 },
    });
    const ownEvilUrl = await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { p_avatar_url: 'https://evil.example/a.png' },
    });
    const anonReadAv1 = await fetch(avUrl1, { headers: { apikey: keys.anon, Authorization: `Bearer ${keys.anon}` } });
    const ownReadAv1 = await fetch(avUrl1, { headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}` } });
    const peerReadBeforePub = await fetch(avUrl1, { headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}` } });

    // Deleting active avatar must fail (23503 / RLS)
    const delActiveAv1 = await httpJson(`${STORAGE}/object/user-avatars/${avKey1}`, {
      method: 'DELETE',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}` },
    });
    const peerDelAv1 = await httpJson(`${STORAGE}/object/user-avatars/${avKey1}`, {
      method: 'DELETE',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}` },
    });

    record(
      '013_avatar_owner_isolation_mime_size_and_guards',
      !rejectSvg.ok &&
        !rejectTooBig.ok &&
        upAv1.status === 200 &&
        rpcSetAv1.status === 200 &&
        rpcSetAv1.data?.avatar_customized === true &&
        !peerWriteA.ok &&
        !peerSpoofUrl.ok &&
        !ownEvilUrl.ok &&
        !anonReadAv1.ok &&
        ownReadAv1.status === 200 &&
        !peerReadBeforePub.ok &&
        !delActiveAv1.ok &&
        !peerDelAv1.ok,
      {
        rejectSvg: rejectSvg.status,
        rejectTooBig: rejectTooBig.status,
        upAv1: upAv1.status,
        rpcSetAv1: rpcSetAv1.data,
        peerWriteA: peerWriteA.status,
        peerSpoofUrl: peerSpoofUrl.status,
        ownEvilUrl: ownEvilUrl.status,
        anonReadAv1: anonReadAv1.status,
        ownReadAv1: ownReadAv1.status,
        peerReadBeforePub: peerReadBeforePub.status,
        delActiveAv1: delActiveAv1.status,
      }
    );

    // 3. Publish Public recipe -> peer B CAN read active avatar & recipe image; change avatar & orphan cleanup; delete avatar
    const rImgKey = `users/${qaA.id}/${crypto.randomUUID()}.png`;
    const rImgUrl = `${STORAGE}/object/authenticated/user-recipe-images/${rImgKey}`;
    assert.equal(
      (
        await httpJson(`${STORAGE}/object/user-recipe-images/${rImgKey}`, {
          method: 'POST',
          headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/png' },
          body: PNG_1X1,
        })
      ).status,
      200
    );
    const pubSave = await httpJson(`${REST}/rpc/user_save_recipe`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: {
        p_title: '[QA_923] Món Cộng Đồng Có Avatar',
        p_image_url: rImgUrl,
        p_status: 'published',
        p_visibility: 'public',
        p_category: 'com',
        p_ingredients: [{ ingredient_id: ingId, quantity_text: '100 g' }],
        p_steps: [{ title: 'B1', instruction: 'Nấu chín món ăn để kiểm tra đồng bộ ảnh đại diện.' }],
      },
    });
    assert.equal(pubSave.status, 200, pubSave.raw);
    const peerReadAfterPub = await fetch(`${avUrl1}?cb=${Date.now()}`, { headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}` } });

    // Upload 2nd avatar -> switch -> delete old 1st -> delete 2nd via update_my_avatar(null)
    const avKey2 = `users/${qaA.id}/${crypto.randomUUID()}.png`;
    const avUrl2 = `${STORAGE}/object/authenticated/user-avatars/${avKey2}`;
    assert.equal(
      (
        await httpJson(`${STORAGE}/object/user-avatars/${avKey2}`, {
          method: 'POST',
          headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/png' },
          body: PNG_1X1,
        })
      ).status,
      200
    );
    const rpcSetAv2 = await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { p_avatar_url: avUrl2 },
    });
    const delOldAv1 = await httpJson(`${STORAGE}/object/user-avatars`, {
      method: 'DELETE',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { prefixes: [avKey1] },
    });
    // Peer must NOT read retired av1 even though QA A has public recipe
    const peerReadOldAv1 = await fetch(`${avUrl1}?cb=${Date.now()}`, { headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}` } });
    // Now delete active avatar via RPC -> then remove avKey2
    const rpcDelAv2 = await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { p_avatar_url: null },
    });
    const delAv2AfterReset = await httpJson(`${STORAGE}/object/user-avatars`, {
      method: 'DELETE',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { prefixes: [avKey2] },
    });
    // Also simulate failed DB save orphan cleanup (upload avKey3 -> clean up before DB change -> old null preserved)
    const avKeyOrphan = `users/${qaA.id}/${crypto.randomUUID()}.png`;
    await httpJson(`${STORAGE}/object/user-avatars/${avKeyOrphan}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaA.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    const cleanOrphan = await httpJson(`${STORAGE}/object/user-avatars`, {
      method: 'DELETE',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: { prefixes: [avKeyOrphan] },
    });

    record(
      '013_avatar_community_sync_replace_remove_and_orphan_cleanup',
      peerReadAfterPub.status === 200 &&
        rpcSetAv2.status === 200 &&
        Array.isArray(delOldAv1.data) &&
        delOldAv1.data.length === 1 &&
        !peerReadOldAv1.ok &&
        rpcDelAv2.status === 200 &&
        rpcDelAv2.data?.avatar_url === null &&
        rpcDelAv2.data?.avatar_customized === true &&
        Array.isArray(delAv2AfterReset.data) &&
        delAv2AfterReset.data.length === 1 &&
        Array.isArray(cleanOrphan.data) &&
        cleanOrphan.data.length === 1,
      {
        peerReadAfterPub: peerReadAfterPub.status,
        delOldAv1: delOldAv1.data?.length,
        peerReadOldAv1: peerReadOldAv1.status,
        rpcDelAv2: rpcDelAv2.data,
        delAv2AfterReset: delAv2AfterReset.data?.length,
        cleanOrphan: cleanOrphan.data?.length,
      }
    );

    // 4. Google OAuth metadata re-sync does NOT overwrite customized/deleted avatar, while non-customized keeps OAuth avatar
    qaGoogle = await createQaUser(keys, 'google_sim', { avatar_url: 'https://lh3.googleusercontent.com/initial-google.png' });
    const gProfBefore = await httpJson(`${REST}/profiles?id=eq.${qaGoogle.id}&select=avatar_url,avatar_customized`, {
      headers: authHeaders(keys.anon, qaGoogle.jwt),
    });
    // Trigger metadata update on qaA (who has avatar_customized=true and avatar_url=null after deletion) -> must remain null!
    await httpJson(`${AUTH}/admin/users/${qaA.id}`, {
      method: 'PUT',
      headers: authHeaders(keys.service),
      body: { user_metadata: { display_name: 'QA av_a', avatar_url: 'https://lh3.googleusercontent.com/should-not-overwrite.png' } },
    });
    const aProfAfterOAuth = await httpJson(`${REST}/profiles?id=eq.${qaA.id}&select=avatar_url,avatar_customized`, {
      headers: authHeaders(keys.anon, qaA.jwt),
    });
    // Now qaGoogle customizes avatar -> subsequent OAuth metadata update must NOT overwrite it!
    const gAvKey = `users/${qaGoogle.id}/${crypto.randomUUID()}.png`;
    const gAvUrl = `${STORAGE}/object/authenticated/user-avatars/${gAvKey}`;
    await httpJson(`${STORAGE}/object/user-avatars/${gAvKey}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaGoogle.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaGoogle.jwt),
      body: { p_avatar_url: gAvUrl },
    });
    await httpJson(`${AUTH}/admin/users/${qaGoogle.id}`, {
      method: 'PUT',
      headers: authHeaders(keys.service),
      body: { user_metadata: { avatar_url: 'https://lh3.googleusercontent.com/new-google-login.png' } },
    });
    const gProfAfterOAuth = await httpJson(`${REST}/profiles?id=eq.${qaGoogle.id}&select=avatar_url,avatar_customized`, {
      headers: authHeaders(keys.anon, qaGoogle.jwt),
    });
    record(
      '013_google_login_non_overwrite_preserved',
      gProfBefore.data?.[0]?.avatar_customized === false &&
        aProfAfterOAuth.data?.[0]?.avatar_customized === true &&
        aProfAfterOAuth.data?.[0]?.avatar_url === null &&
        gProfAfterOAuth.data?.[0]?.avatar_customized === true &&
        gProfAfterOAuth.data?.[0]?.avatar_url === gAvUrl,
      {
        gProfBefore: gProfBefore.data?.[0],
        aProfAfterOAuth: aProfAfterOAuth.data?.[0],
        gProfAfterOAuth: gProfAfterOAuth.data?.[0],
      }
    );

    // 5. Public->Private toggle & Admin isolation regression check on qaA's recipe
    const myRecList = await httpJson(`${REST}/recipes?owner_id=eq.${qaA.id}&select=id,updated_at`, {
      headers: authHeaders(keys.anon, qaA.jwt),
    });
    const rIdA = myRecList.data[0].id;
    const privSave = await httpJson(`${REST}/rpc/user_save_recipe`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaA.jwt),
      body: {
        p_recipe_id: rIdA,
        p_expected_updated_at: myRecList.data[0].updated_at,
        p_title: '[QA_923] Món Cộng Đồng Có Avatar',
        p_image_url: rImgUrl,
        p_status: 'published',
        p_visibility: 'private',
        p_category: 'com',
        p_ingredients: [{ ingredient_id: ingId, quantity_text: '100 g' }],
        p_steps: [{ title: 'B1', instruction: 'Chuyển sang riêng tư để kiểm tra ẩn ảnh và bài viết.' }],
      },
    });
    const adminReadPriv = await httpJson(`${REST}/recipes?id=eq.${rIdA}`, { headers: authHeaders(keys.anon, adminJwt) });
    const peerReadPrivImg = await fetch(`${rImgUrl}?cb=${Date.now()}`, { headers: { apikey: keys.anon, Authorization: `Bearer ${qaB.jwt}` } });
    record(
      'phase8_9_public_to_private_and_admin_hidden',
      privSave.status === 200 && adminReadPriv.data.length === 0 && !peerReadPrivImg.ok,
      { privSave: privSave.status, adminReadPrivLen: adminReadPriv.data?.length, peerReadPrivImg: peerReadPrivImg.status }
    );

    // 6. Delete Account with BOTH user-avatars & user-recipe-images + Stale JWT blocked on BOTH buckets
    qaDel = await createQaUser(keys, 'del_with_av');
    const delRecKey = `users/${qaDel.id}/${crypto.randomUUID()}.png`;
    const delAvKey = `users/${qaDel.id}/${crypto.randomUUID()}.png`;
    await httpJson(`${STORAGE}/object/user-recipe-images/${delRecKey}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaDel.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    await httpJson(`${STORAGE}/object/user-avatars/${delAvKey}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaDel.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaDel.jwt),
      body: { p_avatar_url: `${STORAGE}/object/authenticated/user-avatars/${delAvKey}` },
    });
    await httpJson(`${REST}/rpc/user_save_recipe`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaDel.jwt),
      body: {
        p_title: '[QA_DEL] Có Avatar Và Ảnh Món',
        p_image_url: `${STORAGE}/object/authenticated/user-recipe-images/${delRecKey}`,
        p_status: 'draft',
        p_visibility: 'private',
        p_category: 'com',
        p_ingredients: [{ ingredient_id: ingId, quantity_text: '50 g' }],
        p_steps: [{ title: 'B1', instruction: 'Kiểm thử xóa tài khoản dọn sạch cả avatar và ảnh món.' }],
      },
    });
    const staleJwtDel = qaDel.jwt;
    const delRes = await httpJson(FN_URL, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaDel.jwt),
      body: { reauth: { method: 'password', password: qaDel.password } },
    });
    const avLeftAfterDel = await httpJson(`${STORAGE}/object/list/user-avatars`, {
      method: 'POST',
      headers: authHeaders(keys.service),
      body: { prefix: `users/${qaDel.id}`, limit: 100 },
    });
    const recLeftAfterDel = await httpJson(`${STORAGE}/object/list/user-recipe-images`, {
      method: 'POST',
      headers: authHeaders(keys.service),
      body: { prefix: `users/${qaDel.id}`, limit: 100 },
    });
    // Stale JWT upload to user-avatars MUST fail!
    const staleAvUpload = await httpJson(`${STORAGE}/object/user-avatars/users/${qaDel.id}/${crypto.randomUUID()}.png`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${staleJwtDel}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    const staleRecUpload = await httpJson(`${STORAGE}/object/user-recipe-images/users/${qaDel.id}/${crypto.randomUUID()}.png`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${staleJwtDel}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    const authUserGone = await httpJson(`${AUTH}/admin/users/${qaDel.id}`, { headers: authHeaders(keys.service) });
    record(
      '013_delete_account_with_avatar_and_stale_jwt_blocked',
      delRes.status === 200 &&
        delRes.data?.deleted === true &&
        avLeftAfterDel.data?.length === 0 &&
        recLeftAfterDel.data?.length === 0 &&
        !staleAvUpload.ok &&
        !staleRecUpload.ok &&
        authUserGone.status === 404,
      {
        delRes: delRes.data,
        avLeft: avLeftAfterDel.data?.length,
        recLeft: recLeftAfterDel.data?.length,
        staleAvUpload: staleAvUpload.status,
        staleRecUpload: staleRecUpload.status,
        authUserGone: authUserGone.status,
      }
    );

    // 7. Interrupted deletion in auth_deleted with leftover user-avatars -> Server reconciliation cleans it & marks completed
    qaRec = await createQaUser(keys, 'rec_av');
    const recAvKey = `users/${qaRec.id}/${crypto.randomUUID()}.png`;
    await httpJson(`${STORAGE}/object/user-avatars/${recAvKey}`, {
      method: 'POST',
      headers: { apikey: keys.anon, Authorization: `Bearer ${qaRec.jwt}`, 'Content-Type': 'image/png' },
      body: PNG_1X1,
    });
    await httpJson(`${REST}/rpc/update_my_avatar`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaRec.jwt),
      body: { p_avatar_url: `${STORAGE}/object/authenticated/user-avatars/${recAvKey}` },
    });
    const lease = crypto.randomUUID();
    assert.equal(
      (
        await httpJson(`${REST}/rpc/service_begin_account_deletion`, {
          method: 'POST',
          headers: authHeaders(keys.service),
          body: { p_user_id: qaRec.id, p_lease_token: lease, p_reauth_verified: true, p_reauth_ttl_seconds: 600 },
        })
      ).status,
      200
    );
    assert.equal(
      (
        await httpJson(`${REST}/rpc/service_collect_and_detach_account_data`, {
          method: 'POST',
          headers: authHeaders(keys.service),
          body: { p_user_id: qaRec.id, p_lease_token: lease },
        })
      ).status,
      200
    );
    assert.equal((await httpJson(`${AUTH}/admin/users/${qaRec.id}`, { method: 'DELETE', headers: authHeaders(keys.service) })).status, 200);
    assert.equal(
      (
        await httpJson(`${REST}/rpc/service_set_deletion_job_status`, {
          method: 'POST',
          headers: authHeaders(keys.service),
          body: {
            p_user_id: qaRec.id,
            p_status: 'failed',
            p_error: 'QA simulated interruption with avatar',
            p_lease_token: lease,
            p_stage: 'auth_deleted',
          },
        })
      ).status,
      200
    );
    const reconcileRes = await httpJson(FN_URL, {
      method: 'POST',
      headers: authHeaders(keys.secret, keys.secret),
      body: { action: 'reconcile', limit: 25, min_age_seconds: 0 },
    });
    const recAvAfter = await httpJson(`${STORAGE}/object/list/user-avatars`, {
      method: 'POST',
      headers: authHeaders(keys.service),
      body: { prefix: `users/${qaRec.id}`, limit: 100 },
    });
    const recJobCheck = queryPgJson(
      db,
      `SELECT json_build_object('status', status, 'stage', stage, 'completed_total', (SELECT count(*) FROM private.account_deletion_jobs WHERE status='completed')) FROM private.account_deletion_jobs WHERE user_id = '${qaRec.id}'::uuid;`
    );
    record(
      '013_server_reconciliation_cleans_interrupted_avatar',
      reconcileRes.status === 200 &&
        reconcileRes.data?.reconciled === true &&
        reconcileRes.data?.reconciled_user_ids?.includes(qaRec.id) &&
        recAvAfter.data?.length === 0 &&
        recJobCheck?.status === 'completed' &&
        recJobCheck?.completed_total >= 18,
      {
        reconcileRes: reconcileRes.data,
        recAvAfter: recAvAfter.data?.length,
        recJobCheck,
      }
    );

    report.overall = 'LIVE_PHASE923_924_CLOUD_E2E_PASS';
    console.log('LIVE_PHASE923_924_CLOUD_E2E_PASS');
  } finally {
    await safeDeleteQaUser(keys, qaA?.id);
    await safeDeleteQaUser(keys, qaB?.id);
    await safeDeleteQaUser(keys, qaGoogle?.id);
    fs.writeFileSync(OUT_REPORT, JSON.stringify(report, null, 2), 'utf8');
  }
}

main().catch((e) => {
  console.error('LIVE_PHASE923_924_CLOUD_E2E_ERROR:', e);
  process.exit(1);
});


#!/usr/bin/env node
/**
 * Phase 9.2.4 Migration Applier (DO NOT RUN WITHOUT EXPLICIT USER APPROVAL).
 * - Requires --apply flag AND --confirm-approved-924 flag to prevent accidental runs.
 * - Uploads staged WebP images from scratch dir to public bucket `recipe-images/system/<recipe_id>.webp`.
 * - Verifies HTTP GET 200 + non-empty image/webp BEFORE updating public.recipes.
 * - Supports --rollback --confirm-rollback to restore old URLs/attribution from manifest.
 */

import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const MANIFEST_PATH = path.resolve(
  __dirname,
  '../../Yumie/docs/live-acceptance/phase9_2_4/wiki_images_migration_manifest.json'
);

const PROJECT_REF = 'piwsivlnxrmxltcdihch';
const SUPABASE_URL = `https://${PROJECT_REF}.supabase.co`;
const PG_PSQL = 'C:\\Program Files\\PostgreSQL\\18\\bin\\psql.exe';

function getServiceKey() {
  const raw = execFileSync(
    'npx.cmd',
    ['--yes', 'supabase', 'projects', 'api-keys', `--remote=${PROJECT_REF}`, '--reveal', '--output', 'json'],
    { encoding: 'utf8', env: { ...process.env, NPM_CONFIG_UPDATE_NOTIFIER: 'false' }, stdio: ['ignore', 'pipe', 'pipe'], shell: true }
  );
  const arr = JSON.parse(raw.slice(raw.indexOf('[')));
  const key = arr.find((k) => k.id === 'service_role' || k.name === 'service_role')?.api_key;
  if (!key) throw new Error('Failed to load Supabase service_role key via CLI');
  return key;
}

function getCliDbConn() {
  const dryOut = execFileSync(
    'npx.cmd',
    ['--yes', 'supabase', 'db', 'dump', `--remote=${PROJECT_REF}`, '--dry-run'],
    { encoding: 'utf8', env: { ...process.env, NPM_CONFIG_UPDATE_NOTIFIER: 'false' }, stdio: ['ignore', 'pipe', 'pipe'], shell: true }
  );
  const pick = (k) => {
    const m = dryOut.match(new RegExp(`export ${k}="([^"]+)"`));
    if (!m) throw new Error(`Missing ${k} from supabase db dump --dry-run`);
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

function sqlLiteral(val) {
  if (val === null || val === undefined) return 'NULL';
  return `'${String(val).replace(/'/g, "''")}'`;
}

function execSqlTransaction(sqlStatements) {
  const db = getCliDbConn();
  const tmpFile = path.join(os.tmpdir(), `yumie_924_${Date.now()}.sql`);
  fs.writeFileSync(tmpFile, `SET ROLE postgres;\nBEGIN;\n${sqlStatements.join('\n')}\nCOMMIT;\n`, 'utf8');
  try {
    execFileSync(
      PG_PSQL,
      ['-h', db.PGHOST, '-p', db.PGPORT, '-U', db.PGUSER, '-d', db.PGDATABASE, '-v', 'ON_ERROR_STOP=1', '-f', tmpFile],
      {
        encoding: 'utf8',
        env: { ...process.env, PGSSLMODE: 'require', PGPASSWORD: db.PGPASSWORD },
        stdio: ['ignore', 'pipe', 'pipe'],
      }
    );
  } finally {
    try { fs.unlinkSync(tmpFile); } catch {}
  }
}

async function applyMigration() {
  const manifest = JSON.parse(fs.readFileSync(MANIFEST_PATH, 'utf8'));
  const serviceKey = getServiceKey();
  let uploaded = 0;
  const sqlUpdates = [];

  for (const item of manifest.items) {
    const fileBuf = fs.readFileSync(item.staged_local_file);
    const upUrl = `${SUPABASE_URL}/storage/v1/object/recipe-images/${item.new_storage_object}`;
    const upRes = await fetch(upUrl, {
      method: 'POST',
      headers: {
        apikey: serviceKey,
        Authorization: `Bearer ${serviceKey}`,
        'Content-Type': 'image/webp',
        'x-upsert': 'true',
      },
      body: fileBuf,
    });
    if (!upRes.ok) {
      throw new Error(`Upload failed (${item.index} ${item.title}): HTTP ${upRes.status} ${await upRes.text()}`);
    }
    uploaded++;

    // Verify public CDN GET returns HTTP 200 and valid RIFF/WEBP payload before touching DB
    const verifyRes = await fetch(item.new_image_url, { method: 'GET' });
    const verifyBuf = Buffer.from(await verifyRes.arrayBuffer());
    const ctype = (verifyRes.headers.get('content-type') || '').toLowerCase();
    const isWebpHeader =
      verifyBuf.byteLength >= 100 &&
      verifyBuf.subarray(0, 4).toString('ascii') === 'RIFF' &&
      verifyBuf.subarray(8, 12).toString('ascii') === 'WEBP';
    if (!verifyRes.ok || !ctype.includes('image/') || !isWebpHeader) {
      throw new Error(`Verify failed for ${item.new_image_url}: HTTP ${verifyRes.status}, bytes=${verifyBuf.byteLength}, ctype=${ctype}`);
    }

    sqlUpdates.push(
      `UPDATE public.recipes SET image_url = ${sqlLiteral(item.new_image_url)}, image_source_url = ${sqlLiteral(item.image_source_url)}, image_license = ${sqlLiteral(item.image_license)}, image_author = ${sqlLiteral(item.image_author)} WHERE id = ${sqlLiteral(item.recipe_id)}::uuid AND source_type = 'wiki';`
    );
  }

  execSqlTransaction(sqlUpdates);
  console.log(JSON.stringify({ status: 'APPLIED', uploaded, updatedDb: sqlUpdates.length }));
}

async function rollbackMigration() {
  const manifest = JSON.parse(fs.readFileSync(MANIFEST_PATH, 'utf8'));
  const sqlUpdates = manifest.items.map(
    (item) =>
      `UPDATE public.recipes SET image_url = ${sqlLiteral(item.old_image_url)}, image_source_url = ${sqlLiteral(item.old_image_source_url)}, image_license = ${sqlLiteral(item.old_image_license)}, image_author = ${sqlLiteral(item.old_image_author)} WHERE id = ${sqlLiteral(item.recipe_id)}::uuid AND source_type = 'wiki';`
  );
  execSqlTransaction(sqlUpdates);
  console.log(JSON.stringify({ status: 'ROLLED_BACK', restored: sqlUpdates.length }));
}

const args = new Set(process.argv.slice(2));
if (args.has('--apply') && args.has('--confirm-approved-924')) {
  applyMigration().catch((e) => { console.error(e); process.exitCode = 1; });
} else if (args.has('--rollback') && args.has('--confirm-rollback')) {
  rollbackMigration().catch((e) => { console.error(e); process.exitCode = 1; });
} else {
  console.log('Dry guard active: pass --apply --confirm-approved-924 (after user approval) or --rollback --confirm-rollback.');
}

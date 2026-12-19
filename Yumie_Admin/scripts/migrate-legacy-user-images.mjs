/**
 * Yumie Phase 9 — Legacy User Recipe Image Migration Helper (Dry-Run / Execute / Rollback)
 *
 * Chỉ dùng KHI báo cáo SQL Editor read-only phát hiện > 0 ảnh công thức của user nằm trong
 * bucket công khai cũ `recipe-images/users/<user_id>/<uuid>.<ext>`.
 *
 * Mặc định CHẠY Ở CHẾ ĐỘ --dry-run (CHỈ ĐỌC, KHÔNG GHI GÌ).
 * Cần SUPABASE_URL và SUPABASE_SERVICE_ROLE_KEY trong biến môi trường (không hardcode).
 *
 * Usage:
 *   node scripts/migrate-legacy-user-images.mjs --dry-run
 *   node scripts/migrate-legacy-user-images.mjs --execute --confirm --manifest ./legacy-image-manifest.json
 *   node scripts/migrate-legacy-user-images.mjs --rollback --confirm --manifest ./legacy-image-manifest.json
 */

import fs from 'node:fs/promises';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

export const LEGACY_BUCKET = 'recipe-images';
export const PRIVATE_BUCKET = 'user-recipe-images';
const LEGACY_USER_PATH_RE = /^users\/[0-9a-f-]{36}\/[0-9a-f-]{36}\.(jpg|png|webp)$/i;

export function buildLegacyPublicImageUrl(supabaseUrl, objectPath) {
  const cleanBase = String(supabaseUrl || '').trim().replace(/\/+$/, '');
  return `${cleanBase}/storage/v1/object/public/${LEGACY_BUCKET}/${objectPath}`;
}

export function buildPrivateAuthenticatedImageUrl(supabaseUrl, objectPath) {
  const cleanBase = String(supabaseUrl || '').trim().replace(/\/+$/, '');
  return `${cleanBase}/storage/v1/object/authenticated/${PRIVATE_BUCKET}/${objectPath}`;
}

export function extractLegacyUserObjectPath(supabaseUrl, imageUrl) {
  const cleanBase = String(supabaseUrl || '').trim().replace(/\/+$/, '');
  const cleanUrl = String(imageUrl || '').trim();
  if (!cleanBase || !cleanUrl) {
    return null;
  }
  const prefix = `${cleanBase}/storage/v1/object/public/${LEGACY_BUCKET}/`;
  if (!cleanUrl.startsWith(prefix)) {
    return null;
  }
  const rel = cleanUrl.slice(prefix.length);
  return LEGACY_USER_PATH_RE.test(rel) ? rel : null;
}

export function buildMigrationPlan({ supabaseUrl, legacyObjects, recipes }) {
  const objectByPath = new Map();
  for (const obj of legacyObjects || []) {
    if (obj && typeof obj.name === 'string' && LEGACY_USER_PATH_RE.test(obj.name)) {
      objectByPath.set(obj.name, obj);
    }
  }

  const actions = [];
  const unresolvedRecipes = [];

  for (const r of recipes || []) {
    const legacyPath = extractLegacyUserObjectPath(supabaseUrl, r.image_url);
    if (!legacyPath) {
      continue;
    }
    const obj = objectByPath.get(legacyPath);
    const ownerId = r.owner_id || r.user_id || null;
    if (!obj) {
      unresolvedRecipes.push({
        recipeId: r.id,
        ownerId,
        imageUrl: r.image_url,
        reason: 'OBJECT_MISSING_IN_LEGACY_BUCKET'
      });
      continue;
    }
    if (ownerId && obj.owner && String(ownerId) !== String(obj.owner)) {
      unresolvedRecipes.push({
        recipeId: r.id,
        ownerId,
        objectOwner: obj.owner,
        imageUrl: r.image_url,
        reason: 'OWNER_MISMATCH'
      });
      continue;
    }
    actions.push({
      type: 'RECIPE_AND_OBJECT',
      recipeId: r.id,
      ownerId: ownerId || obj.owner || null,
      objectPath: legacyPath,
      mimeType: obj.mimeType || 'image/jpeg',
      sizeBytes: obj.sizeBytes || null,
      oldImageUrl: buildLegacyPublicImageUrl(supabaseUrl, legacyPath),
      newImageUrl: buildPrivateAuthenticatedImageUrl(supabaseUrl, legacyPath)
    });
    objectByPath.delete(legacyPath);
  }

  const orphanObjects = [];
  for (const [legacyPath, obj] of objectByPath.entries()) {
    orphanObjects.push({
      type: 'ORPHAN_OBJECT',
      objectPath: legacyPath,
      owner: obj.owner || null,
      sizeBytes: obj.sizeBytes || null
    });
  }

  return {
    legacyCount: (legacyObjects || []).filter((o) => LEGACY_USER_PATH_RE.test(o?.name || '')).length,
    recipeMoves: actions,
    orphanObjects,
    unresolvedRecipes
  };
}

export function createSupabaseAdminAdapter({ supabaseUrl, serviceRoleKey, fetchImpl = fetch }) {
  const cleanUrl = String(supabaseUrl || '').trim().replace(/\/+$/, '');
  const baseHeaders = {
    apikey: serviceRoleKey,
    Authorization: `Bearer ${serviceRoleKey}`
  };

  async function reqJson(urlPath, init = {}) {
    const res = await fetchImpl(`${cleanUrl}${urlPath}`, {
      ...init,
      headers: { ...baseHeaders, ...(init.headers || {}) }
    });
    const text = await res.text();
    let json = null;
    try {
      json = text ? JSON.parse(text) : null;
    } catch {
      json = null;
    }
    if (!res.ok) {
      throw new Error(`HTTP ${res.status} on ${urlPath}: ${json?.message || json?.error || text}`);
    }
    return json;
  }

  return {
    async listLegacyUserObjects() {
      const topFolders = await reqJson(`/storage/v1/object/list/${LEGACY_BUCKET}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ prefix: 'users', limit: 1000, offset: 0 })
      });
      const collected = [];
      for (const entry of Array.isArray(topFolders) ? topFolders : []) {
        if (!entry || !entry.name) {
          continue;
        }
        const subPrefix = `users/${entry.name}`;
        if (entry.id) {
          const full = subPrefix;
          if (LEGACY_USER_PATH_RE.test(full)) {
            collected.push({
              name: full,
              owner: entry.owner || null,
              sizeBytes: entry.metadata?.size || null,
              mimeType: entry.metadata?.mimetype || 'image/jpeg'
            });
          }
          continue;
        }
        const files = await reqJson(`/storage/v1/object/list/${LEGACY_BUCKET}`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ prefix: subPrefix, limit: 1000, offset: 0 })
        });
        for (const f of Array.isArray(files) ? files : []) {
          if (!f || !f.id || !f.name) {
            continue;
          }
          const fullPath = `${subPrefix}/${f.name}`;
          if (LEGACY_USER_PATH_RE.test(fullPath)) {
            collected.push({
              name: fullPath,
              owner: f.owner || entry.name,
              sizeBytes: f.metadata?.size || null,
              mimeType: f.metadata?.mimetype || 'image/jpeg'
            });
          }
        }
      }
      return collected;
    },

    async listLegacyReferencingRecipes() {
      return await reqJson(
        `/rest/v1/recipes?select=id,owner_id,source_type,status,image_url&image_url=ilike.*${encodeURIComponent('/recipe-images/users/')}*`,
        { headers: { Accept: 'application/json' } }
      );
    },

    async copyObject(fromBucket, toBucket, objectPath) {
      const encoded = objectPath.split('/').map(encodeURIComponent).join('/');
      const dl = await fetchImpl(`${cleanUrl}/storage/v1/object/authenticated/${fromBucket}/${encoded}`, {
        headers: baseHeaders
      });
      if (!dl.ok) {
        throw new Error(`Download failed from ${fromBucket}/${objectPath}: HTTP ${dl.status}`);
      }
      const contentType = dl.headers.get('content-type') || 'application/octet-stream';
      const bytes = await dl.arrayBuffer();
      const up = await fetchImpl(`${cleanUrl}/storage/v1/object/${toBucket}/${encoded}`, {
        method: 'POST',
        headers: {
          ...baseHeaders,
          'Content-Type': contentType,
          'x-upsert': 'true'
        },
        body: bytes
      });
      if (!up.ok) {
        throw new Error(`Upload failed to ${toBucket}/${objectPath}: HTTP ${up.status}`);
      }
      return { sizeBytes: bytes.byteLength, contentType };
    },

    async updateRecipeImageUrl(recipeId, newImageUrl) {
      await reqJson(`/rest/v1/recipes?id=eq.${encodeURIComponent(recipeId)}`, {
        method: 'PATCH',
        headers: {
          'Content-Type': 'application/json',
          Prefer: 'return=minimal'
        },
        body: JSON.stringify({ image_url: newImageUrl })
      });
    },

    async removeObjects(bucket, paths) {
      if (!paths || paths.length === 0) {
        return;
      }
      await reqJson(`/storage/v1/object/${bucket}`, {
        method: 'DELETE',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ prefixes: paths })
      });
    }
  };
}

export async function runMigrationWorkflow({
  mode = 'dry-run',
  confirm = false,
  supabaseUrl,
  adapter,
  manifestData = null
}) {
  if (mode === 'rollback') {
    if (!confirm) {
      throw new Error('Refusing --rollback without --confirm flag');
    }
    if (!manifestData || !Array.isArray(manifestData.completedMoves)) {
      throw new Error('Invalid rollback manifest');
    }
    const restored = [];
    for (const entry of manifestData.completedMoves) {
      await adapter.copyObject(PRIVATE_BUCKET, LEGACY_BUCKET, entry.objectPath);
      if (entry.recipeId && entry.oldImageUrl) {
        await adapter.updateRecipeImageUrl(entry.recipeId, entry.oldImageUrl);
      }
      restored.push(entry.objectPath);
    }
    if (restored.length > 0) {
      await adapter.removeObjects(PRIVATE_BUCKET, restored);
    }
    return { mode: 'rollback', restoredCount: restored.length, restoredPaths: restored };
  }

  const legacyObjects = await adapter.listLegacyUserObjects();
  const recipes = await adapter.listLegacyReferencingRecipes();
  const plan = buildMigrationPlan({ supabaseUrl, legacyObjects, recipes });

  if (mode !== 'execute') {
    return { mode: 'dry-run', plan };
  }
  if (!confirm) {
    throw new Error('Refusing --execute without --confirm flag');
  }
  if (plan.unresolvedRecipes.length > 0) {
    throw new Error(`Aborting execute: ${plan.unresolvedRecipes.length} unresolved recipe image references`);
  }

  const completedMoves = [];
  const legacyPathsToDelete = [];

  for (const step of plan.recipeMoves) {
    await adapter.copyObject(LEGACY_BUCKET, PRIVATE_BUCKET, step.objectPath);
    await adapter.updateRecipeImageUrl(step.recipeId, step.newImageUrl);
    completedMoves.push(step);
    legacyPathsToDelete.push(step.objectPath);
  }

  if (legacyPathsToDelete.length > 0) {
    await adapter.removeObjects(LEGACY_BUCKET, legacyPathsToDelete);
  }

  return {
    mode: 'execute',
    executedAt: new Date().toISOString(),
    supabaseUrl,
    plan,
    completedMoves
  };
}

async function main() {
  const args = process.argv.slice(2);
  const mode = args.includes('--rollback')
    ? 'rollback'
    : args.includes('--execute')
      ? 'execute'
      : 'dry-run';
  const confirm = args.includes('--confirm');
  const mIdx = args.indexOf('--manifest');
  const manifestPath = mIdx >= 0 && args[mIdx + 1]
    ? path.resolve(args[mIdx + 1])
    : path.resolve('legacy-image-migration-manifest.json');

  const supabaseUrl = process.env.SUPABASE_URL;
  const serviceRoleKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!supabaseUrl || !serviceRoleKey) {
    console.error('Missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY environment variables.');
    process.exit(2);
  }

  const adapter = createSupabaseAdminAdapter({ supabaseUrl, serviceRoleKey });
  let manifestData = null;
  if (mode === 'rollback') {
    const raw = await fs.readFile(manifestPath, 'utf8');
    manifestData = JSON.parse(raw);
  }

  const result = await runMigrationWorkflow({
    mode,
    confirm,
    supabaseUrl,
    adapter,
    manifestData
  });

  if (mode === 'execute') {
    await fs.writeFile(manifestPath, JSON.stringify(result, null, 2), 'utf8');
  }
  console.log(JSON.stringify(result, null, 2));
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  main().catch((err) => {
    console.error(err.message);
    process.exit(1);
  });
}

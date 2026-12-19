/**
 * Unit tests for Yumie_Admin/scripts/migrate-legacy-user-images.mjs
 * Verifies --dry-run (no mutations), --execute requires --confirm, full move + manifest, and --rollback.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  LEGACY_BUCKET,
  PRIVATE_BUCKET,
  buildLegacyPublicImageUrl,
  buildPrivateAuthenticatedImageUrl,
  buildMigrationPlan,
  runMigrationWorkflow
} from '../scripts/migrate-legacy-user-images.mjs';

const SUPABASE_URL = 'https://piwsivlnxrmxltcdihch.supabase.co';
const UID = '20000000-0000-4000-8000-000000000002';
const OBJ_1 = `users/${UID}/40000000-0000-4000-8000-000000000001.jpg`;

function createMemoryAdapter() {
  const storage = {
    [LEGACY_BUCKET]: new Map([[OBJ_1, { name: OBJ_1, owner: UID, sizeBytes: 1234, mimeType: 'image/jpeg' }]]),
    [PRIVATE_BUCKET]: new Map()
  };
  const recipes = [
    {
      id: '99990000-0000-4000-8000-000000000010',
      owner_id: UID,
      source_type: 'user',
      status: 'published',
      image_url: buildLegacyPublicImageUrl(SUPABASE_URL, OBJ_1)
    }
  ];

  const adapter = {
    async listLegacyUserObjects() {
      return Array.from(storage[LEGACY_BUCKET].values());
    },
    async listLegacyReferencingRecipes() {
      return recipes.filter((r) => String(r.image_url || '').includes('/recipe-images/users/'));
    },
    async copyObject(fromBucket, toBucket, objectPath) {
      const obj = storage[fromBucket].get(objectPath);
      assert.ok(obj, `Missing source object ${fromBucket}/${objectPath}`);
      storage[toBucket].set(objectPath, { ...obj });
      return obj;
    },
    async updateRecipeImageUrl(recipeId, newUrl) {
      const r = recipes.find((x) => x.id === recipeId);
      assert.ok(r);
      r.image_url = newUrl;
    },
    async removeObjects(bucket, paths) {
      for (const p of paths) {
        storage[bucket].delete(p);
      }
    }
  };

  return { adapter, storage, recipes };
}

test('buildMigrationPlan identifies valid user legacy moves cleanly', () => {
  const plan = buildMigrationPlan({
    supabaseUrl: SUPABASE_URL,
    legacyObjects: [{ name: OBJ_1, owner: UID, sizeBytes: 512 }],
    recipes: [{ id: 'r1', owner_id: UID, image_url: buildLegacyPublicImageUrl(SUPABASE_URL, OBJ_1) }]
  });
  assert.equal(plan.legacyCount, 1);
  assert.equal(plan.recipeMoves.length, 1);
  assert.equal(plan.unresolvedRecipes.length, 0);
  assert.equal(plan.recipeMoves[0].newImageUrl, buildPrivateAuthenticatedImageUrl(SUPABASE_URL, OBJ_1));
});

test('dry-run makes zero mutations; execute requires --confirm; execute + rollback round-trips cleanly', async () => {
  const { adapter, storage, recipes } = createMemoryAdapter();

  const dry = await runMigrationWorkflow({ mode: 'dry-run', confirm: false, supabaseUrl: SUPABASE_URL, adapter });
  assert.equal(dry.mode, 'dry-run');
  assert.equal(dry.plan.recipeMoves.length, 1);
  assert.equal(storage[LEGACY_BUCKET].has(OBJ_1), true);
  assert.equal(storage[PRIVATE_BUCKET].has(OBJ_1), false);

  await assert.rejects(
    runMigrationWorkflow({ mode: 'execute', confirm: false, supabaseUrl: SUPABASE_URL, adapter }),
    /--confirm/
  );

  const execRes = await runMigrationWorkflow({ mode: 'execute', confirm: true, supabaseUrl: SUPABASE_URL, adapter });
  assert.equal(execRes.completedMoves.length, 1);
  assert.equal(storage[LEGACY_BUCKET].has(OBJ_1), false);
  assert.equal(storage[PRIVATE_BUCKET].has(OBJ_1), true);
  assert.equal(recipes[0].image_url, buildPrivateAuthenticatedImageUrl(SUPABASE_URL, OBJ_1));

  const rbRes = await runMigrationWorkflow({
    mode: 'rollback',
    confirm: true,
    supabaseUrl: SUPABASE_URL,
    adapter,
    manifestData: execRes
  });
  assert.equal(rbRes.restoredCount, 1);
  assert.equal(storage[LEGACY_BUCKET].has(OBJ_1), true);
  assert.equal(storage[PRIVATE_BUCKET].has(OBJ_1), false);
  assert.equal(recipes[0].image_url, buildLegacyPublicImageUrl(SUPABASE_URL, OBJ_1));
});

// Real PostgreSQL/WASM engine + full supplied V2 schema; isolated in memory.
// Storage metadata tables are fixtures: this does NOT execute the Supabase Storage service.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { PGlite } = require('@electric-sql/pglite');
const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');
const admin = '10000000-0000-4000-8000-000000000001';
const owner = '20000000-0000-4000-8000-000000000002';
const imagePath = 'system/30000000-0000-4000-8000-000000000003.jpg';
const imageUrl = 'https://example.supabase.co/storage/v1/object/public/recipe-images/' + imagePath;

test('Phase 5 migrations on V2 fixture, real roles/RLS, no live database', async t => {
  const db = new PGlite();
  try {
    await db.exec(`
      create role anon; create role authenticated;
      create schema auth;
      create table auth.users(id uuid primary key, raw_user_meta_data jsonb default '{}'::jsonb);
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
      -- Deliberately over-broad pre-existing policy: restrictive guards must still win.
      create policy fixture_broad_access on storage.objects for all to anon, authenticated using (true) with check (true);
    `);
    await db.exec(read('tests/fixtures/yumie_schema_v2_admin.sql'));
    await db.exec(read('sql/001_admin_save_recipe_rpc.sql'));
    await db.exec(read('sql/002_admin_review_recipe.sql'));
    await db.exec(read('sql/003_recipe_images_storage.sql'));
    await db.query('insert into auth.users(id) values ($1), ($2)', [admin, owner]);
    await db.query('insert into private.admin_users(user_id) values ($1)', [admin]);
    const ingredient = (await db.query("insert into public.ingredients(name) values ('[YUMIE_P5_TEST] Ingredient') returning id")).rows[0].id;

    async function role(userId, roleName = 'authenticated') {
      await db.exec('reset role');
      await db.query("select set_config('request.jwt.claim.sub', $1, false)", [userId || '']);
      await db.exec('set role ' + roleName);
    }
    async function createPending(children = true, extra = {}) {
      await db.exec('reset role');
      const row = (await db.query(`insert into recipes(owner_id, title, source_type, status, image_url)
        values ($1, '[YUMIE_P5_TEST] Pending', 'user', 'pending', $2) returning id`, [owner, extra.image_url || null])).rows[0];
      if (children) {
        await db.query("insert into recipe_ingredients(recipe_id, ingredient_id, quantity_text, position) values ($1, $2, '100 g', 1)", [row.id, ingredient]);
        await db.query("insert into recipe_steps(recipe_id, step_number, instruction) values ($1, 1, 'Hướng dẫn nghiệm thu hợp lệ.')", [row.id]);
      }
      return row.id;
    }
    async function detail(id) {
      return (await db.query('select id, owner_id, source_type, status, updated_at::text as updated_at from recipes where id = $1', [id])).rows[0];
    }
    async function review(id, decision, timestamp) {
      return db.query('select public.admin_review_recipe($1, $2, $3::timestamptz) as id', [id, decision, timestamp]);
    }

    await t.test('Admin approves pending, preserving another user owner/source and children', async () => {
      const id = await createPending();
      await role(admin);
      const before = await detail(id);
      await review(id, 'published', before.updated_at);
      const after = await detail(id);
      assert.equal(after.status, 'published'); assert.equal(after.owner_id, owner); assert.equal(after.source_type, before.source_type);
      assert.equal((await db.query('select count(*)::int as n from recipe_steps where recipe_id=$1', [id])).rows[0].n, 1);
      await assert.rejects(review(id, 'rejected', before.updated_at), { code: '40001' });
    });
    await t.test('missing children cannot be approved; rejection remains allowed and keeps owner', async () => {
      const id = await createPending(false); await role(admin); const before = await detail(id);
      await assert.rejects(review(id, 'published', before.updated_at), { code: '22023' });
      assert.equal((await detail(id)).status, 'pending');
      await review(id, 'rejected', before.updated_at);
      const after = await detail(id); assert.equal(after.status, 'rejected'); assert.equal(after.owner_id, owner);
    });
    await t.test('stale timestamp is rejected; recipe content is never overwritten', async () => {
      const id = await createPending(); await role(admin); const before = await detail(id);
      await db.query("update recipes set title = '[YUMIE_P5_TEST] Concurrent change' where id = $1", [id]);
      await assert.rejects(review(id, 'published', before.updated_at), { code: '40001' });
      assert.equal((await detail(id)).status, 'pending');
    });
    await t.test('ordinary authenticated user denied RPC and cannot publish their own pending recipe directly', async () => {
      const id = await createPending(); await role(admin); const before = await detail(id);
      await role(owner);
      assert.equal((await db.query('select public.my_admin_status() as admin')).rows[0].admin, false);
      await assert.rejects(review(id, 'published', before.updated_at), { code: '42501' });
      assert.equal((await db.query("update recipes set status='published' where id=$1 returning id", [id])).rows.length, 0);
      assert.equal((await detail(id)).status, 'pending');
      // A normal user can only read their own profile under the actual supplied RLS.
      assert.equal((await db.query('select id from profiles')).rows.length, 1);
    });
    await t.test('anonymous has no moderation EXECUTE permission', async () => {
      await role(null, 'anon');
      await assert.rejects(review(admin, 'published', '2026-12-02T00:00:00Z'), { code: '42501' });
    });
    await t.test('Wiki attribution constraint still blocks approval and rolls status back', async () => {
      await db.exec('reset role');
      const id = (await db.query("insert into recipes(title, source_type, status) values ('[YUMIE_P5_TEST] Wiki', 'wiki', 'pending') returning id")).rows[0].id;
      await db.query("insert into recipe_ingredients(recipe_id, ingredient_id, quantity_text, position) values ($1,$2,'1 g',1)", [id, ingredient]);
      await db.query("insert into recipe_steps(recipe_id,step_number,instruction) values ($1,1,'Hướng dẫn Wiki kiểm thử.')", [id]);
      await role(admin); const before = await detail(id);
      await assert.rejects(review(id, 'published', before.updated_at), { code: '23514' });
      assert.equal((await detail(id)).status, 'pending');
      assert.equal((await detail(id)).owner_id, null);
    });
    await t.test('Admin can read all profiles and all pending recipes under V2 RLS', async () => {
      await role(admin);
      assert.equal((await db.query('select count(*)::int as n from profiles')).rows[0].n, 2);
      assert.ok((await db.query("select count(*)::int as n from recipes where status='pending'")).rows[0].n >= 1);
    });
    await t.test('Admin uploads/updates/deletes unused image metadata; allowed MIME/size configured', async () => {
      await role(admin);
      await db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', $1)", [imagePath]);
      assert.equal((await db.query('update storage.objects set name=name where name=$1 returning id', [imagePath])).rows.length, 1);
      assert.equal((await db.query('delete from storage.objects where name=$1 returning id', [imagePath])).rows.length, 1);
      await db.exec('reset role');
      const bucket = (await db.query("select * from storage.buckets where id='recipe-images'")).rows[0];
      assert.equal(bucket.public, true); assert.equal(Number(bucket.file_size_limit), 5242880);
      assert.deepEqual(bucket.allowed_mime_types, ['image/jpeg', 'image/png', 'image/webp']);
    });
    await t.test('ordinary and anonymous users cannot mutate system images despite broad permissive fixture policy', async () => {
      await role(admin);
      await db.query("insert into storage.objects(bucket_id,name) values ('recipe-images',$1)", [imagePath]);
      for (const currentRole of ['authenticated', 'anon']) {
        await role(currentRole === 'anon' ? null : owner, currentRole);
        await assert.rejects(db.query("insert into storage.objects(bucket_id,name) values ('recipe-images','system/40000000-0000-4000-8000-000000000004.png')"), { code: '42501' });
        assert.equal((await db.query('update storage.objects set name=name where name=$1 returning id', [imagePath])).rows.length, 0);
        assert.equal((await db.query('delete from storage.objects where name=$1 returning id', [imagePath])).rows.length, 0);
      }
    });
    await t.test('Admin cannot delete or overwrite image referenced by another owner, including query-string URL', async () => {
      const id = await createPending(true, { image_url: imageUrl + '?v=1' });
      await role(admin);
      assert.equal((await db.query('select private.recipe_image_unused($1) as unused', [imagePath])).rows[0].unused, false);
      assert.equal((await db.query('delete from storage.objects where name=$1 returning id', [imagePath])).rows.length, 0);
      assert.equal((await db.query('update storage.objects set name=name where name=$1 returning id', [imagePath])).rows.length, 0);
      await db.query('update recipes set image_url=null where id=$1', [id]);
      assert.equal((await db.query('delete from storage.objects where name=$1 returning id', [imagePath])).rows.length, 1);
    });
    await t.test('Storage guards do not change permissions for other buckets', async () => {
      await db.exec('reset role'); await db.exec("insert into storage.buckets(id, name, public) values ('fixture-other', 'fixture-other', false)");
      await role(owner);
      await db.exec("insert into storage.objects(bucket_id,name) values ('fixture-other','test.txt')");
      assert.equal((await db.query("delete from storage.objects where bucket_id='fixture-other' returning id")).rows.length, 1);
    });
    await t.test('all in-memory test records are cleaned', async () => {
      await db.exec('reset role');
      await db.exec('delete from public.recipes; delete from public.ingredients; delete from storage.objects; delete from auth.users;');
      assert.equal((await db.query('select count(*)::int as n from recipes')).rows[0].n, 0);
      assert.equal((await db.query('select count(*)::int as n from profiles')).rows[0].n, 0);
    });
  } finally { await db.close(); }
});

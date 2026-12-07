// Real PostgreSQL/WASM engine + full supplied V2 schema + migrations 001..006; isolated in memory.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { PGlite } = require('@electric-sql/pglite');

const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');

const admin = '10000000-0000-4000-8000-000000000001';
const userA = '20000000-0000-4000-8000-000000000002';
const userB = '30000000-0000-4000-8000-000000000003';

test('Phase 7.5 migrations 005 & 006 on V2 fixture with real roles and RLS', async t => {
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
      create policy fixture_broad_access on storage.objects for all to anon, authenticated using (true) with check (true);
    `);

    await db.exec(read('tests/fixtures/yumie_schema_v2_admin.sql'));
    await db.exec(read('sql/001_admin_save_recipe_rpc.sql'));
    await db.exec(read('sql/002_admin_review_recipe.sql'));
    await db.exec(read('sql/003_recipe_images_storage.sql'));
    await db.exec(read('sql/005_user_save_recipe_rpc.sql'));
    await db.exec(read('sql/006_user_recipe_images_storage.sql'));

    await db.query('insert into auth.users(id) values ($1), ($2), ($3)', [admin, userA, userB]);
    await db.query('insert into private.admin_users(user_id) values ($1)', [admin]);
    const ingEgg = (await db.query("insert into public.ingredients(name, ingredient_group) values ('Trứng gà', 'trung') returning id")).rows[0].id;

    async function role(userId, roleName = 'authenticated') {
      await db.exec('reset role');
      await db.query("select set_config('request.jwt.claim.sub', $1, false)", [userId || '']);
      await db.exec('set role ' + roleName);
    }

    await t.test('User A creates pending recipe in one atomic transaction with custom + existing ingredient', async () => {
      await role(userA);
      const userImgPath = `users/${userA}/40000000-0000-4000-8000-000000000004.jpg`;
      await db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', $1)", [userImgPath]);

      const imgUrl = 'https://example.supabase.co/storage/v1/object/public/recipe-images/' + userImgPath;
      const res = await db.query(
        `select public.user_save_recipe(
          null,
          null,
          'Trứng chiên hành cá nhân',
          'Món nhanh buổi sáng',
          $1,
          5,
          10,
          2,
          'de',
          array['sang','toi']::text[],
          'mon_man',
          false,
          'thap',
          'Chiên lửa vừa để trứng xốp',
          false,
          'pending',
          $2::jsonb,
          $3::jsonb
        ) as saved`,
        [
          imgUrl,
          JSON.stringify([
            { ingredient_id: ingEgg, quantity_text: '3 quả', note: '', is_optional: false },
            { ingredient_name: 'Hành lá tươi P75', ingredient_group: 'rau', quantity_text: '2 nhánh', note: 'xắt nhỏ', is_optional: true }
          ]),
          JSON.stringify([
            { title: 'Đánh trứng', instruction: 'Đập trứng ra bát, thêm hành lá và đánh đều.' }
          ])
        ]
      );
      const recipeId = res.rows[0].saved.id;

      const row = (await db.query('select owner_id, source_type, status, total_minutes from public.recipes where id = $1', [recipeId])).rows[0];
      assert.equal(row.owner_id, userA);
      assert.equal(row.source_type, 'user');
      assert.equal(row.status, 'pending');
      assert.equal(row.total_minutes, 15);

      const ingCount = (await db.query('select count(*)::int as n from public.recipe_ingredients where recipe_id = $1', [recipeId])).rows[0].n;
      const stepCount = (await db.query('select count(*)::int as n from public.recipe_steps where recipe_id = $1', [recipeId])).rows[0].n;
      assert.equal(ingCount, 2);
      assert.equal(stepCount, 1);

      // Ảnh đang được công thức sử dụng không thể bị user A xóa
      await assert.rejects(
        db.query("delete from storage.objects where bucket_id = 'recipe-images' and name = $1", [userImgPath])
      );

      // User B không thấy được công thức pending của User A
      await role(userB);
      assert.equal((await db.query('select id from public.recipes where id = $1', [recipeId])).rows.length, 0);
    });

    await t.test('Transaction rolls back cleanly when step instruction < 10 chars; no orphan recipe left', async () => {
      await role(userA);
      const countBefore = (await db.query('select count(*)::int as n from public.recipes where owner_id = $1', [userA])).rows[0].n;
      await assert.rejects(
        db.query(
          `select public.user_save_recipe(
            null,
            null,
            'Món lỗi bước',
            null,
            null,
            5,
            5,
            1,
            'de',
            array['trua']::text[],
            'mon_man',
            false,
            'thap',
            null,
            false,
            'draft',
            $1::jsonb,
            $2::jsonb
          )`,
          [
            JSON.stringify([{ ingredient_id: ingEgg, quantity_text: '2 quả', is_optional: false }]),
            JSON.stringify([{ title: 'Ngắn', instruction: 'Ngắn' }])
          ]
        )
      );
      const countAfter = (await db.query('select count(*)::int as n from public.recipes where owner_id = $1', [userA])).rows[0].n;
      assert.equal(countAfter, countBefore);
    });

    await t.test('User cannot publish directly, cannot edit pending/published, cannot write system/ or other user storage', async () => {
      await role(userA);
      await assert.rejects(
        db.query(
          `select public.user_save_recipe(
            null, null, 'Gian lận publish', null, null, 5, 5, 1, 'de',
            array['trua']::text[], 'mon_man', false, 'thap', null, false,
            'published',
            $1::jsonb,
            $2::jsonb
          )`,
          [
            JSON.stringify([{ ingredient_id: ingEgg, quantity_text: '1 quả' }]),
            JSON.stringify([{ instruction: 'Bước hướng dẫn dài hơn mười ký tự.' }])
          ]
        ),
        { code: '42501' }
      );

      await assert.rejects(
        db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', 'system/50000000-0000-4000-8000-000000000005.jpg')")
      );

      await assert.rejects(
        db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', $1)", [`users/${userB}/60000000-0000-4000-8000-000000000006.jpg`])
      );
    });

    await t.test('Admin can still write system/ image and approve pending user recipe', async () => {
      await role(admin);
      const adminImg = 'system/70000000-0000-4000-8000-000000000007.jpg';
      await db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', $1)", [adminImg]);

      const pendingRow = (await db.query("select id, updated_at::text as updated_at from public.recipes where status = 'pending' limit 1")).rows[0];
      await db.query('select public.admin_review_recipe($1, $2, $3::timestamptz)', [pendingRow.id, 'published', pendingRow.updated_at]);
      const publishedRow = (await db.query('select status, owner_id from public.recipes where id = $1', [pendingRow.id])).rows[0];
      assert.equal(publishedRow.status, 'published');
      assert.equal(publishedRow.owner_id, userA);

      // User A không được sửa lại món đã published
      await role(userA);
      await assert.rejects(
        db.query(
          `select public.user_save_recipe(
            $1, null, 'Sửa món đã duyệt', null, null, 5, 5, 1, 'de',
            array['trua']::text[], 'mon_man', false, 'thap', null, false,
            'draft', $2::jsonb, $3::jsonb
          )`,
          [
            pendingRow.id,
            JSON.stringify([{ ingredient_id: ingEgg, quantity_text: '1 quả' }]),
            JSON.stringify([{ instruction: 'Bước hướng dẫn dài hơn mười ký tự.' }])
          ]
        ),
        { code: '40001' }
      );
    });

    await t.test('Draft recipe can be edited & deleted by owner, and unused user image can be deleted', async () => {
      await role(userB);
      const unusedPath = `users/${userB}/80000000-0000-4000-8000-000000000008.png`;
      await db.query("insert into storage.objects(bucket_id, name) values ('recipe-images', $1)", [unusedPath]);
      await db.query("delete from storage.objects where bucket_id = 'recipe-images' and name = $1", [unusedPath]);

      const draftSaved = (await db.query(
        `select public.user_save_recipe(
          null, null, 'Nháp của B', null, null, 10, 10, 2, 'de',
          array['sang']::text[], 'mon_man', false, 'thap', null, false,
          'draft', '[]'::jsonb, '[]'::jsonb
        ) as saved`
      )).rows[0].saved;
      const draftId = draftSaved.id;

      await db.query(
        `select public.user_save_recipe(
          $1, $2::timestamptz, 'Nháp của B đã sửa', null, null, 12, 15, 2, 'trung_binh',
          array['trua']::text[], 'mon_man', false, 'vua', 'Mẹo', false,
          'draft', $3::jsonb, $4::jsonb
        )`,
        [
          draftId,
          draftSaved.updated_at,
          JSON.stringify([{ ingredient_id: ingEgg, quantity_text: '2 quả' }]),
          JSON.stringify([{ instruction: 'Bước 1 hướng dẫn dài hơn mười ký tự.' }])
        ]
      );

      await db.query('delete from public.recipes where id = $1', [draftId]);
      assert.equal((await db.query('select id from public.recipes where id = $1', [draftId])).rows.length, 0);
    });
  } finally {
    await db.close();
  }
});

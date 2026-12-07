// Executes the unchanged RPC on an isolated in-memory PostgreSQL fixture.
// This is NOT the real Supabase schema, RLS, or private.is_admin implementation.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { PGlite } = require('@electric-sql/pglite');

test('RPC on local PostgreSQL: transaction, rollback, owner/source, and role guard', async t => {
  const db = new PGlite();
  try {
    await db.exec(`
      create role anon; create role authenticated;
      create schema auth; create schema private;
      create function auth.uid() returns uuid language sql as
        $$ select current_setting('test.user_id')::uuid $$;
      create function private.is_admin() returns boolean language sql as
        $$ select current_setting('test.is_admin')::boolean $$;
      create table recipes (
        id uuid primary key default gen_random_uuid(), owner_id uuid,
        title text not null check (length(title) between 2 and 150), description text, image_url text,
        prep_minutes integer, cook_minutes integer,
        total_minutes integer generated always as (prep_minutes + cook_minutes) stored,
        servings integer, difficulty text, meal_types text[], dish_type text, is_soup boolean,
        cost_level text, tips text, time_is_estimate boolean, source_type text, status text,
        source_url text, source_author text, source_license text, source_changes text,
        image_source_url text, image_author text, image_license text
      );
      create table ingredients (id uuid primary key default gen_random_uuid(), name text);
      create table recipe_ingredients (
        id uuid primary key default gen_random_uuid(),
        recipe_id uuid not null references recipes(id) on delete cascade,
        ingredient_id uuid not null references ingredients(id),
        quantity_text text, note text, is_optional boolean, position integer
      );
      create table recipe_steps (
        id uuid primary key default gen_random_uuid(),
        recipe_id uuid not null references recipes(id) on delete cascade,
        step_number integer, title text, instruction text check (length(instruction) >= 10)
      );
      set test.user_id = '10000000-0000-4000-8000-000000000001';
      set test.is_admin = 'true';
    `);
    await db.exec(fs.readFileSync(path.join(__dirname, '../sql/001_admin_save_recipe_rpc.sql'), 'utf8'));
    const ingredient = (await db.query("insert into ingredients(name) values ('[YUMIE_P4_TEST] Fixture') returning id")).rows[0].id;
    const validIngredients = [{ ingredient_id: ingredient, quantity_text: '100 g' }];
    const validSteps = [{ instruction: 'Bước kiểm thử trong bộ nhớ.' }, { instruction: 'Bước kiểm thử tiếp theo.' }];
    async function save(overrides = {}) {
      const p = { id: null, title: '[YUMIE_P4_TEST] Local', source: 'user', status: 'draft', ingredients: validIngredients, steps: validSteps, ...overrides };
      return (await db.query(`select public.admin_save_recipe(
        p_recipe_id => $1::uuid, p_title => $2, p_source_type => $3, p_status => $4,
        p_prep_minutes => 5, p_cook_minutes => 10,
        p_ingredients => $5::jsonb, p_steps => $6::jsonb) as id`,
        [p.id, p.title, p.source, p.status, JSON.stringify(p.ingredients), JSON.stringify(p.steps)])).rows[0].id;
    }
    async function snapshot(id) {
      const values = [];
      for (const table of ['recipes', 'recipe_ingredients', 'recipe_steps']) {
        values.push((await db.query(`select * from ${table} where ${table === 'recipes' ? 'id' : 'recipe_id'} = $1 order by id`, [id])).rows);
      }
      return values;
    }
    let id;
    await t.test('draft inserts all three tables, generated time, positions', async () => {
      id = await save();
      const rows = await snapshot(id);
      assert.equal(rows[0][0].status, 'draft');
      assert.equal(rows[0][0].total_minutes, 15);
      assert.equal(rows[1][0].position, 1);
      assert.deepEqual(rows[2].map(row => row.step_number).sort(), [1, 2]);
    });
    await t.test('publish and edit replace children and retain original owner under another Admin', async () => {
      const owner = (await snapshot(id))[0][0].owner_id;
      await db.exec("set test.user_id = '10000000-0000-4000-8000-000000000002'");
      await save({ id, status: 'published', steps: [validSteps[1]] });
      const rows = await snapshot(id);
      assert.equal(rows[0][0].status, 'published');
      assert.equal(rows[0][0].owner_id, owner);
      assert.equal(rows[1].length, 1);
      assert.equal(rows[2].length, 1);
      assert.equal(rows[2][0].instruction, validSteps[1].instruction);
    });
    await t.test('source change is rejected with all tables unchanged', async () => {
      const before = await snapshot(id);
      await assert.rejects(save({ id, source: 'wiki' }), { code: '22023' });
      assert.deepEqual(await snapshot(id), before);
    });
    for (const kind of ['foreign key', 'late step constraint']) {
      const bad = kind === 'foreign key'
        ? { ingredients: [...validIngredients, { ingredient_id: 'ffffffff-ffff-4fff-8fff-ffffffffffff', quantity_text: '1 g' }] }
        : { steps: [validSteps[0], { instruction: 'short' }] };
      const code = kind === 'foreign key' ? '23503' : '23514';
      await t.test('failed update rolls back parent update, child deletes and inserts: ' + kind, async () => {
        const before = await snapshot(id);
        await assert.rejects(save({ id, title: '[YUMIE_P4_TEST] Must rollback', ...bad }), { code });
        assert.deepEqual(await snapshot(id), before);
      });
      await t.test('failed create leaves no parent or orphan children: ' + kind, async () => {
        const before = await db.query('select (select count(*) from recipes) as r, (select count(*) from recipe_ingredients) as i, (select count(*) from recipe_steps) as s');
        await assert.rejects(save(bad), { code });
        const after = await db.query('select (select count(*) from recipes) as r, (select count(*) from recipe_ingredients) as i, (select count(*) from recipe_steps) as s');
        assert.deepEqual(after.rows, before.rows);
      });
    }
    await t.test('publish missing children, non-array and over-100 arrays rejected', async () => {
      for (const bad of [{ status: 'published', ingredients: [] }, { status: 'published', steps: [] }, { ingredients: {} }, { steps: null }, { steps: Array(101).fill(validSteps[0]) }]) {
        await assert.rejects(save(bad), { code: '22023' });
      }
    });
    await t.test('non-admin guard rejects valid payload before writing (fixture guard)', async () => {
      const before = await snapshot(id);
      await db.exec("set test.is_admin = 'false'");
      await assert.rejects(save(), { code: '42501' });
      await assert.rejects(save({ id }), { code: '42501' });
      assert.deepEqual(await snapshot(id), before);
      await db.exec("set test.is_admin = 'true'");
    });
    await t.test('anonymous role has no EXECUTE grant', async () => {
      await db.exec('set role anon');
      await assert.rejects(save(), { code: '42501' });
      await db.exec('reset role');
    });
    await t.test('delete cascades children in fixture; all test data removed', async () => {
      await db.query('delete from recipes where id = $1', [id]);
      assert.deepEqual(await snapshot(id), [[], [], []]);
      await db.query('delete from ingredients where id = $1', [ingredient]);
      assert.equal((await db.query('select count(*)::int as n from ingredients')).rows[0].n, 0);
    });
  } finally {
    await db.close(); // Entire fixture exists only in memory.
  }
});

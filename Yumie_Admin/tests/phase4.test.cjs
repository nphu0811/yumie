// Offline tests: real application code, simulated Supabase responses and DOM.
// Run with NODE_PATH pointing to a directory containing jsdom.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const root = path.resolve(__dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const recipeId = '10000000-0000-4000-8000-000000000001';
const ingredientId = '20000000-0000-4000-8000-000000000001';
const payload = {
  id: recipeId, title: '[YUMIE_P4_TEST] Offline', description: 'Description',
  image_url: 'https://example.invalid/food.jpg', prep_minutes: 5, cook_minutes: 10,
  servings: 2, difficulty: 'de', meal_types: ['trua'], dish_type: 'mon_man',
  is_soup: false, cost_level: 'thap', tips: 'Tips', time_is_estimate: true,
  source_type: 'wiki', status: 'draft', source_url: 'https://example.invalid/source',
  source_author: 'Author', source_license: 'CC BY-SA 4.0', source_changes: 'Changes',
  image_source_url: 'https://example.invalid/image', image_author: 'Image author',
  image_license: 'CC BY-SA 4.0',
  ingredients: [{ ingredient_id: ingredientId, quantity_text: '100 g', note: 'Note', is_optional: true }],
  steps: [{ title: 'Step', instruction: 'Hướng dẫn kiểm thử ngoại tuyến.' }],
  category: 'com'
};

function dao(file, responses) {
  const calls = [];
  const client = {
    rpc(name, params) {
      calls.push(['rpc', name, params]);
      const response = responses.shift();
      if (response instanceof Error) return Promise.reject(response);
      return Promise.resolve(response);
    },
    from(table) {
      const call = ['from', table];
      calls.push(call);
      const query = {};
      for (const method of ['select', 'insert', 'update', 'delete', 'eq', 'in', 'ilike', 'order', 'range', 'single', 'maybeSingle']) {
        query[method] = (...args) => { call.push([method, ...args]); return query; };
      }
      query.then = (resolve, reject) => Promise.resolve(responses.shift()).then(resolve, reject);
      return query;
    }
  };
  const window = { YumieSupabase: { getClient: () => client } };
  vm.runInNewContext(read(file), { window });
  return { api: window.YumieRecipeDao || window.YumieIngredientDao, calls };
}

test('SQL 010 and DAO match all 26 Wiki params incl p_category; blocks user recipe edits; no owner_id/total_minutes', async () => {
  const sql = read('sql/010_public_private_community_recipes.sql');
  const signature = sql.match(/create or replace function public\.admin_save_recipe\(([\s\S]*?)\)\s*returns uuid/i)[1];
  const names = [...signature.matchAll(/\b(p_\w+)\s+(?:uuid|text|integer|boolean|jsonb)/g)].map(m => m[1]);
  const { api, calls } = dao('js/recipe-dao.js', [{ data: recipeId, error: null }]);
  await api.saveRecipeTransaction({ ...payload, owner_id: 'must-not-send', total_minutes: 999 });
  assert.equal(names.length, 26);
  assert.deepEqual(Object.keys(calls[0][2]), names);
  for (const name of names) {
    const field = name === 'p_recipe_id' ? 'id' : name.slice(2);
    assert.equal(calls[0][2][name], payload[field]);
  }
  assert.equal(calls.length, 1);
  assert.equal(calls[0][1], 'admin_save_recipe');

  const blocked = await api.saveRecipeTransaction({ ...payload, source_type: 'user' });
  assert.equal(blocked.data, null);
  assert.equal(blocked.error.type, 'forbidden');
  assert.equal(calls.length, 1);
});

test('DAO falls back to 25-param pre-migration RPC only on PGRST202', async () => {
  const { api, calls } = dao('js/recipe-dao.js', [
    { data: null, error: { code: 'PGRST202', message: 'Could not find function with p_category' } },
    { data: recipeId, error: null }
  ]);
  const res = await api.saveRecipeTransaction(payload);
  assert.equal(res.data.recipeId, recipeId);
  assert.equal(calls.length, 2);
  assert.equal('p_category' in calls[0][2], true);
  assert.equal('p_category' in calls[1][2], false);
});

for (const status of ['draft', 'published']) {
  test('DAO saves ' + status + ' with one RPC including children', async () => {
    const { api, calls } = dao('js/recipe-dao.js', [{ data: recipeId, error: null }]);
    const result = await api.saveRecipeTransaction({ ...payload, id: null, status });
    assert.equal(result.data.recipeId, recipeId);
    assert.equal(calls[0][2].p_recipe_id, null);
    assert.equal(calls[0][2].p_status, status);
    assert.equal(calls[0][2].p_ingredients.length, 1);
    assert.equal(calls[0][2].p_steps.length, 1);
    assert.equal(calls.length, 1);
  });
}

for (const [code, type] of [['42501', 'forbidden'], ['22023', 'validation'], ['P0002', 'not_found'], ['23503', 'foreign_key'], ['23505', 'duplicate'], ['23514', 'validation'], ['PT409', 'conflict'], ['PGRST202', 'missing_rpc'], ['PGRST301', 'unauthenticated']]) {
  test('DAO surfaces RPC failure ' + code + ' without reporting success', async () => {
    const responses = code === 'PGRST202'
      ? [{ data: null, error: { code, message: 'Test error' } }, { data: null, error: { code, message: 'Test error' } }]
      : [{ data: null, error: { code, message: 'Test error' } }];
    const { api, calls } = dao('js/recipe-dao.js', responses);
    const result = await api.saveRecipeTransaction(payload);
    assert.equal(result.data, null);
    assert.equal(result.error.type, type);
    assert.equal(calls.length, code === 'PGRST202' ? 2 : 1);
  });
}

test('recipe deletion checks returned ID and does not delete children in separate requests', async () => {
  const { api, calls } = dao('js/recipe-dao.js', [{ data: [{ id: recipeId }], error: null }]);
  assert.equal((await api.deleteRecipe(recipeId)).data.deletedId, recipeId);
  assert.equal(calls.length, 1);
  assert.equal(calls[0][1], 'recipes');
});

test('zero-row recipe deletion is not success', async () => {
  const { api } = dao('js/recipe-dao.js', [{ data: [], error: null }]);
  assert.equal((await api.deleteRecipe(recipeId)).error.type, 'forbidden');
});

test('ingredient CRUD, duplicate exclusion, and usage protection', async () => {
  const item = { id: ingredientId, name: '[YUMIE_P4_TEST] Rau', ingredient_group: 'rau' };
  const { api, calls } = dao('js/ingredient-dao.js', [
    { data: [], error: null }, { data: item, error: null },
    { data: [item], error: null },
    { data: [item], error: null }, { data: { ...item, name: item.name + ' sửa' }, error: null },
    { count: 1, error: null },
    { count: 0, error: null }, { data: [{ id: ingredientId }], error: null }
  ]);
  assert.equal((await api.createIngredient(item)).data.id, ingredientId);
  assert.equal((await api.getIngredients({ search: 'P4_%', group: 'rau' })).data.length, 1);
  assert.equal((await api.updateIngredient(ingredientId, item)).data.name, item.name + ' sửa');
  const before = calls.length;
  assert.equal((await api.deleteIngredient(ingredientId)).error.type, 'in_use');
  assert.equal(calls.length, before + 1); // No delete request while in use.
  assert.equal((await api.deleteIngredient(ingredientId)).data.deletedId, ingredientId);
  assert.ok(JSON.stringify(calls).includes('P4\\\\_\\\\%'));
});

test('ingredient duplicate name prevents insert', async () => {
  const { api, calls } = dao('js/ingredient-dao.js', [{ data: [{ id: ingredientId, name: 'Muối' }], error: null }]);
  assert.equal((await api.createIngredient({ name: ' MUỐI ', ingredient_group: 'khac' })).error.type, 'duplicate');
  assert.equal(calls.length, 1);
});

test('ingredient FK race is reported as in_use', async () => {
  const { api } = dao('js/ingredient-dao.js', [{ count: 0, error: null }, { error: { code: '23503' } }]);
  assert.equal((await api.deleteIngredient(ingredientId)).error.type, 'in_use');
});

async function editor(existing, options = {}) {
  const dom = new JSDOM(read('pages/recipe-form.html'), {
    url: 'http://localhost/pages/recipe-form.html' + (existing ? '?id=' + recipeId : ''), runScripts: 'outside-only'
  });
  const w = dom.window;
  const saves = [];
  w.HTMLElement.prototype.scrollIntoView = function () {};
  w.YumieAuthGuard = { waitForAdminReady: () => Promise.resolve() };
  w.YumieIngredientDao = { getIngredients: async () => ({ data: [{ id: ingredientId, name: 'Test', ingredient_group: 'rau' }] }) };
  w.YumieRecipeDao = {
    getStatusMeta: status => ({ label: status, code: status, badgeClass: '' }),
    getRecipeById: async () => options.loadError ? { error: { type: 'not_found', message: 'Không tìm thấy' } } : ({ data: {
      ...payload, owner_id: 'original-owner', recipe_ingredients: payload.ingredients, recipe_steps: payload.steps
    } }),
    saveRecipeTransaction: async body => {
      saves.push(body);
      return options.saveError ? { error: { type: 'validation', message: 'RPC rejected' } } : { data: { recipeId } };
    }
  };
  w.eval(read('js/recipe-form.js'));
  await new Promise(resolve => w.document.addEventListener('DOMContentLoaded', resolve, { once: true }));
  await new Promise(setImmediate);
  return { dom, w, saves, el: id => w.document.getElementById(id) };
}

test('existing Wiki editor locks source; opening user recipe is blocked cleanly', async () => {
  const e = await editor(true);
  assert.equal(e.el('rf-source-type').disabled, true);
  assert.equal(e.el('rf-category').value, 'com');
  e.el('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.saves.length, 1);
  assert.equal(e.saves[0].source_type, 'wiki');
  assert.equal(e.saves[0].category, 'com');
  assert.equal(e.saves[0].id, recipeId);
  assert.equal('owner_id' in e.saves[0], false);
  e.dom.window.close();
});

test('editor blocks editing user community recipe', async () => {
  const dom = new JSDOM(read('pages/recipe-form.html'), {
    url: 'http://localhost/pages/recipe-form.html?id=' + recipeId, runScripts: 'outside-only'
  });
  const w = dom.window;
  w.HTMLElement.prototype.scrollIntoView = function () {};
  w.YumieAuthGuard = { waitForAdminReady: () => Promise.resolve() };
  w.YumieIngredientDao = { getIngredients: async () => ({ data: [{ id: ingredientId, name: 'Test', ingredient_group: 'rau' }] }) };
  w.YumieRecipeDao = {
    getStatusMeta: status => ({ label: status, code: status, badgeClass: '' }),
    getRecipeById: async () => ({ data: { ...payload, source_type: 'user', visibility: 'public', recipe_ingredients: [], recipe_steps: [] } })
  };
  w.eval(read('js/recipe-form.js'));
  await new Promise(resolve => w.document.addEventListener('DOMContentLoaded', resolve, { once: true }));
  await new Promise(setImmediate);
  assert.equal(w.document.getElementById('rf-validation-alert').hidden, false);
  assert.match(w.document.getElementById('rf-validation-text').textContent, /cộng đồng/i);
  assert.equal(w.document.getElementById('rf-top-publish-btn').disabled, true);
  dom.window.close();
});

test('first draft save locks source, next save edits same ID, reset unlocks', async () => {
  const e = await editor(false);
  assert.equal(e.el('rf-source-type').disabled, false);
  e.el('rf-title').value = '[YUMIE_P4_TEST] Draft';
  e.el('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.saves.length, 1);
  assert.equal(e.saves[0].id, null);
  assert.equal(e.el('rf-source-type').disabled, true);
  e.el('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.saves[1].id, recipeId);
  e.el('rf-reset-btn').click();
  assert.equal(e.el('rf-source-type').disabled, false);
  e.dom.window.close();
});

test('publish requires children; invalid step is blocked before RPC', async () => {
  const e = await editor(false);
  e.el('rf-title').value = '[YUMIE_P4_TEST] Published';
  e.el('rf-publish-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.saves.length, 0);
  assert.equal(e.el('rf-validation-alert').hidden, false);
  e.dom.window.close();
  const edit = await editor(true);
  edit.w.document.querySelector('[data-step-field="instruction"]').value = 'short';
  edit.el('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(edit.saves.length, 0);
  edit.dom.window.close();
});

test('publish submits children and their current step order', async () => {
  const e = await editor(true);
  e.el('rf-add-step-btn').click();
  const rows = e.w.document.querySelectorAll('.step-row');
  rows[1].querySelector('[data-step-field="instruction"]').value = 'Bước thứ hai để kiểm thử.';
  rows[1].querySelector('[data-step-move="up"]').click();
  e.el('rf-publish-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.saves[0].status, 'published');
  assert.equal(e.saves[0].steps[0].instruction, 'Bước thứ hai để kiểm thử.');
  assert.equal(e.saves[0].ingredients[0].quantity_text, '100 g');
  e.dom.window.close();
});

test('RPC failure keeps form editable, ID unchanged, and reports error', async () => {
  const e = await editor(false, { saveError: true });
  e.el('rf-title').value = '[YUMIE_P4_TEST] Failure';
  e.el('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(e.el('rf-source-type').disabled, false);
  assert.equal(e.el('rf-save-draft-btn').disabled, false);
  assert.equal(e.el('rf-validation-text').textContent, 'RPC rejected');
  assert.equal(e.w.location.search, '');
  e.dom.window.close();
});

test('failed existing recipe load cannot silently turn into create', async () => {
  const e = await editor(true, { loadError: true });
  assert.equal(e.el('recipe-editor-form').hidden, true);
  assert.equal(e.el('rf-validation-alert').hidden, false);
  assert.equal(e.el('rf-top-draft-btn').disabled, true);
  assert.equal(e.saves.length, 0);
  e.dom.window.close();
});

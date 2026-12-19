// Application tests with simulated API/auth responses. No live Supabase writes.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { webcrypto } = require('node:crypto');
const { JSDOM } = require('jsdom');
const root = path.resolve(__dirname, '..');
const read = name => fs.readFileSync(path.join(root, name), 'utf8');
const id = '10000000-0000-4000-8000-000000000001';
const otherId = '20000000-0000-4000-8000-000000000002';
const title = '[YUMIE_P5_TEST] <img src=x onerror="window.xss=1">';
const recipe = {
  id, title, status: 'published', visibility: 'public', source_type: 'user', category: 'com', owner_id: otherId, image_url: 'javascript:alert(1)',
  published_at: '2026-12-02T00:00:00Z', updated_at: '2026-12-02T00:00:00.123456+00:00', created_at: '2026-12-02T00:00:00Z', total_minutes: 15,
  prep_minutes: 5, cook_minutes: 10, dish_type: 'mon_man', difficulty: 'de',
  recipe_ingredients: [{ ingredient_id: otherId, quantity_text: '100 g', ingredients: { name: 'TEST' } }],
  recipe_steps: [{ step_number: 1, instruction: 'Bước kiểm thử hợp lệ.' }]
};

function mockClient(responses) {
  const calls = [];
  return {
    calls,
    rpc: async function (name, params) { calls.push(['rpc', name, params]); return responses.shift(); },
    from: function (table) {
      const call = ['from', table]; calls.push(call);
      const query = {};
      for (const method of ['select', 'eq', 'not', 'in', 'ilike', 'order', 'limit', 'range', 'maybeSingle']) {
        query[method] = (...args) => { call.push([method, ...args]); return query; };
      }
      query.then = (resolve, reject) => Promise.resolve(responses.shift()).then(resolve, reject);
      return query;
    }
  };
}

function daos(client) {
  const window = { YumieSupabase: { getClient: () => client } };
  for (const file of ['recipe-dao', 'dashboard-dao', 'community-dao', 'user-dao']) vm.runInNewContext(read('js/' + file + '.js'), { window });
  return window;
}

test('Dashboard empty database produces exact zeros and empty arrays', async () => {
  const client = mockClient(Array.from({ length: 12 }, () => ({ data: [], count: 0, error: null })));
  const data = await daos(client).YumieDashboardDao.getDashboard();
  assert.equal(data.error, null);
  assert.equal(data.data.counts.all, 0);
  assert.equal(data.data.ingredientCount, 0);
  assert.equal(data.data.profileCount, 0);
  assert.equal(data.data.communityPublicCount, 0);
  assert.equal(data.data.latest.length, 0);
  assert.equal(data.data.communityLatest.length, 0);
});

test('failed status count is surfaced instead of a successful zero', async () => {
  const responses = Array.from({ length: 5 }, () => ({ count: 0 }));
  responses[2] = { error: { code: '42501', message: 'TEST denied' } };
  const response = await daos(mockClient(responses)).YumieRecipeDao.getRecipeStatusCounts('wiki');
  assert.equal(response.data, null);
  assert.equal(response.error.type, 'forbidden');
});

test('community DAO fetches only Public user recipes, exposes display_name only, and removes via PT409 RPC', async () => {
  const client = mockClient([
    { data: [recipe], count: 1, error: null },
    { data: [{ id: otherId, display_name: 'Minh Anh' }], error: null },
    { data: { id, status: 'removed' }, error: null }
  ]);
  const api = daos(client).YumieCommunityDao;
  const listRes = await api.getPublicCommunityRecipes({ page: 1, search: 'TEST' });
  assert.equal(listRes.error, null);
  assert.equal(listRes.data.items.length, 1);
  assert.equal(listRes.data.items[0].author_display_name, 'Minh Anh');
  const qStr = JSON.stringify(client.calls[0]);
  assert.ok(qStr.includes('["eq","source_type","user"]'));
  assert.ok(qStr.includes('["eq","status","published"]'));
  assert.ok(qStr.includes('["eq","visibility","public"]'));
  assert.equal(JSON.stringify(client.calls[1]).includes('email'), false);
  assert.equal(JSON.stringify(client.calls[1]).includes('phone'), false);

  const rmRes = await api.removePublicRecipe(recipe, 'Spam nội dung');
  assert.equal(rmRes.error, null);
  assert.deepEqual(JSON.parse(JSON.stringify(client.calls[2])), ['rpc', 'admin_remove_public_recipe', {
    p_recipe_id: id, p_expected_updated_at: recipe.updated_at, p_reason: 'Spam nội dung'
  }]);
});

for (const [code, type] of [['PGRST202', 'missing_rpc'], ['42501', 'forbidden'], ['PGRST301', 'unauthenticated'], ['PT409', 'conflict'], ['40001', 'conflict'], ['22023', 'validation']]) {
  test('removePublicRecipe failure ' + code + ' is reported without direct update or retry', async () => {
    const client = mockClient([{ error: { code, message: 'TEST' } }]);
    const result = await daos(client).YumieCommunityDao.removePublicRecipe(recipe, 'Vi phạm');
    assert.equal(result.error.type, type);
    assert.equal(client.calls.length, 1);
  });
}

test('user directory uses profiles, server pagination, literal escaped name search and per-owner counts', async () => {
  const profile = { id, display_name: title, avatar_url: null, created_at: recipe.created_at };
  const client = mockClient([{ data: [profile], count: 9 }, { count: 7 }, { count: 2 }]);
  const result = await daos(client).YumieUserDao.getUsers({ page: 2, pageSize: 8, search: '_%', sort: 'newest' });
  assert.equal(result.data.items[0].recipeCount, 7);
  assert.equal(result.data.items[0].pendingCount, 2);
  assert.equal(result.data.totalCount, 9);
  assert.deepEqual(client.calls[0].find(call => Array.isArray(call) && call[0] === 'range'), ['range', 8, 15]);
  assert.deepEqual(client.calls[0].find(call => Array.isArray(call) && call[0] === 'ilike'), ['ilike', 'display_name', '%\\_\\%%']);
  assert.equal(client.calls[1][1], 'recipes');
  assert.ok(JSON.stringify(client.calls[1]).includes(id));
  assert.ok(!JSON.stringify(client.calls).includes('auth.users'));
});

test('user recipes filter owner and paginate; invalid ID makes no request', async () => {
  const client = mockClient([{ data: [recipe], count: 7 }]);
  const dao = daos(client).YumieUserDao;
  assert.equal((await dao.getUserRecipes('invalid', 1)).error.type, 'validation');
  assert.equal(client.calls.length, 0);
  assert.equal((await dao.getUserRecipes(id, 2)).data.totalCount, 7);
  assert.ok(JSON.stringify(client.calls).includes('["eq","owner_id","' + id + '"]'));
  assert.ok(JSON.stringify(client.calls).includes('["range",6,11]'));
});

async function page(pageName, controller, configure) {
  const dom = new JSDOM(read(pageName), { url: 'http://localhost/' + pageName, runScripts: 'outside-only' });
  const w = dom.window;
  let authorize;
  const ready = new Promise(resolve => { authorize = resolve; });
  w.YumieAuthGuard = { waitForAdminReady: () => ready, handleApiAuthError: async type => { w.authFailure = type; } };
  w.YumieUI = { showToast: () => {} };
  w.confirm = () => true;
  w.eval(read('js/recipe-dao.js'));
  w.eval(read('js/page-ui.js'));
  configure(w);
  w.eval(read('js/' + controller + '.js'));
  await new Promise(resolve => w.document.addEventListener('DOMContentLoaded', resolve, { once: true }));
  return { dom, w, authorize: async () => { authorize({}); await new Promise(setImmediate); await new Promise(setImmediate); } };
}

test('Dashboard waits for Admin; empty state is honest and populated title is XSS-safe', async () => {
  let calls = 0;
  const data = { counts: { all: 0, published: 0, draft: 0 }, ingredientCount: 0, profileCount: 0, communityPublicCount: 0, latest: [], communityLatest: [], communitySchemaReady: true };
  const p = await page('index.html', 'dashboard', w => {
    w.YumieDashboardDao = { getDashboard: async () => { calls++; return { data }; } };
  });
  p.w.document.getElementById('dashboard-refresh').click();
  assert.equal(calls, 0);
  await p.authorize();
  assert.equal(p.w.document.getElementById('dashboard-count-all').textContent, '0');
  assert.equal(p.w.document.getElementById('dashboard-empty').hidden, false);
  data.counts.all = 1; data.counts.published = 1; data.communityPublicCount = 1; data.latest = [recipe]; data.communityLatest = [recipe];
  p.w.document.getElementById('dashboard-refresh').click();
  await new Promise(setImmediate);
  const tbody = p.w.document.getElementById('dashboard-latest-tbody');
  assert.ok(tbody.textContent.includes(title));
  assert.equal(tbody.querySelector('[onerror]'), null);
  assert.equal(tbody.querySelector('img[src^="javascript:"]'), null);
  assert.equal(p.w.xss, undefined);
  p.dom.window.close();
});

test('Dashboard auth error triggers Auth Guard and is never displayed as zero success', async () => {
  const p = await page('index.html', 'dashboard', w => { w.YumieDashboardDao = { getDashboard: async () => ({ error: { type: 'unauthenticated', message: 'TEST expired' } }) }; });
  await p.authorize();
  assert.equal(p.w.authFailure, 'unauthenticated');
  assert.equal(p.w.document.getElementById('dashboard-error').hidden, false);
  assert.equal(p.w.document.getElementById('dashboard-count-all').textContent, '—');
  p.dom.window.close();
});

test('Community page loads Public recipes after guard, blocks Edit, and removes violating recipe safely', async () => {
  let listCalls = 0; let removedCount = 0;
  const p = await page('pages/community.html', 'community', w => {
    w.YumieCommunityDao = {
      getPublicCommunityRecipes: async () => { listCalls++; return { data: { items: removedCount ? [] : [{ ...recipe, author_display_name: 'Đầu bếp A' }], totalCount: removedCount ? 0 : 1, migrationRequired: false } }; },
      getPublicCommunityDetail: async () => ({ data: { ...recipe, author_display_name: 'Đầu bếp A' } }),
      getRemovedCommunityRecipes: async () => ({ data: removedCount ? [{ id, title, author_display_name: 'Đầu bếp A', moderation_note: 'Spam', removed_at: recipe.updated_at }] : [] }),
      removePublicRecipe: async (_r, reason) => { assert.equal(reason, 'Spam'); removedCount += 1; return { data: { id, status: 'removed' } }; }
    };
  });
  p.w.document.getElementById('cm-refresh-btn').click();
  assert.equal(listCalls, 0);
  await p.authorize();
  p.w.document.querySelector('.approval-queue-btn').click();
  await new Promise(setImmediate);
  assert.equal(p.w.document.querySelector('#cm-inspector-card [onerror]'), null);
  assert.equal(p.w.document.querySelector('#cm-inspector-card a[href*="recipe-form"]'), null);
  p.w.document.getElementById('cm-remove-reason').value = 'Spam';
  p.w.document.querySelector('[data-remove-public]').click();
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(removedCount, 1);
  assert.equal(p.w.document.getElementById('cm-stat-removed-session').textContent, '1');
  assert.equal(p.w.document.getElementById('cm-queue-empty').hidden, false);
  p.dom.window.close();
});

test('Community PT409 conflict asks Admin to reload and never auto-retries', async () => {
  let rpcCalls = 0;
  const p = await page('pages/community.html', 'community', w => {
    const client = {
      rpc: async (name) => {
        if (name === 'admin_list_removed_community_recipes') return { data: [], error: null };
        rpcCalls += 1;
        return { error: { code: 'PT409', status: 409, message: 'Công thức đã thay đổi hoặc đã chuyển Riêng tư.' } };
      }
    };
    w.YumieSupabase = { getClient: () => client };
    w.eval(read('js/community-dao.js'));
    w.YumieCommunityDao.getPublicCommunityRecipes = async () => ({ data: { items: [{ ...recipe, author_display_name: 'Đầu bếp A' }], totalCount: 1, migrationRequired: false } });
    w.YumieCommunityDao.getPublicCommunityDetail = async () => ({ data: { ...recipe, author_display_name: 'Đầu bếp A' } });
    w.YumieCommunityDao.getRemovedCommunityRecipes = async () => ({ data: [] });
  });
  await p.authorize();
  p.w.document.querySelector('.approval-queue-btn').click();
  await new Promise(setImmediate);
  p.w.document.querySelector('[data-remove-public]').click();
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(rpcCalls, 1);
  assert.equal(p.w.document.getElementById('cm-error').hidden, false);
  assert.match(p.w.document.getElementById('cm-error').textContent, /tải lại/i);
  assert.match(p.w.document.getElementById('cm-inspector-card').textContent, /Tải lại/i);
  assert.equal(p.w.document.getElementById('cm-stat-removed-session').textContent, '0');
  p.dom.window.close();
});

test('Users handles empty page, server pagination and safe profile names after guard', async () => {
  let calls = 0;
  const p = await page('pages/users.html', 'users', w => {
    w.YumieUserDao = {
      getUsers: async options => { calls++; return { data: { items: options.page === 1 ? [{ id, display_name: title, avatar_url: 'javascript:alert(1)', recipeCount: 7, pendingCount: 2 }] : [], totalCount: 9 } }; },
      getUserSummary: async () => ({ data: { profiles: 9, recipes: 7, pending: 2 } })
    };
  });
  p.w.document.getElementById('users-retry-btn').click(); assert.equal(calls, 0);
  await p.authorize();
  assert.ok(p.w.document.getElementById('users-table-tbody').textContent.includes(title));
  assert.equal(p.w.document.querySelector('#users-table-tbody [onerror]'), null);
  const buttons = p.w.document.querySelectorAll('#users-pagination-controls button');
  buttons[1].click(); await new Promise(setImmediate);
  assert.equal(calls, 2);
  assert.equal(p.w.document.getElementById('users-empty-state').hidden, false);
  p.dom.window.close();
});

test('Wikimedia URL remains supported and all image attribution fields survive save without upload', async () => {
  let saved;
  const p = await page('pages/recipe-form.html', 'recipe-form', w => {
    w.HTMLElement.prototype.scrollIntoView = function () {};
    w.YumieIngredientDao = { getIngredients: async () => ({ data: [] }) };
    w.YumieRecipeDao.saveRecipeTransaction = async payload => { saved = payload; return { data: { recipeId: id } }; };
    w.YumieStorage = { uploadImage: async () => { throw new Error('URL must not trigger upload'); } };
  });
  await p.authorize();
  const doc = p.w.document;
  doc.getElementById('rf-title').value = '[YUMIE_P5_TEST] Wiki attribution';
  doc.getElementById('rf-source-type').value = 'wiki';
  doc.getElementById('rf-image-url').value = 'https://upload.wikimedia.org/wikipedia/commons/test.jpg';
  doc.getElementById('rf-image-source-url').value = 'https://commons.wikimedia.org/wiki/File:Test.jpg';
  doc.getElementById('rf-image-author').value = 'TEST Author';
  doc.getElementById('rf-image-license').value = 'CC BY-SA 4.0';
  doc.getElementById('rf-save-draft-btn').click();
  await new Promise(setImmediate);
  assert.equal(saved.image_author, 'TEST Author');
  assert.equal(saved.image_license, 'CC BY-SA 4.0');
  assert.match(saved.image_source_url, /^https:\/\/commons.wikimedia.org\//);
  assert.match(saved.image_url, /^https:\/\/upload.wikimedia.org\//);
  assert.equal(saved.source_type, 'wiki');
  p.dom.window.close();
});

test('uncertain save outcome blocks repeated save/reset/cleanup until reload', async () => {
  let saves = 0;
  const p = await page('pages/recipe-form.html', 'recipe-form', w => {
    w.HTMLElement.prototype.scrollIntoView = function () {};
    w.YumieIngredientDao = { getIngredients: async () => ({ data: [] }) };
    w.YumieRecipeDao.saveRecipeTransaction = async () => { saves++; return { error: { type: 'network_error', message: 'TEST lost response' } }; };
  });
  await p.authorize();
  const doc = p.w.document;
  doc.getElementById('rf-title').value = '[YUMIE_P5_TEST] Unknown save outcome';
  doc.getElementById('rf-save-draft-btn').click(); await new Promise(setImmediate);
  assert.equal(doc.getElementById('rf-save-draft-btn').disabled, true);
  assert.equal(doc.getElementById('rf-reset-btn').disabled, true);
  assert.equal(doc.getElementById('rf-cleanup-images').disabled, true);
  doc.getElementById('rf-top-draft-btn').click();
  assert.equal(saves, 1);
  p.dom.window.close();
});

function storage(options = {}) {
  const entries = new Map();
  const calls = [];
  const client = {
    rpc: async () => ({ data: options.admin !== false }),
    from: () => ({ select() { return this; }, eq: async () => options.readError ? { error: { code: '42501' } } : { count: options.references || 0 } }),
    storage: { from: () => ({
      getPublicUrl: key => ({ data: { publicUrl: 'https://example.supabase.co/storage/v1/object/public/recipe-images/' + key } }),
      upload: async (...args) => { calls.push(['upload', ...args]); return options.uploadError ? { error: options.uploadError } : { data: { path: args[0] } }; },
      remove: async paths => { calls.push(['remove', paths]); return options.removeError ? { error: options.removeError } : { data: options.removeEmpty ? [] : [{ name: paths[0] }] }; }
      ,list: async (_folder, params) => ({ data: options.absent ? [] : [{ name: params.search }] })
    }) }
  };
  const window = {
    crypto: webcrypto, YumieSupabase: { SUPABASE_URL: 'https://example.supabase.co', getClient: () => client },
    localStorage: { getItem: key => entries.get(key) || null, setItem: (key, value) => entries.set(key, value) }
  };
  const context = { window, Uint8Array, URL, Date, JSON };
  vm.runInNewContext(read('js/recipe-dao.js'), context);
  vm.runInNewContext(read('js/storage-helper.js'), context);
  return { api: window.YumieStorage, calls, entries, options };
}
const jpeg = () => new Blob([new Uint8Array([255, 216, 255, 224, 0, 0, 0, 0, 0, 0, 0, 0])], { type: 'image/jpeg' });

test('Storage rejects SVG, wrong content, zero bytes and >5MB before upload', async () => {
  const s = storage();
  for (const file of [new Blob(['<svg/>'], { type: 'image/svg+xml' }), new Blob(['wrong'], { type: 'image/jpeg' }), new Blob([], { type: 'image/png' }), { type: 'image/png', size: 5242881 }]) {
    assert.equal((await s.api.uploadImage(file)).error.type, 'validation');
  }
  assert.equal(s.calls.length, 0);
});

test('Storage normal user cannot upload; no Storage mutation is attempted', async () => {
  const s = storage({ admin: false });
  assert.equal((await s.api.uploadImage(jpeg())).error.type, 'forbidden');
  assert.equal(s.calls.length, 0);
});

test('Storage uploads to new UUID, returns public URL, never upserts and commits journal', async () => {
  const s = storage();
  const result = await s.api.uploadImage(jpeg());
  assert.equal(result.error, null);
  assert.match(result.data.path, /^system\/[0-9a-f-]{36}\.jpg$/);
  assert.equal(s.calls[0][3].upsert, false);
  assert.ok(result.data.publicUrl.endsWith(result.data.path));
  s.api.markCommitted(result.data);
  assert.equal(JSON.parse([...s.entries.values()][0]).length, 0);
});

test('definitive save failure can clean new upload but shared image is retained', async () => {
  const s = storage();
  const upload = (await s.api.uploadImage(jpeg())).data;
  assert.equal((await s.api.discardUpload(upload, false)).data.removed, true);
  const shared = storage({ references: 2 });
  const used = (await shared.api.uploadImage(jpeg())).data;
  assert.equal((await shared.api.discardUpload(used, false)).data.retained, true);
  assert.equal(shared.calls.filter(call => call[0] === 'remove').length, 0);
});

test('uncertain save never automatically deletes image; manual recovery retains referenced file', async () => {
  const s = storage();
  const upload = (await s.api.uploadImage(jpeg())).data;
  s.api.markUncertain(upload);
  assert.equal((await s.api.discardUpload(upload, false)).error.type, 'uncertain');
  assert.equal(s.calls.filter(call => call[0] === 'remove').length, 0);
  s.options.references = 1;
  assert.equal((await s.api.cleanupPending()).retained, 1);
  assert.equal(s.calls.filter(call => call[0] === 'remove').length, 0);
});

test('upload/cleanup failures keep journal; empty deletion response is not claimed as success', async () => {
  const failure = storage({ uploadError: { status: 404, message: 'Bucket not found' } });
  assert.equal((await failure.api.uploadImage(jpeg())).error.type, 'missing_bucket');
  assert.equal(JSON.parse([...failure.entries.values()][0]).length, 0);
  const uncertain = storage({ uploadError: { status: 503, message: 'Service unavailable' } });
  await uncertain.api.uploadImage(jpeg());
  assert.equal(JSON.parse([...uncertain.entries.values()][0]).length, 1);
  const s = storage({ removeEmpty: true });
  const upload = (await s.api.uploadImage(jpeg())).data;
  assert.equal((await s.api.discardUpload(upload, false)).error.type, 'cleanup_pending');
  assert.equal(JSON.parse([...s.entries.values()][0]).length, 1);
});

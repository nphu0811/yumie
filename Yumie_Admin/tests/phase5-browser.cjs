// Headless Edge, new isolated profile, mocked auth/HTTP only. No real Supabase writes.
const { chromium } = require('playwright');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const id = '10000000-0000-4000-8000-000000000001';
const owner = '20000000-0000-4000-8000-000000000002';
const ingredientId = '30000000-0000-4000-8000-000000000003';
const recipe = { id, owner_id: owner, title: '[YUMIE_P5_TEST] Công thức nghiệm thu', description: 'Dữ liệu trình duyệt mô phỏng.',
  image_url: null, status: 'published', visibility: 'public', source_type: 'user', category: 'com', prep_minutes: 5, cook_minutes: 10, total_minutes: 15,
  servings: 2, meal_types: ['trua'], dish_type: 'mon_man', difficulty: 'de',
  published_at: '2026-12-02T00:00:00Z', updated_at: '2026-12-02T00:00:00.123456+00:00', created_at: '2026-12-02T00:00:00Z' };
const server = http.createServer((req, res) => {
  const file = path.resolve(root, '.' + new URL(req.url, 'http://localhost').pathname);
  if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); res.end(); return; }
  const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.jpg': 'image/jpeg', '.svg': 'image/svg+xml' };
  res.setHeader('Content-Type', types[path.extname(file)] || 'application/octet-stream');
  res.end(fs.readFileSync(file));
});
(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const base = 'http://127.0.0.1:' + server.address().port;
  recipe.image_url = base + '/assets/images/pho-bo.jpg';
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  const context = await browser.newContext();
  await context.addInitScript(() => Object.defineProperty(navigator, 'onLine', { get: () => true }));
  const errors = [];
  const saved = [];
  const reviewed = [];
  const uploaded = [];
  let empty = false;
  let pending = true;
  let uploadFails = false;
  let saveFails = false;
  let imageBytes = null;
  try {
    await context.route('**/js/auth-guard.js', route => route.fulfill({ contentType: 'text/javascript', body:
      "document.documentElement.classList.remove('auth-checking'); window.YumieAuthGuard = { waitForAdminReady: () => Promise.resolve({user:{id:'" + id + "'}}), handleApiAuthError: async () => {} };" }));
    await context.route('https://*.supabase.co/**', async route => {
      const req = route.request();
      const url = new URL(req.url());
      let data = []; let total = 0; let status = 200;
      if (url.pathname.includes('/storage/v1/object/public/recipe-images/') && imageBytes) {
        await route.fulfill({ contentType: 'image/png', headers: { 'access-control-allow-origin': '*' }, body: imageBytes }); return;
      }
      if (url.pathname.endsWith('/rpc/my_admin_status')) data = true;
      else if (url.pathname.endsWith('/rpc/get_public_recipe_author')) {
        data = [{ display_name: '[YUMIE_P5_TEST] Đầu bếp 1', avatar_url: null }];
      } else if (url.pathname.endsWith('/rpc/admin_remove_public_recipe')) {
        reviewed.push(req.postDataJSON()); pending = false; data = { id, status: 'removed', visibility: 'private' };
      } else if (url.pathname.endsWith('/rpc/admin_list_removed_community_recipes')) {
        data = pending ? [] : [{ id, title: recipe.title, moderation_note: 'Spam', removed_at: recipe.updated_at, author_display_name: '[YUMIE_P5_TEST] Đầu bếp 1' }];
      } else if (url.pathname.endsWith('/rpc/admin_save_recipe')) {
        saved.push(req.postDataJSON());
        data = saveFails ? { code: '22023', message: 'TEST definitive save failure' } : id;
        if (saveFails) status = 400;
      } else if (url.pathname.includes('/storage/v1/object/recipe-images/')) {
        if (req.method() === 'POST') {
          uploaded.push(url.pathname);
          if (uploadFails) { status = 400; data = { statusCode: '400', message: 'TEST upload failed' }; }
          else data = { Key: url.pathname.split('/object/')[1] };
        } else data = [];
      } else if (url.pathname.endsWith('/storage/v1/object/recipe-images') && req.method() === 'DELETE') {
        data = req.postDataJSON().prefixes.map(name => ({ name }));
      } else if (url.pathname.endsWith('/recipe_ingredients')) {
        data = [{ id: ingredientId, ingredient_id: ingredientId, quantity_text: '100 g', position: 1, ingredients: { id: ingredientId, name: 'Nguyên liệu TEST', ingredient_group: 'rau' } }]; total = 1;
      } else if (url.pathname.endsWith('/recipe_steps')) {
        data = [{ id: ingredientId, step_number: 1, title: 'TEST', instruction: 'Nấu thử nghiệm bằng dữ liệu mô phỏng.' }]; total = 1;
      } else if (url.pathname.endsWith('/ingredients')) {
        data = empty ? [] : [{ id: ingredientId, name: 'Nguyên liệu TEST', ingredient_group: 'rau' }]; total = data.length;
      } else if (url.pathname.endsWith('/profiles')) {
        data = empty ? [] : Array.from({ length: 9 }, (_, i) => ({ id: i === 0 ? owner : '20000000-0000-4000-8000-' + String(i + 3).padStart(12, '0'), display_name: '[YUMIE_P5_TEST] Đầu bếp ' + (i + 1), avatar_url: null, created_at: recipe.created_at }));
        const search = url.searchParams.get('display_name');
        if (search && search.includes('khong-co')) data = [];
        total = data.length;
        const offset = Number(url.searchParams.get('offset') || 0); const limit = Number(url.searchParams.get('limit') || 8);
        data = data.slice(offset, offset + limit);
      } else if (url.pathname.endsWith('/recipes')) {
        const sourceParam = url.searchParams.get('source_type');
        const visParam = url.searchParams.get('visibility');
        if (empty) {
          data = []; total = 0;
        } else if (url.searchParams.has('image_url')) {
          data = []; total = 0;
        } else if (url.searchParams.has('id')) {
          data = { ...recipe, source_type: 'user', status: pending ? 'published' : 'removed', visibility: pending ? 'public' : 'private' }; total = 1;
        } else if (visParam === 'eq.public' || sourceParam === 'eq.user') {
          data = pending ? [recipe] : []; total = data.length;
        } else {
          const wikiRecipe = { ...recipe, source_type: 'wiki', status: 'published', visibility: 'public' };
          data = [wikiRecipe]; total = url.searchParams.get('status') === 'eq.draft' ? 0 : 1;
        }
        if (req.method() === 'HEAD' && visParam === 'eq.public') total = (!empty && pending) ? 1 : 0;
      } else { await route.abort(); return; }
      await route.fulfill({ status, headers: { 'content-type': 'application/json', 'content-range': '0-0/' + total,
        'access-control-allow-origin': '*', 'access-control-allow-headers': 'authorization,apikey,content-type,x-client-info,x-upsert,cache-control,x-supabase-api-version',
        'access-control-allow-methods': 'GET,HEAD,POST,PUT,DELETE,OPTIONS',
        'access-control-expose-headers': 'content-range' }, body: req.method() === 'HEAD' ? '' : JSON.stringify(data) });
    });
    const page = await context.newPage();
    page.setDefaultTimeout(12000);
    page.on('pageerror', error => errors.push(error.message));
    async function screenshot(name) {
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false, name + ' horizontal overflow');
      await page.screenshot({ path: path.join(root, 'docs/phase5-' + name + '.png'), fullPage: true });
    }
    for (const width of [1440, 390]) {
      await page.setViewportSize({ width, height: 950 });
      empty = true;
      await page.goto(base + '/index.html');
      await page.locator('#dashboard-empty').waitFor({ state: 'visible' });
      assert.equal(await page.locator('#dashboard-count-all').textContent(), '0');
      empty = false;
      await page.locator('#dashboard-refresh').click();
      await page.locator('#dashboard-latest-tbody button').waitFor();
      await screenshot('dashboard-' + width);
      await page.locator('#dashboard-latest-tbody button').click();
      await page.locator('#drawer-recipe-body').getByText('Nấu thử nghiệm bằng dữ liệu mô phỏng.').waitFor();
      await page.locator('#drawer-close-btn').click();

      pending = true;
      await page.goto(base + '/pages/community.html');
      await page.locator('.approval-queue-btn').click();
      await page.locator('[data-remove-public]').waitFor();
      await screenshot('community-' + width);
      await page.locator('#cm-remove-reason').fill('Spam');
      page.once('dialog', dialog => dialog.accept());
      await page.locator('[data-remove-public]').click();
      await page.locator('#cm-queue-empty').waitFor({ state: 'visible' });
      assert.equal(reviewed.at(-1).p_recipe_id, id);
      assert.equal(reviewed.at(-1).p_reason, 'Spam');

      await page.goto(base + '/pages/users.html');
      await page.locator('#users-table-tbody tr').first().waitFor();
      assert.equal(await page.locator('#users-table-tbody tr').count(), 8);
      await screenshot('users-' + width);
      await page.locator('#users-pagination-controls').getByRole('button', { name: 'Sau', exact: true }).click();
      await page.waitForFunction(() => document.querySelectorAll('#users-table-tbody tr').length === 1);
      await page.locator('#users-search-input').fill('khong-co');
      await page.locator('#users-empty-state').waitFor({ state: 'visible' });
    }
    await page.goto(base + '/pages/recipe-form.html');
    await page.locator('#recipe-editor-form').waitFor({ state: 'visible' });
    await page.locator('#rf-title').fill('[YUMIE_P5_TEST] Upload flow');
    await page.locator('#rf-image-source-url').fill('https://commons.wikimedia.org/wiki/File:Phase5Test.png');
    await page.locator('#rf-image-license').fill('CC BY-SA 4.0');
    const png = Buffer.from(await page.evaluate(() => {
      const canvas = document.createElement('canvas'); canvas.width = 2; canvas.height = 2;
      return canvas.toDataURL('image/png').split(',')[1];
    }), 'base64');
    imageBytes = png;
    async function selectImage() {
      await page.locator('#rf-image-file').setInputFiles({ name: 'phase5-test.png', mimeType: 'image/png', buffer: png });
      await page.waitForFunction(() => document.getElementById('rf-image-upload-status').textContent.length > 0);
      assert.match(await page.locator('#rf-image-upload-status').textContent(), /Ảnh sẽ được upload khi lưu công thức/);
    }
    await selectImage();
    uploadFails = true;
    await page.locator('#rf-top-draft-btn').click();
    await page.waitForFunction(() => !document.getElementById('rf-top-draft-btn').disabled);
    assert.match(await page.locator('#rf-image-upload-status').textContent(), /TEST upload failed/);
    assert.equal(saved.length, 0);
    uploadFails = false;
    saveFails = true;
    await page.locator('#rf-top-draft-btn').click();
    await page.getByText('Lưu thất bại; ảnh vừa tải lên đã được dọn.', { exact: true }).waitFor();
    saveFails = false;
    await page.locator('#rf-top-draft-btn').click();
    await page.getByText('Ảnh đã tải lên và lưu cùng công thức.', { exact: true }).waitFor();
    assert.match(saved.at(-1).p_image_url, /\/recipe-images\/system\/[0-9a-f-]{36}\.png$/);
    assert.equal(saved.at(-1).p_image_author, null);
    assert.ok(uploaded.length >= 3);
    assert.deepEqual(errors, []);
    console.log('PASS Edge: empty/populated Dashboard; detail; approve/reject; profiles pagination/search; image preview, failed upload, failed RPC cleanup, successful save. 1440/390px; no overflow/page errors. Mock auth/API only.');
  } finally { await context.close(); await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; }).finally(() => server.close());

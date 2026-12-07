// Isolated headless browser, mocked Supabase transport/auth, no user profile.
// Browser-plugin runtime is unavailable in this session; local fallback only.
const { chromium } = require('playwright');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const id = '10000000-0000-4000-8000-000000000001';
const ingredientId = '20000000-0000-4000-8000-000000000001';
const fixture = {
  id, title: '[YUMIE_P4_TEST] Browser fixture', source_type: 'user', owner_id: id,
  meal_types: ['trua'], dish_type: 'mon_man', status: 'draft', prep_minutes: 5, cook_minutes: 10,
  recipe_ingredients: [{ ingredient_id: ingredientId, quantity_text: '100 g' }],
  recipe_steps: [{ step_number: 1, title: 'TEST', instruction: 'Bước hướng dẫn kiểm thử trình duyệt.' }]
};
const server = http.createServer((req, res) => {
  const file = path.resolve(root, '.' + new URL(req.url, 'http://localhost').pathname);
  if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
    res.writeHead(404); res.end(); return;
  }
  const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml' };
  res.setHeader('Content-Type', types[path.extname(file)] || 'application/octet-stream');
  res.end(fs.readFileSync(file));
});
(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  const context = await browser.newContext();
  const errors = [];
  const saves = [];
  let rejectSave = false;
  try {
    await context.route('**/js/auth-guard.js', route => route.fulfill({ contentType: 'text/javascript', body:
      "document.documentElement.classList.remove('auth-checking'); window.YumieAuthGuard = { waitForAdminReady: () => Promise.resolve() };" }));
    await context.route('https://*.supabase.co/**', async route => {
      const url = new URL(route.request().url());
      let data;
      let status = 200;
      if (url.pathname.endsWith('/rpc/admin_save_recipe')) {
        saves.push(route.request().postDataJSON());
        data = rejectSave ? { code: '22023', message: 'TEST: RPC rejected' } : id;
        if (rejectSave) status = 400;
      } else if (url.pathname.endsWith('/recipe_ingredients')) data = fixture.recipe_ingredients;
      else if (url.pathname.endsWith('/recipe_steps')) data = fixture.recipe_steps;
      else if (url.pathname.endsWith('/ingredients')) data = [{ id: ingredientId, name: '[YUMIE_P4_TEST] Nguyên liệu', ingredient_group: 'rau' }];
      else if (url.pathname.endsWith('/recipes')) data = fixture;
      else { await route.abort(); return; }
      await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(data) });
    });
    const page = await context.newPage();
    page.on('pageerror', error => errors.push(error.message));
    const base = 'http://127.0.0.1:' + server.address().port;
    for (const viewport of [{ width: 1440, height: 1000 }, { width: 390, height: 844 }]) {
      await page.setViewportSize(viewport);
      await page.goto(base + '/pages/recipe-form.html?id=' + id);
      await page.locator('#recipe-editor-form').waitFor({ state: 'visible' });
      assert.equal(await page.locator('#rf-source-type').isDisabled(), true);
      await page.locator('#rf-title').fill('[YUMIE_P4_TEST] Browser edited');
      await page.locator('#rf-top-publish-btn').click();
      await page.getByText('Đã xuất bản', { exact: false }).first().waitFor();
      assert.equal(saves.at(-1).p_status, 'published');
      assert.equal(saves.at(-1).p_recipe_id, id);
      assert.equal(Object.keys(saves.at(-1)).length, 25);
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > innerWidth);
      assert.equal(overflow, false, 'Horizontal overflow at ' + viewport.width);
      await page.screenshot({ path: path.join(root, 'docs/phase4-form-' + viewport.width + '.png'), fullPage: true });
    }
    await page.goto(base + '/pages/recipe-form.html');
    await page.locator('#recipe-editor-form').waitFor({ state: 'visible' });
    await page.locator('#rf-title').fill('[YUMIE_P4_TEST] New draft');
    rejectSave = true;
    await page.locator('#rf-top-draft-btn').click();
    await page.getByText('TEST: RPC rejected', { exact: true }).waitFor();
    assert.equal(await page.locator('#rf-source-type').isDisabled(), false);
    assert.equal(await page.locator('#rf-top-draft-btn').isDisabled(), false);
    rejectSave = false;
    await page.locator('#rf-top-draft-btn').click();
    await page.waitForURL('**/recipe-form.html?id=' + id);
    assert.equal(await page.locator('#rf-source-type').isDisabled(), true);
    assert.equal(saves.at(-1).p_recipe_id, null);
    assert.deepEqual(errors, []);
    console.log('PASS: Edge headless, mocked auth/API; edit/publish at 1440 and 390px, no overflow, error/retry, draft source lock; zero page errors.');
  } finally {
    await context.close();
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; }).finally(() => server.close());

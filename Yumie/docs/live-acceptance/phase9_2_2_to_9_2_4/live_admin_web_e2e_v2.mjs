import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { createRequire } from 'node:module';

const require = createRequire('(process.env.PLAYWRIGHT_PKG_JSON || 'package.json')');
const { chromium } = require('playwright');

const PROJECT_REF = 'piwsivlnxrmxltcdihch';
const SUPABASE_URL = `https://${PROJECT_REF}.supabase.co`;
const REST = `${SUPABASE_URL}/rest/v1`;
const AUTH = `${SUPABASE_URL}/auth/v1`;
const ADMIN_EMAIL = (process.env.YUMIE_ADMIN_EMAIL || '<ADMIN_EMAIL_FROM_ENV>');
const ADMIN_ROOT = '../../../../../Yumie_Admin';
const SCRATCH = '.';
const OUT_REPORT = path.join(SCRATCH, 'live_admin_web_e2e_v2_report.json');
const SHOT_DIR = path.join(SCRATCH, 'admin_web_shots');
fs.mkdirSync(SHOT_DIR, { recursive: true });

function loadKeys() {
  const raw = execFileSync(
    'npx.cmd',
    ['--yes', 'supabase', 'projects', 'api-keys', `--remote=${PROJECT_REF}`, '--reveal', '--output', 'json'],
    { encoding: 'utf8', env: { ...process.env, NPM_CONFIG_UPDATE_NOTIFIER: 'false' }, stdio: ['ignore', 'pipe', 'pipe'], shell: true }
  );
  const arr = JSON.parse(raw.slice(raw.indexOf('[')));
  return {
    anon: arr.find((k) => k.id === 'anon' || k.name === 'anon')?.api_key,
    service: arr.find((k) => k.id === 'service_role' || k.name === 'service_role')?.api_key,
  };
}

async function httpJson(url, { method = 'GET', headers = {}, body } = {}) {
  const resp = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
  });
  const text = await resp.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: resp.status, ok: resp.ok, data, raw: text };
}

function authHeaders(apiKey, bearer = apiKey) {
  return { apikey: apiKey, Authorization: `Bearer ${bearer}`, 'Content-Type': 'application/json' };
}

async function createQaSession(keys, label) {
  const email = `qa_adm_${label}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@yumie-qa.local`;
  const password = `QaPass!${crypto.randomBytes(8).toString('hex')}9`;
  const created = await httpJson(`${AUTH}/admin/users`, {
    method: 'POST', headers: authHeaders(keys.service),
    body: { email, password, email_confirm: true, user_metadata: { display_name: `QA ${label}` } },
  });
  assert.equal(created.status, 200);
  const sign = await httpJson(`${AUTH}/token?grant_type=password`, {
    method: 'POST', headers: authHeaders(keys.anon, keys.anon), body: { email, password },
  });
  assert.equal(sign.status, 200);
  return { userId: created.data.id, session: sign.data };
}

async function getAdminMagicSession(keys) {
  const gen = await httpJson(`${AUTH}/admin/generate_link`, {
    method: 'POST', headers: authHeaders(keys.service), body: { type: 'magiclink', email: ADMIN_EMAIL },
  });
  const hashed = gen.data?.hashed_token || gen.data?.properties?.hashed_token;
  const ver = await httpJson(`${AUTH}/verify`, {
    method: 'POST', headers: authHeaders(keys.anon, keys.anon), body: { type: 'magiclink', token_hash: hashed },
  });
  assert.equal(ver.status, 200, `admin verify failed: ${ver.raw}`);
  return ver.data;
}

function startStaticServer() {
  const server = http.createServer((req, res) => {
    const pathname = new URL(req.url, 'http://127.0.0.1').pathname;
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const file = path.resolve(ADMIN_ROOT, rel);
    if (!file.startsWith(ADMIN_ROOT + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
      res.writeHead(404); res.end('Not found'); return;
    }
    const ext = path.extname(file).toLowerCase();
    const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.svg': 'image/svg+xml', '.png': 'image/png', '.jpg': 'image/jpeg', '.webp': 'image/webp' };
    res.setHeader('Content-Type', types[ext] || 'application/octet-stream');
    res.end(fs.readFileSync(file));
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server)));
}

async function main() {
  const keys = loadKeys();
  const server = await startStaticServer();
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  const report = { executed_at: new Date().toISOString(), results: {} };
  const record = (name, ok, detail) => {
    report.results[name] = { status: ok ? 'PASS' : 'FAIL', detail };
    console.log(`[${ok ? 'PASS' : 'FAIL'}] ${name}: ${JSON.stringify(detail)}`);
    if (!ok) throw new Error(`Admin Web V2 E2E failed at ${name}`);
  };

  let qa = null;
  let adminSession = null;
  let browser = null;

  try {
    const ingRes = await httpJson(`${REST}/ingredients?select=id&limit=1`, { headers: authHeaders(keys.anon, keys.anon) });
    const ingId = ingRes.data[0].id;
    qa = await createQaSession(keys, 'web2');
    const uniqueTag = `QAWEB2_${Date.now()}`;
    const pubTitle = `[${uniqueTag}] Public Community Check`;
    const privTitle = `[${uniqueTag}] Private Hidden Check`;

    assert.equal(
      (
        await httpJson(`${REST}/rpc/user_save_recipe`, {
          method: 'POST', headers: authHeaders(keys.anon, qa.session.access_token),
          body: {
            p_title: pubTitle, p_description: 'Public QA recipe for Admin Web live v2.',
            p_status: 'published', p_visibility: 'public', p_category: 'com',
            p_ingredients: [{ ingredient_id: ingId, quantity_text: '100 g' }],
            p_steps: [{ title: 'B1', instruction: 'Kiểm thử kiểm duyệt bài cộng đồng từ Admin Web.' }],
          },
        })
      ).status,
      200
    );
    assert.equal(
      (
        await httpJson(`${REST}/rpc/user_save_recipe`, {
          method: 'POST', headers: authHeaders(keys.anon, qa.session.access_token),
          body: {
            p_title: privTitle, p_description: 'Private QA recipe must remain hidden.',
            p_status: 'published', p_visibility: 'private', p_category: 'an_vat',
            p_ingredients: [{ ingredient_id: ingId, quantity_text: '100 g' }],
            p_steps: [{ title: 'B1', instruction: 'Bài riêng tư không được xuất hiện trên Admin Web.' }],
          },
        })
      ).status,
      200
    );

    browser = await chromium.launch({ channel: 'msedge', headless: true });

    // 1. Non-admin guard
    const nonAdminCtx = await browser.newContext();
    const storageKey = `sb-${PROJECT_REF}-auth-token`;
    await nonAdminCtx.addInitScript(({ k, v }) => window.localStorage.setItem(k, v), { k: storageKey, v: JSON.stringify(qa.session) });
    const p1 = await nonAdminCtx.newPage();
    await p1.goto(`${baseUrl}/index.html`, { waitUntil: 'domcontentloaded' });
    await p1.waitForURL(/login\.html/, { timeout: 15000 });
    record('admin_web_non_admin_blocked', p1.url().includes('login.html'), { url: p1.url() });
    await nonAdminCtx.close();

    // 2. Admin Web session checks
    adminSession = await getAdminMagicSession(keys);
    const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    await ctx.addInitScript(({ k, v }) => window.localStorage.setItem(k, v), { k: storageKey, v: JSON.stringify(adminSession) });
    const page = await ctx.newPage();
    const pageErrors = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));
    page.on('dialog', (d) => d.accept());

    // Dashboard (100 Wiki recipes preserved, images rendered cleanly)
    await page.goto(`${baseUrl}/index.html`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.documentElement.classList.contains('auth-checking'), { timeout: 15000 });
    await page.waitForFunction(() => {
      const el = document.querySelector('#kpi-total-recipes, .kpi-value');
      return el && el.textContent && el.textContent.trim() !== '—';
    }, { timeout: 15000 });
    const dashText = await page.locator('body').innerText();
    record('admin_web_dashboard_100_wiki', dashText.includes('100') && pageErrors.length === 0, { has100: dashText.includes('100') });

    // Recipes list: search "Phở bò", verify migrated WebP thumb actually decodes (naturalWidth > 0), open drawer -> verify hero WebP + attribution fields!
    await page.goto(`${baseUrl}/pages/recipes.html`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.documentElement.classList.contains('auth-checking'), { timeout: 15000 });
    await page.waitForFunction(() => document.querySelectorAll('tbody tr').length >= 1, { timeout: 15000 });
    const tableBodyText = await page.locator('body').innerText();
    assert.ok(!tableBodyText.includes(pubTitle) && !tableBodyText.includes(privTitle), 'User recipe leaked into Wiki recipes');

    // Filter search for Phở bò
    const searchInput = page.locator('#recipe-search-input');
    await searchInput.fill('Phở bò');
    await page.waitForFunction(() => document.body.innerText.includes('Phở bò'), { timeout: 15000 });
    await page.waitForTimeout(1200);
    const phoThumbCheck = await page.evaluate(() => {
      const imgs = Array.from(document.querySelectorAll('img.dish-thumb'));
      return imgs.map((img) => ({ src: img.src, complete: img.complete, naturalWidth: img.naturalWidth }));
    });
    assert.ok(phoThumbCheck.some((i) => i.src.includes('/recipe-images/system/') && i.complete && i.naturalWidth > 0), 'Phở bò WebP thumb did not render');

    // Open Phở bò detail drawer -> verify hero image + image_author/license/source_url
    await page.locator('tbody tr', { hasText: 'Phở bò' }).first().locator('button', { hasText: 'Xem' }).click().catch(async () => {
      await page.locator('tbody tr', { hasText: 'Phở bò' }).first().click();
    });
    await page.waitForFunction(() => {
      const hero = document.querySelector('#drawer-recipe-body img.drawer-dish-hero');
      return hero && hero.complete && hero.naturalWidth > 0;
    }, { timeout: 15000 });
    const joinedDrawer = await page.locator('#drawer-recipe-body').innerText();
    await page.screenshot({ path: path.join(SHOT_DIR, 'admin_web_wiki_webp_drawer.png') });
    await page.keyboard.press('Escape');
    await page.waitForFunction(() => document.querySelector('#recipe-drawer')?.getAttribute('aria-hidden') === 'true', { timeout: 5000 }).catch(() => {});

    // Also search placeholder dish "Bún bung" -> verify placeholder renders cleanly without broken img!
    await searchInput.fill('Bún bung');
    await page.waitForFunction(
      () => {
        const rows = Array.from(document.querySelectorAll('tbody tr'));
        return rows.length === 1 && rows[0].innerText.includes('Bún bung');
      },
      { timeout: 15000 }
    );
    const bunBungPlaceholderOk = await page.locator('tbody tr', { hasText: 'Bún bung' }).locator('.dish-thumb-placeholder').count();

    record('admin_web_wiki_66_webp_and_attribution_live', joinedDrawer.includes('Nguồn ảnh:') && bunBungPlaceholderOk >= 1, {
      phoThumbs: phoThumbCheck,
      drawerHasImageAttr: joinedDrawer.includes('Nguồn ảnh:'),
      bunBungPlaceholderCount: bunBungPlaceholderOk,
    });

    // Ingredients & Users & Community removal
    await page.goto(`${baseUrl}/pages/ingredients.html`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => document.querySelectorAll('tbody tr').length >= 1, { timeout: 15000 });
    await page.goto(`${baseUrl}/pages/users.html`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => document.querySelectorAll('tbody tr').length >= 1, { timeout: 15000 });
    await page.goto(`${baseUrl}/pages/community.html`, { waitUntil: 'networkidle' });
    await page.waitForFunction((t) => document.body.innerText.includes(t), pubTitle, { timeout: 15000 });
    assert.ok(!(await page.locator('body').innerText()).includes(privTitle), 'Private recipe leaked into Admin Community');
    await page.locator('#cm-queue-list button', { hasText: pubTitle }).first().click();
    await page.locator('#cm-remove-reason').waitFor({ state: 'visible', timeout: 10000 });
    await page.locator('#cm-remove-reason').fill(`[${uniqueTag}] QA v2 removal check`);
    await page.locator('button[data-remove-public]').click();
    await page.waitForFunction((t) => !document.querySelector('#cm-queue-list')?.innerText.includes(t), pubTitle, { timeout: 15000 });

    await page.setViewportSize({ width: 390, height: 844 });
    const mobOverflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
    await page.locator('#menu-toggle-btn').click();
    await page.locator('[data-logout-btn]').click();
    await page.waitForURL(/login\.html/, { timeout: 15000 });
    record('admin_web_community_and_regression', !mobOverflow && pageErrors.length === 0, { mobOverflow, pageErrors });

    await ctx.close();
    fs.writeFileSync(OUT_REPORT, JSON.stringify(report, null, 2), 'utf8');
    console.log('LIVE_ADMIN_WEB_E2E_V2_PASS');
  } finally {
    if (browser) await browser.close().catch(() => {});
    await new Promise((r) => server.close(r));
    if (adminSession?.access_token) {
      await httpJson(`${AUTH}/logout`, { method: 'POST', headers: authHeaders(keys.anon, adminSession.access_token) }).catch(() => {});
    }
    if (qa?.userId) {
      await httpJson(`${AUTH}/admin/users/${qa.userId}`, { method: 'DELETE', headers: authHeaders(keys.service) }).catch(() => {});
    }
  }
}

main().catch((e) => { console.error(e); process.exit(1); });


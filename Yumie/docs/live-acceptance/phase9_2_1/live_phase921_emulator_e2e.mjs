import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const ADB = `${process.env.LOCALAPPDATA}\\Android\\Sdk\\platform-tools\\adb.exe`;
const SERIAL = 'emulator-5554';
const PROJECT_REF = 'piwsivlnxrmxltcdihch';
const SUPABASE_URL = `https://${PROJECT_REF}.supabase.co`;
const REST = `${SUPABASE_URL}/rest/v1`;
const AUTH = `${SUPABASE_URL}/auth/v1`;
const STORAGE = `${SUPABASE_URL}/storage/v1`;

const SHOT_DIR = path.join(__dirname, 'screens');
const OUT_REPORT = path.join(__dirname, 'live_phase921_emulator_report.json');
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

function adb(args) {
  return execFileSync(ADB, ['-s', SERIAL, ...args], {
    encoding: 'utf8',
    maxBuffer: 16 * 1024 * 1024,
    stdio: ['ignore', 'pipe', 'pipe'],
  });
}

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

function saveShot(name) {
  const buf = execFileSync(ADB, ['-s', SERIAL, 'exec-out', 'screencap', '-p'], {
    maxBuffer: 16 * 1024 * 1024,
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  const filePath = path.join(SHOT_DIR, `${name}.png`);
  fs.writeFileSync(filePath, buf);
  return filePath;
}

function decodeXmlEntities(str) {
  return str
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#10;/g, '\n')
    .replace(/&apos;/g, "'");
}

function dumpUiNodes() {
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      adb(['shell', 'uiautomator', 'dump', '/sdcard/ui.xml']);
      const xml = adb(['exec-out', 'cat', '/sdcard/ui.xml']);
      const nodes = [];
      const tagRegex = /<node\s+([^>]+?)\/?>/g;
      let m;
      while ((m = tagRegex.exec(xml)) !== null) {
        const attrsStr = m[1];
        const attr = (k) => {
          const am = new RegExp(`${k}="([^"]*)"`).exec(attrsStr);
          return am ? decodeXmlEntities(am[1]) : '';
        };
        const boundsStr = attr('bounds');
        const bm = /\[(\d+),(\d+)\]\[(\d+),(\d+)\]/.exec(boundsStr);
        if (!bm) continue;
        const x1 = Number(bm[1]), y1 = Number(bm[2]), x2 = Number(bm[3]), y2 = Number(bm[4]);
        nodes.push({
          resourceId: attr('resource-id'),
          text: attr('text'),
          contentDesc: attr('content-desc'),
          className: attr('class'),
          checked: attr('checked') === 'true',
          enabled: attr('enabled') === 'true',
          clickable: attr('clickable') === 'true',
          x1, y1, x2, y2,
          cx: Math.round((x1 + x2) / 2),
          cy: Math.round((y1 + y2) / 2),
        });
      }
      return nodes;
    } catch {
      execFileSync('powershell.exe', ['-Command', 'Start-Sleep -Milliseconds 700'], { stdio: 'ignore' });
    }
  }
  throw new Error('Failed to dump UI hierarchy from emulator');
}

function findNode(nodes, { id, text, textContains, descContains, className } = {}) {
  return nodes.find((n) => {
    if (id && n.resourceId !== id && !n.resourceId.endsWith(`:id/${id}`)) return false;
    if (text !== undefined && n.text !== text) return false;
    if (textContains && !n.text.includes(textContains)) return false;
    if (descContains && !n.contentDesc.includes(descContains)) return false;
    if (className && n.className !== className) return false;
    return n.x2 > n.x1 && n.y2 > n.y1;
  });
}

function findAllNodes(nodes, { id, className, textContains } = {}) {
  return nodes.filter((n) => {
    if (id && n.resourceId !== id && !n.resourceId.endsWith(`:id/${id}`)) return false;
    if (className && n.className !== className) return false;
    if (textContains && !n.text.includes(textContains)) return false;
    return n.x2 > n.x1 && n.y2 > n.y1;
  });
}

function extractListTitles(nodes, listViewId) {
  const lv = listViewId
    ? findNode(nodes, { id: listViewId })
    : findNode(nodes, { className: 'android.widget.ListView' });
  const minY = lv ? lv.y1 : 0;
  const maxY = lv ? lv.y2 : 2400;
  return nodes.filter(
    (n) =>
      n.className === 'android.widget.TextView' &&
      n.text &&
      n.text.trim().length > 0 &&
      n.cy >= minY &&
      n.cy <= maxY &&
      n.resourceId.toLowerCase().includes('title')
  );
}

async function waitForNode(predicate, timeoutMs = 15000, pollMs = 450) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    const nodes = dumpUiNodes();
    const autofillNo = findNode(nodes, { id: 'android:id/autofill_save_no' });
    if (autofillNo) {
      await tapNode(autofillNo, 400);
      continue;
    }
    const hit = predicate(nodes);
    if (hit) return { node: hit, nodes };
    await sleep(pollMs);
  }
  const lastNodes = dumpUiNodes();
  throw new Error(
    `Timeout waiting for UI node. Visible: ${lastNodes
      .filter((n) => n.text || n.resourceId)
      .map((n) => `${n.resourceId}:${n.text}`)
      .slice(0, 25)
      .join(' | ')}`
  );
}

async function tapNode(n, waitMs = 600) {
  adb(['shell', 'input', 'tap', String(n.cx), String(n.cy)]);
  await sleep(waitMs);
}

async function scrollDown(durationMs = 450) {
  adb(['shell', 'input', 'swipe', '540', '1850', '540', '650', String(durationMs)]);
  await sleep(500);
}

async function scrollUp(durationMs = 450) {
  adb(['shell', 'input', 'swipe', '540', '700', '540', '1850', String(durationMs)]);
  await sleep(500);
}

async function scrollUntilNode(predicate, maxSwipes = 6, direction = 'down') {
  for (let i = 0; i <= maxSwipes; i++) {
    const nodes = dumpUiNodes();
    const hit = predicate(nodes);
    if (hit && hit.cy > 120 && hit.cy < 2260) return { node: hit, nodes };
    if (i < maxSwipes) {
      if (direction === 'down') await scrollDown();
      else await scrollUp();
    }
  }
  return null;
}

function escapeAdbText(s) {
  return String(s).replace(/ /g, '%s').replace(/([()<>|;&*~$"'`\\])/g, '\\$1');
}

async function clearAndType(node, value, hideIme = false) {
  await tapNode(node, 350);
  adb(['shell', 'input', 'keycombination', '113', '29']); // Ctrl+A
  adb(['shell', 'input', 'keyevent', '67']); // DEL
  await sleep(150);
  adb(['shell', 'input', 'text', escapeAdbText(value)]);
  await sleep(300);
  if (hideIme) {
    try { adb(['shell', 'input', 'keyevent', '111']); } catch {}
    await sleep(250);
  }
}

async function createQaUser(keys, label) {
  const email = `qa_p921_${label}_${Date.now()}_${crypto.randomBytes(2).toString('hex')}@yumie-qa.local`;
  const password = `QaP921Pass!${crypto.randomBytes(4).toString('hex')}9`;
  const created = await httpJson(`${AUTH}/admin/users`, {
    method: 'POST',
    headers: authHeaders(keys.service),
    body: { email, password, email_confirm: true, user_metadata: { display_name: `QA P921 ${label}` } },
  });
  assert.equal(created.status, 200, `createQaUser failed: ${created.raw}`);
  const sign = await httpJson(`${AUTH}/token?grant_type=password`, {
    method: 'POST',
    headers: authHeaders(keys.anon, keys.anon),
    body: { email, password },
  });
  assert.equal(sign.status, 200, `signIn QA user failed: ${sign.raw}`);
  return { id: created.data.id, email, password, jwt: sign.data.access_token };
}

async function deleteQaUserClean(keys, userId) {
  if (!userId) return;
  await httpJson(`${REST}/favorites?user_id=eq.${userId}`, { method: 'DELETE', headers: authHeaders(keys.service) }).catch(() => {});
  await httpJson(`${REST}/recipes?owner_id=eq.${userId}`, { method: 'DELETE', headers: authHeaders(keys.service) }).catch(() => {});
  try {
    const listed = await httpJson(`${STORAGE}/object/list/user-recipe-images`, {
      method: 'POST',
      headers: authHeaders(keys.service),
      body: { prefix: `users/${userId}`, limit: 100 },
    });
    if (Array.isArray(listed.data) && listed.data.length > 0) {
      const prefixes = listed.data.map((f) => `users/${userId}/${f.name}`);
      await httpJson(`${STORAGE}/object/user-recipe-images`, {
        method: 'DELETE',
        headers: authHeaders(keys.service),
        body: { prefixes },
      });
    }
  } catch {}
  await httpJson(`${AUTH}/admin/users/${userId}`, { method: 'DELETE', headers: authHeaders(keys.service) }).catch(() => {});
}

async function loginViaUi(email, password) {
  await waitForNode((ns) => findNode(ns, { id: 'layoutOpenAccountLogin' }) || findNode(ns, { id: 'etLoginEmail' }), 15000);
  await sleep(1200);
  for (let attempt = 0; attempt < 4; attempt++) {
    const cur = dumpUiNodes();
    if (findNode(cur, { id: 'etLoginEmail' })) break;
    const openEmailBtn =
      findNode(cur, { id: 'layoutOpenAccountLogin' }) ||
      findNode(cur, { text: 'Đăng nhập' });
    if (openEmailBtn) {
      await tapNode(openEmailBtn, 900);
    } else {
      await sleep(500);
    }
  }
  const { node: emailEt } = await waitForNode((ns) => findNode(ns, { id: 'etLoginEmail' }), 10000);
  await clearAndType(emailEt, email, false);
  const { node: passEt } = await waitForNode((ns) => findNode(ns, { id: 'etLoginPassword' }));
  await clearAndType(passEt, password, true);
  const { node: loginBtn } = await waitForNode((ns) => findNode(ns, { id: 'btnLoginAccount' }));
  await tapNode(loginBtn, 1200);
  await waitForNode((ns) => findNode(ns, { id: 'bottomNavigation' }), 20000);
}

async function pickFirstDevicePhoto() {
  for (let attempt = 0; attempt < 15; attempt++) {
    const pNodes = dumpUiNodes();
    const allowBtn = findNode(pNodes, { id: 'permission_allow_all_button' }) || findNode(pNodes, { id: 'permission_allow_button' });
    if (allowBtn) {
      await tapNode(allowBtn, 800);
      continue;
    }
    if (findNode(pNodes, { id: 'btnClearFormPhoto' })) {
      return true;
    }
    const inPicker = pNodes.some((n) => !n.resourceId.startsWith('com.example.yumie'));
    if (inPicker) {
      const thumb =
        findNode(pNodes, { descContains: 'Photo taken' }) ||
        findNode(pNodes, { descContains: 'Ảnh chụp' }) ||
        findNode(pNodes, { id: 'icon_thumb' }) ||
        pNodes.find(
          (n) =>
            !n.resourceId.startsWith('com.example.yumie') &&
            n.clickable &&
            n.y1 >= 900 &&
            n.y2 <= 2400 &&
            n.x2 - n.x1 >= 150 &&
            n.y2 - n.y1 >= 150
        );
      if (thumb) {
        await tapNode(thumb, 1200);
        const afterPick = dumpUiNodes();
        if (!findNode(afterPick, { id: 'btnClearFormPhoto' })) {
          const addBtn =
            findNode(afterPick, { textContains: 'Add' }) ||
            findNode(afterPick, { textContains: 'Chọn' }) ||
            findNode(afterPick, { textContains: 'Done' });
          if (addBtn && !addBtn.resourceId.startsWith('com.example.yumie')) {
            await tapNode(addBtn, 1000);
          }
        }
      }
    }
    await sleep(700);
  }
  const clearPhotoBtn = await waitForNode((ns) => findNode(ns, { id: 'btnClearFormPhoto' }), 8000);
  return Boolean(clearPhotoBtn?.node);
}

async function fillAndSaveRecipeFromAddEdit({ title, visibility = 'public', withPhoto = false, chanhText = 'Chanh' }) {
  let pickedPhoto = false;
  if (withPhoto) {
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'boxUploadPhoto' }), 10000)).node, 1400);
    pickedPhoto = await pickFirstDevicePhoto();
  }
  await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etRecipeName' }), 10000)).node, title, true);
  await tapNode((await scrollUntilNode((ns) => findNode(ns, { id: 'chipFormCatRice' }), 3, 'down')).node, 300);
  await clearAndType((await scrollUntilNode((ns) => findNode(ns, { id: 'etRecipePrepTime' }), 4, 'down')).node, '10', true);
  await clearAndType((await scrollUntilNode((ns) => findNode(ns, { id: 'etRecipeCookTime' }), 3, 'down')).node, '15', true);
  await clearAndType((await scrollUntilNode((ns) => findNode(ns, { id: 'etRecipeServings' }), 3, 'down')).node, '2', true);

  const ingNameNode = (await scrollUntilNode((ns) => findNode(ns, { id: 'actvRowIngName' }), 6, 'down')).node;
  await clearAndType(ingNameNode, chanhText, true);
  const ingQtyNode = (await scrollUntilNode((ns) => findNode(ns, { id: 'etRowIngQty' }), 3, 'down')).node;
  await clearAndType(ingQtyNode, '50 g', true);

  const stepNode = (await scrollUntilNode((ns) => findNode(ns, { id: 'etRowStepInstruction' }), 5, 'down')).node;
  await clearAndType(stepNode, 'Che bien mon an chuan bi va trinh bay ra dia.', true);

  const visNode =
    visibility === 'private'
      ? (await scrollUntilNode((ns) => findNode(ns, { id: 'rbFormVisPrivate' }), 4, 'down')).node
      : (await scrollUntilNode((ns) => findNode(ns, { id: 'rbFormVisPublic' }) || findNode(ns, { textContains: 'Công khai' }), 4, 'down')).node;
  await tapNode(visNode, 300);

  const submitBtn = await waitForNode((ns) => findNode(ns, { id: 'btnSubmitPending' }));
  await tapNode(submitBtn.node, 3200);
  return { pickedPhoto };
}

async function main() {
  const keys = loadKeys();
  const report = {
    executed_at: new Date().toISOString(),
    phase: '9.2.1',
    results: {},
    screenshots: [],
  };
  const record = (name, ok, detail) => {
    report.results[name] = { status: ok ? 'PASS' : 'FAIL', detail };
    console.log(`[${ok ? 'PASS' : 'FAIL'}] ${name}: ${typeof detail === 'string' ? detail : JSON.stringify(detail)}`);
    if (!ok) throw new Error(`Phase 9.2.1 Emulator E2E failed at ${name}: ${JSON.stringify(detail)}`);
  };
  const shot = (name) => {
    const p = saveShot(name);
    report.screenshots.push(path.basename(p));
    return p;
  };

  let qaA = null;
  let qaB = null;
  const pubRecipeBTitle = `[QA921] Cong Dong B ${Date.now()}`;
  const emuPublicATitle = `[QA921] Public A ${Date.now()}`;
  const emuPrivateATitle = `[QA921] Private A ${Date.now()}`;

  try {
    // Đảm bảo baseline sạch trước khi chạy E2E & tắt IME tối ưu
    adb(['logcat', '-c']);
    adb(['shell', 'pm', 'clear', 'com.example.yumie']);
    await sleep(500);

    const ingRes = await httpJson(`${REST}/ingredients?select=id&name=eq.Chanh&limit=1`, {
      headers: authHeaders(keys.anon, keys.anon),
    });
    const chanhId = ingRes.data[0].id;
    qaA = await createQaUser(keys, 'A');
    qaB = await createQaUser(keys, 'B');

    // 1. Khởi động app, đăng nhập tài khoản A & kiểm tra BottomNavigationView 4 tab
    adb(['shell', 'am', 'start', '-n', 'com.example.yumie/.activities.SplashActivity']);
    await loginViaUi(qaA.email, qaA.password);
    await waitForNode((ns) => findNode(ns, { id: 'layoutHomeHeader' }), 15000);

    const navNodes = dumpUiNodes();
    const tabHome = findNode(navNodes, { id: 'nav_home' });
    const tabExplore = findNode(navNodes, { id: 'nav_explore' });
    const tabCommunity = findNode(navNodes, { id: 'nav_community' });
    const tabProfile = findNode(navNodes, { id: 'nav_profile' });
    const oldAddTab = findNode(navNodes, { id: 'nav_add_recipe' });
    record(
      'nav_four_tabs_without_add_tab',
      Boolean(tabHome && tabExplore && tabCommunity && tabProfile) && !oldAddTab,
      {
        tabsPresent: [Boolean(tabHome), Boolean(tabExplore), Boolean(tabCommunity), Boolean(tabProfile)],
        oldAddTabAbsent: !oldAddTab,
      }
    );

    // 2. CommunityFragment: Empty state (khi Cloud chưa có bài Public của user nào) & nút '+' -> AddEdit -> Back giữ đúng tab
    await tapNode(tabCommunity, 1400);
    await waitForNode((ns) => findNode(ns, { id: 'layoutCommunityEmpty' }), 15000);
    const commEmptyNodes = dumpUiNodes();
    const hasCommTitle = Boolean(findNode(commEmptyNodes, { id: 'tvCommunityTitle', text: 'Cộng đồng' }));
    const hasEmptyCta = Boolean(findNode(commEmptyNodes, { id: 'btnCommunityEmptyAdd', text: 'Thêm món' }));
    shot('07_community_empty_light');

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnCommunityAdd' }))).node, 900);
    await waitForNode((ns) => findNode(ns, { id: 'etRecipeName' }), 10000);
    const addNodes = dumpUiNodes();
    const noBottomInAdd = !findNode(addNodes, { id: 'bottomNavigation' });
    adb(['shell', 'input', 'keyevent', '4']); // Back
    await waitForNode((ns) => findNode(ns, { id: 'tvCommunityTitle' }), 10000);
    const afterBackComm = findNode(dumpUiNodes(), { id: 'layoutCommunityEmpty' });
    record(
      'community_empty_state_and_add_back_preserves_tab',
      hasCommTitle && hasEmptyCta && noBottomInAdd && Boolean(afterBackComm),
      { hasCommTitle, hasEmptyCta, noBottomInAdd, preservedCommunityTab: Boolean(afterBackComm) }
    );

    // 3. Mở Explore -> chọn 3 món Wiki để thích -> quay về Home kiểm tra Horizontal Grid Favorites (~2 card, vuốt ngang thẻ thứ 3, nhấn tim bỏ thích + đồng bộ FavoritesActivity)
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_explore' }))).node, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'tvExploreTitle' }), 10000);

    const exploreNodes0 = dumpUiNodes();
    const exploreSearchPrompt = findNode(exploreNodes0, { id: 'tvExploreSearchPrompt' });
    const exploreModeHdr = findNode(exploreNodes0, { id: 'tvExploreModeHeader' });
    const exploreSuggestionsHidden = !findNode(exploreNodes0, { id: 'lvExploreSuggestions' });
    const exploreFeedHidden = !findNode(exploreNodes0, { id: 'tvFeedAuthorName' });
    await waitForNode((ns) => extractListTitles(ns).length >= 3, 15000);
    shot('05_explore_default_light');

    // Thu thập tên món từ Explore để check phân trang > 10 món
    const exploreFirstPageTitles = new Set(extractListTitles(dumpUiNodes()).map((n) => n.text));
    const exploreAllTitles = new Set(exploreFirstPageTitles);
    for (let s = 0; s < 5; s++) {
      await scrollDown(450);
      await sleep(700);
      for (const n of extractListTitles(dumpUiNodes())) {
        exploreAllTitles.add(n.text);
      }
    }

    // Filter trên Explore -> Bún/Phở/Mì/Cháo & kiểm tra giữ nguyên trạng thái khi mở chi tiết rồi quay lại
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnExploreFilters' }))).node, 800);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'chipFilterCatNoodles' }), 10000)).node, 400);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnFilterConfirm' }))).node, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'tvExploreModeHeader' }), 10000);
    const filteredHeader = findNode(dumpUiNodes(), { id: 'tvExploreModeHeader' })?.text || '';
    shot('06_explore_filtered_light');

    // Mở lần lượt 3 món khác nhau trong Explore, bấm Favorite rồi quay lại
    const favoritedTitles = [];
    for (let idx = 0; idx < 3; idx++) {
      const cardNodes = extractListTitles(dumpUiNodes());
      const targetCard = cardNodes[Math.min(idx, cardNodes.length - 1)];
      assert.ok(targetCard, `Expected recipe card at index ${idx} in Explore`);
      favoritedTitles.push(targetCard.text);
      await tapNode(targetCard, 1100);
      const { node: favBtn } = await waitForNode((ns) => findNode(ns, { id: 'btnDetailFavorite' }), 12000);
      await tapNode(favBtn, 900);
      await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnDetailBack' }))).node, 700);
    }

    // Kiểm tra Explore giữ nguyên filtered header sau khi mở Detail quay lại
    const afterDetailHeader = findNode(dumpUiNodes(), { id: 'tvExploreModeHeader' })?.text || '';
    record(
      'explore_restored_default_pagination_filter_and_state_retention',
      exploreSearchPrompt?.className === 'android.widget.TextView' &&
        exploreModeHdr?.text === 'Tất cả món ăn' &&
        exploreSuggestionsHidden &&
        exploreFeedHidden &&
        exploreAllTitles.size > exploreFirstPageTitles.size &&
        exploreAllTitles.size >= 8 &&
        filteredHeader.length > 0 &&
        afterDetailHeader === filteredHeader,
      {
        defaultHeader: exploreModeHdr?.text,
        firstPageCount: exploreFirstPageTitles.size,
        scrolledTotalCount: exploreAllTitles.size,
        filteredHeader,
        preservedAfterDetail: afterDetailHeader === filteredHeader,
      }
    );

    // Reset filter trên Explore để sạch cho lần kiểm tra kế tiếp
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnExploreFilters' }))).node, 800);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnFilterReset' }), 10000)).node, 300);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnFilterConfirm' }))).node, 1000);

    // 4. HomeFragment: thanh tìm kiếm không nhập liệu trực tiếp, KHÔNG có btnHomeFilter, Favorites RecyclerView ngang ~2 card đồng đều + vuốt ngang + tim đồng bộ
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_home' }))).node, 1400);
    await scrollUp();
    await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }), 10000);
    await waitForNode((ns) => findAllNodes(ns, { id: 'tvFavCardTitle' }).length >= 2, 15000);

    const homeNodes = dumpUiNodes();
    const homeSearchPrompt = findNode(homeNodes, { id: 'tvHomeSearchPrompt' });
    const homeFilterGone = !findNode(homeNodes, { id: 'btnHomeFilter' });
    const rvFav = findNode(homeNodes, { id: 'rvHomeFavorites' });
    const favCardsInitial = findAllNodes(homeNodes, { id: 'tvFavCardTitle' });
    const card0Box = favCardsInitial[0];
    const card1Box = favCardsInitial[1];
    const uniformWidthDiff = card0Box && card1Box ? Math.abs((card0Box.x2 - card0Box.x1) - (card1Box.x2 - card1Box.x1)) : 999;
    shot('01_home_favorites_horizontal_light');

    // Vuốt ngang bên trong rvHomeFavorites để kiểm tra card thứ 3 hiện ra
    const seenFavTitles = new Set(favCardsInitial.map((c) => c.text));
    if (rvFav) {
      adb(['shell', 'input', 'swipe', '880', String(rvFav.cy), '200', String(rvFav.cy), '400']);
      await sleep(500);
      for (const c of findAllNodes(dumpUiNodes(), { id: 'tvFavCardTitle' })) {
        seenFavTitles.add(c.text);
      }
    }

    // Nhấn tim bỏ thích 1 món ngay trên Home Horizontal Grid & kiểm tra đồng bộ FavoritesActivity
    const heartBtns = findAllNodes(dumpUiNodes(), { id: 'btnFavCardHeart' });
    assert.ok(heartBtns.length >= 1, 'Expected btnFavCardHeart in Home horizontal grid');
    await tapNode(heartBtns[0], 1000);

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'tvSeeAllHomeFavorites' }))).node, 1200);
    await waitForNode((ns) => findNode(ns, { id: 'btnFavoritesBack' }), 10000);
    const favActCountAfterUnfav = extractListTitles(dumpUiNodes()).length;
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnFavoritesBack' }))).node, 700);

    record(
      'home_search_non_editable_no_filter_and_horizontal_favorites_grid',
      homeSearchPrompt?.className === 'android.widget.TextView' &&
        homeFilterGone &&
        Boolean(rvFav) &&
        favCardsInitial.length >= 2 &&
        uniformWidthDiff <= 6 &&
        seenFavTitles.size === 3 &&
        favActCountAfterUnfav === 2,
      {
        homeSearchNonEditable: homeSearchPrompt?.className === 'android.widget.TextView',
        homeFilterRemoved: homeFilterGone,
        initialVisibleCards: favCardsInitial.length,
        uniformWidthDiffPx: uniformWidthDiff,
        swipedUniqueFavTitles: Array.from(seenFavTitles),
        favoritesActivitySyncedCount: favActCountAfterUnfav,
      }
    );

    // 5. SearchActivity: mở từ Home search bar -> Default (no filter, 8 categories Grid) -> Typing suggestions -> Submit -> Results + Filter -> Clear/Back -> History dedupe/top/delete-1/clear-all -> Category click -> Back -> Caller tab
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }))).node, 900);
    await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }), 10000);

    const searchDef0 = dumpUiNodes();
    const noBottomInSearch = !findNode(searchDef0, { id: 'bottomNavigation' });
    const filterHiddenDefault = !findNode(searchDef0, { id: 'layoutSearchFilterRow' });
    // Thu thập đủ 8 danh mục trong GridView
    const foundCats = new Set();
    const collectCats = (ns) => {
      for (const c of findAllNodes(ns, { id: 'tvCatGridLabel' })) {
        if (c.text) foundCats.add(c.text);
      }
    };
    collectCats(searchDef0);
    await scrollDown(350);
    collectCats(dumpUiNodes());
    await scrollUp(350);

    // Gõ nhanh "c" -> "ca" -> "pho" để kiểm tra gợi ý debounce không lưu từ khóa dở dang & ẩn filter
    const etQuery = (await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node;
    await clearAndType(etQuery, 'c', false);
    await sleep(120);
    await clearAndType(etQuery, 'pho', true);
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchSuggestionsContainer' }) && findAllNodes(ns, { id: 'tvSuggestionText' }).length >= 1, 10000);
    const suggNodes = dumpUiNodes();
    const filterHiddenTyping = !findNode(suggNodes, { id: 'layoutSearchFilterRow' });
    const suggCount = findAllNodes(suggNodes, { id: 'tvSuggestionText' }).length;
    shot('03_search_suggestions_light');

    // Nhấn gợi ý đầu tiên -> chuyển RESULTS, hiện filter row, kết quả thật
    await tapNode(findAllNodes(suggNodes, { id: 'tvSuggestionText' })[0], 1400);
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchFilterRow' }) && findNode(ns, { id: 'lvSearchResults' }), 10000);
    shot('04_search_results_filter_light');

    // Clear nút X -> quay lại DEFAULT, lịch sử có mục đầu tiên; thử tìm "bun" rồi tìm lại mục cũ để test lên đầu (dedupe)
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnSearchClear' }))).node, 800);
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchHistorySection' }), 8000);
    const hist1 = findAllNodes(dumpUiNodes(), { id: 'tvHistoryKeyword' }).map((n) => n.text);

    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node, 'bun', false);
    adb(['shell', 'input', 'keyevent', '66']); // KEYCODE_ENTER
    await waitForNode((ns) => findNode(ns, { id: 'lvSearchResults' }), 10000);
    adb(['shell', 'input', 'keyevent', '4']); // Back -> Results ve Default
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchHistorySection' }), 8000);

    // Nhấn lại từ khóa lịch sử cũ -> kết quả -> Back -> xác nhận nó được đưa lên đầu & không trùng lặp
    const histItemsBeforeRe = findAllNodes(dumpUiNodes(), { id: 'tvHistoryKeyword' });
    const olderKw = histItemsBeforeRe[histItemsBeforeRe.length - 1]?.text;
    assert.ok(olderKw, 'Expected second history keyword');
    await tapNode(histItemsBeforeRe[histItemsBeforeRe.length - 1], 1200);
    await waitForNode((ns) => findNode(ns, { id: 'lvSearchResults' }), 10000);
    adb(['shell', 'input', 'keyevent', '4']); // Back -> Default
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchHistorySection' }), 8000);

    const histPromoted = findAllNodes(dumpUiNodes(), { id: 'tvHistoryKeyword' }).map((n) => n.text);
    const dedupedAndPromoted = histPromoted[0] === olderKw && histPromoted.filter((t) => t === olderKw).length === 1;
    const partialSkipped = !histPromoted.includes('c') && !histPromoted.includes('ca');
    shot('02_search_default_history_grid_light');

    // Xóa 1 mục & Clear All
    await tapNode(findAllNodes(dumpUiNodes(), { id: 'btnHistoryDeleteItem' })[0], 600);
    const afterDeleteOne = findAllNodes(dumpUiNodes(), { id: 'tvHistoryKeyword' }).length;
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnSearchHistoryClearAll' }))).node, 600);
    const historyHiddenAfterClear = !findNode(dumpUiNodes(), { id: 'layoutSearchHistorySection' });

    // Click Category Grid ("Bún/Phở/Mì/Cháo") -> RESULTS (phân trang >10 món!) -> Back -> Default -> Back -> Home
    const catNoodlesCell = await scrollUntilNode((ns) => findNode(ns, { id: 'tvCatGridLabel', textContains: 'Bún' }), 3, 'down');
    assert.ok(catNoodlesCell, 'Expected Noodles category cell in SearchActivity');
    await tapNode(catNoodlesCell.node, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'lvSearchResults' }), 10000);
    const resPage1 = new Set(extractListTitles(dumpUiNodes(), 'lvSearchResults').map((x) => x.text));
    const resAll = new Set(resPage1);
    for (let s = 0; s < 5; s++) {
      await scrollDown(450);
      await sleep(700);
      for (const n of extractListTitles(dumpUiNodes(), 'lvSearchResults')) {
        resAll.add(n.text);
      }
    }
    adb(['shell', 'input', 'keyevent', '4']); // Results -> Default
    await waitForNode((ns) => findNode(ns, { id: 'scrollSearchDefault' }), 8000);
    adb(['shell', 'input', 'keyevent', '4']); // Default -> MainActivity (Home)
    await waitForNode((ns) => findNode(ns, { id: 'layoutHomeHeader' }), 10000);

    record(
      'search_activity_full_state_machine_history_categories_pagination',
      noBottomInSearch &&
        filterHiddenDefault &&
        foundCats.size === 8 &&
        filterHiddenTyping &&
        suggCount >= 1 &&
        dedupedAndPromoted &&
        partialSkipped &&
        afterDeleteOne < histPromoted.length &&
        historyHiddenAfterClear &&
        resAll.size > resPage1.size &&
        resAll.size >= 8,
      {
        noBottomInSearch,
        filterHiddenDefault,
        categoriesCount: foundCats.size,
        categories: Array.from(foundCats),
        suggCount,
        hist1,
        histPromoted,
        dedupedAndPromoted,
        partialSkipped,
        afterDeleteOne,
        historyHiddenAfterClear,
        catPaginatedCount: resAll.size,
      }
    );

    // Thêm 1 từ khóa lịch sử cho Account A để kiểm tra cách ly Account A vs Account B ở cuối E2E
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }))).node, 800);
    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node, 'Mon rieng A', false);
    adb(['shell', 'input', 'keyevent', '66']);
    await waitForNode((ns) => findNode(ns, { id: 'layoutSearchFilterRow' }), 10000);
    adb(['shell', 'input', 'keyevent', '4']);
    await waitForNode((ns) => findNode(ns, { id: 'scrollSearchDefault' }), 8000);
    adb(['shell', 'input', 'keyevent', '4']);
    await waitForNode((ns) => findNode(ns, { id: 'bottomNavigation' }), 8000);

    // 6. CommunityFragment Populated Feed: seed Public bài B + tạo Public bài A có ảnh qua '+', Private bài A không lộ, chuyển Public->Private biến mất khỏi Community & đồng bộ tim
    const seedPubB = await httpJson(`${REST}/rpc/user_save_recipe`, {
      method: 'POST',
      headers: authHeaders(keys.anon, qaB.jwt),
      body: {
        p_title: pubRecipeBTitle,
        p_description: 'Mon cong dong public tu tai khoan B cho Phase 9.2.1.',
        p_status: 'published',
        p_visibility: 'public',
        p_category: 'com',
        p_prep_minutes: 5,
        p_cook_minutes: 10,
        p_servings: 2,
        p_difficulty: 'de',
        p_meal_types: ['trua'],
        p_dish_type: 'mon_man',
        p_ingredients: [{ ingredient_id: chanhId, quantity_text: '1 qua' }],
        p_steps: [{ title: 'Buoc 1', instruction: 'Nau com thom ngon va don len ban.' }],
      },
    });
    assert.equal(seedPubB.status, 200, `seedPubB failed: ${seedPubB.raw}`);

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_community' }))).node, 1500);
    await waitForNode((ns) => findNode(ns, { textContains: pubRecipeBTitle }), 15000);

    // Tạo bài Public có ảnh thật từ dấu '+' Community
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnCommunityAdd' }))).node, 1000);
    const { pickedPhoto } = await fillAndSaveRecipeFromAddEdit({
      title: emuPublicATitle,
      visibility: 'public',
      withPhoto: true,
    });
    await waitForNode((ns) => findNode(ns, { id: 'lvCommunityFeed' }), 15000);
    // Tạo thêm 1 bài Private từ '+' Community -> xác nhận KHÔNG xuất hiện trên Community
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnCommunityAdd' }))).node, 1000);
    await fillAndSaveRecipeFromAddEdit({
      title: emuPrivateATitle,
      visibility: 'private',
      withPhoto: false,
    });
    await waitForNode((ns) => findNode(ns, { id: 'tvCommunityTitle' }), 15000);
    // Kéo xuống nhẹ để swipe-refresh Community đảm bảo tải mới nhất
    await scrollUp(500);
    await sleep(1500);
    await waitForNode((ns) => findNode(ns, { textContains: emuPublicATitle }) || findNode(ns, { textContains: pubRecipeBTitle }), 15000);
    const commFeedNodes = dumpUiNodes();
    const hasPublicB = Boolean(findNode(commFeedNodes, { textContains: pubRecipeBTitle }));
    const privateHiddenInComm = !findNode(commFeedNodes, { textContains: emuPrivateATitle });
    const hasViewRecipeBtn = Boolean(findNode(commFeedNodes, { id: 'tvFeedViewRecipe' }) || findNode(commFeedNodes, { textContains: 'Xem công thức' }));
    shot('08_community_populated_light');

    // Mở bài B từ Community -> thích -> quay lại Home & kiểm tra đồng bộ tim
    await tapNode(findNode(commFeedNodes, { textContains: pubRecipeBTitle }), 1200);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnDetailFavorite' }), 10000)).node, 900);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnDetailBack' }))).node, 700);

    // Kiểm tra bài Private không xuất hiện trên SearchActivity
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_explore' }))).node, 900);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutExploreSearch' }))).node, 800);
    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node, 'Private A', false);
    adb(['shell', 'input', 'keyevent', '66']);
    await sleep(1600);
    const privateHiddenInSearch = !findNode(dumpUiNodes(), { textContains: emuPrivateATitle });
    adb(['shell', 'input', 'keyevent', '4']);
    await waitForNode((ns) => findNode(ns, { id: 'scrollSearchDefault' }), 8000);
    adb(['shell', 'input', 'keyevent', '4']);
    await waitForNode((ns) => findNode(ns, { id: 'bottomNavigation' }), 8000);

    // Kiểm tra Home Favorites đồng bộ sau khi thích bài Public B từ Community
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_home' }))).node, 1200);
    await scrollUp();
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'tvSeeAllHomeFavorites' }))).node, 1200);
    const syncedPubBFavInList = Boolean(await scrollUntilNode((ns) => findNode(ns, { textContains: pubRecipeBTitle }), 3, 'down'));
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnFavoritesBack' }))).node, 700);

    // Chuyển bài Public A -> Private trong MyRecipes -> Detail & kiểm tra biến mất khỏi Community
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 900);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'menuMyRecipes' }))).node, 1200);
    const myPubCard = await scrollUntilNode((ns) => findNode(ns, { textContains: emuPublicATitle }), 3, 'down');
    assert.ok(myPubCard, `Expected ${emuPublicATitle} in MyRecipesActivity`);
    await tapNode(myPubCard.node, 1500);
    const toggleBtn = (await scrollUntilNode((ns) => findNode(ns, { id: 'btnDetailOwnerToggleVisibility' }), 4, 'down')).node;
    await tapNode(toggleBtn, 600);
    const dlgBtn1 = findNode(dumpUiNodes(), { id: 'android:id/button1' });
    if (dlgBtn1) await tapNode(dlgBtn1, 1500);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnDetailBack' }))).node, 700);
    const backMy = findNode(dumpUiNodes(), { id: 'btnMyRecipesBack' });
    if (backMy) await tapNode(backMy, 700);

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_community' }))).node, 1200);
    await scrollUp(500);
    await sleep(2000);
    await waitForNode((ns) => findNode(ns, { id: 'lvCommunityFeed' }), 10000);
    const publicARemovedAfterPrivate = !findNode(dumpUiNodes(), { textContains: emuPublicATitle });

    record(
      'community_feed_public_private_photo_sync_and_removal',
      pickedPhoto &&
        hasPublicB &&
        privateHiddenInComm &&
        hasViewRecipeBtn &&
        privateHiddenInSearch &&
        syncedPubBFavInList &&
        publicARemovedAfterPrivate,
      {
        pickedPhoto,
        hasPublicB,
        privateHiddenInComm,
        hasViewRecipeBtn,
        privateHiddenInSearch,
        syncedPubBFavInList,
        publicARemovedAfterPrivate,
      }
    );

    // 7. Dark Mode trên toàn bộ các màn hình mới/sửa (Home Favorites, Explore, Community, SearchActivity Default)
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 900);
    const darkSw = (await scrollUntilNode((ns) => findNode(ns, { id: 'switchProfileThemeDark' }), 4, 'down')).node;
    if (!darkSw.checked) await tapNode(darkSw, 2000);
    await waitForNode((ns) => findNode(ns, { id: 'bottomNavigation' }), 10000);
    const uiModeDump = adb(['shell', 'dumpsys', 'uimode']);
    const darkOn = uiModeDump.includes('mNightMode=YES') || (findNode(dumpUiNodes(), { id: 'switchProfileThemeDark' })?.checked === true);

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_home' }))).node, 1200);
    await scrollUp();
    await sleep(600);
    shot('09a_dark_home_favorites');

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_explore' }))).node, 1200);
    await sleep(600);
    shot('09b_dark_explore');

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_community' }))).node, 1200);
    await sleep(600);
    shot('09c_dark_community');

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_home' }))).node, 900);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }))).node, 900);
    await waitForNode((ns) => findNode(ns, { id: 'scrollSearchDefault' }), 8000);
    shot('09d_dark_search_default');
    adb(['shell', 'input', 'keyevent', '4']); // quay lại MainActivity
    await waitForNode((ns) => findNode(ns, { id: 'bottomNavigation' }), 8000);

    // Tắt Dark Mode trả về Light cleanly
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 900);
    const darkSwOff = (await scrollUntilNode((ns) => findNode(ns, { id: 'switchProfileThemeDark' }), 4, 'down')).node;
    if (darkSwOff.checked) await tapNode(darkSwOff, 1500);
    record('dark_mode_across_refined_screens', darkOn, { nightModeLine: uiModeDump.split('\n').find((l) => l.includes('mNightMode'))?.trim() || 'checked' });

    // 8. AccountInfo + Xóa tài khoản A (re-auth + xóa sạch DB/Storage/Auth) -> Đăng nhập B xác nhận lịch sử tìm kiếm A hoàn toàn bị xóa/cách ly!
    await tapNode((await scrollUntilNode((ns) => findNode(ns, { id: 'menuAccountInfo' }), 4, 'up')).node, 1000);
    await clearAndType((await scrollUntilNode((ns) => findNode(ns, { id: 'etAccountPhone' }), 3, 'down')).node, '0912345678', true);
    await tapNode((await scrollUntilNode((ns) => findNode(ns, { id: 'btnAccountUpdate' }), 3, 'down')).node, 700);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1' }), 8000)).node, 1800);

    await tapNode((await scrollUntilNode((ns) => findNode(ns, { id: 'btnAccountDelete' }), 4, 'down')).node, 700);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1' }))).node, 1000);
    await clearAndType((await waitForNode((ns) => findNode(ns, { className: 'android.widget.EditText' }), 10000)).node, qaA.password, false);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1' }))).node, 3000);

    // Quay về Splash/Login -> Đăng nhập lại bằng Account B -> mở SearchActivity kiểm tra lịch sử A không còn/không rò rỉ
    await waitForNode((ns) => findNode(ns, { id: 'layoutOpenAccountLogin' }) || findNode(ns, { id: 'etLoginEmail' }), 25000);
    const qaAGetAfter = await httpJson(`${AUTH}/admin/users/${qaA.id}`, { headers: authHeaders(keys.service) });
    assert.equal(qaAGetAfter.status, 404, `Expected QA A deleted in auth.users, got ${qaAGetAfter.status}`);

    await loginViaUi(qaB.email, qaB.password);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }))).node, 900);
    await waitForNode((ns) => findNode(ns, { id: 'scrollSearchDefault' }), 8000);
    const bHistoryHasA = Boolean(findNode(dumpUiNodes(), { textContains: 'Mon rieng A' }));
    const logcatErrors = adb(['logcat', '-d', '-s', 'AndroidRuntime:E']).trim();
    const fatalCrashes = logcatErrors.includes('FATAL EXCEPTION');

    record(
      'account_deletion_and_per_account_history_isolation',
      qaAGetAfter.status === 404 && !bHistoryHasA && !fatalCrashes,
      {
        qaADeletedAuthStatus: qaAGetAfter.status,
        bHistoryLeakedA: bHistoryHasA,
        fatalCrashes,
      }
    );

    fs.writeFileSync(OUT_REPORT, JSON.stringify(report, null, 2), 'utf8');
    console.log('LIVE_PHASE921_EMULATOR_E2E_PASS');
  } finally {
    await deleteQaUserClean(keys, qaA?.id).catch(() => {});
    await deleteQaUserClean(keys, qaB?.id).catch(() => {});
    try { adb(['shell', 'pm', 'clear', 'com.example.yumie']); } catch {}
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});

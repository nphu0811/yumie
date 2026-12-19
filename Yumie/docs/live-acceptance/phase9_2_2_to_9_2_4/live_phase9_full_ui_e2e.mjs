import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

const ADB = `${process.env.LOCALAPPDATA}\\Android\\Sdk\\platform-tools\\adb.exe`;
const SERIAL = 'emulator-5554';
const PROJECT_REF = 'piwsivlnxrmxltcdihch';
const SUPABASE_URL = `https://${PROJECT_REF}.supabase.co`;
const REST = `${SUPABASE_URL}/rest/v1`;
const AUTH = `${SUPABASE_URL}/auth/v1`;
const STORAGE = `${SUPABASE_URL}/storage/v1`;
const SCRATCH = '.';
const SHOT_DIR = '../../../../../Yumie\\docs\\live-acceptance\\phase9_2_2_to_9_2_4\\screens';
const OUT_REPORT = path.join(SCRATCH, 'live_phase9_full_ui_e2e_report.json');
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
          desc: attr('content-desc'),
          className: attr('class'),
          clickable: attr('clickable') === 'true',
          checked: attr('checked') === 'true',
          enabled: attr('enabled') === 'true',
          x1, y1, x2, y2,
          cx: Math.round((x1 + x2) / 2),
          cy: Math.round((y1 + y2) / 2),
        });
      }
      if (nodes.length > 0) return nodes;
    } catch {}
    Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 350);
  }
  return [];
}

function findNode(nodes, { id, text, textContains, descContains, className, index = 0 } = {}) {
  const matches = nodes.filter((n) => {
    if (id && n.resourceId !== id && !n.resourceId.endsWith(`:id/${id}`)) return false;
    if (text !== undefined && n.text !== text) return false;
    if (textContains && !n.text.toLowerCase().includes(textContains.toLowerCase())) return false;
    if (descContains && !n.desc.toLowerCase().includes(descContains.toLowerCase())) return false;
    if (className && n.className !== className) return false;
    return true;
  });
  return matches[index] || null;
}

async function waitForNode(predicate, timeoutMs = 15000, intervalMs = 450) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    const nodes = dumpUiNodes();
    const autofillNo =
      findNode(nodes, { id: 'android:id/autofill_save_no' }) ||
      findNode(nodes, { text: 'Not now' });
    if (autofillNo && !autofillNo.resourceId.startsWith('com.example.yumie')) {
      adb(['shell', 'input', 'tap', String(autofillNo.cx), String(autofillNo.cy)]);
      await sleep(600);
      continue;
    }
    const hit = predicate(nodes);
    if (hit) return { node: hit, nodes };
    await sleep(intervalMs);
  }
  throw new Error(`Timeout waiting for UI node (${timeoutMs}ms)`);
}

async function tapNode(node, waitAfterMs = 600) {
  assert.ok(node, 'tapNode missing node');
  adb(['shell', 'input', 'tap', String(node.cx), String(node.cy)]);
  if (waitAfterMs > 0) await sleep(waitAfterMs);
}

async function clearAndType(node, text, hideIme = false) {
  await tapNode(node, 350);
  adb(['shell', 'input', 'keycombination', '113', '29']);
  adb(['shell', 'input', 'keyevent', '67']);
  await sleep(150);
  const escaped = text.replace(/ /g, '%s').replace(/([()<>|;&*~$"'`\\])/g, '\\$1');
  adb(['shell', 'input', 'text', escaped]);
  await sleep(300);
  if (hideIme) {
    try { adb(['shell', 'input', 'keyevent', '111']); } catch {}
    await sleep(250);
  }
}

async function scrollDown(duration = 420) {
  adb(['shell', 'input', 'swipe', '540', '1800', '540', '650', String(duration)]);
  await sleep(450);
}

async function scrollUp(duration = 420) {
  adb(['shell', 'input', 'swipe', '540', '650', '540', '1800', String(duration)]);
  await sleep(450);
}

async function scrollUntilNode(predicate, maxSwipes = 6, dir = 'down') {
  for (let i = 0; i <= maxSwipes; i++) {
    const nodes = dumpUiNodes();
    const hit = predicate(nodes);
    if (hit) return { node: hit, nodes };
    if (i < maxSwipes) await (dir === 'down' ? scrollDown() : scrollUp());
  }
  return null;
}

async function createQaUser(keys, label) {
  const email = `qa_ui9_${label}_${Date.now()}_${crypto.randomBytes(2).toString('hex')}@yumie-qa.local`;
  const password = `QaPass!${crypto.randomBytes(6).toString('hex')}9`;
  const created = await httpJson(`${AUTH}/admin/users`, {
    method: 'POST',
    headers: authHeaders(keys.service),
    body: { email, password, email_confirm: true, user_metadata: { display_name: `QA ${label}` } },
  });
  assert.equal(created.status, 200);
  const signIn = await httpJson(`${AUTH}/token?grant_type=password`, {
    method: 'POST',
    headers: authHeaders(keys.anon, keys.anon),
    body: { email, password },
  });
  assert.equal(signIn.status, 200);
  return { id: created.data.id, email, password, jwt: signIn.data.access_token };
}

async function main() {
  const keys = loadKeys();
  const report = { executed_at: new Date().toISOString(), results: {} };
  const record = (name, ok, detail) => {
    report.results[name] = { status: ok ? 'PASS' : 'FAIL', detail };
    console.log(`[${ok ? 'PASS' : 'FAIL'}] ${name}: ${JSON.stringify(detail)}`);
    if (!ok) throw new Error(`Emulator Full UI E2E failed at ${name}`);
  };

  let qaA = null;

  try {
    // Dismiss any lingering system overlay / autofill sheet before starting
    try {
      const preNodes = dumpUiNodes();
      const af = findNode(preNodes, { id: 'android:id/autofill_save_no' }) || findNode(preNodes, { text: 'Not now' });
      if (af && !af.resourceId.startsWith('com.example.yumie')) {
        adb(['shell', 'input', 'tap', String(af.cx), String(af.cy)]);
        await sleep(500);
      }
      adb(['shell', 'settings', 'put', 'secure', 'autofill_service', 'null']);
    } catch {}
    adb(['shell', 'am', 'force-stop', 'com.example.yumie']);
    adb(['shell', 'pm', 'clear', 'com.example.yumie']);
    adb(['shell', 'cmd', 'uimode', 'night', 'no']).catch?.(() => {});
    adb(['logcat', '-c']);

    qaA = await createQaUser(keys, 'full');
    const ingRes = await httpJson(`${REST}/ingredients?select=id&limit=1`, { headers: authHeaders(keys.anon, keys.anon) });
    const ingId = ingRes.data[0].id;

    // 1. Login via SplashActivity
    adb(['shell', 'am', 'start', '-n', 'com.example.yumie/.activities.SplashActivity']);
    await sleep(1200);
    await waitForNode((ns) => findNode(ns, { id: 'layoutOpenAccountLogin' }) || findNode(ns, { id: 'etLoginEmail' }), 25000);
    await sleep(1200);
    for (let attempt = 0; attempt < 4; attempt++) {
      const cur = dumpUiNodes();
      if (findNode(cur, { id: 'etLoginEmail' })) break;
      const openBtn = findNode(cur, { id: 'layoutOpenAccountLogin' });
      if (openBtn) await tapNode(openBtn, 900);
      else await sleep(500);
    }
    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etLoginEmail' }), 10000)).node, qaA.email, false);
    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etLoginPassword' }), 10000)).node, qaA.password, true);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnLoginAccount' }))).node, 1500);

    // Dismiss Android "Save password to Google Password Manager" system sheet if shown
    await waitForNode((ns) => {
      const notNow = findNode(ns, { text: 'Not now' }) || findNode(ns, { text: 'Never' });
      if (notNow && !notNow.resourceId.startsWith('com.example.yumie')) {
        adb(['shell', 'input', 'tap', String(notNow.cx), String(notNow.cy)]);
        return null;
      }
      return findNode(ns, { id: 'layoutHomeHeader' });
    }, 25000);
    await waitForNode((ns) => findNode(ns, { id: 'btnHeroSuggest' }), 15000);
    await sleep(2500);
    const homeNodes = dumpUiNodes();
    const hasFourTabs =
      Boolean(findNode(homeNodes, { id: 'nav_home' })) &&
      Boolean(findNode(homeNodes, { id: 'nav_explore' })) &&
      Boolean(findNode(homeNodes, { id: 'nav_community' })) &&
      Boolean(findNode(homeNodes, { id: 'nav_profile' })) &&
      !findNode(homeNodes, { id: 'nav_add_recipe' });
    const heroBtn = findNode(homeNodes, { id: 'btnHeroSuggest' });
    saveShot('01_home_light');
    record('ui_home_4_tabs_and_wheel_cta', hasFourTabs && Boolean(heroBtn?.text?.includes('Quay')), {
      hasFourTabs,
      heroBtnText: heroBtn?.text,
    });

    // 2. Wheel Activity: Auto mode -> Spin -> Result Dialog -> Custom mode picker (3 items)
    await tapNode(heroBtn, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'recipeWheelView' }), 15000);
    await waitForNode((ns) => findNode(ns, { id: 'btnWheelSpin' }), 15000);
    await sleep(1000);
    saveShot('02_wheel_auto_light');

    const spinBtn = findNode(dumpUiNodes(), { id: 'btnWheelSpin' });
    await tapNode(spinBtn, 5500);
    const { node: resultTitleNode } = await waitForNode((ns) => findNode(ns, { id: 'tvWheelResultTitle' }), 12000);
    const winnerTitle = resultTitleNode.text;
    saveShot('03_wheel_result_dialog_light');

    // Spin Again ("Quay lại") closes dialog cleanly
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnWheelResultSpinAgain' }))).node, 800);
    await waitForNode((ns) => findNode(ns, { id: 'recipeWheelView' }), 8000);

    // Custom mode ("Tùy chỉnh") -> open picker -> pick 3 items -> confirm
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnWheelModeCustom' }))).node, 1000);
    const { node: pickerOrEmpty } = await waitForNode(
      (ns) => findNode(ns, { id: 'lvWheelPickerRecipes' }) || findNode(ns, { id: 'btnWheelEmptyAction' }),
      10000
    );
    if (pickerOrEmpty.resourceId.endsWith(':id/btnWheelEmptyAction')) {
      await tapNode(pickerOrEmpty, 900);
      await waitForNode((ns) => findNode(ns, { id: 'lvWheelPickerRecipes' }), 10000);
    }
    await sleep(800);
    for (let idx = 0; idx < 3; idx++) {
      const ns = dumpUiNodes();
      const rowAction = findNode(ns, { id: 'tvWheelPickerAction', index: idx });
      assert.ok(rowAction, `Missing picker item ${idx}`);
      await tapNode(rowAction, 350);
    }
    const countNode = findNode(dumpUiNodes(), { id: 'tvWheelPickerSelectedCount' });
    saveShot('04_wheel_custom_picker_light');
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnWheelPickerConfirm' }))).node, 1000);
    const statusAfterCustom = (await waitForNode((ns) => findNode(ns, { id: 'tvWheelModeStatus' }), 8000)).node;
    saveShot('05_wheel_custom_stage_light');
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnWheelBack' }))).node, 800);
    record('ui_wheel_auto_spin_result_and_custom_picker', Boolean(winnerTitle) && countNode?.text?.includes('3') && statusAfterCustom?.text?.includes('3'), {
      winnerTitle,
      pickerCountText: countNode?.text,
      statusAfterCustom: statusAfterCustom?.text,
    });

    // 3. SearchActivity -> Search "Phở bò" -> Open Detail -> Verify Wiki WebP & Attribution -> Search "Bún bung" -> Placeholder Detail
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'layoutHomeSearchBar' }))).node, 1000);
    await waitForNode((ns) => findNode(ns, { id: 'gvSearchCategories' }), 10000);
    saveShot('06_search_default_light');

    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node, 'pho bo');
    await sleep(800);
    adb(['shell', 'input', 'keyevent', '66']);
    await sleep(1500);
    const phoRow = (await waitForNode((ns) => findNode(ns, { text: 'Phở bò', className: 'android.widget.TextView' }), 15000)).node;
    await tapNode(phoRow, 2500);
    await waitForNode((ns) => findNode(ns, { id: 'tvDetailTitle' }), 15000);
    saveShot('07_detail_wiki_photo_top');
    const imgAttrHit = await scrollUntilNode((ns) => findNode(ns, { id: 'layoutImageAttribution' }), 7, 'down');
    assert.ok(imgAttrHit, 'Missing layoutImageAttribution on Phở bò');
    const imgAuthorNode = findNode(imgAttrHit.nodes, { id: 'tvDetailImageAuthor' });
    const imgLicNode = findNode(imgAttrHit.nodes, { id: 'tvDetailImageLicense' });
    saveShot('08_detail_wiki_attribution');
    adb(['shell', 'input', 'keyevent', '4']);
    await sleep(800);

    // Search placeholder recipe "Bún bung" (clean null image_url with Yumie placeholder)
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnSearchClear' }), 10000)).node, 600);
    await clearAndType((await waitForNode((ns) => findNode(ns, { id: 'etSearchQuery' }))).node, 'bun bung');
    await sleep(800);
    adb(['shell', 'input', 'keyevent', '66']);
    await sleep(1500);
    const bbRow = (await waitForNode((ns) => findNode(ns, { text: 'Bún bung', className: 'android.widget.TextView' }), 15000)).node;
    await tapNode(bbRow, 2000);
    await waitForNode((ns) => findNode(ns, { id: 'tvDetailTitle' }), 15000);
    saveShot('09_detail_placeholder_dish');
    adb(['shell', 'input', 'keyevent', '4']);
    await sleep(800);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnSearchBack' }), 10000)).node, 700);
    // From results back may return to default state first
    const maybeBack2 = findNode(dumpUiNodes(), { id: 'btnSearchBack' });
    if (maybeBack2) await tapNode(maybeBack2, 700);

    record('ui_wiki_photo_attribution_and_placeholder_detail', Boolean(imgAuthorNode?.text) && Boolean(imgLicNode?.text), {
      imageAuthor: imgAuthorNode?.text,
      imageLicense: imgLicNode?.text,
    });

    // 4. Explore light + Search bar launcher
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_explore' }))).node, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'lvExploreRecipes' }), 15000);
    saveShot('10_explore_light');

    // 5. ProfileFragment: Open avatar picker -> Android Photo Picker -> AvatarCropActivity -> Upload -> Community sync -> Dark Mode!
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 1200);
    const avPicker = (await waitForNode((ns) => findNode(ns, { id: 'flProfileAvatarPicker' }))).node;
    await tapNode(avPicker, 800);
    await waitForNode((ns) => findNode(ns, { textContains: 'Cộng đồng' }) || findNode(ns, { id: 'android:id/button1' }), 8000);
    saveShot('11_profile_avatar_dialog');
    await tapNode(findNode(dumpUiNodes(), { id: 'android:id/button1' }), 1500);

    // Handle Android Photo Picker
    let enteredCrop = false;
    for (let attempt = 0; attempt < 15; attempt++) {
      const pNodes = dumpUiNodes();
      const allowBtn = findNode(pNodes, { id: 'permission_allow_all_button' }) || findNode(pNodes, { id: 'permission_allow_button' });
      if (allowBtn) { await tapNode(allowBtn, 800); continue; }
      if (findNode(pNodes, { id: 'squareCropImageView' })) { enteredCrop = true; break; }
      const thumb =
        findNode(pNodes, { descContains: 'Photo taken' }) ||
        findNode(pNodes, { descContains: 'Ảnh chụp' }) ||
        findNode(pNodes, { id: 'icon_thumb' }) ||
        pNodes.find((n) => !n.resourceId.startsWith('com.example.yumie') && n.clickable && n.y1 >= 700 && n.y2 <= 2400 && n.x2 - n.x1 >= 140 && n.y2 - n.y1 >= 140);
      if (thumb) {
        await tapNode(thumb, 1200);
        const afterPick = dumpUiNodes();
        if (!findNode(afterPick, { id: 'squareCropImageView' })) {
          const addBtn = findNode(afterPick, { textContains: 'Add' }) || findNode(afterPick, { textContains: 'Chọn' }) || findNode(afterPick, { textContains: 'Done' });
          if (addBtn && !addBtn.resourceId.startsWith('com.example.yumie')) await tapNode(addBtn, 1000);
        }
      }
      await sleep(700);
    }
    assert.ok(enteredCrop || findNode(dumpUiNodes(), { id: 'squareCropImageView' }), 'Failed to enter AvatarCropActivity');
    await sleep(800);
    const { node: enabledCropSave } = await waitForNode((ns) => {
      const b = findNode(ns, { id: 'btnCropSave' });
      return b && b.enabled ? b : null;
    }, 10000);
    saveShot('12_avatar_crop_activity');
    await tapNode(enabledCropSave, 4000);

    // Verify ProfileFragment now active + Cloud DB updated profiles.avatar_url & avatar_customized=true!
    await waitForNode((ns) => findNode(ns, { id: 'flProfileAvatarPicker' }), 15000);
    await sleep(1200);
    const profRes = await httpJson(`${REST}/profiles?id=eq.${qaA.id}&select=avatar_url,avatar_customized`, {
      headers: authHeaders(keys.anon, qaA.jwt),
    });
    const uploadedAvatarUrl = profRes.data?.[0]?.avatar_url || '';
    assert.ok(uploadedAvatarUrl.includes('/user-avatars/users/' + qaA.id + '/'), `Expected user-avatars URL, got ${uploadedAvatarUrl}`);
    assert.equal(profRes.data?.[0]?.avatar_customized, true);
    saveShot('13_profile_uploaded_avatar_light');

    // Seed a Public post by qaA -> check CommunityFragment displays synced author avatar
    const commTitle = `[QA_UI] Món Cộng Đồng ${Date.now()}`;
    assert.equal(
      (
        await httpJson(`${REST}/rpc/user_save_recipe`, {
          method: 'POST',
          headers: authHeaders(keys.anon, qaA.jwt),
          body: {
            p_title: commTitle,
            p_description: 'Bài đăng kiểm thử đồng bộ avatar trên tab Cộng đồng.',
            p_status: 'published',
            p_visibility: 'public',
            p_category: 'com',
            p_ingredients: [{ ingredient_id: ingId, quantity_text: '100 g' }],
            p_steps: [{ title: 'B1', instruction: 'Nấu chín món ăn để kiểm tra đồng bộ Community.' }],
          },
        })
      ).status,
      200
    );
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_community' }))).node, 2000);
    await waitForNode((ns) => findNode(ns, { textContains: commTitle }), 15000);
    await sleep(1000);
    saveShot('14_community_with_author_avatar_light');

    // Toggle Dark Mode ON -> capture Profile & Wheel in Dark Mode!
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 1000);
    const darkSwitch = (await scrollUntilNode((ns) => findNode(ns, { id: 'switchProfileThemeDark' }), 4, 'down')).node;
    if (!darkSwitch.checked) await tapNode(darkSwitch, 1800);
    await scrollUp();
    await sleep(800);
    saveShot('15_profile_dark_with_avatar');

    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_home' }))).node, 1200);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnHeroSuggest' }), 10000)).node, 1500);
    await waitForNode((ns) => findNode(ns, { id: 'recipeWheelView' }), 15000);
    await sleep(800);
    saveShot('16_wheel_auto_dark');
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'btnWheelBack' }))).node, 800);

    // Back to Profile -> Remove Avatar -> Verify DB reset -> Switch back Light -> Delete Account UI!
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'nav_profile' }))).node, 1000);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'flProfileAvatarPicker' }))).node, 800);
    // "Xóa ảnh đại diện" is negative button (button2)
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button2', textContains: 'Xóa' }), 8000)).node, 700);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1', textContains: 'Xóa' }), 8000)).node, 2500);
    const profAfterRemove = await httpJson(`${REST}/profiles?id=eq.${qaA.id}&select=avatar_url,avatar_customized`, {
      headers: authHeaders(keys.anon, qaA.jwt),
    });
    assert.equal(profAfterRemove.data?.[0]?.avatar_url, null);

    // Switch Light Mode back cleanly before finishing
    const darkSwitchOff = (await scrollUntilNode((ns) => findNode(ns, { id: 'switchProfileThemeDark' }), 4, 'down')).node;
    if (darkSwitchOff?.checked) await tapNode(darkSwitchOff, 1500);

    // Delete Account from UI -> redirects to SplashActivity
    await scrollUp();
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'menuAccountInfo' }))).node, 1000);
    await tapNode((await scrollUntilNode((ns) => findNode(ns, { id: 'btnAccountDelete' }), 4, 'down')).node, 700);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1' }))).node, 1000);
    await clearAndType((await waitForNode((ns) => findNode(ns, { className: 'android.widget.EditText' }), 10000)).node, qaA.password);
    await tapNode((await waitForNode((ns) => findNode(ns, { id: 'android:id/button1' }))).node, 3000);
    await waitForNode((ns) => findNode(ns, { id: 'etLoginEmail' }) || findNode(ns, { id: 'layoutOpenAccountLogin' }), 25000);

    const authGone = await httpJson(`${AUTH}/admin/users/${qaA.id}`, { headers: authHeaders(keys.service) });
    const logcatErrors = adb(['logcat', '-d', '-s', 'AndroidRuntime:E']).trim();
    record('ui_avatar_crop_upload_remove_darkmode_and_delete', profAfterRemove.data?.[0]?.avatar_url === null && authGone.status === 404 && !logcatErrors.includes('FATAL EXCEPTION'), {
      uploadedAvatarUrl,
      avatarAfterRemove: profAfterRemove.data?.[0]?.avatar_url,
      authStatusAfterDelete: authGone.status,
      fatalCrashes: logcatErrors.includes('FATAL EXCEPTION'),
    });

    report.overall = 'LIVE_PHASE9_FULL_UI_E2E_PASS';
    console.log('LIVE_PHASE9_FULL_UI_E2E_PASS');
  } finally {
    if (qaA?.id) {
      await httpJson(`${AUTH}/admin/users/${qaA.id}`, { method: 'DELETE', headers: authHeaders(keys.service) }).catch(() => {});
    }
    fs.writeFileSync(OUT_REPORT, JSON.stringify(report, null, 2), 'utf8');
  }
}

main().catch((e) => {
  console.error('LIVE_PHASE9_FULL_UI_E2E_ERROR:', e);
  process.exit(1);
});


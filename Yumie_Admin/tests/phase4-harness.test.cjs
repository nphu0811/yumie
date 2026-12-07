const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');

function harness(code = '42501') {
  const dom = new JSDOM('', { url: 'http://localhost/tests/phase4-live.html', runScripts: 'outside-only' });
  let admin = false;
  const calls = [];
  const client = {
    auth: { getUser: async () => ({ data: { user: { id: 'test-user' } } }) },
    rpc: async name => {
      calls.push(name);
      return name === 'my_admin_status' ? { data: admin } : { error: { code, message: 'TEST' } };
    },
    from: table => {
      const query = { select() { calls.push('read ' + table); return query; }, eq() { return query; },
        delete() { calls.push('delete ' + table); return query; }, then(resolve) { return Promise.resolve({ data: [] }).then(resolve); } };
      return query;
    }
  };
  dom.window.console.table = () => {};
  dom.window.console.log = () => {};
  dom.window.YumieSupabase = { getClient: () => client };
  dom.window.YumieRecipeDao = {};
  dom.window.YumieIngredientDao = {};
  dom.window.eval(fs.readFileSync(path.join(__dirname, 'phase4-live.js'), 'utf8'));
  return { dom, api: dom.window.YumiePhase4Acceptance, calls, makeAdmin: () => { admin = true; } };
}

test('loading live harness performs no auth, read, or mutation request', () => {
  const h = harness();
  assert.equal(h.calls.length, 0);
  h.dom.window.close();
});

test('regular user denial passes only with 42501; Admin can clean its marker', async () => {
  const h = harness();
  assert.equal((await h.api.checkNonAdmin())[0].passed, true);
  assert.equal(h.calls.filter(name => name === 'admin_save_recipe').length, 1);
  assert.equal(JSON.parse(h.dom.window.localStorage.getItem('yumie.phase4.test-markers')).length, 1);
  h.makeAdmin();
  await h.api.cleanup();
  assert.equal(JSON.parse(h.dom.window.localStorage.getItem('yumie.phase4.test-markers')).length, 0);
  h.dom.window.close();
});

test('missing RPC is a failing security test, never a successful denial', async () => {
  const h = harness('PGRST202');
  await assert.rejects(h.api.checkNonAdmin(), /RPC không trả 42501/);
  assert.equal(h.api.results[0].passed, false);
  h.dom.window.close();
});

test('non-admin cannot start Admin suite or create any test data', async () => {
  const h = harness();
  await assert.rejects(h.api.runAdmin(), /không phải Admin/);
  assert.equal(h.calls.includes('admin_save_recipe'), false);
  assert.equal(h.dom.window.localStorage.getItem('yumie.phase4.test-markers'), null);
  h.dom.window.close();
});

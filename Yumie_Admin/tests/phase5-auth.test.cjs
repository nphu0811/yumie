// Regression tests of actual auth.js and auth-guard.js with simulated Auth service.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');

async function auth(options = {}) {
  const dom = new JSDOM('<body></body>', { url: 'http://localhost/', runScripts: 'outside-only' });
  const w = dom.window;
  const counters = { signOut: 0, rpc: 0 };
  const session = { access_token: 'MOCK_TEST_ONLY', user: { id: 'test-id' } };
  Object.defineProperty(w.navigator, 'onLine', { get: () => options.online !== false });
  w.YumieSupabase = { getClient: () => ({
    auth: {
      getSession: async () => ({ data: { session: options.noSession ? null : session } }),
      getUser: async () => options.userError ? { error: options.userError } : { data: { user: session.user } },
      signOut: async () => { counters.signOut++; return {}; }
    },
    rpc: async name => { assert.equal(name, 'my_admin_status'); counters.rpc++; return options.rpcError ? { error: options.rpcError } : { data: options.admin !== false }; }
  }) };
  w.eval(read('js/auth.js'));
  return { dom, api: w.YumieAuth, counters, session };
}

test('Auth permits verified Admin; regular account is forbidden', async () => {
  for (const admin of [true, false]) {
    const a = await auth({ admin });
    assert.equal((await a.api.verifyCurrentAdminSession()).status, admin ? 'authorized' : 'forbidden');
    assert.equal(a.counters.rpc, 1);
    a.dom.window.close();
  }
});

test('no session/expired JWT cannot authorize; expired local session is cleared', async () => {
  const missing = await auth({ noSession: true });
  assert.equal((await missing.api.verifyCurrentAdminSession()).status, 'unauthenticated');
  assert.equal(missing.counters.rpc, 0);
  missing.dom.window.close();
  const expired = await auth({ userError: { status: 401, message: 'JWT expired' } });
  assert.equal((await expired.api.verifyCurrentAdminSession()).status, 'unauthenticated');
  assert.equal(expired.counters.signOut, 1);
  expired.dom.window.close();
});

test('offline with stored session and temporary RPC outage retain session without authorizing writes', async () => {
  for (const options of [{ online: false }, { rpcError: { status: 503, message: 'Service unavailable' } }]) {
    const a = await auth(options);
    const result = await a.api.verifyCurrentAdminSession();
    assert.equal(result.status, 'network_error');
    assert.equal(result.session.access_token, 'MOCK_TEST_ONLY');
    assert.equal(a.counters.signOut, 0);
    a.dom.window.close();
  }
});

test('Auth Guard locks workspace on network failure, resolves readiness only after successful retry', async () => {
  const dom = new JSDOM(read('index.html'), { url: 'http://localhost/index.html', runScripts: 'outside-only' });
  const w = dom.window;
  let authorized = false;
  let ready = false;
  const user = { id: 'test-id', user_metadata: { display_name: 'TEST Admin' } };
  w.YumieSupabase = { getClient: () => ({ auth: { getSession: async () => ({ data: { session: { user } } }), onAuthStateChange: () => ({}) } }) };
  w.YumieAuth = {
    verifyCurrentAdminSession: async () => ({ status: authorized ? 'authorized' : 'network_error', session: { user }, user }),
    signOutAdmin: async () => {}, buildPageUrl: path => '/' + path
  };
  w.eval(read('js/auth-guard.js'));
  w.YumieAuthGuard.waitForAdminReady().then(() => { ready = true; });
  await new Promise(resolve => w.document.addEventListener('DOMContentLoaded', resolve, { once: true }));
  await new Promise(setImmediate);
  assert.equal(ready, false);
  assert.equal(w.document.getElementById('main-content').inert, true);
  assert.equal(w.document.getElementById('auth-network-lock').hidden, false);
  authorized = true;
  w.document.querySelector('[data-guard-retry]').click();
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(ready, true);
  assert.equal(w.document.getElementById('main-content').inert, false);
  assert.equal(w.document.getElementById('auth-network-lock').hidden, true);
  dom.window.close();
});

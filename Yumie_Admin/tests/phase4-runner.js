// Test-only page. Production Admin pages do not import this file.
(function () {
  'use strict';
  const client = window.YumieSupabase.getClient();
  const status = document.getElementById('test-status');
  const output = document.getElementById('test-results');
  let busy = false;

  async function showSession() {
    const response = await client.auth.getUser();
    if (response.error || !response.data.user) {
      status.textContent = 'Chưa đăng nhập. Bạn tự đăng nhập bằng form tại đây hoặc từ Admin Web.';
      return;
    }
    const role = await client.rpc('my_admin_status');
    if (role.error) {
      status.textContent = 'Đã đăng nhập, nhưng chưa xác minh được quyền: ' + role.error.message;
      return;
    }
    const admin = role.data === true || role.data && (role.data.my_admin_status === true || role.data.is_admin === true);
    status.textContent = admin ? 'Phiên Admin thật đã sẵn sàng.' : 'Phiên tài khoản thường đã sẵn sàng để kiểm tra bị từ chối RPC.';
  }

  async function run(action) {
    if (busy) return;
    busy = true;
    document.querySelectorAll('button').forEach(button => { button.disabled = true; });
    try {
      status.textContent = 'Đang kiểm thử; hãy giữ tab mở để dọn dữ liệu sau khi chạy.';
      await action();
      status.textContent = 'Thao tác đã hoàn tất. Kiểm tra từng dòng kết quả và trạng thái cleanup.';
    } catch (error) {
      status.textContent = error.message;
    } finally {
      output.textContent = JSON.stringify(window.YumiePhase4Acceptance.results, null, 2);
      busy = false;
      document.querySelectorAll('button').forEach(button => { button.disabled = false; });
    }
  }

  document.getElementById('test-login').addEventListener('submit', async function (event) {
    event.preventDefault();
    if (busy) return;
    const password = document.getElementById('test-password');
    const credentials = { email: document.getElementById('test-email').value.trim(), password: password.value };
    password.value = '';
    try {
      const result = await client.auth.signInWithPassword(credentials);
      credentials.password = '';
      if (result.error) throw new Error(result.error.message);
      await showSession();
    } catch (error) {
      status.textContent = error.message;
    } finally {
      credentials.password = '';
    }
  });
  document.getElementById('test-admin').addEventListener('click', () => run(() => window.YumiePhase4Acceptance.runAdmin()));
  document.getElementById('test-non-admin').addEventListener('click', () => run(() => window.YumiePhase4Acceptance.checkNonAdmin()));
  document.getElementById('test-cleanup').addEventListener('click', () => run(() => window.YumiePhase4Acceptance.cleanup()));
  document.getElementById('test-signout').addEventListener('click', async function () {
    const result = await client.auth.signOut();
    if (result.error) status.textContent = result.error.message;
    else await showSession();
  });
  window.addEventListener('beforeunload', function (event) {
    if (busy) { event.preventDefault(); event.returnValue = ''; }
  });
  showSession().catch(error => { status.textContent = error.message; });
})();

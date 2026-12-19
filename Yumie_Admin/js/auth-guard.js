/* ==========================================================================
   YUMIE ADMIN — PROTECTED ROUTE GUARD (js/auth-guard.js)
   --------------------------------------------------------------------------
   Protects all 6 Admin pages (index.html and pages/*.html):
   1. Keeps workspace hidden under loading state until session & my_admin_status()
      verification completes.
   2. Redirects unauthenticated or expired sessions to login.html (supports
      direct URL entry and F5 reload).
   3. Signs out and blocks access if authenticated user is NOT an Admin.
   4. On temporary network failure with an existing session: does NOT revoke
      the session; displays a verification lock banner and blocks all admin
      interactions until connectivity returns and permission is re-verified.
   5. Re-verifies on BFCache Back/Forward navigation so Logout cannot be
      bypassed via the browser Back button.
   ========================================================================== */

(function () {
  'use strict';

  // Ensure workspace stays hidden immediately before DOM finishes rendering
  document.documentElement.classList.add('auth-checking');

  let guardRunning = false;
  let isAuthorizedState = false;
  let intentionalLogout = false;
  let currentAuthContext = null;
  let readyResolvers = [];

  function notifyAdminReady(context) {
    currentAuthContext = context;
    const pendingList = readyResolvers.slice();
    readyResolvers = [];
    for (let i = 0; i < pendingList.length; i += 1) {
      pendingList[i](context);
    }
  }

  function waitForAdminReady() {
    if (isAuthorizedState && currentAuthContext) {
      return Promise.resolve(currentAuthContext);
    }
    return new Promise(function (resolve) {
      readyResolvers.push(resolve);
    });
  }

  async function handleApiAuthError(errorType) {
    if (errorType === 'unauthenticated') {
      isAuthorizedState = false;
      redirectToLogin('session_expired', true);
    } else if (errorType === 'forbidden') {
      isAuthorizedState = false;
      await window.YumieAuth.signOutAdmin({ reason: 'forbidden' });
    }
  }

  function getRelativeCurrentRoute() {
    const page = document.body ? document.body.getAttribute('data-page') : '';
    const search = window.location.search || '';
    if (page === 'dashboard') return 'index.html' + search;
    if (page === 'recipes') return 'pages/recipes.html' + search;
    if (page === 'recipe-form') return 'pages/recipe-form.html' + search;
    if (page === 'ingredients') return 'pages/ingredients.html' + search;
    if (page === 'community') return 'pages/community.html' + search;
    if (page === 'users') return 'pages/users.html' + search;
    return 'index.html';
  }

  function redirectToLogin(reason, includeNext) {
    document.documentElement.classList.add('auth-checking');
    const params = new URLSearchParams();
    if (reason) params.set('reason', reason);
    if (includeNext) {
      params.set('next', getRelativeCurrentRoute());
    }
    const query = params.toString();
    const targetUrl = window.YumieAuth.buildPageUrl('login.html', query ? '?' + query : '');
    window.location.replace(targetUrl);
  }

  function ensureGuardLoaderElement() {
    let loader = document.getElementById('auth-guard-loader');
    if (loader || !document.body) return loader;

    loader = document.createElement('div');
    loader.id = 'auth-guard-loader';
    loader.className = 'auth-guard-loader';
    loader.setAttribute('role', 'status');
    loader.setAttribute('aria-live', 'polite');
    loader.innerHTML =
      '<div class="auth-guard-loader-box">' +
        '<span class="btn-spinner auth-guard-spinner" aria-hidden="true"></span>' +
        '<div class="auth-guard-loader-title">Đang xác minh quyền quản trị Yumie...</div>' +
        '<div class="auth-guard-loader-sub">Kiểm tra phiên Supabase Auth và quyền Admin</div>' +
      '</div>';
    document.body.appendChild(loader);
    return loader;
  }

  function ensureNetworkLockBanner() {
    let lock = document.getElementById('auth-network-lock');
    if (lock || !document.body) return lock;

    lock = document.createElement('div');
    lock.id = 'auth-network-lock';
    lock.className = 'auth-network-lock';
    lock.setAttribute('role', 'alertdialog');
    lock.setAttribute('aria-modal', 'true');
    lock.setAttribute('aria-labelledby', 'auth-network-lock-title');
    lock.hidden = true;
    lock.innerHTML =
      '<div class="auth-network-lock-card">' +
        '<h2 id="auth-network-lock-title" class="confirm-dialog-title">Không thể xác minh quyền quản trị</h2>' +
        '<p class="confirm-dialog-desc">' +
          'Mất kết nối tạm thời tới máy chủ Supabase nên chưa thể kiểm tra quyền Admin. Phiên đăng nhập của bạn vẫn được giữ nguyên, nhưng các thao tác quản trị tạm khóa cho đến khi xác minh lại thành công.' +
        '</p>' +
        '<div class="confirm-dialog-actions">' +
          '<button type="button" class="btn btn-secondary" data-guard-logout>Đăng xuất</button>' +
          '<button type="button" class="btn btn-primary" data-guard-retry>Thử xác minh lại</button>' +
        '</div>' +
      '</div>';
    document.body.appendChild(lock);

    lock.addEventListener('click', function (event) {
      const retryBtn = event.target.closest('[data-guard-retry]');
      if (retryBtn) {
        retryBtn.disabled = true;
        retryBtn.textContent = 'Đang kiểm tra...';
        verifyAndApplyGuard().finally(function () {
          retryBtn.disabled = false;
          retryBtn.textContent = 'Thử xác minh lại';
        });
        return;
      }

      if (event.target.closest('[data-guard-logout]')) {
        intentionalLogout = true;
        window.YumieAuth.signOutAdmin({ reason: 'signed_out' });
      }
    });

    return lock;
  }

  function setWorkspaceInteractiveLock(locked) {
    const mainEl = document.getElementById('main-content');
    const topbarActions = document.querySelector('.topbar-actions');
    const sidebarNav = document.querySelector('.sidebar-nav');

    if (mainEl) mainEl.inert = locked;
    if (topbarActions) topbarActions.inert = locked;
    if (sidebarNav) sidebarNav.inert = locked;

    const lockOverlay = ensureNetworkLockBanner();
    if (lockOverlay) {
      lockOverlay.hidden = !locked;
    }
  }

  function renderAuthenticatedAdminBadge(user) {
    if (!user) return;
    const email = String(user.email || '').trim();
    const meta = user.user_metadata || {};
    const displayName = String(meta.full_name || meta.display_name || meta.name || email || 'Admin').trim();

    const parts = displayName.split(/[\s@._-]+/).filter(Boolean);
    const initials = parts.length >= 2
      ? (parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase()
      : displayName.slice(0, 2).toUpperCase();

    const nameEl = document.querySelector('.admin-name');
    const roleEl = document.querySelector('.admin-role');
    const avatarEl = document.querySelector('.admin-avatar');

    if (nameEl) {
      nameEl.textContent = displayName;
      if (email) nameEl.title = email;
    }
    if (roleEl) {
      roleEl.textContent = email && displayName !== email ? email : 'Quản trị viên (Đã xác thực)';
    }
    if (avatarEl && initials) {
      avatarEl.textContent = initials;
    }
  }

  function bindLogoutControls() {
    document.addEventListener('click', function (event) {
      const logoutEl = event.target.closest('[data-logout-btn], .sidebar-logout-link');
      if (!logoutEl) return;
      event.preventDefault();
      intentionalLogout = true;
      logoutEl.setAttribute('aria-disabled', 'true');
      window.YumieAuth.signOutAdmin({ reason: 'signed_out' });
    });
  }

  async function verifyAndApplyGuard() {
    if (guardRunning) return;
    guardRunning = true;

    ensureGuardLoaderElement();

    try {
      const hadStoredSession = await (async function () {
        try {
          const res = await window.YumieSupabase.getClient().auth.getSession();
          return Boolean(res && res.data && res.data.session);
        } catch (_e) {
          return false;
        }
      })();

      const check = await window.YumieAuth.verifyCurrentAdminSession();

      if (check.status === 'authorized') {
        isAuthorizedState = true;
        renderAuthenticatedAdminBadge(check.user);
        setWorkspaceInteractiveLock(false);
        document.documentElement.classList.remove('auth-checking');
        notifyAdminReady({ user: check.user, session: check.session });
        return;
      }

      if (check.status === 'forbidden') {
        isAuthorizedState = false;
        await window.YumieAuth.signOutAdmin({ reason: 'forbidden' });
        return;
      }

      if (check.status === 'network_error') {
        if (check.session || hadStoredSession) {
          // Temporary network loss on an existing session:
          // Keep session intact, reveal shell in locked state, and block admin actions until re-verified.
          renderAuthenticatedAdminBadge(check.user);
          document.documentElement.classList.remove('auth-checking');
          setWorkspaceInteractiveLock(true);
          return;
        }
        // No session at all while offline -> redirect to login
        redirectToLogin('auth_required', true);
        return;
      }

      // Unauthenticated or expired/invalid session
      isAuthorizedState = false;
      redirectToLogin(hadStoredSession ? 'session_expired' : 'auth_required', true);
    } finally {
      guardRunning = false;
    }
  }

  function subscribeAuthLifecycle() {
    try {
      const client = window.YumieSupabase.getClient();
      client.auth.onAuthStateChange(function (event, session) {
        if (event === 'SIGNED_OUT') {
          isAuthorizedState = false;
          if (!guardRunning) {
            redirectToLogin(intentionalLogout ? 'signed_out' : 'session_expired', !intentionalLogout);
          }
        } else if (event === 'TOKEN_REFRESHED' && session) {
          verifyAndApplyGuard();
        }
      });
    } catch (_ignore) {}

    // Prevent viewing cached admin pages via Browser Back button (BFCache) after Logout
    window.addEventListener('pageshow', function (event) {
      if (event.persisted) {
        document.documentElement.classList.add('auth-checking');
        verifyAndApplyGuard();
      }
    });

    // Lock admin operations on sudden network loss and auto-reverify when back online
    window.addEventListener('offline', function () {
      if (isAuthorizedState) {
        setWorkspaceInteractiveLock(true);
      }
    });

    window.addEventListener('online', function () {
      const lock = document.getElementById('auth-network-lock');
      if (lock && !lock.hidden) {
        verifyAndApplyGuard();
      }
    });
  }

  document.addEventListener('DOMContentLoaded', function () {
    ensureGuardLoaderElement();
    bindLogoutControls();
    subscribeAuthLifecycle();
    verifyAndApplyGuard();
  });

  window.YumieAuthGuard = {
    waitForAdminReady: waitForAdminReady,
    handleApiAuthError: handleApiAuthError
  };
})();

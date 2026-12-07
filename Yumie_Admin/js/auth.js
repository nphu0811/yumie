/* ==========================================================================
   YUMIE ADMIN — AUTHENTICATION & ADMIN PERMISSION MODULE (js/auth.js)
   --------------------------------------------------------------------------
   Responsibilities:
   - Sign in with email & password via Supabase Auth.
   - Verify Admin role exclusively via RPC public.my_admin_status().
   - Never query private.admin_users directly and never hardcode admin emails.
   - Never store plaintext passwords in localStorage/sessionStorage.
   - Sign out cleanly and handle network / authentication errors accurately.
   ========================================================================== */

(function () {
  'use strict';

  function getBasePath() {
    if (!document.body) return '.';
    return document.body.getAttribute('data-base-path') || '.';
  }

  function buildPageUrl(pathFromRoot, queryString) {
    const cleanBase = getBasePath().replace(/\/+$/, '');
    const cleanPath = String(pathFromRoot || '').replace(/^\/+/, '');
    const suffix = queryString ? (queryString.charAt(0) === '?' ? queryString : '?' + queryString) : '';
    return cleanBase + '/' + cleanPath + suffix;
  }

  function isNetworkError(error) {
    if (typeof navigator !== 'undefined' && navigator.onLine === false) {
      return true;
    }
    if (!error) {
      return false;
    }
    const name = String(error.name || '');
    const msg = String(error.message || '').toLowerCase();
    const status = typeof error.status === 'number' ? error.status : null;

    if (name === 'AuthRetryableFetchError' || name === 'TypeError') {
      return true;
    }
    if (status === 0 || (status !== null && status >= 502 && status <= 504)) {
      return true;
    }
    return (
      msg.indexOf('failed to fetch') !== -1 ||
      msg.indexOf('networkerror') !== -1 ||
      msg.indexOf('network request failed') !== -1 ||
      msg.indexOf('load failed') !== -1 ||
      msg.indexOf('fetch') !== -1 && msg.indexOf('error') !== -1
    );
  }

  function mapAuthErrorMessage(error) {
    if (isNetworkError(error)) {
      return 'Không thể kết nối máy chủ xác thực. Vui lòng kiểm tra kết nối Internet và thử lại.';
    }
    if (!error) {
      return 'Đã xảy ra lỗi xác thực. Vui lòng thử lại.';
    }

    const code = String(error.code || '').toLowerCase();
    const msg = String(error.message || '').toLowerCase();

    if (
      code === 'invalid_credentials' ||
      msg.indexOf('invalid login credentials') !== -1 ||
      msg.indexOf('invalid email or password') !== -1
    ) {
      return 'Email hoặc mật khẩu không chính xác.';
    }

    if (code === 'email_not_confirmed' || msg.indexOf('email not confirmed') !== -1) {
      return 'Email tài khoản chưa được xác minh.';
    }

    if (code === 'over_request_rate_limit' || error.status === 429 || msg.indexOf('rate limit') !== -1) {
      return 'Quá nhiều lần thử đăng nhập. Vui lòng đợi ít phút rồi thử lại.';
    }

    return 'Không thể đăng nhập vào lúc này. Vui lòng kiểm tra thông tin và thử lại.';
  }

  function parseAdminRpcResult(data) {
    if (data === true) return true;
    if (data && typeof data === 'object' && !Array.isArray(data)) {
      if (typeof data.my_admin_status === 'boolean') return data.my_admin_status;
      if (typeof data.is_admin === 'boolean') return data.is_admin;
    }
    return false;
  }

  function isInvalidTokenError(error) {
    if (!error) return false;
    const status = Number(error.status || 0);
    const code = String(error.code || '').toUpperCase();
    const msg = String(error.message || '').toLowerCase();

    if (status === 401) return true;
    if (code === 'PGRST301') return true;
    return (
      msg.indexOf('jwt') !== -1 ||
      msg.indexOf('invalid token') !== -1 ||
      msg.indexOf('token is expired') !== -1 ||
      msg.indexOf('session_not_found') !== -1 ||
      msg.indexOf('user_not_found') !== -1 ||
      msg.indexOf('refresh_token_not_found') !== -1
    );
  }

  /**
   * Calls RPC public.my_admin_status() using the current authenticated session.
   * Returns: { status: 'authorized' | 'forbidden' | 'unauthenticated' | 'network_error', isAdmin: boolean | null, error }
   */
  async function checkAdminPermission() {
    let client;
    try {
      client = window.YumieSupabase.getClient();
    } catch (initError) {
      return { status: 'network_error', isAdmin: null, error: initError };
    }

    try {
      const rpcResult = await client.rpc('my_admin_status');
      if (rpcResult.error) {
        if (isNetworkError(rpcResult.error)) {
          return { status: 'network_error', isAdmin: null, error: rpcResult.error };
        }
        if (isInvalidTokenError(rpcResult.error)) {
          return { status: 'unauthenticated', isAdmin: false, error: rpcResult.error };
        }
        return { status: 'forbidden', isAdmin: false, error: rpcResult.error };
      }

      const isAdmin = parseAdminRpcResult(rpcResult.data);
      return {
        status: isAdmin ? 'authorized' : 'forbidden',
        isAdmin: isAdmin,
        error: null
      };
    } catch (thrownError) {
      if (isNetworkError(thrownError)) {
        return { status: 'network_error', isAdmin: null, error: thrownError };
      }
      return { status: 'unauthenticated', isAdmin: false, error: thrownError };
    }
  }

  /**
   * Checks both the active Supabase Auth session and live Admin permission.
   * Preserves local session on temporary network failures instead of revoking it.
   */
  async function verifyCurrentAdminSession() {
    let client;
    try {
      client = window.YumieSupabase.getClient();
    } catch (initError) {
      return { status: 'network_error', session: null, user: null, error: initError };
    }

    let sessionData;
    try {
      const sessionResponse = await client.auth.getSession();
      if (sessionResponse.error) {
        if (isNetworkError(sessionResponse.error)) {
          return { status: 'network_error', session: null, user: null, error: sessionResponse.error };
        }
        await client.auth.signOut({ scope: 'local' }).catch(function () {});
        return { status: 'unauthenticated', session: null, user: null, error: sessionResponse.error };
      }
      sessionData = sessionResponse.data ? sessionResponse.data.session : null;
    } catch (err) {
      if (isNetworkError(err)) {
        return { status: 'network_error', session: null, user: null, error: err };
      }
      return { status: 'unauthenticated', session: null, user: null, error: err };
    }

    if (!sessionData || !sessionData.access_token) {
      return { status: 'unauthenticated', session: null, user: null, error: null };
    }

    // If browser is offline while a stored session exists, do not revoke permission;
    // report network_error so the guard locks actions until re-verified.
    if (typeof navigator !== 'undefined' && navigator.onLine === false) {
      return {
        status: 'network_error',
        session: sessionData,
        user: sessionData.user || null,
        error: new Error('Offline')
      };
    }

    try {
      const results = await Promise.all([
        client.auth.getUser(),
        checkAdminPermission()
      ]);
      const userResult = results[0];
      const permResult = results[1];

      if (userResult.error) {
        if (isNetworkError(userResult.error)) {
          return {
            status: 'network_error',
            session: sessionData,
            user: sessionData.user || null,
            error: userResult.error
          };
        }
        await client.auth.signOut({ scope: 'local' }).catch(function () {});
        return { status: 'unauthenticated', session: null, user: null, error: userResult.error };
      }

      const verifiedUser = (userResult.data && userResult.data.user) || sessionData.user || null;

      if (permResult.status === 'network_error') {
        return {
          status: 'network_error',
          session: sessionData,
          user: verifiedUser,
          error: permResult.error
        };
      }

      if (permResult.status === 'unauthenticated') {
        await client.auth.signOut({ scope: 'local' }).catch(function () {});
        return { status: 'unauthenticated', session: null, user: null, error: permResult.error };
      }

      if (permResult.status === 'forbidden' || permResult.isAdmin !== true) {
        return {
          status: 'forbidden',
          session: sessionData,
          user: verifiedUser,
          error: null
        };
      }

      return {
        status: 'authorized',
        session: sessionData,
        user: verifiedUser,
        error: null
      };
    } catch (unexpectedError) {
      if (isNetworkError(unexpectedError)) {
        return {
          status: 'network_error',
          session: sessionData,
          user: sessionData.user || null,
          error: unexpectedError
        };
      }
      await client.auth.signOut({ scope: 'local' }).catch(function () {});
      return { status: 'unauthenticated', session: null, user: null, error: unexpectedError };
    }
  }

  /**
   * Signs in with email & password, then verifies Admin status via my_admin_status().
   * Immediately signs out non-admin accounts and returns exact Vietnamese message.
   */
  async function signInAdmin(email, password) {
    let client;
    try {
      client = window.YumieSupabase.getClient();
    } catch (initError) {
      return {
        ok: false,
        code: 'network_error',
        message: 'Không thể khởi tạo kết nối xác thực. Vui lòng tải lại trang và thử lại.'
      };
    }

    try {
      const signInResponse = await client.auth.signInWithPassword({
        email: String(email || '').trim(),
        password: String(password || '')
      });

      if (signInResponse.error) {
        return {
          ok: false,
          code: isNetworkError(signInResponse.error) ? 'network_error' : 'auth_error',
          message: mapAuthErrorMessage(signInResponse.error)
        };
      }

      const perm = await checkAdminPermission();

      if (perm.status === 'authorized' && perm.isAdmin === true) {
        return {
          ok: true,
          code: 'authorized',
          user: signInResponse.data ? signInResponse.data.user : null,
          session: signInResponse.data ? signInResponse.data.session : null
        };
      }

      if (perm.status === 'network_error') {
        await client.auth.signOut({ scope: 'local' }).catch(function () {});
        return {
          ok: false,
          code: 'network_error',
          message: 'Không thể xác minh quyền quản trị do mất kết nối mạng. Vui lòng kiểm tra Internet và thử lại.'
        };
      }

      // Authenticated user does NOT have Admin role -> sign out immediately
      await client.auth.signOut().catch(function () {
        return client.auth.signOut({ scope: 'local' }).catch(function () {});
      });

      return {
        ok: false,
        code: 'forbidden',
        message: 'Tài khoản không có quyền quản trị'
      };
    } catch (err) {
      return {
        ok: false,
        code: isNetworkError(err) ? 'network_error' : 'auth_error',
        message: mapAuthErrorMessage(err)
      };
    }
  }

  /**
   * Signs out current session via Supabase SDK and redirects to login.html
   * using location.replace so protected history entries are replaced.
   */
  async function signOutAdmin(options) {
    const opts = options || {};
    document.documentElement.classList.add('auth-checking');

    try {
      const client = window.YumieSupabase.getClient();
      const res = await client.auth.signOut();
      if (res && res.error) {
        await client.auth.signOut({ scope: 'local' }).catch(function () {});
      }
    } catch (_err) {
      try {
        await window.YumieSupabase.getClient().auth.signOut({ scope: 'local' });
      } catch (_ignore) {}
    }

    if (opts.redirect !== false) {
      const query = opts.reason ? '?reason=' + encodeURIComponent(opts.reason) : '';
      window.location.replace(buildPageUrl('login.html', query));
    }
  }

  /* ------------------------------------------------------------------------
     Login Page Controller (active only on login.html)
     ------------------------------------------------------------------------ */
  function resolveSafePostLoginUrl() {
    const params = new URLSearchParams(window.location.search);
    const next = params.get('next');
    if (
      next &&
      /^(index\.html|pages\/[a-z0-9-]+\.html)(\?[a-z0-9=&_-]*)?$/i.test(next)
    ) {
      return buildPageUrl(next);
    }
    return buildPageUrl('index.html');
  }

  function initLoginPageAuth() {
    if (!document.body || document.body.getAttribute('data-page') !== 'login') {
      return;
    }

    const form = document.getElementById('login-form');
    const emailInput = document.getElementById('login-email');
    const passwordInput = document.getElementById('login-password');
    const emailError = document.getElementById('login-email-error');
    const passwordError = document.getElementById('login-password-error');
    const errorAlert = document.getElementById('login-error-alert');
    const errorTitle = document.getElementById('login-error-title');
    const errorText = document.getElementById('login-error-text');
    const infoAlert = document.getElementById('login-info-alert');
    const infoText = document.getElementById('login-info-text');
    const submitBtn = document.getElementById('login-submit-btn');
    const submitLabel = document.getElementById('login-submit-label');
    const spinner = document.getElementById('login-spinner');

    if (!form || !emailInput || !passwordInput || !submitBtn) {
      return;
    }

    let isSubmitting = false;

    function setLoadingState(loading, labelText) {
      isSubmitting = loading;
      emailInput.disabled = loading;
      passwordInput.disabled = loading;
      submitBtn.disabled = loading;
      if (spinner) spinner.hidden = !loading;
      if (submitLabel) {
        submitLabel.textContent = loading ? (labelText || 'Đang xác thực...') : 'Đăng nhập';
      }
    }

    function clearMessages() {
      if (errorAlert) errorAlert.hidden = true;
      if (infoAlert) infoAlert.hidden = true;
      if (emailError) emailError.hidden = true;
      if (passwordError) passwordError.hidden = true;
      emailInput.classList.remove('is-error');
      passwordInput.classList.remove('is-error');
    }

    function showErrorMessage(title, message) {
      if (!errorAlert) return;
      if (errorTitle) errorTitle.textContent = title || 'Không thể đăng nhập:';
      if (errorText) errorText.textContent = message;
      errorAlert.hidden = false;
    }

    function showInfoMessage(message) {
      if (!infoAlert || !infoText) return;
      infoText.textContent = message;
      infoAlert.hidden = false;
    }

    // Handle redirect reason messages (forbidden, expired session, signed out)
    const params = new URLSearchParams(window.location.search);
    const reason = params.get('reason');
    if (reason === 'forbidden') {
      showErrorMessage('Truy cập bị từ chối:', 'Tài khoản không có quyền quản trị');
    } else if (reason === 'session_expired') {
      showInfoMessage('Phiên đăng nhập đã hết hạn hoặc không còn hợp lệ. Vui lòng đăng nhập lại.');
    } else if (reason === 'signed_out') {
      showInfoMessage('Bạn đã đăng xuất khỏi Yumie Admin.');
    }

    // Check if an already-authenticated Admin opens login.html
    (async function checkExistingLoginSession() {
      setLoadingState(true, 'Đang kiểm tra phiên...');
      const check = await verifyCurrentAdminSession();
      if (check.status === 'authorized') {
        window.location.replace(resolveSafePostLoginUrl());
        return;
      }
      if (check.status === 'forbidden') {
        await signOutAdmin({ redirect: false });
        setLoadingState(false);
        showErrorMessage('Truy cập bị từ chối:', 'Tài khoản không có quyền quản trị');
        return;
      }
      setLoadingState(false);
      if (check.status === 'network_error' && check.session) {
        showErrorMessage(
          'Mất kết nối mạng:',
          'Không thể xác minh phiên hiện tại do lỗi kết nối Internet. Vui lòng kiểm tra mạng và thử lại.'
        );
      }
    })();

    form.addEventListener('submit', async function (event) {
      event.preventDefault();
      if (isSubmitting) return;

      clearMessages();

      const emailVal = emailInput.value.trim();
      const pwdVal = passwordInput.value;
      const isEmailValid = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(emailVal);

      if (!isEmailValid || !pwdVal) {
        if (!isEmailValid) {
          emailInput.classList.add('is-error');
          if (emailError) {
            emailError.textContent = 'Vui lòng nhập địa chỉ email hợp lệ.';
            emailError.hidden = false;
          }
        }
        if (!pwdVal) {
          passwordInput.classList.add('is-error');
          if (passwordError) {
            passwordError.textContent = 'Vui lòng nhập mật khẩu.';
            passwordError.hidden = false;
          }
        }
        showErrorMessage('Thiếu thông tin:', 'Vui lòng kiểm tra lại email và mật khẩu trước khi đăng nhập.');
        return;
      }

      setLoadingState(true, 'Đang xác thực quyền quản trị...');
      const result = await signInAdmin(emailVal, pwdVal);

      if (result.ok) {
        passwordInput.value = '';
        window.location.replace(resolveSafePostLoginUrl());
        return;
      }

      setLoadingState(false);

      if (result.code === 'forbidden') {
        passwordInput.value = '';
        showErrorMessage('Truy cập bị từ chối:', 'Tài khoản không có quyền quản trị');
      } else if (result.code === 'network_error') {
        showErrorMessage('Lỗi kết nối mạng:', result.message);
      } else {
        passwordInput.classList.add('is-error');
        showErrorMessage('Xác thực thất bại:', result.message);
      }
    });
  }

  document.addEventListener('DOMContentLoaded', initLoginPageAuth);

  window.YumieAuth = {
    buildPageUrl: buildPageUrl,
    isNetworkError: isNetworkError,
    checkAdminPermission: checkAdminPermission,
    verifyCurrentAdminSession: verifyCurrentAdminSession,
    signInAdmin: signInAdmin,
    signOutAdmin: signOutAdmin
  };
})();

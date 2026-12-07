/* Shared navigation, toast and login visibility controls. Data controllers live in their own files. */
(function () {
  'use strict';

  function showToast(message, actionLabel, actionCallback) {
    const region = document.getElementById('toast-region');
    if (!region) return;

    const toast = document.createElement('div');
    toast.className = 'toast';
    toast.setAttribute('role', 'status');

    const textSpan = document.createElement('span');
    textSpan.textContent = message;
    toast.appendChild(textSpan);

    if (actionLabel && typeof actionCallback === 'function') {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'toast-action';
      btn.textContent = actionLabel;
      btn.addEventListener('click', function () {
        actionCallback();
        toast.remove();
      });
      toast.appendChild(btn);
    }

    region.appendChild(toast);

    window.setTimeout(function () {
      if (toast.isConnected) toast.remove();
    }, 4500);
  }

  /* ------------------------------------------------------------------------
     4. Mobile Sidebar Drawer Controller
     ------------------------------------------------------------------------ */
  function initSidebar() {
    const sidebar = document.getElementById('app-sidebar');
    const backdrop = document.getElementById('sidebar-backdrop');
    const openBtn = document.getElementById('menu-toggle-btn');
    const closeBtn = document.getElementById('sidebar-close-btn');

    if (!sidebar || !backdrop || !openBtn) return;

    function openSidebar() {
      sidebar.classList.add('is-open');
      backdrop.classList.add('is-open');
      openBtn.setAttribute('aria-expanded', 'true');
      document.body.style.overflow = 'hidden';
      if (closeBtn) closeBtn.focus();
    }

    function closeSidebar() {
      sidebar.classList.remove('is-open');
      backdrop.classList.remove('is-open');
      openBtn.setAttribute('aria-expanded', 'false');
      document.body.style.overflow = '';
    }

    openBtn.addEventListener('click', openSidebar);
    if (closeBtn) closeBtn.addEventListener('click', closeSidebar);
    backdrop.addEventListener('click', closeSidebar);

    document.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && sidebar.classList.contains('is-open')) {
        closeSidebar();
        openBtn.focus();
      }
    });
  }

  function initLoginPage() {
    const passwordInput = document.getElementById('login-password');
    const togglePwdBtn = document.getElementById('toggle-password-btn');
    const iconEyeOpen = document.getElementById('icon-eye-open');
    const iconEyeOff = document.getElementById('icon-eye-off');

    if (!passwordInput || !togglePwdBtn) return;

    togglePwdBtn.addEventListener('click', function () {
      const isPassword = passwordInput.type === 'password';
      passwordInput.type = isPassword ? 'text' : 'password';
      togglePwdBtn.setAttribute('aria-pressed', String(isPassword));
      togglePwdBtn.setAttribute('aria-label', isPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
      if (iconEyeOpen) iconEyeOpen.hidden = isPassword;
      if (iconEyeOff) iconEyeOff.hidden = !isPassword;
    });
  }

  window.YumieUI = { showToast: showToast };
  document.addEventListener('DOMContentLoaded', function () {
    initSidebar();
    if (document.body.getAttribute('data-page') === 'login') initLoginPage();
  });
})();

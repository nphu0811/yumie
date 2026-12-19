/* Sidebar totals use the same DAO as Dashboard. No hardcoded catalog counts. */
(function () {
  'use strict';
  let ready = false;
  function renderCounts(counts) {
    const pages = ['recipes', 'ingredients', 'community'];
    for (let i = 0; i < pages.length; i += 1) {
      const count = document.querySelector('a.nav-link[href$="' + pages[i] + '.html"] .nav-count');
      if (count && counts[pages[i]] !== undefined) {
        count.textContent = Number(counts[pages[i]] || 0).toLocaleString('vi-VN');
      }
    }
  }

  async function refresh() {
    if (!ready) return;
    const response = await window.YumieDashboardDao.getNavigationCounts();
    if (response.error) {
      if (response.error.type === 'forbidden' || response.error.type === 'unauthenticated') {
        await window.YumieAuthGuard.handleApiAuthError(response.error.type);
      }
      return;
    }
    renderCounts(response.data);
  }

  window.YumieNavigation = { renderCounts: renderCounts, refresh: refresh };
  document.addEventListener('DOMContentLoaded', function () {
    window.YumieAuthGuard.waitForAdminReady().then(function () { ready = true; refresh(); });
  });
})();

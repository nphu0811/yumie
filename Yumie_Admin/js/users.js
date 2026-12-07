(function () {
  'use strict';
  document.addEventListener('DOMContentLoaded', function () {
    if (document.body.getAttribute('data-page') !== 'users') return;
    const ui = window.YumiePageUI;
    const tbody = document.getElementById('users-table-tbody');
    const alert = document.getElementById('users-error');
    const loading = document.getElementById('users-loading');
    const search = document.getElementById('users-search-input');
    const pageSizeSelect = document.getElementById('users-page-size');
    const sort = document.getElementById('users-sort-select');
    const preview = ui.drawer('user-drawer', 'user-drawer-backdrop', 'user-drawer-close-btn');
    const state = { page: 1, pageSize: 8, search: '', sort: 'name', request: 0, detailRequest: 0, ready: false };
    let timer;

    function avatar(profile, large) {
      const node = ui.image(profile.avatar_url, profile.display_name, 'user-avatar' + (large ? ' user-avatar--lg' : ''));
      if (node.tagName === 'IMG') node.style.objectFit = 'cover';
      else {
        node.className = 'user-avatar user-avatar--espresso' + (large ? ' user-avatar--lg' : '');
        node.textContent = String(profile.display_name || '?').trim().slice(0, 1).toUpperCase();
      }
      return node;
    }

    async function openProfile(profile, trigger) {
      const body = document.getElementById('user-drawer-body');
      document.getElementById('user-drawer-title').textContent = profile.display_name;
      ui.clear(body);
      body.append(avatar(profile, true),
        ui.element('p', 'section-caption', 'Tham gia: ' + ui.date(profile.created_at)),
        ui.element('p', 'section-caption', 'Tổng công thức: ' + profile.recipeCount));
      const recipes = ui.element('div');
      body.appendChild(recipes);
      preview.open(trigger);
      async function loadRecipes(page) {
        const request = ++state.detailRequest;
        recipes.textContent = 'Đang tải công thức của hồ sơ…';
        const response = await window.YumieUserDao.getUserRecipes(profile.id, page);
        if (request !== state.detailRequest) return;
        if (response.error) { await ui.showError(response.error, recipes); return; }
        ui.clear(recipes);
        recipes.appendChild(ui.element('h3', 'drawer-section-title', 'Công thức do người dùng tạo'));
        const items = response.data.items;
        if (!items.length) recipes.appendChild(ui.element('p', 'section-caption', 'Người dùng chưa có công thức.'));
        for (let i = 0; i < items.length; i += 1) {
          const row = ui.element('div', 'profile-recipe-item');
          const link = ui.element('a', 'profile-recipe-title', items[i].title);
          link.href = './recipe-form.html?id=' + encodeURIComponent(items[i].id);
          row.append(link, ui.badge(items[i].status));
          recipes.appendChild(row);
        }
        const pages = ui.element('div', 'pagination-controls');
        ui.pagination(pages, response.data.page, response.data.totalCount, 6, loadRecipes);
        recipes.appendChild(pages);
      }
      await loadRecipes(1);
    }

    async function load() {
      if (!state.ready) return;
      const request = ++state.request;
      loading.hidden = false;
      alert.hidden = true;
      ui.clear(tbody);
      document.getElementById('users-pagination-bar').hidden = true;
      document.getElementById('users-empty-state').hidden = true;
      document.getElementById('users-result-summary').textContent = 'Đang tải…';
      const responses = await Promise.all([
        window.YumieUserDao.getUsers(state), window.YumieUserDao.getUserSummary()
      ]);
      if (request !== state.request) return;
      loading.hidden = true;
      for (let i = 0; i < responses.length; i += 1) {
        if (responses[i].error) { await ui.showError(responses[i].error, alert); return; }
      }
      const summary = responses[1].data;
      document.getElementById('users-stat-profiles').textContent = summary.profiles.toLocaleString('vi-VN');
      document.getElementById('users-stat-recipes').textContent = summary.recipes.toLocaleString('vi-VN');
      document.getElementById('users-stat-pending').textContent = summary.pending.toLocaleString('vi-VN');
      const data = responses[0].data;
      const totalPages = Math.max(1, Math.ceil(data.totalCount / state.pageSize));
      if (state.page > totalPages) { state.page = totalPages; return load(); }
      document.getElementById('users-empty-state').hidden = data.items.length > 0;
      document.getElementById('users-result-summary').textContent = data.totalCount + ' hồ sơ phù hợp';
      for (let i = 0; i < data.items.length; i += 1) {
        const profile = data.items[i];
        const row = ui.element('tr');
        const identity = ui.element('td', 'cell-dish');
        identity.dataset.label = 'Hồ sơ người dùng';
        const userCell = ui.element('div', 'user-cell');
        userCell.append(avatar(profile, false), ui.element('span', 'dish-title', profile.display_name));
        identity.appendChild(userCell);
        row.appendChild(identity);
        const columns = [
          ['Ngày tham gia', ui.date(profile.created_at)], ['Công thức đã tạo', profile.recipeCount],
          ['Đang chờ duyệt', profile.pendingCount], ['Mã hồ sơ', profile.id]
        ];
        for (let j = 0; j < columns.length; j += 1) {
          const cell = ui.element('td', '', columns[j][1]);
          cell.dataset.label = columns[j][0];
          if (j === 3) { cell.textContent = profile.id.slice(0, 8) + '…'; cell.title = profile.id; }
          row.appendChild(cell);
        }
        const actions = ui.element('td', 'col-actions');
        actions.dataset.label = 'Thao tác';
        const button = ui.element('button', 'action-btn', 'Xem hồ sơ');
        button.type = 'button';
        button.addEventListener('click', function () { openProfile(profile, button); });
        actions.appendChild(button);
        row.appendChild(actions);
        tbody.appendChild(row);
      }
      document.getElementById('users-pagination-bar').hidden = false;
      document.getElementById('users-pagination-info').textContent = data.totalCount + ' hồ sơ · ' + state.pageSize + ' hồ sơ mỗi trang';
      ui.pagination(document.getElementById('users-pagination-controls'), state.page, data.totalCount, state.pageSize, function (page) { state.page = page; load(); });
    }

    function reset() {
      window.clearTimeout(timer);
      search.value = '';
      pageSizeSelect.value = '8';
      sort.value = 'name';
      state.search = '';
      state.pageSize = 8;
      state.sort = 'name';
      state.page = 1;
      load();
    }
    search.addEventListener('input', function () {
      window.clearTimeout(timer);
      timer = window.setTimeout(function () { state.search = search.value.trim(); state.page = 1; load(); }, 300);
    });
    pageSizeSelect.addEventListener('change', function () { state.pageSize = Number(pageSizeSelect.value); state.page = 1; load(); });
    sort.addEventListener('change', function () { state.sort = sort.value; state.page = 1; load(); });
    document.getElementById('users-reset-btn').addEventListener('click', reset);
    document.getElementById('users-empty-reset-btn').addEventListener('click', reset);
    document.getElementById('users-retry-btn').addEventListener('click', load);
    window.YumieAuthGuard.waitForAdminReady().then(function () { state.ready = true; load(); });
  });
})();

(function () {
  'use strict';
  document.addEventListener('DOMContentLoaded', function () {
    if (document.body.getAttribute('data-page') !== 'dashboard') return;
    const ui = window.YumiePageUI;
    const alert = document.getElementById('dashboard-error');
    const loading = document.getElementById('dashboard-loading');
    const preview = ui.drawer('recipe-drawer', 'recipe-drawer-backdrop', 'drawer-close-btn');
    let detailRequest = 0;
    let adminReady = false;

    async function openRecipe(id, trigger) {
      const request = ++detailRequest;
      const body = document.getElementById('drawer-recipe-body');
      body.textContent = 'Đang tải chi tiết…';
      document.getElementById('drawer-recipe-title').textContent = 'Chi tiết công thức';
      const edit = document.getElementById('drawer-edit-btn');
      edit.hidden = true;
      preview.open(trigger);
      const response = await window.YumieRecipeDao.getRecipeById(id);
      if (request !== detailRequest) return;
      if (response.error) { await ui.showError(response.error, body); return; }
      document.getElementById('drawer-recipe-title').textContent = response.data.title;
      ui.renderRecipeDetail(body, response.data);
      edit.href = './pages/recipe-form.html?id=' + encodeURIComponent(id);
      edit.hidden = false;
    }

    function render(data) {
      const counts = data.counts;
      if (window.YumieNavigation) window.YumieNavigation.renderCounts({ recipes: counts.all, community: data.communityPublicCount, ingredients: data.ingredientCount });
      const values = { all: counts.all, published: counts.published, community: data.communityPublicCount, ingredients: data.ingredientCount, profiles: data.profileCount };
      const labels = Object.keys(values);
      for (let i = 0; i < labels.length; i += 1) {
        const el = document.getElementById('dashboard-count-' + labels[i]);
        if (el) el.textContent = Number(values[labels[i]] || 0).toLocaleString('vi-VN');
      }
      const statuses = ['published', 'draft'];
      const track = document.getElementById('dashboard-status-track');
      const descriptions = [];
      for (let i = 0; i < statuses.length; i += 1) {
        const status = statuses[i];
        const label = window.YumieRecipeDao.getStatusMeta(status).label;
        const bar = document.querySelector('[data-dashboard-bar="' + status + '"]');
        if (bar) {
          bar.style.width = (counts.all ? counts[status] / counts.all * 100 : 0) + '%';
          bar.title = label + ': ' + counts[status];
          bar.setAttribute('aria-label', bar.title);
        }
        const statusEl = document.querySelector('[data-dashboard-status="' + status + '"]');
        if (statusEl) statusEl.textContent = counts[status];
        descriptions.push(label + ': ' + counts[status]);
      }
      track.setAttribute('aria-label', descriptions.join(', '));
      const tbody = document.getElementById('dashboard-latest-tbody');
      ui.clear(tbody);
      document.getElementById('dashboard-empty').hidden = data.latest.length > 0;
      for (let i = 0; i < data.latest.length; i += 1) {
        const recipe = data.latest[i];
        const row = ui.element('tr');
        const dish = ui.element('td', 'cell-dish');
        dish.dataset.label = 'Món ăn';
        const wrap = ui.element('div', 'dish-cell');
        wrap.append(ui.image(recipe.image_url, recipe.title, 'dish-thumb'), ui.element('span', 'dish-title', recipe.title));
        dish.appendChild(wrap);
        row.appendChild(dish);
        const cells = [
          ['Loại món', window.YumieRecipeDao.getDishTypeLabel(recipe.dish_type)],
          ['Thời gian nấu', recipe.total_minutes === null ? 'Chưa rõ' : recipe.total_minutes + ' phút'],
          ['Độ khó', window.YumieRecipeDao.getDifficultyLabel(recipe.difficulty)], ['Nguồn', recipe.source_type]
        ];
        for (let j = 0; j < cells.length; j += 1) {
          const cell = ui.element('td', '', cells[j][1]);
          cell.dataset.label = cells[j][0];
          row.appendChild(cell);
        }
        const statusCell = ui.element('td', 'cell-status');
        statusCell.dataset.label = 'Trạng thái';
        statusCell.appendChild(ui.badge(recipe.status));
        const actionCell = ui.element('td', 'col-actions');
        actionCell.dataset.label = 'Thao tác';
        const view = ui.element('button', 'action-btn', 'Xem');
        view.type = 'button';
        view.addEventListener('click', function () { openRecipe(recipe.id, view); });
        actionCell.appendChild(view);
        row.append(statusCell, actionCell);
        tbody.appendChild(row);
      }
      const communityList = document.getElementById('dashboard-community-list');
      ui.clear(communityList);
      const communityRows = data.communityLatest || [];
      for (let i = 0; i < communityRows.length; i += 1) {
        const item = ui.element('li', 'queue-item');
        const link = ui.element('a', 'queue-item-title', communityRows[i].title);
        link.href = './pages/community.html?id=' + encodeURIComponent(communityRows[i].id);
        item.append(link, ui.element('span', 'section-caption', ui.date(communityRows[i].published_at || communityRows[i].created_at)));
        communityList.appendChild(item);
      }
      if (!communityRows.length) {
        const emptyText = data.communitySchemaReady === false
          ? 'Cần chạy migration 009–010 để kích hoạt thống kê cộng đồng Public.'
          : 'Chưa có công thức cộng đồng Công khai mới.';
        communityList.appendChild(ui.element('li', 'section-caption', emptyText));
      }
    }

    async function load() {
      if (!adminReady) return;
      const refresh = document.getElementById('dashboard-refresh');
      refresh.disabled = true;
      loading.hidden = false;
      alert.hidden = true;
      try {
        const response = await window.YumieDashboardDao.getDashboard();
        if (response.error) { await ui.showError(response.error, alert); return; }
        render(response.data);
      } finally {
        loading.hidden = true;
        refresh.disabled = false;
      }
    }
    document.getElementById('dashboard-refresh').addEventListener('click', load);
    window.YumieAuthGuard.waitForAdminReady().then(function () { adminReady = true; load(); });
  });
})();

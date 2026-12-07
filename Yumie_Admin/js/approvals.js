(function () {
  'use strict';
  document.addEventListener('DOMContentLoaded', function () {
    if (document.body.getAttribute('data-page') !== 'approvals') return;
    const ui = window.YumiePageUI;
    const list = document.getElementById('ap-queue-list');
    const inspector = document.getElementById('ap-inspector-card');
    const alert = document.getElementById('ap-error');
    const loading = document.getElementById('ap-loading');
    const search = document.getElementById('ap-search-input');
    const refresh = document.getElementById('ap-refresh-btn');
    const state = { page: 1, search: '', items: [], selected: null, loading: false, reviewing: false, request: 0, detailRequest: 0, approved: 0, rejected: 0 };
    let timer;
    let adminReady = false;

    function setBusy(busy) {
      refresh.disabled = busy;
      search.disabled = busy;
      const buttons = list.querySelectorAll('button');
      for (let i = 0; i < buttons.length; i += 1) buttons[i].disabled = busy;
      const decisions = inspector.querySelectorAll('[data-review]');
      for (let i = 0; i < decisions.length; i += 1) {
        const incomplete = state.selected && (!state.selected.recipe_ingredients.length || !state.selected.recipe_steps.length);
        decisions[i].disabled = busy || (decisions[i].dataset.review === 'published' && incomplete);
      }
      const pages = document.getElementById('ap-pagination').querySelectorAll('button');
      for (let i = 0; i < pages.length; i += 1) pages[i].disabled = busy;
    }

    async function decide(decision) {
      if (!state.selected || state.reviewing || state.loading) return;
      const recipe = state.selected;
      if (decision === 'published' && (!recipe.recipe_ingredients.length || !recipe.recipe_steps.length)) {
        await ui.showError({ message: 'Cần có ít nhất một nguyên liệu và một bước nấu để duyệt.' }, alert);
        return;
      }
      if (!window.confirm((decision === 'published' ? 'Duyệt và xuất bản' : 'Từ chối') + ' công thức "' + recipe.title + '"?')) return;
      state.reviewing = true;
      setBusy(true);
      alert.hidden = true;
      try {
        const response = await window.YumieApprovalDao.reviewRecipe(recipe, decision);
        if (response.error) {
          await ui.showError(response.error, alert);
          // Never retry moderation automatically after an uncertain network outcome.
          if (response.error.type === 'conflict') {
            state.selected = null;
            inspector.textContent = 'Công thức đã thay đổi. Bấm Tải lại để xem dữ liệu hiện tại.';
          }
          return;
        }
        if (decision === 'published') state.approved += 1;
        else state.rejected += 1;
        document.getElementById('ap-stat-approved').textContent = state.approved;
        document.getElementById('ap-stat-rejected').textContent = state.rejected;
        window.YumieUI.showToast(decision === 'published' ? 'Đã duyệt công thức.' : 'Đã từ chối công thức.');
        state.selected = null;
        if (window.YumieNavigation) window.YumieNavigation.refresh();
        await load();
      } finally {
        state.reviewing = false;
        setBusy(false);
      }
    }

    async function selectRecipe(id) {
      if (state.reviewing) return;
      const request = ++state.detailRequest;
      state.selected = null;
      inspector.textContent = 'Đang tải công thức, nguyên liệu và các bước nấu…';
      const response = await window.YumieRecipeDao.getRecipeById(id);
      if (request !== state.detailRequest) return;
      if (response.error) { await ui.showError(response.error, inspector); return; }
      const recipe = response.data;
      ui.clear(inspector);
      const body = ui.element('div', 'approval-inspector-body');
      ui.renderRecipeDetail(body, recipe);
      const hero = ui.element('div', 'approval-hero-grid');
      const photo = body.firstChild;
      photo.className = 'approval-hero-photo';
      hero.appendChild(photo);
      const introduction = ui.element('div');
      // Reuse the incumbent photo/summary grid; keep the shared detail DOM safe.
      for (let i = 0; i < 5; i += 1) introduction.appendChild(body.firstChild);
      hero.appendChild(introduction);
      body.insertBefore(hero, body.firstChild);
      inspector.appendChild(body);
      if (recipe.status !== 'pending') {
        body.appendChild(ui.element('p', 'alert alert--info', 'Công thức này không còn chờ duyệt. Hãy tải lại hàng đợi.'));
        return;
      }
      state.selected = recipe;
      const panel = ui.element('div', 'approval-decision-panel');
      const actions = ui.element('div', 'approval-decision-actions');
      const approve = ui.element('button', 'btn btn-primary', 'Duyệt và xuất bản');
      const reject = ui.element('button', 'btn btn-secondary', 'Từ chối');
      approve.type = 'button';
      reject.type = 'button';
      approve.dataset.review = 'published';
      reject.dataset.review = 'rejected';
      approve.addEventListener('click', function () { decide('published'); });
      reject.addEventListener('click', function () { decide('rejected'); });
      actions.append(approve, reject);
      panel.appendChild(actions);
      inspector.appendChild(panel);
      if (!recipe.recipe_ingredients.length || !recipe.recipe_steps.length) {
        approve.disabled = true;
        body.appendChild(ui.element('p', 'alert alert--error', 'Chưa đủ nguyên liệu và bước nấu để xuất bản. Có thể mở trình biên tập để bổ sung.'));
      }
      const edit = ui.element('a', 'btn btn-secondary btn-sm', 'Mở trình biên tập');
      edit.href = './recipe-form.html?id=' + encodeURIComponent(id);
      body.appendChild(edit);
    }

    async function load() {
      if (!adminReady) return;
      const request = ++state.request;
      state.detailRequest += 1;
      state.selected = null;
      state.loading = true;
      loading.hidden = false;
      alert.hidden = true;
      ui.clear(list);
      inspector.textContent = 'Chọn một công thức để xem chi tiết.';
      setBusy(true);
      const response = await window.YumieApprovalDao.getPendingRecipes({ page: state.page, search: state.search });
      if (request !== state.request) return;
      state.loading = false;
      loading.hidden = true;
      setBusy(false);
      if (response.error) { await ui.showError(response.error, alert); return; }
      const data = response.data;
      const pages = Math.max(1, Math.ceil(data.totalCount / 10));
      if (state.page > pages) { state.page = pages; return load(); }
      state.items = data.items;
      document.getElementById('ap-stat-pending').textContent = data.totalCount;
      document.getElementById('ap-queue-empty').hidden = data.items.length > 0;
      for (let i = 0; i < data.items.length; i += 1) {
        const recipe = data.items[i];
        const item = ui.element('li');
        const button = ui.element('button', 'approval-queue-btn');
        button.type = 'button';
        const caption = ui.element('span', 'approval-queue-body');
        caption.append(ui.element('span', 'approval-queue-title', recipe.title), ui.element('span', 'approval-queue-meta', ui.date(recipe.updated_at)));
        button.append(ui.image(recipe.image_url, recipe.title, 'approval-queue-thumb'), caption);
        button.addEventListener('click', function () { selectRecipe(recipe.id); });
        item.appendChild(button);
        list.appendChild(item);
      }
      ui.pagination(document.getElementById('ap-pagination'), state.page, data.totalCount, 10, function (page) {
        if (state.reviewing) return;
        state.page = page;
        load();
      });
      const requestedId = new URLSearchParams(window.location.search).get('id');
      if (requestedId && data.items.some(function (item) { return item.id === requestedId; })) {
        selectRecipe(requestedId);
        window.history.replaceState(null, '', './approvals.html');
      }
    }

    search.addEventListener('input', function () {
      window.clearTimeout(timer);
      timer = window.setTimeout(function () { state.search = search.value.trim(); state.page = 1; load(); }, 300);
    });
    refresh.addEventListener('click', load);
    window.YumieAuthGuard.waitForAdminReady().then(function () { adminReady = true; load(); });
  });
})();

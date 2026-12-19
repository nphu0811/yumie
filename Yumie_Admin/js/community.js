(function () {
  'use strict';

  document.addEventListener('DOMContentLoaded', function () {
    if (document.body.getAttribute('data-page') !== 'community') return;

    const ui = window.YumiePageUI;
    const list = document.getElementById('cm-queue-list');
    const inspector = document.getElementById('cm-inspector-card');
    const alertBox = document.getElementById('cm-error');
    const noticeBox = document.getElementById('cm-notice');
    const loadingBox = document.getElementById('cm-loading');
    const searchInput = document.getElementById('cm-search-input');
    const refreshBtn = document.getElementById('cm-refresh-btn');
    const tabBtns = document.querySelectorAll('[data-community-tab]');
    const publicWorkbench = document.getElementById('cm-public-workbench');
    const removedPanel = document.getElementById('cm-removed-panel');
    const removedTbody = document.getElementById('cm-removed-tbody');
    const removedTableWrap = document.getElementById('cm-removed-table-wrap');
    const removedEmpty = document.getElementById('cm-removed-empty');

    const state = {
      activeTab: 'public',
      page: 1,
      search: '',
      items: [],
      selected: null,
      loading: false,
      removing: false,
      request: 0,
      detailRequest: 0,
      removedSessionCount: 0
    };
    let searchTimer = null;
    let adminReady = false;

    function setBusy(busy) {
      refreshBtn.disabled = busy;
      searchInput.disabled = busy;
      const queueBtns = list.querySelectorAll('button');
      for (let i = 0; i < queueBtns.length; i += 1) queueBtns[i].disabled = busy;
      const removeBtn = inspector.querySelector('[data-remove-public]');
      if (removeBtn) removeBtn.disabled = busy;
      const reasonEl = document.getElementById('cm-remove-reason');
      if (reasonEl) reasonEl.disabled = busy;
      const pagerBtns = document.getElementById('cm-pagination').querySelectorAll('button');
      for (let j = 0; j < pagerBtns.length; j += 1) pagerBtns[j].disabled = busy;
    }

    function syncTabs() {
      for (let i = 0; i < tabBtns.length; i += 1) {
        tabBtns[i].classList.toggle('is-active', tabBtns[i].dataset.communityTab === state.activeTab);
      }
      publicWorkbench.hidden = state.activeTab !== 'public';
      removedPanel.hidden = state.activeTab !== 'removed';
    }

    async function handleRemoveSelected() {
      if (!state.selected || state.removing || state.loading) return;
      const recipe = state.selected;
      const reasonEl = document.getElementById('cm-remove-reason');
      const reason = reasonEl ? reasonEl.value.trim() : '';

      const confirmText = reason
        ? 'Gỡ công thức công khai "' + recipe.title + '" khỏi cộng đồng với lý do: "' + reason + '"?'
        : 'Gỡ công thức công khai "' + recipe.title + '" khỏi cộng đồng? (Tác giả vẫn thấy trạng thái Đã gỡ và không thể tự đăng lại Công khai.)';
      if (!window.confirm(confirmText)) return;

      state.removing = true;
      setBusy(true);
      alertBox.hidden = true;
      try {
        const res = await window.YumieCommunityDao.removePublicRecipe(recipe, reason);
        if (res.error) {
          await ui.showError(res.error, alertBox);
          // Never auto-retry PT409 conflicts.
          if (res.error.type === 'conflict') {
            state.selected = null;
            inspector.textContent = 'Công thức đã thay đổi hoặc đã chuyển về Riêng tư. Hãy bấm Tải lại danh sách.';
          }
          return;
        }
        state.removedSessionCount += 1;
        document.getElementById('cm-stat-removed-session').textContent = String(state.removedSessionCount);
        if (window.YumieUI) window.YumieUI.showToast('Đã gỡ công thức vi phạm khỏi cộng đồng.');
        state.selected = null;
        if (window.YumieNavigation) window.YumieNavigation.refresh();
        await Promise.all([loadPublicList(), loadRemovedHistory()]);
      } finally {
        state.removing = false;
        setBusy(false);
      }
    }

    async function selectRecipe(id) {
      if (state.removing) return;
      const reqId = ++state.detailRequest;
      state.selected = null;
      inspector.textContent = 'Đang tải chi tiết công thức công khai…';
      const response = await window.YumieCommunityDao.getPublicCommunityDetail(id);
      if (reqId !== state.detailRequest) return;
      if (response.error) {
        await ui.showError(response.error, inspector);
        return;
      }

      const recipe = response.data;
      state.selected = recipe;
      ui.clear(inspector);

      const body = ui.element('div', 'approval-inspector-body');
      ui.renderRecipeDetail(body, recipe, { communityMode: true });
      const hero = ui.element('div', 'approval-hero-grid');
      const photo = body.firstChild;
      photo.className = 'approval-hero-photo';
      hero.appendChild(photo);
      const intro = ui.element('div');
      for (let i = 0; i < 5; i += 1) {
        if (body.firstChild) intro.appendChild(body.firstChild);
      }
      hero.appendChild(intro);
      body.insertBefore(hero, body.firstChild);
      inspector.appendChild(body);

      const panel = ui.element('div', 'approval-decision-panel');
      const label = document.createElement('label');
      label.className = 'field-label';
      label.setAttribute('for', 'cm-remove-reason');
      label.textContent = 'Lý do gỡ bài (hiển thị cho tác giả, tùy chọn)';

      const reasonInput = document.createElement('textarea');
      reasonInput.id = 'cm-remove-reason';
      reasonInput.className = 'textarea';
      reasonInput.rows = 2;
      reasonInput.maxLength = 300;
      reasonInput.placeholder = 'VD: Nội dung không phù hợp, spam hoặc sai thông tin nghiêm trọng...';

      const actions = ui.element('div', 'approval-decision-actions');
      actions.style.marginTop = '10px';
      const removeBtn = ui.element('button', 'btn btn-danger', 'Gỡ khỏi cộng đồng');
      removeBtn.type = 'button';
      removeBtn.setAttribute('data-remove-public', 'true');
      removeBtn.addEventListener('click', handleRemoveSelected);

      actions.appendChild(removeBtn);
      panel.append(label, reasonInput, actions);
      inspector.appendChild(panel);
    }

    async function loadPublicList() {
      if (!adminReady) return;
      const reqId = ++state.request;
      state.detailRequest += 1;
      state.selected = null;
      state.loading = true;
      loadingBox.hidden = false;
      alertBox.hidden = true;
      noticeBox.hidden = true;
      ui.clear(list);
      inspector.textContent = 'Chọn một công thức Công khai để xem chi tiết hoặc gỡ nếu vi phạm.';
      setBusy(true);

      const response = await window.YumieCommunityDao.getPublicCommunityRecipes({
        page: state.page,
        search: state.search,
        pageSize: 10
      });
      if (reqId !== state.request) return;
      state.loading = false;
      loadingBox.hidden = true;
      setBusy(false);

      if (response.error) {
        await ui.showError(response.error, alertBox);
        return;
      }

      const data = response.data;
      if (data.migrationRequired) {
        noticeBox.textContent = 'Cơ sở dữ liệu hiện tại chưa chạy migration 009–010 (thiếu cột visibility/category). Hãy chạy migration để kích hoạt Kiểm duyệt cộng đồng.';
        noticeBox.hidden = false;
      }

      const pages = Math.max(1, Math.ceil(data.totalCount / 10));
      if (state.page > pages) {
        state.page = pages;
        return loadPublicList();
      }

      state.items = data.items || [];
      document.getElementById('cm-stat-public').textContent = String(data.totalCount);
      document.getElementById('cm-queue-empty').hidden = state.items.length > 0;

      for (let i = 0; i < state.items.length; i += 1) {
        const recipe = state.items[i];
        const li = ui.element('li');
        const btn = ui.element('button', 'approval-queue-btn');
        btn.type = 'button';
        const caption = ui.element('span', 'approval-queue-body');
        const metaText = (recipe.author_display_name || 'Người dùng Yumie') + ' · ' + ui.date(recipe.published_at || recipe.updated_at);
        caption.append(
          ui.element('span', 'approval-queue-title', recipe.title),
          ui.element('span', 'approval-queue-meta', metaText)
        );
        btn.append(ui.image(recipe.image_url, recipe.title, 'approval-queue-thumb'), caption);
        btn.addEventListener('click', function () { selectRecipe(recipe.id); });
        li.appendChild(btn);
        list.appendChild(li);
      }

      ui.pagination(document.getElementById('cm-pagination'), state.page, data.totalCount, 10, function (nextPage) {
        if (state.removing) return;
        state.page = nextPage;
        loadPublicList();
      });

      const requestedId = new URLSearchParams(window.location.search).get('id');
      if (requestedId && state.items.some(function (item) { return item.id === requestedId; })) {
        selectRecipe(requestedId);
        window.history.replaceState(null, '', './community.html');
      }
    }

    async function loadRemovedHistory() {
      if (!adminReady) return;
      const res = await window.YumieCommunityDao.getRemovedCommunityRecipes(50);
      if (res.error) {
        if (res.error.type === 'missing_rpc') {
          document.getElementById('cm-stat-removed-total').textContent = '0';
          removedTableWrap.hidden = true;
          removedEmpty.hidden = false;
          return;
        }
        await ui.showError(res.error, alertBox);
        return;
      }

      const rows = res.data || [];
      document.getElementById('cm-stat-removed-total').textContent = String(rows.length);
      ui.clear(removedTbody);
      removedTableWrap.hidden = rows.length === 0;
      removedEmpty.hidden = rows.length > 0;

      for (let i = 0; i < rows.length; i += 1) {
        const row = rows[i];
        const tr = document.createElement('tr');
        const tdTitle = ui.element('td', '', row.title || '—');
        tdTitle.dataset.label = 'Món ăn';
        const tdAuthor = ui.element('td', '', row.author_display_name || 'Người dùng Yumie');
        tdAuthor.dataset.label = 'Tác giả';
        const tdNote = ui.element('td', '', row.moderation_note || 'Vi phạm tiêu chuẩn cộng đồng');
        tdNote.dataset.label = 'Lý do gỡ';
        const tdDate = ui.element('td', 'col-nowrap', ui.date(row.removed_at));
        tdDate.dataset.label = 'Thời điểm gỡ';
        tr.append(tdTitle, tdAuthor, tdNote, tdDate);
        removedTbody.appendChild(tr);
      }
    }

    searchInput.addEventListener('input', function () {
      window.clearTimeout(searchTimer);
      searchTimer = window.setTimeout(function () {
        state.search = searchInput.value.trim();
        state.page = 1;
        loadPublicList();
      }, 300);
    });

    for (let i = 0; i < tabBtns.length; i += 1) {
      tabBtns[i].addEventListener('click', function (event) {
        state.activeTab = event.currentTarget.dataset.communityTab || 'public';
        syncTabs();
        if (state.activeTab === 'removed') {
          loadRemovedHistory();
        }
      });
    }

    refreshBtn.addEventListener('click', function () {
      loadPublicList();
      loadRemovedHistory();
    });

    syncTabs();
    window.YumieAuthGuard.waitForAdminReady().then(function () {
      adminReady = true;
      loadPublicList();
      loadRemovedHistory();
    });
  });
})();

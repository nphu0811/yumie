/* ==========================================================================
   YUMIE ADMIN — INGREDIENTS PAGE CONTROLLER (js/ingredients.js)
   --------------------------------------------------------------------------
   Xử lý giao diện quản lý nguyên liệu thật (public.ingredients):
   - Chỉ tải dữ liệu sau khi auth-guard xác minh phiên và quyền Admin.
   - Tìm kiếm theo tên, lọc theo 9 nhóm chuẩn Schema V2.
   - Thêm, sửa, xóa nguyên liệu, kiểm tra trùng tên và chặn xóa khi đang dùng.
   - Dựng giao diện hoàn toàn bằng createElement + textContent (chống XSS).
   ========================================================================== */

(function () {
  'use strict';

  const PAGE_SIZE = 8;
  const VALID_GROUP_CODES = [
    'thit', 'ga', 'ca', 'trung', 'dau_hu', 'rau', 'ca_chua', 'mi_bun', 'khac'
  ];

  const state = {
    search: '',
    group: 'all',
    page: 1,
    items: [],
    usageMap: {},
    totalUnfilteredCount: 0,
    isSaving: false,
    isDeleting: false
  };

  let editingIngredientId = null;
  let deletingIngredient = null;
  let searchDebounceTimer = null;

  function showPageToast(message) {
    if (window.YumieUI && typeof window.YumieUI.showToast === 'function') {
      window.YumieUI.showToast(message);
    }
  }

  function clearChildren(element) {
    if (!element) return;
    while (element.firstChild) {
      element.removeChild(element.firstChild);
    }
  }

  function isValidGroupCode(groupCode) {
    for (let i = 0; i < VALID_GROUP_CODES.length; i += 1) {
      if (VALID_GROUP_CODES[i] === groupCode) {
        return true;
      }
    }
    return false;
  }

  async function checkAndHandleAuthFailure(daoError) {
    if (!daoError) return false;
    if (daoError.type === 'unauthenticated' || daoError.type === 'forbidden') {
      if (window.YumieAuthGuard && typeof window.YumieAuthGuard.handleApiAuthError === 'function') {
        await window.YumieAuthGuard.handleApiAuthError(daoError.type);
      }
      return true;
    }
    return false;
  }

  function initIngredientsController() {
    const tbody = document.getElementById('ing-table-tbody');
    if (!tbody) return;

    const sidebarCountEl = document.getElementById('sidebar-ing-count');
    const totalSummaryEl = document.getElementById('ing-total-summary');
    const resultSummaryEl = document.getElementById('ing-result-summary');
    const activeTagsEl = document.getElementById('ing-active-tags');

    const apiErrorBanner = document.getElementById('ing-api-error');
    const apiErrorText = document.getElementById('ing-api-error-text');
    const retryBtn = document.getElementById('ing-retry-btn');

    const loadingState = document.getElementById('ing-loading-state');
    const tableWrap = document.getElementById('ing-table-wrap');
    const emptyState = document.getElementById('ing-empty-state');
    const emptyTitle = document.getElementById('ing-empty-title');
    const emptyDesc = document.getElementById('ing-empty-desc');
    const emptyAddBtn = document.getElementById('ing-empty-add-btn');
    const emptyResetBtn = document.getElementById('ing-empty-reset-btn');

    const paginationBar = document.getElementById('ing-pagination-bar');
    const paginationInfo = document.getElementById('ing-pagination-info');
    const paginationControls = document.getElementById('ing-pagination-controls');

    const searchInput = document.getElementById('ing-search-input');
    const groupSelect = document.getElementById('ing-group-select');
    const resetBtn = document.getElementById('ing-reset-btn');
    const groupTabs = document.querySelectorAll('[data-ing-group]');
    const addBtn = document.getElementById('ing-add-btn');

    // Add / Edit Modal Elements
    const formDialog = document.getElementById('ingredient-form-dialog');
    const modalForm = document.getElementById('ing-modal-form');
    const dialogTitle = document.getElementById('ing-dialog-title');
    const modalErrorBox = document.getElementById('ing-modal-error');
    const modalErrorText = document.getElementById('ing-modal-error-text');
    const nameInput = document.getElementById('ing-input-name');
    const nameError = document.getElementById('ing-input-name-error');
    const modalGroupSelect = document.getElementById('ing-input-group');
    const modalCancelBtn = document.getElementById('ing-modal-cancel');
    const modalSaveBtn = document.getElementById('ing-modal-save');

    // Delete Modal Elements
    const deleteDialog = document.getElementById('ingredient-delete-dialog');
    const deleteDesc = document.getElementById('ing-del-desc');
    const deleteErrorBox = document.getElementById('ing-del-error');
    const deleteErrorText = document.getElementById('ing-del-error-text');
    const deleteCancelBtn = document.getElementById('ing-del-cancel');
    const deleteConfirmBtn = document.getElementById('ing-del-confirm');

    function syncGroupTabHighlight() {
      for (let i = 0; i < groupTabs.length; i += 1) {
        const tab = groupTabs[i];
        const tabGroup = tab.getAttribute('data-ing-group');
        tab.classList.toggle('is-active', tabGroup === state.group);
      }
    }

    function renderActiveFilterTags() {
      clearChildren(activeTagsEl);
      const trimmedSearch = state.search.trim();

      if (trimmedSearch) {
        const searchTag = document.createElement('span');
        searchTag.className = 'filter-tag';
        searchTag.textContent = 'Từ khóa: "' + trimmedSearch + '"';
        activeTagsEl.appendChild(searchTag);
      }

      if (state.group !== 'all') {
        const groupTag = document.createElement('span');
        groupTag.className = 'filter-tag';
        groupTag.textContent = 'Nhóm: ' + window.YumieIngredientDao.getGroupLabel(state.group) + ' (' + state.group + ')';
        activeTagsEl.appendChild(groupTag);
      }
    }

    function renderPagination(totalItems, totalPages) {
      clearChildren(paginationControls);

      if (totalItems === 0) {
        paginationBar.hidden = true;
        return;
      }

      paginationBar.hidden = false;
      paginationInfo.textContent = 'Trang ' + state.page + ' / ' + totalPages + ' · Tối đa ' + PAGE_SIZE + ' nguyên liệu mỗi trang';

      const prevBtn = document.createElement('button');
      prevBtn.type = 'button';
      prevBtn.className = 'page-btn';
      prevBtn.setAttribute('data-ing-nav', 'prev');
      prevBtn.disabled = state.page <= 1;
      prevBtn.textContent = 'Trước';
      paginationControls.appendChild(prevBtn);

      for (let p = 1; p <= totalPages; p += 1) {
        const pageBtn = document.createElement('button');
        pageBtn.type = 'button';
        pageBtn.className = 'page-btn' + (p === state.page ? ' is-current' : '');
        pageBtn.setAttribute('data-ing-page', String(p));
        if (p === state.page) {
          pageBtn.setAttribute('aria-current', 'page');
        }
        pageBtn.textContent = String(p);
        paginationControls.appendChild(pageBtn);
      }

      const nextBtn = document.createElement('button');
      nextBtn.type = 'button';
      nextBtn.className = 'page-btn';
      nextBtn.setAttribute('data-ing-nav', 'next');
      nextBtn.disabled = state.page >= totalPages;
      nextBtn.textContent = 'Sau';
      paginationControls.appendChild(nextBtn);
    }

    function buildIngredientTableRow(ingredient) {
      const tr = document.createElement('tr');
      const usedCount = Number(state.usageMap[ingredient.id] || 0);

      // 1. Tên nguyên liệu
      const tdName = document.createElement('td');
      tdName.className = 'cell-dish';
      tdName.setAttribute('data-label', 'Tên nguyên liệu');
      const infoDiv = document.createElement('div');
      infoDiv.className = 'dish-info';
      const titleDiv = document.createElement('div');
      titleDiv.className = 'dish-title';
      titleDiv.textContent = ingredient.name;
      infoDiv.appendChild(titleDiv);
      tdName.appendChild(infoDiv);
      tr.appendChild(tdName);

      // 2. Nhóm nguyên liệu
      const tdGroup = document.createElement('td');
      tdGroup.className = 'col-nowrap';
      tdGroup.setAttribute('data-label', 'Nhóm nguyên liệu');
      const groupChip = document.createElement('span');
      groupChip.className = 'category-chip';
      groupChip.textContent = window.YumieIngredientDao.getGroupLabel(ingredient.ingredient_group) + ' (' + ingredient.ingredient_group + ')';
      tdGroup.appendChild(groupChip);
      tr.appendChild(tdGroup);

      // 3. Mức độ sử dụng trong công thức
      const tdUsage = document.createElement('td');
      tdUsage.className = 'col-nowrap';
      tdUsage.setAttribute('data-label', 'Sử dụng trong công thức');
      const usageSpan = document.createElement('span');
      usageSpan.className = 'time-value';
      if (usedCount > 0) {
        usageSpan.textContent = 'Đang dùng (' + usedCount + ' dòng)';
      } else {
        usageSpan.textContent = 'Chưa sử dụng';
        usageSpan.style.fontWeight = '400';
        usageSpan.style.color = 'var(--color-text-muted)';
      }
      tdUsage.appendChild(usageSpan);
      tr.appendChild(tdUsage);

      // 4. Mã UUID rút gọn
      const tdId = document.createElement('td');
      tdId.className = 'col-nowrap';
      tdId.setAttribute('data-label', 'Mã nguyên liệu');
      const idSpan = document.createElement('span');
      idSpan.className = 'source-cell';
      idSpan.title = ingredient.id;
      idSpan.textContent = String(ingredient.id || '').slice(0, 8) + '...';
      tdId.appendChild(idSpan);
      tr.appendChild(tdId);

      // 5. Nút thao tác Sửa / Xóa
      const tdActions = document.createElement('td');
      tdActions.className = 'col-actions';
      tdActions.setAttribute('data-label', 'Thao tác');
      const actionsWrap = document.createElement('div');
      actionsWrap.className = 'row-actions';

      const editBtn = document.createElement('button');
      editBtn.type = 'button';
      editBtn.className = 'action-btn';
      editBtn.setAttribute('data-ing-edit', ingredient.id);
      editBtn.textContent = 'Sửa';

      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'action-btn action-btn--delete';
      delBtn.setAttribute('data-ing-delete', ingredient.id);
      delBtn.textContent = 'Xóa';

      actionsWrap.appendChild(editBtn);
      actionsWrap.appendChild(delBtn);
      tdActions.appendChild(actionsWrap);
      tr.appendChild(tdActions);

      return tr;
    }

    function renderCurrentPage() {
      syncGroupTabHighlight();
      renderActiveFilterTags();

      const totalItems = state.items.length;
      const totalPages = Math.max(1, Math.ceil(totalItems / PAGE_SIZE));
      if (state.page > totalPages) {
        state.page = totalPages;
      }

      clearChildren(tbody);

      const hasFilter = Boolean(state.search.trim()) || state.group !== 'all';

      if (totalItems === 0) {
        tableWrap.hidden = true;
        emptyState.hidden = false;
        renderPagination(0, 1);

        if (hasFilter) {
          emptyTitle.textContent = 'Không tìm thấy nguyên liệu phù hợp';
          emptyDesc.textContent = 'Không có nguyên liệu nào khớp với từ khóa hoặc nhóm đang chọn. Hãy thử đặt lại bộ lọc.';
          if (emptyResetBtn) emptyResetBtn.hidden = false;
          resultSummaryEl.textContent = '0 nguyên liệu phù hợp bộ lọc';
        } else {
          emptyTitle.textContent = 'Chưa có nguyên liệu nào';
          emptyDesc.textContent = 'Bảng public.ingredients trên Supabase hiện đang trống. Hãy thêm nguyên liệu đầu tiên để sử dụng khi soạn công thức.';
          if (emptyResetBtn) emptyResetBtn.hidden = true;
          resultSummaryEl.textContent = 'Kho nguyên liệu đang trống (0 bản ghi)';
        }
        return;
      }

      emptyState.hidden = true;
      tableWrap.hidden = false;

      const startIdx = (state.page - 1) * PAGE_SIZE;
      const endIdx = Math.min(startIdx + PAGE_SIZE, totalItems);
      const pageSlice = state.items.slice(startIdx, endIdx);

      for (let i = 0; i < pageSlice.length; i += 1) {
        tbody.appendChild(buildIngredientTableRow(pageSlice[i]));
      }

      resultSummaryEl.textContent = 'Hiển thị ' + (startIdx + 1) + '–' + endIdx + ' trên ' + totalItems + ' nguyên liệu';
      renderPagination(totalItems, totalPages);
    }

    async function loadIngredientsFromSupabase() {
      loadingState.hidden = false;
      tableWrap.hidden = true;
      emptyState.hidden = true;
      paginationBar.hidden = true;
      apiErrorBanner.hidden = true;

      const hasFilter = Boolean(state.search.trim()) || state.group !== 'all';

      // Lấy danh sách theo bộ lọc hiện tại
      const listResult = await window.YumieIngredientDao.getIngredients({
        search: state.search,
        group: state.group
      });

      if (listResult.error) {
        loadingState.hidden = true;
        const handledAuth = await checkAndHandleAuthFailure(listResult.error);
        if (handledAuth) return;

        apiErrorText.textContent = listResult.error.message;
        apiErrorBanner.hidden = false;
        resultSummaryEl.textContent = 'Tải danh sách nguyên liệu thất bại';
        totalSummaryEl.textContent = 'Lỗi kết nối dữ liệu';
        return;
      }

      state.items = listResult.data || [];

      // Cập nhật tổng số nguyên liệu toàn kho để hiển thị trên Sidebar & Header
      if (!hasFilter) {
        state.totalUnfilteredCount = state.items.length;
      } else {
        const allResult = await window.YumieIngredientDao.getIngredients({ group: 'all' });
        if (!allResult.error && Array.isArray(allResult.data)) {
          state.totalUnfilteredCount = allResult.data.length;
        }
      }

      if (sidebarCountEl) {
        sidebarCountEl.textContent = String(state.totalUnfilteredCount);
      }
      if (totalSummaryEl) {
        totalSummaryEl.textContent = 'Tổng cộng ' + state.totalUnfilteredCount + ' nguyên liệu trong cơ sở dữ liệu';
      }

      // Kiểm tra số dòng công thức đang tham chiếu từng nguyên liệu
      const ids = [];
      for (let i = 0; i < state.items.length; i += 1) {
        ids.push(state.items[i].id);
      }

      const usageResult = await window.YumieIngredientDao.getIngredientUsageCounts(ids);
      state.usageMap = (!usageResult.error && usageResult.data) ? usageResult.data : {};

      loadingState.hidden = true;
      renderCurrentPage();
    }

    function openIngredientModal(ingredientToEdit) {
      modalErrorBox.hidden = true;
      nameInput.classList.remove('is-error');
      nameError.hidden = true;

      if (ingredientToEdit) {
        editingIngredientId = ingredientToEdit.id;
        dialogTitle.textContent = 'Chỉnh sửa nguyên liệu';
        nameInput.value = ingredientToEdit.name || '';
        modalGroupSelect.value = isValidGroupCode(ingredientToEdit.ingredient_group)
          ? ingredientToEdit.ingredient_group
          : 'khac';
      } else {
        editingIngredientId = null;
        dialogTitle.textContent = 'Thêm nguyên liệu mới';
        modalForm.reset();
        modalGroupSelect.value = (state.group !== 'all' && isValidGroupCode(state.group))
          ? state.group
          : 'khac';
      }

      if (formDialog && typeof formDialog.showModal === 'function') {
        formDialog.showModal();
        nameInput.focus();
      }
    }

    function openDeleteModal(ingredient) {
      deletingIngredient = ingredient;
      deleteErrorBox.hidden = true;

      const usedCount = Number(state.usageMap[ingredient.id] || 0);
      if (usedCount > 0) {
        deleteDesc.textContent =
          'Nguyên liệu "' + ingredient.name + '" hiện đang được sử dụng trong ' +
          usedCount + ' dòng công thức. Hệ thống không xóa dây chuyền công thức để bảo toàn dữ liệu.';
        deleteConfirmBtn.disabled = true;
        deleteErrorText.textContent =
          'Không thể xóa khi nguyên liệu đang được sử dụng. Hãy gỡ nguyên liệu này khỏi các công thức liên quan trước.';
        deleteErrorBox.hidden = false;
      } else {
        deleteDesc.textContent =
          'Bạn có chắc chắn muốn xóa vĩnh viễn nguyên liệu "' + ingredient.name + '" khỏi bảng public.ingredients không?';
        deleteConfirmBtn.disabled = false;
      }

      if (deleteDialog && typeof deleteDialog.showModal === 'function') {
        deleteDialog.showModal();
      }
    }

    async function handleSaveIngredient(event) {
      event.preventDefault();
      if (state.isSaving) return;

      modalErrorBox.hidden = true;
      nameInput.classList.remove('is-error');
      nameError.hidden = true;

      const cleanName = nameInput.value.trim();
      const selectedGroup = modalGroupSelect.value;

      if (cleanName.length < 2 || cleanName.length > 100) {
        nameInput.classList.add('is-error');
        nameError.hidden = false;
        nameInput.focus();
        return;
      }

      if (!isValidGroupCode(selectedGroup)) {
        modalErrorText.textContent = 'Nhóm nguyên liệu không hợp lệ theo Schema V2.';
        modalErrorBox.hidden = false;
        return;
      }

      state.isSaving = true;
      modalSaveBtn.disabled = true;
      modalCancelBtn.disabled = true;
      modalSaveBtn.textContent = 'Đang lưu...';

      try {
        let saveResult;
        // Không gán created_by để nguyên liệu dùng chung được kiểm tra bởi policy ingredients_insert_admin
        if (editingIngredientId) {
          saveResult = await window.YumieIngredientDao.updateIngredient(editingIngredientId, {
            name: cleanName,
            ingredient_group: selectedGroup
          });
        } else {
          saveResult = await window.YumieIngredientDao.createIngredient({
            name: cleanName,
            ingredient_group: selectedGroup
          });
        }

        if (saveResult.error) {
          const handledAuth = await checkAndHandleAuthFailure(saveResult.error);
          if (handledAuth) return;

          modalErrorText.textContent = saveResult.error.message;
          modalErrorBox.hidden = false;
          if (saveResult.error.type === 'duplicate') {
            nameInput.classList.add('is-error');
            nameInput.focus();
          }
          return;
        }

        const wasEditing = Boolean(editingIngredientId);
        editingIngredientId = null;
        formDialog.close();

        if (!wasEditing) {
          state.page = 1;
        }

        showPageToast(
          wasEditing
            ? 'Đã cập nhật nguyên liệu "' + cleanName + '".'
            : 'Đã thêm nguyên liệu "' + cleanName + '" vào cơ sở dữ liệu.'
        );
        await loadIngredientsFromSupabase();
      } finally {
        state.isSaving = false;
        modalSaveBtn.disabled = false;
        modalCancelBtn.disabled = false;
        modalSaveBtn.textContent = 'Lưu nguyên liệu';
      }
    }

    async function handleConfirmDelete() {
      if (!deletingIngredient || state.isDeleting) return;

      deleteErrorBox.hidden = true;
      state.isDeleting = true;
      deleteConfirmBtn.disabled = true;
      deleteCancelBtn.disabled = true;
      deleteConfirmBtn.textContent = 'Đang xóa...';

      try {
        const delResult = await window.YumieIngredientDao.deleteIngredient(deletingIngredient.id);
        if (delResult.error) {
          const handledAuth = await checkAndHandleAuthFailure(delResult.error);
          if (handledAuth) return;

          deleteErrorText.textContent = delResult.error.message;
          deleteErrorBox.hidden = false;
          if (delResult.error.type !== 'in_use') {
            deleteConfirmBtn.disabled = false;
          }
          return;
        }

        const removedName = deletingIngredient.name;
        deletingIngredient = null;
        deleteDialog.close();
        showPageToast('Đã xóa nguyên liệu "' + removedName + '".');
        await loadIngredientsFromSupabase();
      } finally {
        state.isDeleting = false;
        deleteCancelBtn.disabled = false;
        deleteConfirmBtn.textContent = 'Xóa nguyên liệu';
      }
    }

    function resetAllFilters() {
      state.search = '';
      state.group = 'all';
      state.page = 1;
      searchInput.value = '';
      groupSelect.value = 'all';
      loadIngredientsFromSupabase();
    }

    // Sự kiện tìm kiếm & lọc
    searchInput.addEventListener('input', function () {
      if (searchDebounceTimer) {
        window.clearTimeout(searchDebounceTimer);
      }
      searchDebounceTimer = window.setTimeout(function () {
        state.search = searchInput.value;
        state.page = 1;
        loadIngredientsFromSupabase();
      }, 250);
    });

    groupSelect.addEventListener('change', function () {
      state.group = groupSelect.value;
      state.page = 1;
      loadIngredientsFromSupabase();
    });

    for (let i = 0; i < groupTabs.length; i += 1) {
      groupTabs[i].addEventListener('click', function (event) {
        const chosenGroup = event.currentTarget.getAttribute('data-ing-group') || 'all';
        state.group = chosenGroup;
        groupSelect.value = chosenGroup;
        state.page = 1;
        loadIngredientsFromSupabase();
      });
    }

    resetBtn.addEventListener('click', resetAllFilters);
    if (emptyResetBtn) emptyResetBtn.addEventListener('click', resetAllFilters);
    if (retryBtn) retryBtn.addEventListener('click', loadIngredientsFromSupabase);

    // Sự kiện mở modal Thêm / Sửa / Xóa
    if (addBtn) {
      addBtn.addEventListener('click', function () {
        openIngredientModal(null);
      });
    }
    if (emptyAddBtn) {
      emptyAddBtn.addEventListener('click', function () {
        openIngredientModal(null);
      });
    }
    if (modalCancelBtn) {
      modalCancelBtn.addEventListener('click', function () {
        formDialog.close();
      });
    }

    modalForm.addEventListener('submit', handleSaveIngredient);

    tbody.addEventListener('click', function (event) {
      const editBtn = event.target.closest('[data-ing-edit]');
      if (editBtn) {
        const targetId = editBtn.getAttribute('data-ing-edit');
        for (let j = 0; j < state.items.length; j += 1) {
          if (state.items[j].id === targetId) {
            openIngredientModal(state.items[j]);
            break;
          }
        }
        return;
      }

      const delBtn = event.target.closest('[data-ing-delete]');
      if (delBtn) {
        const delId = delBtn.getAttribute('data-ing-delete');
        for (let k = 0; k < state.items.length; k += 1) {
          if (state.items[k].id === delId) {
            openDeleteModal(state.items[k]);
            break;
          }
        }
      }
    });

    if (deleteCancelBtn) {
      deleteCancelBtn.addEventListener('click', function () {
        deletingIngredient = null;
        deleteDialog.close();
      });
    }
    if (deleteConfirmBtn) {
      deleteConfirmBtn.addEventListener('click', handleConfirmDelete);
    }

    paginationControls.addEventListener('click', function (event) {
      const navBtn = event.target.closest('[data-ing-nav]');
      const pageBtn = event.target.closest('[data-ing-page]');
      if (navBtn) {
        const direction = navBtn.getAttribute('data-ing-nav');
        state.page += direction === 'next' ? 1 : -1;
        renderCurrentPage();
      } else if (pageBtn) {
        state.page = Number(pageBtn.getAttribute('data-ing-page')) || 1;
        renderCurrentPage();
      }
    });

    // Chỉ tải dữ liệu quản trị sau khi auth-guard xác minh phiên và quyền Admin
    window.YumieAuthGuard.waitForAdminReady().then(function () {
      loadIngredientsFromSupabase();
    });
  }

  document.addEventListener('DOMContentLoaded', initIngredientsController);
})();

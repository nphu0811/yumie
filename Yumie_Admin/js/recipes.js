/* ==========================================================================
   YUMIE ADMIN — RECIPES PAGE CONTROLLER (js/recipes.js)
   --------------------------------------------------------------------------
   Quản lý danh sách công thức thật từ Supabase (public.recipes):
   - Chỉ tải dữ liệu sau khi auth-guard xác minh phiên và quyền Admin.
   - Tìm kiếm theo tên, lọc loại món / độ khó / trạng thái, phân trang server-side.
   - Xem chi tiết công thức (recipe_ingredients + recipe_steps) trong ngăn trượt.
   - Chuyển sang trang chỉnh sửa (?id=...) và xóa công thức có xác nhận.
   - Dựng DOM hoàn toàn bằng createElement + textContent (chống XSS).
   ========================================================================== */

(function () {
  'use strict';

  const PAGE_SIZE = 6;
  const VALID_STATUSES = ['all', 'published', 'draft'];

  const state = {
    search: '',
    status: 'all',
    category: 'all',
    dishType: 'all',
    difficulty: 'all',
    page: 1,
    items: [],
    totalCount: 0,
    isDeleting: false
  };

  let pendingDeleteRecipe = null;
  let searchDebounceTimer = null;
  let lastDrawerTrigger = null;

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

  function isSafeHttpUrl(urlValue) {
    const raw = String(urlValue || '').trim();
    if (!raw) return false;
    try {
      const parsed = new URL(raw);
      return parsed.protocol === 'http:' || parsed.protocol === 'https:';
    } catch (_err) {
      return false;
    }
  }

  function isValidStatus(statusCode) {
    for (let i = 0; i < VALID_STATUSES.length; i += 1) {
      if (VALID_STATUSES[i] === statusCode) {
        return true;
      }
    }
    return false;
  }

  function formatDateTimeVi(isoString) {
    if (!isoString) return '—';
    const d = new Date(isoString);
    if (Number.isNaN(d.getTime())) return '—';
    return d.toLocaleDateString('vi-VN', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric'
    });
  }

  function formatTotalTimeText(recipe) {
    if (recipe.total_minutes !== null && recipe.total_minutes !== undefined) {
      return String(recipe.total_minutes) + ' phút';
    }
    const prep = recipe.prep_minutes;
    const cook = recipe.cook_minutes;
    if (prep !== null && prep !== undefined && cook !== null && cook !== undefined) {
      return String(Number(prep) + Number(cook)) + ' phút';
    }
    if (cook !== null && cook !== undefined) {
      return String(cook) + ' phút nấu';
    }
    if (prep !== null && prep !== undefined) {
      return String(prep) + ' phút chuẩn bị';
    }
    return 'Chưa rõ';
  }

  function buildStatusBadgeElement(statusCode) {
    const meta = window.YumieRecipeDao.getStatusMeta(statusCode);
    const span = document.createElement('span');
    span.className = 'badge ' + meta.badgeClass;
    span.title = 'Mã schema: ' + meta.code;
    span.textContent = meta.label + ' ';

    const codeSpan = document.createElement('span');
    codeSpan.className = 'badge-code';
    codeSpan.textContent = '(' + meta.code + ')';
    span.appendChild(codeSpan);
    return span;
  }

  function buildDishThumbnail(recipe) {
    const fallbackBox = document.createElement('div');
    fallbackBox.className = 'dish-thumb-placeholder';
    fallbackBox.setAttribute('aria-hidden', 'true');
    const titleStr = String(recipe.title || 'Y').trim();
    fallbackBox.textContent = titleStr ? titleStr.charAt(0).toUpperCase() : 'Y';

    if (!isSafeHttpUrl(recipe.image_url)) {
      return fallbackBox;
    }

    const wrapper = document.createElement('div');
    wrapper.style.display = 'contents';

    const img = document.createElement('img');
    img.className = 'dish-thumb';
    img.src = recipe.image_url.trim();
    img.alt = recipe.title || 'Ảnh món ăn';
    img.width = 44;
    img.height = 44;
    img.loading = 'lazy';
    img.addEventListener('error', function () {
      if (img.parentNode) {
        img.parentNode.replaceChild(fallbackBox, img);
      }
    });

    wrapper.appendChild(img);
    return img;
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

  function initRecipesController() {
    const tbody = document.getElementById('recipes-table-tbody');
    if (!tbody) return;

    const sidebarCountEl = document.getElementById('sidebar-recipe-count');
    const totalSummaryEl = document.getElementById('recipes-total-summary');
    const resultSummaryEl = document.getElementById('filter-result-summary');
    const activeTagsEl = document.getElementById('active-filter-tags');

    const apiErrorBanner = document.getElementById('recipes-api-error');
    const apiErrorText = document.getElementById('recipes-api-error-text');
    const retryBtn = document.getElementById('recipes-retry-btn');

    const quickTabs = document.querySelectorAll('[data-status-tab]');
    const searchInput = document.getElementById('recipe-search-input');
    const statusSelect = document.getElementById('filter-status');
    const categorySelect = document.getElementById('filter-category');
    const dishTypeSelect = document.getElementById('filter-dish-type');
    const difficultySelect = document.getElementById('filter-difficulty');
    const resetBtn = document.getElementById('reset-filters-btn');

    const loadingState = document.getElementById('recipes-loading-state');
    const tableWrap = document.getElementById('recipes-table-wrap');
    const emptyState = document.getElementById('recipes-empty-state');
    const emptyTitle = document.getElementById('recipes-empty-title');
    const emptyDesc = document.getElementById('recipes-empty-desc');
    const emptyResetBtn = document.getElementById('empty-reset-btn');

    const paginationBar = document.getElementById('recipes-pagination-bar');
    const paginationInfo = document.getElementById('pagination-info');
    const paginationControls = document.getElementById('pagination-controls');

    // Detail Drawer Elements
    const drawer = document.getElementById('recipe-drawer');
    const drawerBackdrop = document.getElementById('recipe-drawer-backdrop');
    const drawerTitle = document.getElementById('drawer-recipe-title');
    const drawerBody = document.getElementById('drawer-recipe-body');
    const drawerCloseBtn = document.getElementById('drawer-close-btn');
    const drawerEditBtn = document.getElementById('drawer-edit-btn');

    // Delete Modal Elements
    const deleteDialog = document.getElementById('delete-confirm-dialog');
    const deleteDesc = document.getElementById('delete-dialog-desc');
    const deleteErrorBox = document.getElementById('delete-dialog-error');
    const deleteErrorText = document.getElementById('delete-dialog-error-text');
    const deleteCancelBtn = document.getElementById('delete-cancel-btn');
    const deleteConfirmBtn = document.getElementById('delete-confirm-btn');

    // Đọc ?status= nếu đi từ đường dẫn ngoài
    const urlParams = new URLSearchParams(window.location.search);
    const paramStatus = urlParams.get('status');
    if (paramStatus && isValidStatus(paramStatus)) {
      state.status = paramStatus;
      statusSelect.value = paramStatus;
    }

    function syncQuickTabHighlight() {
      for (let i = 0; i < quickTabs.length; i += 1) {
        const tab = quickTabs[i];
        tab.classList.toggle('is-active', tab.getAttribute('data-status-tab') === state.status);
      }
    }

    function renderActiveFilterTags() {
      clearChildren(activeTagsEl);
      const trimmedSearch = state.search.trim();

      if (trimmedSearch) {
        const tag = document.createElement('span');
        tag.className = 'filter-tag';
        tag.textContent = 'Từ khóa: "' + trimmedSearch + '"';
        activeTagsEl.appendChild(tag);
      }

      if (state.status !== 'all') {
        const tag = document.createElement('span');
        tag.className = 'filter-tag';
        tag.textContent = 'Trạng thái: ' + window.YumieRecipeDao.getStatusMeta(state.status).label;
        activeTagsEl.appendChild(tag);
      }

      if (state.category !== 'all') {
        const tag = document.createElement('span');
        tag.className = 'filter-tag';
        tag.textContent = 'Danh mục: ' + window.YumieRecipeDao.getCategoryLabel(state.category);
        activeTagsEl.appendChild(tag);
      }

      if (state.dishType !== 'all') {
        const tag = document.createElement('span');
        tag.className = 'filter-tag';
        tag.textContent = 'Loại món: ' + window.YumieRecipeDao.getDishTypeLabel(state.dishType);
        activeTagsEl.appendChild(tag);
      }

      if (state.difficulty !== 'all') {
        const tag = document.createElement('span');
        tag.className = 'filter-tag';
        tag.textContent = 'Độ khó: ' + window.YumieRecipeDao.getDifficultyLabel(state.difficulty);
        activeTagsEl.appendChild(tag);
      }
    }

    function renderPagination(totalCount) {
      clearChildren(paginationControls);

      if (totalCount === 0) {
        paginationBar.hidden = true;
        return;
      }

      const totalPages = Math.max(1, Math.ceil(totalCount / PAGE_SIZE));
      paginationBar.hidden = false;
      paginationInfo.textContent = 'Trang ' + state.page + ' / ' + totalPages + ' · ' + PAGE_SIZE + ' công thức mỗi trang';

      const prevBtn = document.createElement('button');
      prevBtn.type = 'button';
      prevBtn.className = 'page-btn';
      prevBtn.setAttribute('data-page-nav', 'prev');
      prevBtn.disabled = state.page <= 1;
      prevBtn.textContent = 'Trước';
      paginationControls.appendChild(prevBtn);

      for (let p = 1; p <= totalPages; p += 1) {
        const numBtn = document.createElement('button');
        numBtn.type = 'button';
        numBtn.className = 'page-btn' + (p === state.page ? ' is-current' : '');
        numBtn.setAttribute('data-page-num', String(p));
        if (p === state.page) {
          numBtn.setAttribute('aria-current', 'page');
        }
        numBtn.textContent = String(p);
        paginationControls.appendChild(numBtn);
      }

      const nextBtn = document.createElement('button');
      nextBtn.type = 'button';
      nextBtn.className = 'page-btn';
      nextBtn.setAttribute('data-page-nav', 'next');
      nextBtn.disabled = state.page >= totalPages;
      nextBtn.textContent = 'Sau';
      paginationControls.appendChild(nextBtn);
    }

    function buildRecipeTableRow(recipe) {
      const tr = document.createElement('tr');

      // 1. Món ăn (ảnh + tiêu đề + bữa ăn / khẩu phần)
      const tdDish = document.createElement('td');
      tdDish.className = 'cell-dish';
      tdDish.setAttribute('data-label', 'Món ăn');

      const dishCell = document.createElement('div');
      dishCell.className = 'dish-cell';
      dishCell.appendChild(buildDishThumbnail(recipe));

      const dishInfo = document.createElement('div');
      dishInfo.className = 'dish-info';

      const dishTitle = document.createElement('div');
      dishTitle.className = 'dish-title';
      dishTitle.textContent = recipe.title;
      dishInfo.appendChild(dishTitle);

      const dishSub = document.createElement('div');
      dishSub.className = 'dish-sub';
      const categoryLabel = recipe.category ? window.YumieRecipeDao.getCategoryLabel(recipe.category) : null;
      const mealLabel = window.YumieRecipeDao.getMealTypesLabel(recipe.meal_types);
      const servingsPart = recipe.servings ? (recipe.servings + ' khẩu phần') : 'Chưa rõ khẩu phần';
      dishSub.textContent = (categoryLabel ? categoryLabel + ' · ' : '') + mealLabel + ' · ' + servingsPart;
      dishInfo.appendChild(dishSub);

      dishCell.appendChild(dishInfo);
      tdDish.appendChild(dishCell);
      tr.appendChild(tdDish);

      // 2. Loại món
      const tdDishType = document.createElement('td');
      tdDishType.className = 'col-nowrap';
      tdDishType.setAttribute('data-label', 'Loại món');
      tdDishType.textContent = window.YumieRecipeDao.getDishTypeLabel(recipe.dish_type);
      tr.appendChild(tdDishType);

      // 3. Thời gian
      const tdTime = document.createElement('td');
      tdTime.className = 'col-nowrap';
      tdTime.setAttribute('data-label', 'Thời gian');
      const timeVal = document.createElement('div');
      timeVal.className = 'time-value';
      timeVal.textContent = formatTotalTimeText(recipe);
      tdTime.appendChild(timeVal);

      if (recipe.prep_minutes !== null && recipe.prep_minutes !== undefined) {
        const prepSub = document.createElement('div');
        prepSub.className = 'dish-sub';
        prepSub.textContent = 'Sơ chế ' + recipe.prep_minutes + ' phút';
        tdTime.appendChild(prepSub);
      }
      tr.appendChild(tdTime);

      // 4. Độ khó
      const tdDiff = document.createElement('td');
      tdDiff.className = 'col-nowrap';
      tdDiff.setAttribute('data-label', 'Độ khó');
      const diffSpan = document.createElement('span');
      diffSpan.className = 'difficulty-tag';
      diffSpan.textContent = window.YumieRecipeDao.getDifficultyLabel(recipe.difficulty);
      tdDiff.appendChild(diffSpan);
      tr.appendChild(tdDiff);

      // 5. Nguồn công thức
      const tdSource = document.createElement('td');
      tdSource.className = 'col-nowrap';
      tdSource.setAttribute('data-label', 'Nguồn công thức');
      const srcMain = document.createElement('div');
      srcMain.className = 'source-cell';
      srcMain.textContent = recipe.source_type === 'wiki' ? 'Wiki (wiki)' : 'Nội bộ / User (user)';
      tdSource.appendChild(srcMain);

      const srcSub = document.createElement('div');
      srcSub.className = 'dish-sub';
      srcSub.textContent = recipe.source_author || recipe.source_license || formatDateTimeVi(recipe.updated_at);
      tdSource.appendChild(srcSub);
      tr.appendChild(tdSource);

      // 6. Trạng thái
      const tdStatus = document.createElement('td');
      tdStatus.className = 'cell-status col-nowrap';
      tdStatus.setAttribute('data-label', 'Trạng thái');
      tdStatus.appendChild(buildStatusBadgeElement(recipe.status));
      tr.appendChild(tdStatus);

      // 7. Thao tác
      const tdActions = document.createElement('td');
      tdActions.className = 'col-actions';
      tdActions.setAttribute('data-label', 'Thao tác');

      const actionsDiv = document.createElement('div');
      actionsDiv.className = 'row-actions';

      const viewBtn = document.createElement('button');
      viewBtn.type = 'button';
      viewBtn.className = 'action-btn';
      viewBtn.setAttribute('data-recipe-view', recipe.id);
      viewBtn.textContent = 'Xem';

      actionsDiv.appendChild(viewBtn);
      if (recipe.source_type === 'wiki') {
        const editLink = document.createElement('a');
        editLink.className = 'action-btn';
        editLink.href = './recipe-form.html?id=' + encodeURIComponent(recipe.id);
        editLink.textContent = 'Sửa';

        const delBtn = document.createElement('button');
        delBtn.type = 'button';
        delBtn.className = 'action-btn action-btn--delete';
        delBtn.setAttribute('data-recipe-delete', recipe.id);
        delBtn.textContent = 'Xóa';

        actionsDiv.appendChild(editLink);
        actionsDiv.appendChild(delBtn);
      }
      tdActions.appendChild(actionsDiv);
      tr.appendChild(tdActions);

      return tr;
    }

    async function refreshStatusCounts() {
      const countsResult = await window.YumieRecipeDao.getRecipeStatusCounts('wiki');
      if (countsResult.error) {
        await checkAndHandleAuthFailure(countsResult.error);
        return;
      }

      const counts = countsResult.data;
      const keys = Object.keys(counts);
      for (let i = 0; i < keys.length; i += 1) {
        const key = keys[i];
        const countEl = document.querySelector('[data-count-for="' + key + '"]');
        if (countEl) {
          countEl.textContent = String(counts[key]);
        }
      }

      if (sidebarCountEl) {
        sidebarCountEl.textContent = String(counts.all);
      }
      if (totalSummaryEl) {
        totalSummaryEl.textContent = 'Tổng cộng ' + counts.all + ' công thức trong cơ sở dữ liệu';
      }
    }

    async function loadRecipesFromSupabase() {
      syncQuickTabHighlight();
      renderActiveFilterTags();

      loadingState.hidden = false;
      tableWrap.hidden = true;
      emptyState.hidden = true;
      paginationBar.hidden = true;
      apiErrorBanner.hidden = true;

      const listResult = await window.YumieRecipeDao.getRecipes({
        sourceType: 'wiki',
        search: state.search,
        status: state.status,
        category: state.category,
        dishType: state.dishType,
        difficulty: state.difficulty,
        page: state.page,
        pageSize: PAGE_SIZE
      });

      if (listResult.error) {
        loadingState.hidden = true;
        const handledAuth = await checkAndHandleAuthFailure(listResult.error);
        if (handledAuth) return;

        apiErrorText.textContent = listResult.error.message;
        apiErrorBanner.hidden = false;
        resultSummaryEl.textContent = 'Tải danh sách công thức thất bại';
        return;
      }

      const payload = listResult.data;
      state.items = payload.items || [];
      state.totalCount = Number(payload.totalCount || 0);

      // Nếu trang hiện tại vượt quá tổng số trang sau khi xóa hoặc lọc, tự lùi về trang cuối hợp lệ
      const totalPages = Math.max(1, Math.ceil(state.totalCount / PAGE_SIZE));
      if (state.totalCount > 0 && state.page > totalPages) {
        state.page = totalPages;
        await loadRecipesFromSupabase();
        return;
      }

      await refreshStatusCounts();
      loadingState.hidden = true;
      clearChildren(tbody);

      const hasFilter =
        Boolean(state.search.trim()) ||
        state.status !== 'all' ||
        state.category !== 'all' ||
        state.dishType !== 'all' ||
        state.difficulty !== 'all';

      if (state.totalCount === 0) {
        tableWrap.hidden = true;
        emptyState.hidden = false;
        renderPagination(0);

        if (hasFilter) {
          emptyTitle.textContent = 'Không tìm thấy công thức phù hợp';
          emptyDesc.textContent = 'Không có công thức nào khớp điều kiện tìm kiếm hoặc bộ lọc hiện tại.';
          if (emptyResetBtn) emptyResetBtn.hidden = false;
          resultSummaryEl.textContent = '0 công thức phù hợp bộ lọc';
        } else {
          emptyTitle.textContent = 'Chưa có công thức nào';
          emptyDesc.textContent = 'Bảng public.recipes hiện đang trống. Hãy tạo công thức mới sau khi đã chuẩn bị nguyên liệu.';
          if (emptyResetBtn) emptyResetBtn.hidden = true;
          resultSummaryEl.textContent = 'Kho công thức đang trống (0 bản ghi)';
        }
        return;
      }

      emptyState.hidden = true;
      tableWrap.hidden = false;

      for (let i = 0; i < state.items.length; i += 1) {
        tbody.appendChild(buildRecipeTableRow(state.items[i]));
      }

      const startIdx = (state.page - 1) * PAGE_SIZE;
      const endIdx = startIdx + state.items.length;
      resultSummaryEl.textContent = 'Hiển thị ' + (startIdx + 1) + '–' + endIdx + ' trên ' + state.totalCount + ' công thức';
      renderPagination(state.totalCount);
    }

    function closeDrawer() {
      if (!drawer || !drawerBackdrop) return;
      drawer.classList.remove('is-open');
      drawerBackdrop.classList.remove('is-open');
      drawer.setAttribute('aria-hidden', 'true');
      drawer.inert = true;
      document.body.style.overflow = '';
      if (lastDrawerTrigger && typeof lastDrawerTrigger.focus === 'function') {
        lastDrawerTrigger.focus();
      }
    }

    function appendMetaBox(container, labelText, valueText) {
      const box = document.createElement('div');
      box.className = 'drawer-meta-box';
      const label = document.createElement('div');
      label.className = 'drawer-meta-label';
      label.textContent = labelText;
      const val = document.createElement('div');
      val.className = 'drawer-meta-val';
      val.textContent = valueText;
      box.appendChild(label);
      box.appendChild(val);
      container.appendChild(box);
    }

    function renderRecipeDetailIntoDrawer(recipe) {
      clearChildren(drawerBody);

      if (drawerTitle) {
        drawerTitle.textContent = recipe.title || 'Chi tiết công thức';
      }
      if (drawerEditBtn) {
        drawerEditBtn.hidden = recipe.source_type !== 'wiki';
        drawerEditBtn.href = './recipe-form.html?id=' + encodeURIComponent(recipe.id);
      }

      if (isSafeHttpUrl(recipe.image_url)) {
        const heroImg = document.createElement('img');
        heroImg.className = 'drawer-dish-hero';
        heroImg.src = recipe.image_url.trim();
        heroImg.alt = recipe.title || 'Ảnh món ăn';
        drawerBody.appendChild(heroImg);
      }

      const statusRow = document.createElement('div');
      statusRow.style.display = 'flex';
      statusRow.style.alignItems = 'center';
      statusRow.style.justifyContent = 'space-between';
      statusRow.style.gap = '10px';
      statusRow.style.flexWrap = 'wrap';
      statusRow.appendChild(buildStatusBadgeElement(recipe.status));

      const dateSpan = document.createElement('span');
      dateSpan.className = 'section-caption';
      dateSpan.textContent = 'Cập nhật: ' + formatDateTimeVi(recipe.updated_at);
      statusRow.appendChild(dateSpan);
      drawerBody.appendChild(statusRow);

      if (recipe.description) {
        const descP = document.createElement('p');
        descP.style.fontSize = 'var(--text-base)';
        descP.style.lineHeight = '1.6';
        descP.style.color = 'var(--color-text)';
        descP.textContent = recipe.description;
        drawerBody.appendChild(descP);
      }

      const metaGrid = document.createElement('div');
      metaGrid.className = 'drawer-meta-grid';
      appendMetaBox(
        metaGrid,
        'Chuẩn bị',
        recipe.prep_minutes !== null && recipe.prep_minutes !== undefined ? (recipe.prep_minutes + ' phút') : '—'
      );
      appendMetaBox(
        metaGrid,
        'Thời gian nấu',
        recipe.cook_minutes !== null && recipe.cook_minutes !== undefined ? (recipe.cook_minutes + ' phút') : '—'
      );
      appendMetaBox(
        metaGrid,
        'Khẩu phần',
        recipe.servings ? (recipe.servings + ' người') : '—'
      );
      drawerBody.appendChild(metaGrid);

      // Phân loại & nguồn
      const metaSection = document.createElement('div');
      metaSection.className = 'drawer-section';
      const metaTitle = document.createElement('h3');
      metaTitle.className = 'drawer-section-title';
      metaTitle.textContent = 'Phân loại & nguồn gốc';
      metaSection.appendChild(metaTitle);

      const catP = document.createElement('p');
      catP.className = 'section-caption';
      catP.style.fontSize = 'var(--text-sm)';
      catP.style.color = 'var(--color-text)';
      catP.textContent =
        window.YumieRecipeDao.getDishTypeLabel(recipe.dish_type) +
        ' · ' + window.YumieRecipeDao.getMealTypesLabel(recipe.meal_types) +
        ' · Độ khó: ' + window.YumieRecipeDao.getDifficultyLabel(recipe.difficulty) +
        ' · Chi phí: ' + window.YumieRecipeDao.getCostLevelLabel(recipe.cost_level);
      metaSection.appendChild(catP);

      const sourceP = document.createElement('p');
      sourceP.className = 'section-caption';
      sourceP.textContent =
        'Nguồn: ' + (recipe.source_type || 'user') +
        (recipe.source_author ? (' · Tác giả: ' + recipe.source_author) : '') +
        (recipe.source_license ? (' · Giấy phép: ' + recipe.source_license) : '');
      metaSection.appendChild(sourceP);

      if (isSafeHttpUrl(recipe.source_url)) {
        const srcLink = document.createElement('a');
        srcLink.href = recipe.source_url.trim();
        srcLink.target = '_blank';
        srcLink.rel = 'noopener noreferrer';
        srcLink.style.fontSize = 'var(--text-xs)';
        srcLink.textContent = recipe.source_url.trim();
        metaSection.appendChild(srcLink);
      }

      if (recipe.image_author || recipe.image_license || isSafeHttpUrl(recipe.image_source_url)) {
        const imgAttrP = document.createElement('p');
        imgAttrP.className = 'section-caption';
        imgAttrP.style.marginTop = '8px';
        imgAttrP.textContent =
          'Nguồn ảnh: ' +
          (recipe.image_author ? ('Tác giả: ' + recipe.image_author) : 'Wikimedia / Mở') +
          (recipe.image_license ? (' · Giấy phép ảnh: ' + recipe.image_license) : '');
        metaSection.appendChild(imgAttrP);

        if (isSafeHttpUrl(recipe.image_source_url)) {
          const imgSrcLink = document.createElement('a');
          imgSrcLink.href = recipe.image_source_url.trim();
          imgSrcLink.target = '_blank';
          imgSrcLink.rel = 'noopener noreferrer';
          imgSrcLink.style.fontSize = 'var(--text-xs)';
          imgSrcLink.textContent = recipe.image_source_url.trim();
          metaSection.appendChild(imgSrcLink);
        }
      }
      drawerBody.appendChild(metaSection);

      // Danh sách nguyên liệu (recipe_ingredients)
      const ingSection = document.createElement('div');
      ingSection.className = 'drawer-section';
      const ingTitle = document.createElement('h3');
      ingTitle.className = 'drawer-section-title';
      const ingRows = recipe.recipe_ingredients || [];
      ingTitle.textContent = 'Nguyên liệu (' + ingRows.length + ' dòng)';
      ingSection.appendChild(ingTitle);

      if (ingRows.length === 0) {
        const noIng = document.createElement('p');
        noIng.className = 'section-caption';
        noIng.textContent = 'Chưa có nguyên liệu nào được gắn vào công thức này.';
        ingSection.appendChild(noIng);
      } else {
        const ul = document.createElement('ul');
        ul.className = 'drawer-list';
        for (let i = 0; i < ingRows.length; i += 1) {
          const item = ingRows[i];
          const li = document.createElement('li');
          const ingName = item.ingredients && item.ingredients.name ? item.ingredients.name : 'Nguyên liệu';
          let text = ingName + ': ' + (item.quantity_text || '');
          if (item.note) {
            text += ' (' + item.note + ')';
          }
          if (item.is_optional) {
            text += ' [Tùy chọn]';
          }
          li.textContent = text;
          ul.appendChild(li);
        }
        ingSection.appendChild(ul);
      }
      drawerBody.appendChild(ingSection);

      // Các bước chế biến (recipe_steps)
      const stepSection = document.createElement('div');
      stepSection.className = 'drawer-section';
      const stepTitle = document.createElement('h3');
      stepTitle.className = 'drawer-section-title';
      const stepRows = recipe.recipe_steps || [];
      stepTitle.textContent = 'Các bước chế biến (' + stepRows.length + ' bước)';
      stepSection.appendChild(stepTitle);

      if (stepRows.length === 0) {
        const noStep = document.createElement('p');
        noStep.className = 'section-caption';
        noStep.textContent = 'Chưa có bước chế biến nào.';
        stepSection.appendChild(noStep);
      } else {
        const ol = document.createElement('ol');
        ol.className = 'drawer-list';
        for (let j = 0; j < stepRows.length; j += 1) {
          const st = stepRows[j];
          const li = document.createElement('li');
          if (st.title) {
            const strong = document.createElement('strong');
            strong.textContent = st.title + ': ';
            li.appendChild(strong);
          }
          li.appendChild(document.createTextNode(st.instruction || ''));
          ol.appendChild(li);
        }
        stepSection.appendChild(ol);
      }
      drawerBody.appendChild(stepSection);

      if (recipe.tips) {
        const tipsSection = document.createElement('div');
        tipsSection.className = 'drawer-section';
        const tipsHeading = document.createElement('h3');
        tipsHeading.className = 'drawer-section-title';
        tipsHeading.textContent = 'Mẹo nấu ăn';
        const tipsP = document.createElement('p');
        tipsP.style.fontSize = 'var(--text-sm)';
        tipsP.style.color = 'var(--color-text-muted)';
        tipsP.style.lineHeight = '1.55';
        tipsP.textContent = recipe.tips;
        tipsSection.appendChild(tipsHeading);
        tipsSection.appendChild(tipsP);
        drawerBody.appendChild(tipsSection);
      }
    }

    async function openRecipeDetailDrawer(recipeId, triggerEl) {
      if (!drawer || !drawerBackdrop || !drawerBody) return;
      lastDrawerTrigger = triggerEl || document.activeElement;

      clearChildren(drawerBody);
      if (drawerTitle) drawerTitle.textContent = 'Đang tải chi tiết công thức...';
      if (drawerEditBtn) drawerEditBtn.href = './recipe-form.html?id=' + encodeURIComponent(recipeId);

      const loadingBox = document.createElement('div');
      loadingBox.className = 'loading-state';
      const spinner = document.createElement('span');
      spinner.className = 'btn-spinner auth-guard-spinner';
      spinner.setAttribute('aria-hidden', 'true');
      const loadText = document.createElement('span');
      loadText.textContent = 'Đang tải công thức, nguyên liệu và các bước nấu...';
      loadingBox.appendChild(spinner);
      loadingBox.appendChild(loadText);
      drawerBody.appendChild(loadingBox);

      drawer.inert = false;
      drawer.classList.add('is-open');
      drawerBackdrop.classList.add('is-open');
      drawer.setAttribute('aria-hidden', 'false');
      document.body.style.overflow = 'hidden';
      if (drawerCloseBtn) drawerCloseBtn.focus();

      const detailResult = await window.YumieRecipeDao.getRecipeById(recipeId);
      if (detailResult.error) {
        const handledAuth = await checkAndHandleAuthFailure(detailResult.error);
        if (handledAuth) {
          closeDrawer();
          return;
        }
        clearChildren(drawerBody);
        const errBox = document.createElement('div');
        errBox.className = 'alert alert--error';
        errBox.textContent = detailResult.error.message;
        drawerBody.appendChild(errBox);
        return;
      }

      renderRecipeDetailIntoDrawer(detailResult.data);
    }

    function openDeleteModal(recipe) {
      pendingDeleteRecipe = recipe;
      deleteErrorBox.hidden = true;
      deleteConfirmBtn.disabled = false;
      deleteDesc.textContent =
        'Bạn có chắc chắn muốn xóa vĩnh viễn công thức "' + recipe.title +
        '" cùng toàn bộ nguyên liệu và các bước nấu liên quan không?';

      if (deleteDialog && typeof deleteDialog.showModal === 'function') {
        deleteDialog.showModal();
      }
    }

    async function handleConfirmDelete() {
      if (!pendingDeleteRecipe || state.isDeleting) return;

      deleteErrorBox.hidden = true;
      state.isDeleting = true;
      deleteConfirmBtn.disabled = true;
      deleteCancelBtn.disabled = true;
      deleteConfirmBtn.textContent = 'Đang xóa...';

      try {
        const delResult = await window.YumieRecipeDao.deleteRecipe(pendingDeleteRecipe.id);
        if (delResult.error) {
          const handledAuth = await checkAndHandleAuthFailure(delResult.error);
          if (handledAuth) return;

          deleteErrorText.textContent = delResult.error.message;
          deleteErrorBox.hidden = false;
          deleteConfirmBtn.disabled = false;
          return;
        }

        const removedTitle = pendingDeleteRecipe.title;
        pendingDeleteRecipe = null;
        deleteDialog.close();
        showPageToast('Đã xóa công thức "' + removedTitle + '".');
        await loadRecipesFromSupabase();
      } finally {
        state.isDeleting = false;
        deleteCancelBtn.disabled = false;
        deleteConfirmBtn.textContent = 'Xóa công thức';
      }
    }

    function resetAllFilters() {
      state.search = '';
      state.status = 'all';
      state.category = 'all';
      state.dishType = 'all';
      state.difficulty = 'all';
      state.page = 1;

      searchInput.value = '';
      statusSelect.value = 'all';
      if (categorySelect) categorySelect.value = 'all';
      dishTypeSelect.value = 'all';
      difficultySelect.value = 'all';
      loadRecipesFromSupabase();
    }

    // Sự kiện lọc & tìm kiếm
    searchInput.addEventListener('input', function () {
      if (searchDebounceTimer) {
        window.clearTimeout(searchDebounceTimer);
      }
      searchDebounceTimer = window.setTimeout(function () {
        state.search = searchInput.value;
        state.page = 1;
        loadRecipesFromSupabase();
      }, 280);
    });

    statusSelect.addEventListener('change', function () {
      state.status = statusSelect.value;
      state.page = 1;
      loadRecipesFromSupabase();
    });

    if (categorySelect) {
      categorySelect.addEventListener('change', function () {
        state.category = categorySelect.value;
        state.page = 1;
        loadRecipesFromSupabase();
      });
    }

    dishTypeSelect.addEventListener('change', function () {
      state.dishType = dishTypeSelect.value;
      state.page = 1;
      loadRecipesFromSupabase();
    });

    difficultySelect.addEventListener('change', function () {
      state.difficulty = difficultySelect.value;
      state.page = 1;
      loadRecipesFromSupabase();
    });

    for (let i = 0; i < quickTabs.length; i += 1) {
      quickTabs[i].addEventListener('click', function (event) {
        const chosenStatus = event.currentTarget.getAttribute('data-status-tab') || 'all';
        state.status = chosenStatus;
        statusSelect.value = chosenStatus;
        state.page = 1;
        loadRecipesFromSupabase();
      });
    }

    resetBtn.addEventListener('click', resetAllFilters);
    if (emptyResetBtn) emptyResetBtn.addEventListener('click', resetAllFilters);
    if (retryBtn) retryBtn.addEventListener('click', loadRecipesFromSupabase);

    // Sự kiện phân trang
    paginationControls.addEventListener('click', function (event) {
      const navBtn = event.target.closest('[data-page-nav]');
      const numBtn = event.target.closest('[data-page-num]');

      if (navBtn) {
        const dir = navBtn.getAttribute('data-page-nav');
        state.page += dir === 'next' ? 1 : -1;
        loadRecipesFromSupabase();
      } else if (numBtn) {
        state.page = Number(numBtn.getAttribute('data-page-num')) || 1;
        loadRecipesFromSupabase();
      }
    });

    // Sự kiện Xem / Xóa trên bảng
    tbody.addEventListener('click', function (event) {
      const viewBtn = event.target.closest('[data-recipe-view]');
      if (viewBtn) {
        const viewId = viewBtn.getAttribute('data-recipe-view');
        openRecipeDetailDrawer(viewId, viewBtn);
        return;
      }

      const delBtn = event.target.closest('[data-recipe-delete]');
      if (delBtn) {
        const delId = delBtn.getAttribute('data-recipe-delete');
        for (let k = 0; k < state.items.length; k += 1) {
          if (state.items[k].id === delId) {
            openDeleteModal(state.items[k]);
            break;
          }
        }
      }
    });

    if (drawerCloseBtn) drawerCloseBtn.addEventListener('click', closeDrawer);
    if (drawerBackdrop) drawerBackdrop.addEventListener('click', closeDrawer);
    document.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && drawer && drawer.classList.contains('is-open')) {
        closeDrawer();
      }
    });

    if (deleteCancelBtn) {
      deleteCancelBtn.addEventListener('click', function () {
        pendingDeleteRecipe = null;
        deleteDialog.close();
      });
    }
    if (deleteConfirmBtn) {
      deleteConfirmBtn.addEventListener('click', handleConfirmDelete);
    }

    // Chỉ tải dữ liệu sau khi auth-guard xác minh Admin thành công
    window.YumieAuthGuard.waitForAdminReady().then(function () {
      loadRecipesFromSupabase();
    });
  }

  document.addEventListener('DOMContentLoaded', initRecipesController);
})();

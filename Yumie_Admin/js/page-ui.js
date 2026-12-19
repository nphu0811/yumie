/* Small DOM helpers shared by Dashboard, Approvals and Users. No API queries. */
(function () {
  'use strict';

  function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clear(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function isHttpUrl(value) {
    try {
      const url = new URL(value);
      return url.protocol === 'https:' || url.protocol === 'http:';
    } catch (_error) {
      return false;
    }
  }

  function image(url, title, className) {
    if (!isHttpUrl(url)) return element('span', 'section-caption', 'Chưa có ảnh');
    const img = element('img', className);
    img.src = url;
    img.alt = title || 'Ảnh';
    img.loading = 'lazy';
    img.addEventListener('error', function () {
      img.replaceWith(element('span', 'section-caption', 'Không tải được ảnh'));
    }, { once: true });
    return img;
  }

  function badge(status) {
    const meta = window.YumieRecipeDao.getStatusMeta(status);
    return element('span', 'badge ' + meta.badgeClass, meta.label + ' (' + meta.code + ')');
  }

  function date(value) {
    const parsed = new Date(value);
    if (!value || Number.isNaN(parsed.getTime())) return '—';
    return parsed.toLocaleDateString('vi-VN');
  }

  async function showError(error, alert) {
    alert.textContent = error.message || 'Không thể tải dữ liệu. Vui lòng thử lại.';
    alert.hidden = false;
    if (error.type === 'unauthenticated' || error.type === 'forbidden') {
      await window.YumieAuthGuard.handleApiAuthError(error.type);
    }
  }

  function pagination(container, page, totalCount, pageSize, onPage) {
    clear(container);
    const totalPages = Math.max(1, Math.ceil(totalCount / pageSize));
    const previous = element('button', 'btn btn-secondary btn-sm', 'Trước');
    previous.type = 'button';
    previous.disabled = page <= 1;
    previous.addEventListener('click', function () { onPage(page - 1); });
    const next = element('button', 'btn btn-secondary btn-sm', 'Sau');
    next.type = 'button';
    next.disabled = page >= totalPages;
    next.addEventListener('click', function () { onPage(page + 1); });
    container.append(previous, element('span', 'pagination-info', 'Trang ' + page + ' / ' + totalPages), next);
  }

  function renderRecipeDetail(container, recipe, options) {
    const opts = options || {};
    clear(container);
    container.append(image(recipe.image_url, recipe.title, 'drawer-dish-hero'), badge(recipe.status));
    container.append(element('h3', 'drawer-section-title', recipe.title), element('p', '', recipe.description || 'Chưa có mô tả.'));
    const categoryLabel = window.YumieRecipeDao && window.YumieRecipeDao.getCategoryLabel
      ? window.YumieRecipeDao.getCategoryLabel(recipe.category)
      : (recipe.category || 'mon_chinh');
    if (opts.communityMode) {
      container.append(element('p', 'section-caption', 'Tác giả: ' + (recipe.author_display_name || 'Người dùng Yumie') + ' · Danh mục: ' + categoryLabel));
    } else {
      container.append(element('p', 'section-caption', 'Chủ sở hữu: ' + (recipe.owner_id || 'Nguồn Wiki') + ' · Nguồn: ' + recipe.source_type + ' · Danh mục: ' + categoryLabel));
    }
    container.append(element('p', 'section-caption', 'Chuẩn bị: ' + (recipe.prep_minutes === null ? '—' : recipe.prep_minutes) + ' phút · Nấu: ' + (recipe.cook_minutes === null ? '—' : recipe.cook_minutes) + ' phút'));
    const ingredients = recipe.recipe_ingredients || [];
    const steps = recipe.recipe_steps || [];
    container.appendChild(element('h3', 'drawer-section-title', 'Nguyên liệu'));
    const ingredientList = element('ul', 'drawer-list');
    for (let i = 0; i < ingredients.length; i += 1) {
      const item = ingredients[i];
      const name = item.ingredients ? item.ingredients.name : item.ingredient_id;
      ingredientList.appendChild(element('li', '', name + ' · ' + item.quantity_text + (item.note ? ' · ' + item.note : '') + (item.is_optional ? ' (tùy chọn)' : '')));
    }
    container.append(ingredientList);
    if (!ingredients.length) container.appendChild(element('p', 'section-caption', 'Chưa có nguyên liệu.'));
    container.appendChild(element('h3', 'drawer-section-title', 'Các bước chế biến'));
    const stepList = element('ol', 'drawer-list');
    for (let i = 0; i < steps.length; i += 1) {
      stepList.appendChild(element('li', '', (steps[i].title ? steps[i].title + ': ' : '') + steps[i].instruction));
    }
    container.append(stepList);
    if (!steps.length) container.appendChild(element('p', 'section-caption', 'Chưa có bước nấu.'));
    if (recipe.tips) container.append(element('h3', 'drawer-section-title', 'Mẹo nấu ăn'), element('p', '', recipe.tips));
    container.appendChild(element('h3', 'drawer-section-title', 'Nguồn và giấy phép'));
    const fields = [
      ['source_url', 'URL công thức'], ['source_author', 'Tác giả công thức'], ['source_license', 'Giấy phép công thức'],
      ['source_changes', 'Ghi chú chỉnh sửa'], ['image_source_url', 'URL nguồn ảnh'], ['image_author', 'Tác giả ảnh'], ['image_license', 'Giấy phép ảnh']
    ];
    for (let i = 0; i < fields.length; i += 1) {
      if (recipe[fields[i][0]]) container.appendChild(element('p', 'section-caption', fields[i][1] + ': ' + recipe[fields[i][0]]));
    }
  }

  function drawer(drawerId, backdropId, closeId) {
    const panel = document.getElementById(drawerId);
    const backdrop = document.getElementById(backdropId);
    const closeButton = document.getElementById(closeId);
    let lastTrigger = null;
    function close() {
      panel.inert = true;
      panel.classList.remove('is-open');
      backdrop.classList.remove('is-open');
      panel.setAttribute('aria-hidden', 'true');
      document.body.style.overflow = '';
      if (lastTrigger && lastTrigger.isConnected) lastTrigger.focus();
    }
    closeButton.addEventListener('click', close);
    backdrop.addEventListener('click', close);
    document.addEventListener('keydown', function (event) {
      if (panel.inert) return;
      if (event.key === 'Escape') close();
      if (event.key === 'Tab') {
        const controls = panel.querySelectorAll('button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled)');
        const first = controls[0];
        const last = controls[controls.length - 1];
        if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
        else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
      }
    });
    return {
      open: function (trigger) {
        lastTrigger = trigger || document.activeElement;
        panel.inert = false;
        panel.classList.add('is-open');
        backdrop.classList.add('is-open');
        panel.setAttribute('aria-hidden', 'false');
        document.body.style.overflow = 'hidden';
        closeButton.focus();
      },
      close: close
    };
  }

  window.YumiePageUI = {
    element: element, clear: clear, image: image, badge: badge, date: date,
    showError: showError, pagination: pagination, renderRecipeDetail: renderRecipeDetail, drawer: drawer
  };
})();

/* ==========================================================================
   YUMIE ADMIN — RECIPE EDITOR CONTROLLER (js/recipe-form.js)
   --------------------------------------------------------------------------
   Thêm mới và chỉnh sửa công thức trên Supabase:
   - Chỉ tải dữ liệu sau khi auth-guard xác minh phiên và quyền Admin.
   - Nạp danh sách nguyên liệu thật từ public.ingredients để Admin chọn.
   - Cho phép thêm/xóa dòng nguyên liệu (ingredient_id, quantity_text, note, is_optional).
   - Cho phép thêm/xóa và sắp xếp thứ tự các bước nấu (title, instruction >= 10 ký tự).
   - Không ghi cột generated total_minutes; tính xem trước trên giao diện.
   - Lưu nháp (draft) hoặc Xuất bản (published) qua RPC transaction admin_save_recipe().
   ========================================================================== */

(function () {
  'use strict';

  const VALID_DISH_TYPES = ['mon_man', 'mon_nuoc', 'mon_chay', 'khac'];
  const VALID_CATEGORIES = ['mon_chinh', 'thuc_an_nhanh', 'an_vat', 'bun_pho_mi_chao', 'com', 'mon_chay', 'mon_dinh_duong', 'trang_mieng'];
  const VALID_DIFFICULTIES = ['de', 'trung_binh', 'kho'];
  const VALID_COST_LEVELS = ['thap', 'vua', 'cao'];
  const VALID_MEAL_TYPES = ['sang', 'trua', 'toi'];
  const VALID_SOURCE_TYPES = ['wiki'];

  const state = {
    editingRecipeId: null,
    originalSourceType: null,
    ingredientsCatalog: [],
    isSubmitting: false
  };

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

  function isInList(list, value) {
    for (let i = 0; i < list.length; i += 1) {
      if (list[i] === value) return true;
    }
    return false;
  }

  function isValidHttpUrl(rawUrl) {
    const trimmed = String(rawUrl || '').trim();
    if (!trimmed) return false;
    try {
      const parsed = new URL(trimmed);
      return parsed.protocol === 'http:' || parsed.protocol === 'https:';
    } catch (_err) {
      return false;
    }
  }

  function splitQuantityText(quantityText) {
    const trimmed = String(quantityText || '').trim();
    if (!trimmed) {
      return { amount: '', unit: '' };
    }
    const firstSpace = trimmed.indexOf(' ');
    if (firstSpace === -1) {
      return { amount: trimmed, unit: '' };
    }
    return {
      amount: trimmed.slice(0, firstSpace).trim(),
      unit: trimmed.slice(firstSpace + 1).trim()
    };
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

  function initRecipeEditorController() {
    const form = document.getElementById('recipe-editor-form');
    if (!form) return;

    const headingEl = document.getElementById('rf-page-heading');
    const loadingBox = document.getElementById('rf-loading-state');
    const editBanner = document.getElementById('rf-edit-banner');
    const editBannerText = document.getElementById('rf-edit-banner-text');
    const validationAlert = document.getElementById('rf-validation-alert');
    const validationText = document.getElementById('rf-validation-text');

    const titleInput = document.getElementById('rf-title');
    const titleError = document.getElementById('rf-title-error');
    const descInput = document.getElementById('rf-description');
    const descCount = document.getElementById('rf-desc-count');
    const prepInput = document.getElementById('rf-prep-minutes');
    const cookInput = document.getElementById('rf-cook-minutes');
    const servingsInput = document.getElementById('rf-servings');
    const totalPreview = document.getElementById('rf-total-preview');

    const categorySelect = document.getElementById('rf-category');
    const dishTypeSelect = document.getElementById('rf-dish-type');
    const difficultySelect = document.getElementById('rf-difficulty');
    const costLevelSelect = document.getElementById('rf-cost-level');
    const mealCheckboxes = form.querySelectorAll('input[name="meal_types"]');
    const isSoupCheckbox = document.getElementById('rf-is-soup');
    const timeEstimateCheckbox = document.getElementById('rf-time-estimate');
    const tipsInput = document.getElementById('rf-tips');

    const ingredientsList = document.getElementById('rf-ingredients-list');
    const ingredientsCount = document.getElementById('rf-ingredients-count');
    const addIngredientBtn = document.getElementById('rf-add-ingredient-btn');
    const noIngredientsAlert = document.getElementById('rf-no-ingredients-alert');

    const stepsList = document.getElementById('rf-steps-list');
    const stepsCount = document.getElementById('rf-steps-count');
    const addStepBtn = document.getElementById('rf-add-step-btn');

    const imageUrlInput = document.getElementById('rf-image-url');
    const imageFrame = document.getElementById('rf-image-frame');
    const imagePlaceholder = document.getElementById('rf-image-placeholder');
    const imageFileInput = document.getElementById('rf-image-file');
    const imageUploadStatus = document.getElementById('rf-image-upload-status');
    const clearImageFileBtn = document.getElementById('rf-image-file-clear');
    const cleanupImagesBtn = document.getElementById('rf-cleanup-images');
    let selectedImageFile = null;
    let localPreviewUrl = null;
    let fileSelectionRequest = 0;
    let uncertainSave = false;

    const sourceTypeSelect = document.getElementById('rf-source-type');
    const sourceUrlInput = document.getElementById('rf-source-url');
    const sourceAuthorInput = document.getElementById('rf-source-author');
    const sourceLicenseInput = document.getElementById('rf-source-license');
    const sourceChangesInput = document.getElementById('rf-source-changes');
    const imageSourceUrlInput = document.getElementById('rf-image-source-url');
    const imageAuthorInput = document.getElementById('rf-image-author');
    const imageLicenseInput = document.getElementById('rf-image-license');

    const statusBadgeSlot = document.getElementById('rf-status-badge-slot');
    const publishBtns = [
      document.getElementById('rf-publish-btn'),
      document.getElementById('rf-top-publish-btn')
    ].filter(Boolean);
    const draftBtns = [
      document.getElementById('rf-save-draft-btn'),
      document.getElementById('rf-top-draft-btn')
    ].filter(Boolean);
    const resetBtn = document.getElementById('rf-reset-btn');

    function updateStatusBadge(statusCode) {
      if (!statusBadgeSlot) return;
      clearChildren(statusBadgeSlot);
      const meta = window.YumieRecipeDao.getStatusMeta(statusCode);
      const span = document.createElement('span');
      span.className = 'badge ' + meta.badgeClass;
      span.textContent = meta.label + ' ';
      const codeEl = document.createElement('span');
      codeEl.className = 'badge-code';
      codeEl.textContent = '(' + meta.code + ')';
      span.appendChild(codeEl);
      statusBadgeSlot.appendChild(span);
    }

    function updateDescriptionCounter() {
      if (!descCount || !descInput) return;
      descCount.textContent = descInput.value.length + ' ký tự';
    }

    function updateTotalTimePreview() {
      if (!totalPreview) return;
      const prepRaw = prepInput.value.trim();
      const cookRaw = cookInput.value.trim();

      if (prepRaw !== '' && cookRaw !== '') {
        const prepNum = Number(prepRaw);
        const cookNum = Number(cookRaw);
        if (!Number.isNaN(prepNum) && !Number.isNaN(cookNum) && prepNum >= 0 && cookNum >= 0) {
          totalPreview.textContent =
            'Tổng thời gian dự kiến (cột tự tính total_minutes): ' + (prepNum + cookNum) + ' phút';
          return;
        }
      }
      totalPreview.textContent =
        'Tổng thời gian dự kiến (cột tự tính total_minutes): Tự động tính khi nhập đủ thời gian chuẩn bị và thời gian nấu';
    }

    function removePreviewImageElement() {
      const existing = document.getElementById('rf-image-preview');
      if (existing) {
        existing.remove();
      }
    }

    function updateImagePreview() {
      const rawUrl = localPreviewUrl || imageUrlInput.value.trim();
      removePreviewImageElement();

      if (!localPreviewUrl && !isValidHttpUrl(rawUrl)) {
        imagePlaceholder.hidden = false;
        return;
      }

      const img = document.createElement('img');
      img.id = 'rf-image-preview';
      img.src = rawUrl;
      img.alt = 'Xem trước ảnh món ăn';
      img.addEventListener('error', function () {
        img.remove();
        imagePlaceholder.hidden = false;
      });

      if (imageFrame) {
        imageFrame.insertBefore(img, imagePlaceholder);
      }
      imagePlaceholder.hidden = true;
    }

    function clearSelectedImage() {
      fileSelectionRequest += 1;
      selectedImageFile = null;
      if (imageFileInput) imageFileInput.value = '';
      if (localPreviewUrl) window.URL.revokeObjectURL(localPreviewUrl);
      localPreviewUrl = null;
      if (imageUploadStatus) imageUploadStatus.textContent = '';
      updateImagePreview();
    }

    function updateIngredientRowCount() {
      const total = ingredientsList.querySelectorAll('.ingredient-row').length;
      if (ingredientsCount) {
        ingredientsCount.textContent = 'Đang có ' + total + ' dòng nguyên liệu';
      }
    }

    function buildIngredientSelectElement(selectedId) {
      const select = document.createElement('select');
      select.className = 'select';
      select.setAttribute('data-ing-field', 'ingredient_id');
      select.setAttribute('aria-label', 'Chọn nguyên liệu');

      const defaultOpt = document.createElement('option');
      defaultOpt.value = '';
      defaultOpt.textContent = state.ingredientsCatalog.length > 0
        ? '-- Chọn nguyên liệu --'
        : '-- Chưa có nguyên liệu --';
      select.appendChild(defaultOpt);

      for (let i = 0; i < state.ingredientsCatalog.length; i += 1) {
        const ing = state.ingredientsCatalog[i];
        const opt = document.createElement('option');
        opt.value = ing.id;
        opt.textContent = ing.name + ' (' + ing.ingredient_group + ')';
        if (selectedId && ing.id === selectedId) {
          opt.selected = true;
        }
        select.appendChild(opt);
      }

      return select;
    }

    function createIngredientRow(initialData) {
      const item = initialData || {};
      const parsedQty = splitQuantityText(item.quantity_text || '');

      const row = document.createElement('div');
      row.className = 'ingredient-row ingredient-row--schema';

      const selectEl = buildIngredientSelectElement(item.ingredient_id || '');
      row.appendChild(selectEl);

      const amountInput = document.createElement('input');
      amountInput.type = 'text';
      amountInput.className = 'input';
      amountInput.setAttribute('data-ing-field', 'amount');
      amountInput.placeholder = 'Định lượng (vd: 500)';
      amountInput.value = parsedQty.amount;
      amountInput.setAttribute('aria-label', 'Định lượng');
      row.appendChild(amountInput);

      const unitInput = document.createElement('input');
      unitInput.type = 'text';
      unitInput.className = 'input';
      unitInput.setAttribute('data-ing-field', 'unit');
      unitInput.placeholder = 'Đơn vị (g, ml...)';
      unitInput.value = parsedQty.unit;
      unitInput.setAttribute('aria-label', 'Đơn vị');
      row.appendChild(unitInput);

      const noteInput = document.createElement('input');
      noteInput.type = 'text';
      noteInput.className = 'input';
      noteInput.setAttribute('data-ing-field', 'note');
      noteInput.placeholder = 'Ghi chú (vd: thái lát)';
      noteInput.value = item.note || '';
      noteInput.setAttribute('aria-label', 'Ghi chú nguyên liệu');
      row.appendChild(noteInput);

      const optLabel = document.createElement('label');
      optLabel.className = 'check-chip';
      optLabel.style.padding = '6px 10px';
      optLabel.style.fontSize = 'var(--text-xs)';
      const optCheck = document.createElement('input');
      optCheck.type = 'checkbox';
      optCheck.setAttribute('data-ing-field', 'is_optional');
      optCheck.checked = Boolean(item.is_optional);
      const optText = document.createElement('span');
      optText.textContent = 'Tùy chọn';
      optLabel.appendChild(optCheck);
      optLabel.appendChild(optText);
      row.appendChild(optLabel);

      const removeBtn = document.createElement('button');
      removeBtn.type = 'button';
      removeBtn.className = 'action-btn action-btn--delete';
      removeBtn.setAttribute('data-remove-ing', 'true');
      removeBtn.textContent = 'Xóa';
      row.appendChild(removeBtn);

      ingredientsList.appendChild(row);
      updateIngredientRowCount();
      return row;
    }

    function renumberStepRows() {
      const rows = stepsList.querySelectorAll('.step-row');
      for (let i = 0; i < rows.length; i += 1) {
        const badge = rows[i].querySelector('.step-number-badge');
        if (badge) badge.textContent = String(i + 1);
        const upBtn = rows[i].querySelector('[data-step-move="up"]');
        const downBtn = rows[i].querySelector('[data-step-move="down"]');
        if (upBtn) upBtn.disabled = i === 0;
        if (downBtn) downBtn.disabled = i === rows.length - 1;
      }
      if (stepsCount) {
        stepsCount.textContent = 'Đang có ' + rows.length + ' bước chế biến';
      }
    }

    function createStepRow(initialData) {
      const item = initialData || {};
      const row = document.createElement('div');
      row.className = 'step-row';

      const badge = document.createElement('div');
      badge.className = 'step-number-badge';
      badge.setAttribute('aria-hidden', 'true');
      badge.textContent = '1';
      row.appendChild(badge);

      const fieldsDiv = document.createElement('div');
      fieldsDiv.className = 'step-row-fields';

      const stepTitleInput = document.createElement('input');
      stepTitleInput.type = 'text';
      stepTitleInput.className = 'input';
      stepTitleInput.setAttribute('data-step-field', 'title');
      stepTitleInput.placeholder = 'Tiêu đề bước (tùy chọn, ví dụ: Sơ chế nguyên liệu)';
      stepTitleInput.value = item.title || '';
      stepTitleInput.setAttribute('aria-label', 'Tiêu đề bước nấu');
      fieldsDiv.appendChild(stepTitleInput);

      const instructionTextarea = document.createElement('textarea');
      instructionTextarea.className = 'textarea';
      instructionTextarea.rows = 2;
      instructionTextarea.setAttribute('data-step-field', 'instruction');
      instructionTextarea.placeholder = 'Mô tả chi tiết cách thực hiện (tối thiểu 10 ký tự theo quy định database)...';
      instructionTextarea.value = item.instruction || '';
      instructionTextarea.setAttribute('aria-label', 'Hướng dẫn chi tiết bước nấu');
      fieldsDiv.appendChild(instructionTextarea);

      row.appendChild(fieldsDiv);

      const controlsDiv = document.createElement('div');
      controlsDiv.className = 'step-row-controls';

      const moveGroup = document.createElement('div');
      moveGroup.className = 'step-move-group';

      const upBtn = document.createElement('button');
      upBtn.type = 'button';
      upBtn.className = 'icon-square-btn';
      upBtn.setAttribute('data-step-move', 'up');
      upBtn.setAttribute('aria-label', 'Đưa bước lên trên');
      upBtn.textContent = '↑';

      const downBtn = document.createElement('button');
      downBtn.type = 'button';
      downBtn.className = 'icon-square-btn';
      downBtn.setAttribute('data-step-move', 'down');
      downBtn.setAttribute('aria-label', 'Đưa bước xuống dưới');
      downBtn.textContent = '↓';

      moveGroup.appendChild(upBtn);
      moveGroup.appendChild(downBtn);
      controlsDiv.appendChild(moveGroup);

      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'action-btn action-btn--delete';
      delBtn.setAttribute('data-remove-step', 'true');
      delBtn.textContent = 'Xóa';
      controlsDiv.appendChild(delBtn);

      row.appendChild(controlsDiv);
      stepsList.appendChild(row);
      renumberStepRows();
      return row;
    }

    function resetToBlankCreateForm() {
      clearSelectedImage();
      form.reset();
      state.editingRecipeId = null;
      state.originalSourceType = null;
      sourceTypeSelect.disabled = false;
      if (headingEl) headingEl.textContent = 'Thêm công thức mới';
      document.title = 'Soạn công thức — Yumie Admin';
      if (editBanner) editBanner.hidden = true;
      validationAlert.hidden = true;
      titleInput.classList.remove('is-error');
      titleError.hidden = true;

      clearChildren(ingredientsList);
      if (state.ingredientsCatalog.length > 0) {
        createIngredientRow();
      }
      clearChildren(stepsList);
      createStepRow();

      updateDescriptionCounter();
      updateTotalTimePreview();
      updateImagePreview();
      updateStatusBadge('draft');
    }

    function populateRecipeIntoForm(recipe) {
      state.editingRecipeId = recipe.id;
      state.originalSourceType = recipe.source_type;
      if (headingEl) headingEl.textContent = 'Chỉnh sửa công thức';
      document.title = 'Chỉnh sửa: ' + recipe.title + ' — Yumie Admin';

      if (editBanner && editBannerText) {
        editBanner.hidden = false;
        editBannerText.textContent = 'Đang chỉnh sửa công thức "' + recipe.title + '" (ID: ' + recipe.id + ').';
      }

      titleInput.value = recipe.title || '';
      descInput.value = recipe.description || '';
      prepInput.value = recipe.prep_minutes !== null && recipe.prep_minutes !== undefined ? String(recipe.prep_minutes) : '';
      cookInput.value = recipe.cook_minutes !== null && recipe.cook_minutes !== undefined ? String(recipe.cook_minutes) : '';
      servingsInput.value = recipe.servings !== null && recipe.servings !== undefined ? String(recipe.servings) : '';

      if (categorySelect) categorySelect.value = isInList(VALID_CATEGORIES, recipe.category) ? recipe.category : 'mon_chinh';
      dishTypeSelect.value = isInList(VALID_DISH_TYPES, recipe.dish_type) ? recipe.dish_type : 'mon_man';
      difficultySelect.value = isInList(VALID_DIFFICULTIES, recipe.difficulty) ? recipe.difficulty : '';
      costLevelSelect.value = isInList(VALID_COST_LEVELS, recipe.cost_level) ? recipe.cost_level : '';

      const recipeMeals = Array.isArray(recipe.meal_types) ? recipe.meal_types : [];
      for (let i = 0; i < mealCheckboxes.length; i += 1) {
        mealCheckboxes[i].checked = isInList(recipeMeals, mealCheckboxes[i].value);
      }

      isSoupCheckbox.checked = Boolean(recipe.is_soup);
      timeEstimateCheckbox.checked = Boolean(recipe.time_is_estimate);
      tipsInput.value = recipe.tips || '';

      imageUrlInput.value = recipe.image_url || '';
      sourceTypeSelect.value = 'wiki';
      sourceTypeSelect.disabled = true;
      sourceUrlInput.value = recipe.source_url || '';
      sourceAuthorInput.value = recipe.source_author || '';
      sourceLicenseInput.value = recipe.source_license || '';
      sourceChangesInput.value = recipe.source_changes || '';
      imageSourceUrlInput.value = recipe.image_source_url || '';
      imageAuthorInput.value = recipe.image_author || '';
      imageLicenseInput.value = recipe.image_license || '';

      clearChildren(ingredientsList);
      const ingRows = recipe.recipe_ingredients || [];
      for (let j = 0; j < ingRows.length; j += 1) {
        createIngredientRow(ingRows[j]);
      }
      if (ingRows.length === 0 && state.ingredientsCatalog.length > 0) {
        createIngredientRow();
      }

      clearChildren(stepsList);
      const stepRows = recipe.recipe_steps || [];
      for (let k = 0; k < stepRows.length; k += 1) {
        createStepRow(stepRows[k]);
      }
      if (stepRows.length === 0) {
        createStepRow();
      }

      updateDescriptionCounter();
      updateTotalTimePreview();
      updateImagePreview();
      updateStatusBadge(recipe.status || 'draft');
    }

    function parseOptionalInteger(inputEl) {
      const raw = inputEl.value.trim();
      if (raw === '') return { valid: true, value: null };
      const num = Number(raw);
      if (!Number.isInteger(num)) return { valid: false, value: null };
      return { valid: true, value: num };
    }

    function collectAndValidatePayload(targetStatus) {
      const errors = [];

      const titleVal = titleInput.value.trim();
      if (titleVal.length < 2 || titleVal.length > 150) {
        titleInput.classList.add('is-error');
        titleError.hidden = false;
        errors.push('Tên món ăn phải có từ 2 đến 150 ký tự.');
      }

      const prepParsed = parseOptionalInteger(prepInput);
      if (!prepParsed.valid || (prepParsed.value !== null && (prepParsed.value < 0 || prepParsed.value > 480))) {
        errors.push('Thời gian chuẩn bị phải là số nguyên từ 0 đến 480 phút.');
      }

      const cookParsed = parseOptionalInteger(cookInput);
      if (!cookParsed.valid || (cookParsed.value !== null && (cookParsed.value < 0 || cookParsed.value > 1440))) {
        errors.push('Thời gian nấu phải là số nguyên từ 0 đến 1440 phút.');
      }

      const servingsParsed = parseOptionalInteger(servingsInput);
      if (!servingsParsed.valid || (servingsParsed.value !== null && (servingsParsed.value < 1 || servingsParsed.value > 30))) {
        errors.push('Số khẩu phần phải là số nguyên từ 1 đến 30 người.');
      }

      const mealTypes = [];
      for (let i = 0; i < mealCheckboxes.length; i += 1) {
        if (mealCheckboxes[i].checked && isInList(VALID_MEAL_TYPES, mealCheckboxes[i].value)) {
          mealTypes.push(mealCheckboxes[i].value);
        }
      }
      if (mealTypes.length === 0) {
        errors.push('Phải chọn ít nhất một bữa ăn phù hợp (sang, trua hoặc toi).');
      }

      const categoryVal = categorySelect ? (categorySelect.value || 'mon_chinh') : 'mon_chinh';
      if (!isInList(VALID_CATEGORIES, categoryVal)) {
        errors.push('Danh mục món ăn không hợp lệ.');
      }

      const dishTypeVal = dishTypeSelect.value;
      if (!isInList(VALID_DISH_TYPES, dishTypeVal)) {
        errors.push('Loại món không hợp lệ.');
      }

      const difficultyVal = difficultySelect.value || null;
      if (difficultyVal && !isInList(VALID_DIFFICULTIES, difficultyVal)) {
        errors.push('Độ khó không hợp lệ.');
      }

      const costLevelVal = costLevelSelect.value || null;
      if (costLevelVal && !isInList(VALID_COST_LEVELS, costLevelVal)) {
        errors.push('Mức chi phí không hợp lệ.');
      }

      const imageUrlVal = imageUrlInput.value.trim();
      if (imageUrlVal && !isValidHttpUrl(imageUrlVal)) {
        errors.push('URL hình ảnh phải bắt đầu bằng http:// hoặc https://.');
      }

      const sourceTypeVal = state.editingRecipeId ? state.originalSourceType : sourceTypeSelect.value;
      if (sourceTypeVal !== 'wiki') {
        errors.push('Admin chỉ được phép tạo hoặc chỉnh sửa công thức Wiki. Công thức cộng đồng chỉ được xem hoặc gỡ vi phạm tại Kiểm duyệt cộng đồng.');
      }
      const sourceUrlVal = sourceUrlInput.value.trim();
      const sourceLicenseVal = sourceLicenseInput.value.trim();
      const imageSourceUrlVal = imageSourceUrlInput.value.trim();
      const imageLicenseVal = imageLicenseInput.value.trim();

      if (sourceUrlVal && !isValidHttpUrl(sourceUrlVal)) {
        errors.push('URL nguồn công thức phải bắt đầu bằng http:// hoặc https://.');
      }
      if (imageSourceUrlVal && !isValidHttpUrl(imageSourceUrlVal)) {
        errors.push('URL nguồn hình ảnh phải bắt đầu bằng http:// hoặc https://.');
      }

      // Kiểm tra 2 constraint bắt buộc của Schema V2 đối với nguồn wiki
      if (sourceTypeVal === 'wiki' && targetStatus === 'published') {
        if (!sourceUrlVal || !sourceLicenseVal) {
          errors.push('Công thức nguồn Wiki khi xuất bản bắt buộc phải nhập URL nguồn và giấy phép nguồn.');
        }
      }
      if (sourceTypeVal === 'wiki' && (imageUrlVal || selectedImageFile)) {
        if (!imageSourceUrlVal || !imageLicenseVal) {
          errors.push('Công thức nguồn Wiki có hình ảnh bắt buộc phải nhập URL nguồn ảnh và giấy phép ảnh.');
        }
      }

      // Thu thập dòng nguyên liệu
      const ingredientDomRows = ingredientsList.querySelectorAll('.ingredient-row');
      const collectedIngredients = [];
      for (let j = 0; j < ingredientDomRows.length; j += 1) {
        const row = ingredientDomRows[j];
        const ingId = row.querySelector('[data-ing-field="ingredient_id"]').value.trim();
        const amount = row.querySelector('[data-ing-field="amount"]').value.trim();
        const unit = row.querySelector('[data-ing-field="unit"]').value.trim();
        const note = row.querySelector('[data-ing-field="note"]').value.trim();
        const isOptional = row.querySelector('[data-ing-field="is_optional"]').checked;

        const combinedQty = (amount && unit) ? (amount + ' ' + unit) : (amount || unit);
        const hasAnyInput = Boolean(ingId || combinedQty || note);

        if (!hasAnyInput) {
          continue;
        }
        if (!ingId) {
          errors.push('Dòng nguyên liệu thứ ' + (j + 1) + ' chưa chọn nguyên liệu từ danh sách.');
        }
        if (!combinedQty || combinedQty.length > 100) {
          errors.push('Dòng nguyên liệu thứ ' + (j + 1) + ' cần nhập định lượng/đơn vị (1–100 ký tự).');
        }

        collectedIngredients.push({
          ingredient_id: ingId,
          quantity_text: combinedQty,
          note: note || null,
          is_optional: isOptional
        });
      }

      // Thu thập các bước chế biến
      const stepDomRows = stepsList.querySelectorAll('.step-row');
      const collectedSteps = [];
      for (let k = 0; k < stepDomRows.length; k += 1) {
        const stepRow = stepDomRows[k];
        const stepTitle = stepRow.querySelector('[data-step-field="title"]').value.trim();
        const instruction = stepRow.querySelector('[data-step-field="instruction"]').value.trim();

        if (!stepTitle && !instruction) {
          continue;
        }
        if (instruction.length < 10) {
          errors.push('Bước nấu thứ ' + (k + 1) + ' phải có hướng dẫn tối thiểu 10 ký tự (quy định bảng recipe_steps).');
        }

        collectedSteps.push({
          title: stepTitle || null,
          instruction: instruction
        });
      }

      if (targetStatus === 'published') {
        if (collectedIngredients.length === 0) {
          errors.push('Khi xuất bản công thức, cần có ít nhất 1 nguyên liệu.');
        }
        if (collectedSteps.length === 0) {
          errors.push('Khi xuất bản công thức, cần có ít nhất 1 bước chế biến.');
        }
      }

      if (collectedIngredients.length > 100 || collectedSteps.length > 100) {
        errors.push('Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.');
      }

      return {
        errors: errors,
        payload: {
          id: state.editingRecipeId,
          title: titleVal,
          description: descInput.value.trim() || null,
          image_url: imageUrlVal || null,
          prep_minutes: prepParsed.value,
          cook_minutes: cookParsed.value,
          servings: servingsParsed.value,
          difficulty: difficultyVal,
          meal_types: mealTypes,
          category: categoryVal,
          dish_type: dishTypeVal,
          is_soup: isSoupCheckbox.checked,
          cost_level: costLevelVal,
          tips: tipsInput.value.trim() || null,
          time_is_estimate: timeEstimateCheckbox.checked,
          source_type: sourceTypeVal,
          status: targetStatus,
          source_url: sourceUrlVal || null,
          source_author: sourceAuthorInput.value.trim() || null,
          source_license: sourceLicenseVal || null,
          source_changes: sourceChangesInput.value.trim() || null,
          image_source_url: imageSourceUrlVal || null,
          image_author: imageAuthorInput.value.trim() || null,
          image_license: imageLicenseVal || null,
          ingredients: collectedIngredients,
          steps: collectedSteps
        }
      };
    }

    function setSubmittingState(submitting) {
      state.isSubmitting = submitting;
      for (let i = 0; i < publishBtns.length; i += 1) {
        publishBtns[i].disabled = submitting || uncertainSave;
      }
      for (let j = 0; j < draftBtns.length; j += 1) {
        draftBtns[j].disabled = submitting || uncertainSave;
      }
      if (resetBtn) resetBtn.disabled = submitting || uncertainSave;
      if (imageFileInput) imageFileInput.disabled = submitting || uncertainSave;
      if (clearImageFileBtn) clearImageFileBtn.disabled = submitting || uncertainSave;
      if (cleanupImagesBtn) cleanupImagesBtn.disabled = submitting || uncertainSave;
      if (imageUrlInput) imageUrlInput.disabled = submitting || uncertainSave;
    }

    async function handleSaveRecipe(targetStatus) {
      if (state.isSubmitting || uncertainSave) return;

      validationAlert.hidden = true;
      titleInput.classList.remove('is-error');
      titleError.hidden = true;

      const check = collectAndValidatePayload(targetStatus);
      if (check.errors.length > 0) {
        validationText.textContent = check.errors.join(' ');
        validationAlert.hidden = false;
        validationAlert.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
        return;
      }

      setSubmittingState(true);
      let uploadedImage = null;
      try {
        if (selectedImageFile) {
          imageUploadStatus.textContent = 'Đang tải ảnh lên Supabase…';
          const uploadResult = await window.YumieStorage.uploadImage(selectedImageFile);
          if (uploadResult.error) {
            imageUploadStatus.textContent = uploadResult.error.message + ' Có thể dùng URL ảnh hoặc thử lại sau.';
            await checkAndHandleAuthFailure(uploadResult.error);
            return;
          }
          uploadedImage = uploadResult.data;
          check.payload.image_url = uploadedImage.publicUrl;
        }
        const saveResult = await window.YumieRecipeDao.saveRecipeTransaction(check.payload);
        if (saveResult.error) {
          uncertainSave = saveResult.error.type === 'network_error' || saveResult.error.type === 'server_error';
          if (uploadedImage) {
            if (saveResult.error.type === 'network_error' || saveResult.error.type === 'server_error') {
              window.YumieStorage.markUncertain(uploadedImage);
              imageUploadStatus.textContent = 'Chưa xác định kết quả lưu. Giữ ảnh để tránh xóa ảnh của công thức đã lưu; tải lại để đối chiếu trước khi dọn.';
            } else {
              const cleanup = await window.YumieStorage.discardUpload(uploadedImage, false);
              imageUploadStatus.textContent = cleanup.error ? cleanup.error.message : (cleanup.data.retained ? 'Ảnh đang được công thức sử dụng, đã giữ lại.' : 'Lưu thất bại; ảnh vừa tải lên đã được dọn.');
            }
          }
          const handledAuth = await checkAndHandleAuthFailure(saveResult.error);
          if (handledAuth) return;

          validationText.textContent = saveResult.error.message + (uncertainSave ? ' Kết quả lưu chưa rõ. Hãy tải lại và kiểm tra dữ liệu trước khi lưu tiếp hoặc dọn ảnh.' : '');
          validationAlert.hidden = false;
          validationAlert.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
          return;
        }

        const savedId = saveResult.data.recipeId;
        if (uploadedImage) {
          window.YumieStorage.markCommitted(uploadedImage);
          imageUrlInput.value = uploadedImage.publicUrl;
          clearSelectedImage();
          imageUploadStatus.textContent = 'Ảnh đã tải lên và lưu cùng công thức.';
        }
        state.editingRecipeId = savedId;
        state.originalSourceType = check.payload.source_type;
        sourceTypeSelect.value = state.originalSourceType;
        sourceTypeSelect.disabled = true;

        if (savedId) {
          const nextUrl = './recipe-form.html?id=' + encodeURIComponent(savedId);
          window.history.replaceState(null, '', nextUrl);
        }

        if (headingEl) headingEl.textContent = 'Chỉnh sửa công thức';
        if (editBanner && editBannerText) {
          editBanner.hidden = false;
          editBannerText.textContent =
            'Đã lưu thành công công thức "' + check.payload.title + '" (ID: ' + savedId + ').';
        }
        updateStatusBadge(targetStatus);
        if (window.YumieNavigation) window.YumieNavigation.refresh();
        showPageToast(
          targetStatus === 'published'
            ? 'Đã xuất bản công thức "' + check.payload.title + '" lên Supabase.'
            : 'Đã lưu nháp công thức "' + check.payload.title + '" lên Supabase.'
        );
      } catch (error) {
        uncertainSave = true;
        if (uploadedImage) {
          try { window.YumieStorage.markUncertain(uploadedImage); } catch (_journalError) { /* Keep the existing recovery entry. */ }
        }
        validationText.textContent = 'Chưa xác định đầy đủ kết quả lưu: ' + error.message + '. Hãy tải lại để đối chiếu trước khi thử lại hoặc dọn ảnh.';
        validationAlert.hidden = false;
      } finally {
        setSubmittingState(false);
      }
    }

    async function loadInitialFormData() {
      loadingBox.hidden = false;
      form.hidden = true;
      validationAlert.hidden = true;

      // 1. Tải toàn bộ danh mục nguyên liệu thật từ public.ingredients
      const ingResult = await window.YumieIngredientDao.getIngredients({ group: 'all' });
      if (ingResult.error) {
        loadingBox.hidden = true;
        setSubmittingState(true);
        const handledAuth = await checkAndHandleAuthFailure(ingResult.error);
        if (handledAuth) return;

        validationText.textContent = 'Không thể tải danh mục nguyên liệu: ' + ingResult.error.message;
        validationAlert.hidden = false;
        return;
      }

      state.ingredientsCatalog = ingResult.data || [];
      if (noIngredientsAlert) {
        noIngredientsAlert.hidden = state.ingredientsCatalog.length > 0;
      }

      // 2. Kiểm tra chế độ sửa (?id=...) hay tạo mới
      const params = new URLSearchParams(window.location.search);
      const editId = params.get('id');

      if (editId) {
        const recipeResult = await window.YumieRecipeDao.getRecipeById(editId);
        if (recipeResult.error) {
          loadingBox.hidden = true;
          setSubmittingState(true);
          const handledAuth = await checkAndHandleAuthFailure(recipeResult.error);
          if (handledAuth) return;

          validationText.textContent = recipeResult.error.message;
          validationAlert.hidden = false;
          return;
        }
        if (recipeResult.data && recipeResult.data.source_type !== 'wiki') {
          loadingBox.hidden = true;
          setSubmittingState(true);
          validationText.textContent = 'Admin không được phép chỉnh sửa công thức của người dùng. Nếu là bài Công khai vi phạm, hãy xử lý ở mục Kiểm duyệt cộng đồng.';
          validationAlert.hidden = false;
          return;
        }
        populateRecipeIntoForm(recipeResult.data);
      } else {
        resetToBlankCreateForm();
      }

      loadingBox.hidden = true;
      form.hidden = false;
    }

    // Sự kiện UI trên form
    descInput.addEventListener('input', updateDescriptionCounter);
    prepInput.addEventListener('input', updateTotalTimePreview);
    cookInput.addEventListener('input', updateTotalTimePreview);
    imageUrlInput.addEventListener('input', function () { clearSelectedImage(); });
    if (imageFileInput) {
      imageFileInput.addEventListener('change', async function () {
        // Capture the file before clearing/replacing the previous preview.
        const file = imageFileInput.files[0];
        clearSelectedImage();
        if (!file) return;
        const request = fileSelectionRequest;
        setSubmittingState(true);
        try {
          const validation = await window.YumieStorage.validateFile(file);
          if (request !== fileSelectionRequest) return;
          if (!validation.valid) { imageUploadStatus.textContent = validation.message; return; }
          selectedImageFile = file;
          localPreviewUrl = window.URL.createObjectURL(file);
          imageUploadStatus.textContent = file.name + ' · Ảnh sẽ được upload khi lưu công thức.';
          updateImagePreview();
        } catch (error) {
          imageUploadStatus.textContent = 'Không thể đọc ảnh: ' + error.message;
        } finally {
          setSubmittingState(false);
        }
      });
    }
    if (clearImageFileBtn) clearImageFileBtn.addEventListener('click', clearSelectedImage);
    if (cleanupImagesBtn) cleanupImagesBtn.addEventListener('click', async function () {
      if (state.isSubmitting) return;
      if (!window.confirm('Chỉ tiếp tục khi các yêu cầu upload/lưu trước đã kết thúc và bạn đã tải lại để kiểm tra kết quả. Dọn ảnh tải lên chưa được dùng?')) return;
      setSubmittingState(true);
      try {
        const result = await window.YumieStorage.cleanupPending();
        imageUploadStatus.textContent = 'Đã dọn ' + result.removed + ' ảnh; giữ ' + result.retained + ' ảnh đang được dùng. ' + result.errors.join(' ');
      } catch (error) {
        imageUploadStatus.textContent = 'Chưa dọn được ảnh: ' + error.message;
      } finally {
        setSubmittingState(false);
      }
    });
    window.addEventListener('beforeunload', function (event) {
      if (localPreviewUrl) window.URL.revokeObjectURL(localPreviewUrl);
      if (state.isSubmitting) { event.preventDefault(); event.returnValue = ''; }
    });

    addIngredientBtn.addEventListener('click', function () {
      if (state.ingredientsCatalog.length === 0) {
        showPageToast('Kho nguyên liệu đang trống. Hãy thêm nguyên liệu trước tại trang Nguyên liệu.');
        return;
      }
      const row = createIngredientRow();
      const sel = row.querySelector('select');
      if (sel) sel.focus();
    });

    ingredientsList.addEventListener('click', function (event) {
      const removeBtn = event.target.closest('[data-remove-ing]');
      if (!removeBtn) return;
      const rows = ingredientsList.querySelectorAll('.ingredient-row');
      if (rows.length <= 1) {
        // Cho phép xóa sạch dòng hoặc giữ lại 1 dòng trắng nếu đang lưu nháp
        const rowEl = removeBtn.closest('.ingredient-row');
        rowEl.querySelector('[data-ing-field="ingredient_id"]').value = '';
        rowEl.querySelector('[data-ing-field="amount"]').value = '';
        rowEl.querySelector('[data-ing-field="unit"]').value = '';
        rowEl.querySelector('[data-ing-field="note"]').value = '';
        rowEl.querySelector('[data-ing-field="is_optional"]').checked = false;
        showPageToast('Đã xóa trắng dòng nguyên liệu cuối cùng.');
        return;
      }
      removeBtn.closest('.ingredient-row').remove();
      updateIngredientRowCount();
    });

    addStepBtn.addEventListener('click', function () {
      const row = createStepRow();
      const textarea = row.querySelector('textarea');
      if (textarea) textarea.focus();
    });

    stepsList.addEventListener('click', function (event) {
      const removeBtn = event.target.closest('[data-remove-step]');
      if (removeBtn) {
        const rows = stepsList.querySelectorAll('.step-row');
        if (rows.length <= 1) {
          showPageToast('Cần giữ lại ít nhất 1 khung bước chế biến.');
          return;
        }
        removeBtn.closest('.step-row').remove();
        renumberStepRows();
        return;
      }

      const moveBtn = event.target.closest('[data-step-move]');
      if (moveBtn) {
        const row = moveBtn.closest('.step-row');
        const dir = moveBtn.getAttribute('data-step-move');
        if (dir === 'up' && row.previousElementSibling) {
          stepsList.insertBefore(row, row.previousElementSibling);
          renumberStepRows();
        } else if (dir === 'down' && row.nextElementSibling) {
          stepsList.insertBefore(row.nextElementSibling, row);
          renumberStepRows();
        }
      }
    });

    for (let i = 0; i < publishBtns.length; i += 1) {
      publishBtns[i].addEventListener('click', function () {
        handleSaveRecipe('published');
      });
    }

    for (let j = 0; j < draftBtns.length; j += 1) {
      draftBtns[j].addEventListener('click', function () {
        handleSaveRecipe('draft');
      });
    }

    if (resetBtn) {
      resetBtn.addEventListener('click', function () {
        window.history.replaceState(null, '', './recipe-form.html');
        resetToBlankCreateForm();
        showPageToast('Đã đặt lại biểu mẫu về trạng thái tạo mới.');
      });
    }

    // Chỉ tải dữ liệu sau khi auth-guard xác minh phiên và quyền Admin
    window.YumieAuthGuard.waitForAdminReady().then(function () {
      loadInitialFormData();
    });
  }

  document.addEventListener('DOMContentLoaded', initRecipeEditorController);
})();

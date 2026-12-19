/* ==========================================================================
   YUMIE ADMIN — RECIPE DAO (js/recipe-dao.js)
   --------------------------------------------------------------------------
   Chỉ làm nhiệm vụ đọc/xóa từ public.recipes, public.recipe_ingredients,
   public.recipe_steps và lưu trọn gói qua RPC public.admin_save_recipe().
   Tuyệt đối không INSERT/UPDATE trực tiếp vào generated column total_minutes.
   ========================================================================== */

(function () {
  'use strict';

  const DISH_TYPES = [
    { value: 'mon_man', label: 'Món mặn' },
    { value: 'mon_nuoc', label: 'Món nước' },
    { value: 'mon_chay', label: 'Món chay' },
    { value: 'khac', label: 'Món khác' }
  ];

  const DIFFICULTY_LEVELS = [
    { value: 'de', label: 'Dễ' },
    { value: 'trung_binh', label: 'Trung bình' },
    { value: 'kho', label: 'Khó' }
  ];

  const MEAL_TYPES = [
    { value: 'sang', label: 'Bữa sáng' },
    { value: 'trua', label: 'Bữa trưa' },
    { value: 'toi', label: 'Bữa tối' }
  ];

  const COST_LEVELS = [
    { value: 'thap', label: 'Chi phí thấp' },
    { value: 'vua', label: 'Chi phí vừa' },
    { value: 'cao', label: 'Chi phí cao' }
  ];

  const SOURCE_TYPES = [
    { value: 'wiki', label: 'Wikibooks / Wikipedia (wiki)' },
    { value: 'user', label: 'Người dùng / Cộng đồng (user)' }
  ];

  const CATEGORIES = [
    { value: 'mon_chinh', label: 'Món chính' },
    { value: 'thuc_an_nhanh', label: 'Thức ăn nhanh' },
    { value: 'an_vat', label: 'Ăn vặt' },
    { value: 'bun_pho_mi_chao', label: 'Bún/Phở/Mì/Cháo' },
    { value: 'com', label: 'Cơm' },
    { value: 'mon_chay', label: 'Món chay' },
    { value: 'mon_dinh_duong', label: 'Món dinh dưỡng' },
    { value: 'trang_mieng', label: 'Tráng miệng' }
  ];

  const STATUS_MAP = {
    published: { label: 'Đã xuất bản', code: 'published', badgeClass: 'badge--published' },
    pending: { label: 'Chờ duyệt (cũ)', code: 'pending', badgeClass: 'badge--pending' },
    draft: { label: 'Nháp', code: 'draft', badgeClass: 'badge--draft' },
    rejected: { label: 'Từ chối', code: 'rejected', badgeClass: 'badge--rejected' },
    removed: { label: 'Đã gỡ', code: 'removed', badgeClass: 'badge--rejected' }
  };

  function findLabel(list, code, fallback) {
    for (let i = 0; i < list.length; i += 1) {
      if (list[i].value === code) {
        return list[i].label;
      }
    }
    return fallback !== undefined ? fallback : (code || '—');
  }

  function getDishTypeLabel(code) {
    return findLabel(DISH_TYPES, code, 'Món khác');
  }

  function getDifficultyLabel(code) {
    return findLabel(DIFFICULTY_LEVELS, code, 'Chưa chọn');
  }

  function getMealTypesLabel(mealArray) {
    if (!Array.isArray(mealArray) || mealArray.length === 0) {
      return '—';
    }
    const labels = [];
    for (let i = 0; i < mealArray.length; i += 1) {
      labels.push(findLabel(MEAL_TYPES, mealArray[i], mealArray[i]));
    }
    return labels.join(' · ');
  }

  function getCostLevelLabel(code) {
    return findLabel(COST_LEVELS, code, 'Chưa chọn');
  }

  function getCategoryLabel(code) {
    return findLabel(CATEGORIES, code, 'Món chính');
  }

  function getStatusMeta(code) {
    return STATUS_MAP[code] || STATUS_MAP.draft;
  }

  function classifyRecipeError(error) {
    if (!error) {
      return null;
    }

    if (window.YumieAuth && window.YumieAuth.isNetworkError(error)) {
      return {
        type: 'network_error',
        message: 'Mất kết nối mạng tới Supabase. Vui lòng kiểm tra Internet và thử lại.'
      };
    }

    const code = String(error.code || '').toUpperCase();
    const status = Number(error.status || 0);
    const msg = String(error.message || '');
    const lowerMsg = msg.toLowerCase();

    if (status === 401 || code === 'PGRST301' || lowerMsg.indexOf('jwt') !== -1) {
      return {
        type: 'unauthenticated',
        message: 'Phiên đăng nhập đã hết hạn hoặc không hợp lệ. Vui lòng đăng nhập lại.'
      };
    }

    if (status === 403 || code === '42501' || lowerMsg.indexOf('row-level security') !== -1) {
      return {
        type: 'forbidden',
        message: 'Tài khoản hiện tại không có quyền quản trị để thực hiện thao tác này.'
      };
    }

    if (code === 'PT409' || code === '40001') {
      return {
        type: 'conflict',
        message: msg || 'Dữ liệu công thức đã thay đổi ở phiên khác. Vui lòng tải lại trước khi thao tác.'
      };
    }

    if (code === 'PGRST202' || lowerMsg.indexOf('admin_save_recipe') !== -1 && lowerMsg.indexOf('not find') !== -1) {
      return {
        type: 'missing_rpc',
        message: 'Chưa cài đặt hàm giao dịch public.admin_save_recipe() trên Supabase. Vui lòng chạy file sql/001_admin_save_recipe_rpc.sql trong SQL Editor trước khi lưu công thức.'
      };
    }

    if (code === '23505') {
      if (lowerMsg.indexOf('recipes_source_url_unique') !== -1) {
        return {
          type: 'duplicate',
          message: 'URL nguồn công thức này đã được sử dụng cho một công thức khác.'
        };
      }
      return {
        type: 'duplicate',
        message: 'Dữ liệu bị trùng khóa duy nhất trên cơ sở dữ liệu: ' + msg
      };
    }

    if (code === '23503') {
      return {
        type: 'foreign_key',
        message: 'Nguyên liệu được chọn không tồn tại trong kho nguyên liệu. Vui lòng tải lại trang và chọn lại.'
      };
    }

    if (code === '22023') {
      return {
        type: 'validation',
        message: msg || 'Dữ liệu công thức không hợp lệ. Vui lòng kiểm tra lại.'
      };
    }

    if (code === 'P0002') {
      return {
        type: 'not_found',
        message: 'Không tìm thấy công thức cần cập nhật. Vui lòng tải lại danh sách.'
      };
    }

    if (code === '23514') {
      if (lowerMsg.indexOf('recipes_published_wiki_attribution_check') !== -1) {
        return {
          type: 'validation',
          message: 'Công thức nguồn Wiki khi xuất bản bắt buộc phải có URL nguồn và giấy phép nguồn.'
        };
      }
      if (lowerMsg.indexOf('recipes_wiki_image_attribution_check') !== -1) {
        return {
          type: 'validation',
          message: 'Công thức nguồn Wiki có hình ảnh bắt buộc phải ghi rõ URL nguồn ảnh và giấy phép ảnh.'
        };
      }
      if (lowerMsg.indexOf('instruction') !== -1) {
        return {
          type: 'validation',
          message: 'Nội dung hướng dẫn mỗi bước chế biến phải có ít nhất 10 ký tự.'
        };
      }
      return {
        type: 'validation',
        message: 'Dữ liệu không thỏa ràng buộc kiểm tra của bảng: ' + msg
      };
    }

    return {
      type: 'server_error',
      message: 'Lỗi máy chủ khi xử lý công thức: ' + (msg || 'Không xác định.')
    };
  }

  function escapeLikePattern(keyword) {
    return String(keyword || '').replace(/[%_\\]/g, '\\$&');
  }

  async function getRecipes(params) {
    const opts = params || {};
    const search = String(opts.search || '').trim();
    const status = String(opts.status || 'all').trim();
    const dishType = String(opts.dishType || 'all').trim();
    const difficulty = String(opts.difficulty || 'all').trim();
    const category = String(opts.category || 'all').trim();
    const sourceType = opts.sourceType !== undefined ? String(opts.sourceType).trim() : 'all';
    const page = Math.max(1, Number(opts.page || 1));
    const pageSize = Math.max(1, Number(opts.pageSize || 6));

    const from = (page - 1) * pageSize;
    const to = from + pageSize - 1;

    async function executeQuery(includeCategoryColumn) {
      const client = window.YumieSupabase.getClient();
      const selectCols = includeCategoryColumn
        ? 'id, owner_id, title, description, image_url, prep_minutes, cook_minutes, total_minutes, servings, difficulty, meal_types, dish_type, category, is_soup, cost_level, source_type, status, source_url, source_author, source_license, created_at, updated_at'
        : 'id, owner_id, title, description, image_url, prep_minutes, cook_minutes, total_minutes, servings, difficulty, meal_types, dish_type, is_soup, cost_level, source_type, status, source_url, source_author, source_license, created_at, updated_at';

      let query = client
        .from('recipes')
        .select(selectCols, { count: 'exact' })
        .order('updated_at', { ascending: false })
        .range(from, to);

      if (sourceType && sourceType !== 'all') {
        query = query.eq('source_type', sourceType);
      }
      if (status && status !== 'all') {
        query = query.eq('status', status);
      }
      if (dishType && dishType !== 'all') {
        query = query.eq('dish_type', dishType);
      }
      if (difficulty && difficulty !== 'all') {
        query = query.eq('difficulty', difficulty);
      }
      if (includeCategoryColumn && category && category !== 'all') {
        query = query.eq('category', category);
      }
      if (search) {
        query = query.ilike('title', '%' + escapeLikePattern(search) + '%');
      }
      return query;
    }

    try {
      let response = await executeQuery(true);
      if (response.error && String(response.error.code || '').toUpperCase() === '42703') {
        response = await executeQuery(false);
      }
      if (response.error) {
        return { data: null, error: classifyRecipeError(response.error) };
      }

      return {
        data: {
          items: response.data || [],
          totalCount: Number(response.count || 0),
          page: page,
          pageSize: pageSize
        },
        error: null
      };
    } catch (err) {
      return { data: null, error: classifyRecipeError(err) };
    }
  }

  async function getRecipeStatusCounts(sourceType) {
    const statuses = ['published', 'pending', 'draft', 'rejected'];
    const counts = { all: 0, published: 0, pending: 0, draft: 0, rejected: 0 };
    const filterSource = sourceType && sourceType !== 'all' ? String(sourceType).trim() : null;

    try {
      const client = window.YumieSupabase.getClient();
      function makeCountQuery() {
        let q = client.from('recipes').select('id', { count: 'exact', head: true });
        if (filterSource) q = q.eq('source_type', filterSource);
        return q;
      }
      const promises = [makeCountQuery()];
      for (let i = 0; i < statuses.length; i += 1) {
        promises.push(makeCountQuery().eq('status', statuses[i]));
      }

      const results = await Promise.all(promises);
      if (results[0].error) {
        return { data: counts, error: classifyRecipeError(results[0].error) };
      }

      counts.all = Number(results[0].count || 0);
      for (let j = 0; j < statuses.length; j += 1) {
        if (results[j + 1].error) {
          return { data: null, error: classifyRecipeError(results[j + 1].error) };
        }
        counts[statuses[j]] = Number(results[j + 1].count || 0);
      }

      return { data: counts, error: null };
    } catch (err) {
      return { data: counts, error: classifyRecipeError(err) };
    }
  }

  function isValidUuid(value) {
    return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(String(value || '').trim());
  }

  async function getRecipeById(recipeId) {
    if (!isValidUuid(recipeId)) {
      return {
        data: null,
        error: {
          type: 'not_found',
          message: 'Mã công thức không đúng định dạng UUID trên Supabase (có thể là mã minh họa từ trang Demo).'
        }
      };
    }

    try {
      const client = window.YumieSupabase.getClient();
      const results = await Promise.all([
        client
          .from('recipes')
          .select('*')
          .eq('id', recipeId)
          .maybeSingle(),
        client
          .from('recipe_ingredients')
          .select('id, ingredient_id, quantity_text, note, is_optional, position, ingredients(id, name, ingredient_group)')
          .eq('recipe_id', recipeId)
          .order('position', { ascending: true }),
        client
          .from('recipe_steps')
          .select('id, step_number, title, instruction')
          .eq('recipe_id', recipeId)
          .order('step_number', { ascending: true })
      ]);

      const recipeRes = results[0];
      const ingRes = results[1];
      const stepRes = results[2];

      if (recipeRes.error) {
        return { data: null, error: classifyRecipeError(recipeRes.error) };
      }
      if (!recipeRes.data) {
        return {
          data: null,
          error: { type: 'not_found', message: 'Không tìm thấy công thức yêu cầu.' }
        };
      }
      if (ingRes.error) {
        return { data: null, error: classifyRecipeError(ingRes.error) };
      }
      if (stepRes.error) {
        return { data: null, error: classifyRecipeError(stepRes.error) };
      }

      const detail = Object.assign({}, recipeRes.data, {
        recipe_ingredients: ingRes.data || [],
        recipe_steps: stepRes.data || []
      });

      return { data: detail, error: null };
    } catch (err) {
      return { data: null, error: classifyRecipeError(err) };
    }
  }

  async function deleteRecipe(recipeId) {
    try {
      const client = window.YumieSupabase.getClient();
      const response = await client
        .from('recipes')
        .delete()
        .eq('id', recipeId)
        .select('id');

      if (response.error) {
        return { data: null, error: classifyRecipeError(response.error) };
      }

      if (!response.data || response.data.length === 0) {
        return {
          data: null,
          error: {
            type: 'forbidden',
            message: 'Không thể xóa công thức (không tồn tại hoặc bạn không có quyền Admin).'
          }
        };
      }

      return { data: { deletedId: recipeId }, error: null };
    } catch (err) {
      return { data: null, error: classifyRecipeError(err) };
    }
  }

  /**
   * Lưu công thức cùng nguyên liệu và các bước nấu trong 1 transaction qua RPC.
   * Không bao giờ truyền cột total_minutes và không ghi rời rạc nhiều request.
   */
  async function saveRecipeTransaction(payload) {
    if (!payload || payload.source_type !== 'wiki') {
      return {
        data: null,
        error: {
          type: 'forbidden',
          message: 'Admin chỉ được tạo và chỉnh sửa công thức Wiki. Công thức của người dùng chỉ được xem hoặc gỡ vi phạm tại mục Cộng đồng.'
        }
      };
    }
    try {
      const client = window.YumieSupabase.getClient();
      const baseRpcParams = {
        p_recipe_id: payload.id || null,
        p_title: payload.title,
        p_description: payload.description || null,
        p_image_url: payload.image_url || null,
        p_prep_minutes: payload.prep_minutes,
        p_cook_minutes: payload.cook_minutes,
        p_servings: payload.servings,
        p_difficulty: payload.difficulty || null,
        p_meal_types: payload.meal_types,
        p_dish_type: payload.dish_type,
        p_is_soup: Boolean(payload.is_soup),
        p_cost_level: payload.cost_level || null,
        p_tips: payload.tips || null,
        p_time_is_estimate: Boolean(payload.time_is_estimate),
        p_source_type: 'wiki',
        p_status: payload.status,
        p_source_url: payload.source_url || null,
        p_source_author: payload.source_author || null,
        p_source_license: payload.source_license || null,
        p_source_changes: payload.source_changes || null,
        p_image_source_url: payload.image_source_url || null,
        p_image_author: payload.image_author || null,
        p_image_license: payload.image_license || null,
        p_ingredients: payload.ingredients || [],
        p_steps: payload.steps || []
      };
      const withCategory = Object.assign({}, baseRpcParams, {
        p_category: payload.category || 'mon_chinh'
      });

      let response = await client.rpc('admin_save_recipe', withCategory);
      if (response.error && String(response.error.code || '').toUpperCase() === 'PGRST202') {
        // Fallback tạm khi migration 009/010 (thêm p_category) chưa được chạy trên Supabase Cloud
        response = await client.rpc('admin_save_recipe', baseRpcParams);
      }
      if (response.error) {
        return { data: null, error: classifyRecipeError(response.error) };
      }

      return { data: { recipeId: response.data }, error: null };
    } catch (err) {
      return { data: null, error: classifyRecipeError(err) };
    }
  }

  window.YumieRecipeDao = {
    classifyError: classifyRecipeError,
    DISH_TYPES: DISH_TYPES,
    DIFFICULTY_LEVELS: DIFFICULTY_LEVELS,
    MEAL_TYPES: MEAL_TYPES,
    COST_LEVELS: COST_LEVELS,
    SOURCE_TYPES: SOURCE_TYPES,
    CATEGORIES: CATEGORIES,
    getDishTypeLabel: getDishTypeLabel,
    getDifficultyLabel: getDifficultyLabel,
    getMealTypesLabel: getMealTypesLabel,
    getCostLevelLabel: getCostLevelLabel,
    getCategoryLabel: getCategoryLabel,
    getStatusMeta: getStatusMeta,
    getRecipes: getRecipes,
    getRecipeStatusCounts: getRecipeStatusCounts,
    getRecipeById: getRecipeById,
    deleteRecipe: deleteRecipe,
    saveRecipeTransaction: saveRecipeTransaction
  };
})();

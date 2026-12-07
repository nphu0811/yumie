/* ==========================================================================
   YUMIE ADMIN — INGREDIENT DAO (js/ingredient-dao.js)
   --------------------------------------------------------------------------
   Chỉ làm nhiệm vụ truy cập bảng public.ingredients và kiểm tra mức độ sử dụng
   trong public.recipe_ingredients thông qua Supabase Client dùng chung.
   ========================================================================== */

(function () {
  'use strict';

  // 9 nhóm nguyên liệu khớp chính xác với CHECK constraint của public.ingredients
  const INGREDIENT_GROUPS = [
    { value: 'thit', label: 'Thịt heo / bò' },
    { value: 'ga', label: 'Thịt gà / gia cầm' },
    { value: 'ca', label: 'Cá & thủy hải sản' },
    { value: 'trung', label: 'Trứng' },
    { value: 'dau_hu', label: 'Đậu hũ' },
    { value: 'rau', label: 'Rau & thảo mộc' },
    { value: 'ca_chua', label: 'Cà chua' },
    { value: 'mi_bun', label: 'Mì, bún & phở' },
    { value: 'khac', label: 'Gia vị & khác' }
  ];

  function getGroupLabel(groupCode) {
    for (let i = 0; i < INGREDIENT_GROUPS.length; i += 1) {
      if (INGREDIENT_GROUPS[i].value === groupCode) {
        return INGREDIENT_GROUPS[i].label;
      }
    }
    return groupCode || 'Khác';
  }

  function classifySupabaseError(error) {
    if (!error) {
      return null;
    }

    if (window.YumieAuth && window.YumieAuth.isNetworkError(error)) {
      return {
        type: 'network_error',
        message: 'Mất kết nối mạng tới máy chủ Supabase. Vui lòng kiểm tra Internet và thử lại.'
      };
    }

    const code = String(error.code || '').toUpperCase();
    const status = Number(error.status || 0);
    const rawMsg = String(error.message || '').toLowerCase();

    if (status === 401 || code === 'PGRST301' || rawMsg.indexOf('jwt') !== -1) {
      return {
        type: 'unauthenticated',
        message: 'Phiên đăng nhập không còn hợp lệ. Vui lòng đăng nhập lại.'
      };
    }

    if (status === 403 || code === '42501' || rawMsg.indexOf('row-level security') !== -1) {
      return {
        type: 'forbidden',
        message: 'Tài khoản hiện tại không có quyền thực hiện thao tác quản trị này.'
      };
    }

    if (code === '23505') {
      return {
        type: 'duplicate',
        message: 'Tên nguyên liệu này đã tồn tại trong cơ sở dữ liệu.'
      };
    }

    if (code === '23503') {
      return {
        type: 'in_use',
        message: 'Không thể xóa vì nguyên liệu đang được sử dụng trong ít nhất một công thức.'
      };
    }

    if (code === '23514') {
      return {
        type: 'validation',
        message: 'Dữ liệu nguyên liệu không hợp lệ (tên từ 2–100 ký tự và thuộc đúng nhóm quy định).'
      };
    }

    return {
      type: 'server_error',
      message: 'Lỗi máy chủ khi xử lý nguyên liệu: ' + (error.message || 'Không xác định.')
    };
  }

  function escapeLikePattern(keyword) {
    return String(keyword || '').replace(/[%_\\]/g, '\\$&');
  }

  async function getIngredients(filters) {
    const opts = filters || {};
    const search = String(opts.search || '').trim();
    const group = String(opts.group || 'all').trim();

    try {
      const client = window.YumieSupabase.getClient();
      let query = client
        .from('ingredients')
        .select('id, name, ingredient_group, created_by')
        .order('name', { ascending: true });

      if (group && group !== 'all') {
        query = query.eq('ingredient_group', group);
      }

      if (search) {
        query = query.ilike('name', '%' + escapeLikePattern(search) + '%');
      }

      const response = await query;
      if (response.error) {
        return { data: null, error: classifySupabaseError(response.error) };
      }

      return { data: response.data || [], error: null };
    } catch (err) {
      return { data: null, error: classifySupabaseError(err) };
    }
  }

  async function getIngredientUsageCounts(ingredientIds) {
    const counts = {};
    if (!Array.isArray(ingredientIds) || ingredientIds.length === 0) {
      return { data: counts, error: null };
    }

    try {
      const client = window.YumieSupabase.getClient();
      const response = await client
        .from('recipe_ingredients')
        .select('ingredient_id')
        .in('ingredient_id', ingredientIds);

      if (response.error) {
        return { data: counts, error: classifySupabaseError(response.error) };
      }

      const rows = response.data || [];
      for (let i = 0; i < rows.length; i += 1) {
        const id = rows[i].ingredient_id;
        counts[id] = (counts[id] || 0) + 1;
      }

      return { data: counts, error: null };
    } catch (err) {
      return { data: counts, error: classifySupabaseError(err) };
    }
  }

  async function isDuplicateIngredientName(name, excludeId) {
    const normalized = String(name || '').trim().toLowerCase();
    if (!normalized) {
      return { isDuplicate: false, error: null };
    }

    try {
      const client = window.YumieSupabase.getClient();
      const response = await client
        .from('ingredients')
        .select('id, name')
        .ilike('name', escapeLikePattern(normalized));

      if (response.error) {
        return { isDuplicate: false, error: classifySupabaseError(response.error) };
      }

      const rows = response.data || [];
      for (let i = 0; i < rows.length; i += 1) {
        const existingNormalized = String(rows[i].name || '').trim().toLowerCase();
        if (existingNormalized === normalized && rows[i].id !== excludeId) {
          return { isDuplicate: true, error: null };
        }
      }

      return { isDuplicate: false, error: null };
    } catch (err) {
      return { isDuplicate: false, error: classifySupabaseError(err) };
    }
  }

  async function createIngredient(payload) {
    const cleanName = String(payload.name || '').trim();
    const cleanGroup = String(payload.ingredient_group || 'khac').trim();

    const dupCheck = await isDuplicateIngredientName(cleanName, null);
    if (dupCheck.error) {
      return { data: null, error: dupCheck.error };
    }
    if (dupCheck.isDuplicate) {
      return {
        data: null,
        error: {
          type: 'duplicate',
          message: 'Tên nguyên liệu "' + cleanName + '" đã tồn tại.'
        }
      };
    }

    try {
      const client = window.YumieSupabase.getClient();
      const insertBody = {
        name: cleanName,
        ingredient_group: cleanGroup
      };
      if (payload.created_by) {
        insertBody.created_by = payload.created_by;
      }

      const response = await client
        .from('ingredients')
        .insert(insertBody)
        .select('id, name, ingredient_group, created_by')
        .single();

      if (response.error) {
        return { data: null, error: classifySupabaseError(response.error) };
      }

      return { data: response.data, error: null };
    } catch (err) {
      return { data: null, error: classifySupabaseError(err) };
    }
  }

  async function updateIngredient(id, payload) {
    const cleanName = String(payload.name || '').trim();
    const cleanGroup = String(payload.ingredient_group || 'khac').trim();

    const dupCheck = await isDuplicateIngredientName(cleanName, id);
    if (dupCheck.error) {
      return { data: null, error: dupCheck.error };
    }
    if (dupCheck.isDuplicate) {
      return {
        data: null,
        error: {
          type: 'duplicate',
          message: 'Tên nguyên liệu "' + cleanName + '" đã tồn tại.'
        }
      };
    }

    try {
      const client = window.YumieSupabase.getClient();
      const response = await client
        .from('ingredients')
        .update({
          name: cleanName,
          ingredient_group: cleanGroup
        })
        .eq('id', id)
        .select('id, name, ingredient_group, created_by')
        .maybeSingle();

      if (response.error) {
        return { data: null, error: classifySupabaseError(response.error) };
      }

      if (!response.data) {
        return {
          data: null,
          error: {
            type: 'forbidden',
            message: 'Không tìm thấy nguyên liệu hoặc tài khoản không có quyền chỉnh sửa.'
          }
        };
      }

      return { data: response.data, error: null };
    } catch (err) {
      return { data: null, error: classifySupabaseError(err) };
    }
  }

  async function deleteIngredient(id) {
    try {
      const client = window.YumieSupabase.getClient();

      // Kiểm tra trước xem nguyên liệu có đang nằm trong công thức nào không
      const usageResponse = await client
        .from('recipe_ingredients')
        .select('id', { count: 'exact', head: true })
        .eq('ingredient_id', id);

      if (usageResponse.error) {
        return { data: null, error: classifySupabaseError(usageResponse.error) };
      }

      const usedCount = Number(usageResponse.count || 0);
      if (usedCount > 0) {
        return {
          data: null,
          error: {
            type: 'in_use',
            message: 'Không thể xóa nguyên liệu này vì đang được sử dụng trong ' + usedCount + ' dòng công thức. Hãy gỡ nguyên liệu khỏi công thức trước.'
          }
        };
      }

      const deleteResponse = await client
        .from('ingredients')
        .delete()
        .eq('id', id)
        .select('id');

      if (deleteResponse.error) {
        return { data: null, error: classifySupabaseError(deleteResponse.error) };
      }

      if (!deleteResponse.data || deleteResponse.data.length === 0) {
        return {
          data: null,
          error: {
            type: 'forbidden',
            message: 'Không thể xóa nguyên liệu (không tồn tại hoặc bạn không có quyền Admin).'
          }
        };
      }

      return { data: { deletedId: id }, error: null };
    } catch (err) {
      return { data: null, error: classifySupabaseError(err) };
    }
  }

  window.YumieIngredientDao = {
    INGREDIENT_GROUPS: INGREDIENT_GROUPS,
    getGroupLabel: getGroupLabel,
    getIngredients: getIngredients,
    getIngredientUsageCounts: getIngredientUsageCounts,
    createIngredient: createIngredient,
    updateIngredient: updateIngredient,
    deleteIngredient: deleteIngredient
  };
})();

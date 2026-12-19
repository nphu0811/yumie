/* Community moderation DAO (Phase 9.2). Views Public community recipes only; never accesses Private recipes or PII. */
(function () {
  'use strict';

  function classifyCommunityError(error, rpcName) {
    const code = String((error && error.code) || '').toUpperCase();
    const status = Number((error && error.status) || 0);
    const msg = String((error && error.message) || '');

    if (code === 'PGRST202') {
      return {
        type: 'missing_rpc',
        message: 'Chưa có RPC ' + (rpcName || 'cộng đồng') + '. Vui lòng triển khai migration 009–012 trước khi kiểm duyệt bài cộng đồng.'
      };
    }
    if (code === 'PT409' || code === '40001' || (status === 409 && !code)) {
      return {
        type: 'conflict',
        message: 'Công thức đã thay đổi hoặc người dùng vừa chuyển về Riêng tư trước khi gỡ. Vui lòng tải lại danh sách.'
      };
    }
    return window.YumieRecipeDao.classifyError(error);
  }

  function isMissingCommunitySchemaError(error) {
    if (!error) return false;
    const code = String(error.code || '').toUpperCase();
    const msg = String(error.message || '').toLowerCase();
    return code === '42703' || (msg.indexOf('column') !== -1 && (msg.indexOf('visibility') !== -1 || msg.indexOf('published_at') !== -1 || msg.indexOf('category') !== -1));
  }

  async function fetchSafeAuthorNames(client, ownerIds) {
    const map = {};
    if (!ownerIds || ownerIds.length === 0) return map;
    const unique = [];
    for (let i = 0; i < ownerIds.length; i += 1) {
      if (ownerIds[i] && unique.indexOf(ownerIds[i]) === -1) unique.push(ownerIds[i]);
    }
    if (!unique.length) return map;
    try {
      const res = await client.from('profiles').select('id, display_name').in('id', unique);
      if (!res.error && Array.isArray(res.data)) {
        for (let j = 0; j < res.data.length; j += 1) {
          const row = res.data[j];
          map[row.id] = row.display_name && String(row.display_name).trim()
            ? String(row.display_name).trim()
            : 'Người dùng Yumie';
        }
      }
    } catch (_ignored) {
    }
    return map;
  }

  async function getPublicCommunityRecipes(options) {
    const opts = options || {};
    const search = String(opts.search || '').trim();
    const category = String(opts.category || 'all').trim();
    const page = Math.max(1, Number(opts.page || 1));
    const pageSize = Math.max(1, Number(opts.pageSize || 10));
    const from = (page - 1) * pageSize;
    const to = from + pageSize - 1;

    try {
      const client = window.YumieSupabase.getClient();
      let query = client
        .from('recipes')
        .select(
          'id, owner_id, title, description, image_url, prep_minutes, cook_minutes, total_minutes, servings, difficulty, meal_types, dish_type, category, is_soup, cost_level, source_type, status, visibility, published_at, updated_at, created_at',
          { count: 'exact' }
        )
        .eq('source_type', 'user')
        .eq('status', 'published')
        .eq('visibility', 'public')
        .order('published_at', { ascending: false, nullsFirst: false })
        .order('updated_at', { ascending: false })
        .range(from, to);

      if (category && category !== 'all') {
        query = query.eq('category', category);
      }
      if (search) {
        const escaped = search.replace(/[%_\\]/g, '\\$&');
        query = query.ilike('title', '%' + escaped + '%');
      }

      const response = await query;
      if (response.error) {
        if (isMissingCommunitySchemaError(response.error)) {
          return {
            data: { items: [], totalCount: 0, page: page, pageSize: pageSize, migrationRequired: true },
            error: null
          };
        }
        return { data: null, error: classifyCommunityError(response.error) };
      }

      const rows = response.data || [];
      const authorNames = await fetchSafeAuthorNames(client, rows.map(function (r) { return r.owner_id; }));
      for (let i = 0; i < rows.length; i += 1) {
        rows[i].author_display_name = authorNames[rows[i].owner_id] || 'Người dùng Yumie';
      }

      return {
        data: {
          items: rows,
          totalCount: Number(response.count || 0),
          page: page,
          pageSize: pageSize,
          migrationRequired: false
        },
        error: null
      };
    } catch (error) {
      return { data: null, error: classifyCommunityError(error) };
    }
  }

  async function getPublicCommunityDetail(recipeId) {
    const res = await window.YumieRecipeDao.getRecipeById(recipeId);
    if (res.error) return res;
    const recipe = res.data;
    if (!recipe || recipe.source_type !== 'user' || recipe.status !== 'published' || recipe.visibility !== 'public') {
      return {
        data: null,
        error: {
          type: 'forbidden',
          message: 'Công thức không còn ở chế độ Công khai hoặc là nội dung Riêng tư không được phép truy cập.'
        }
      };
    }

    let authorName = 'Người dùng Yumie';
    try {
      const client = window.YumieSupabase.getClient();
      const authorRpc = await client.rpc('get_public_recipe_author', { p_recipe_id: recipe.id });
      if (!authorRpc.error && Array.isArray(authorRpc.data) && authorRpc.data.length > 0) {
        const displayName = authorRpc.data[0].display_name;
        if (displayName && String(displayName).trim()) {
          authorName = String(displayName).trim();
        }
      } else if (recipe.owner_id) {
        const names = await fetchSafeAuthorNames(client, [recipe.owner_id]);
        if (names[recipe.owner_id]) authorName = names[recipe.owner_id];
      }
    } catch (_ignored) {
    }

    return {
      data: Object.assign({}, recipe, { author_display_name: authorName }),
      error: null
    };
  }

  async function removePublicRecipe(recipe, reason) {
    if (!recipe || !recipe.id || !recipe.updated_at) {
      return {
        data: null,
        error: { type: 'validation', message: 'Thiếu thông tin công thức hoặc dấu thời gian updated_at. Vui lòng tải lại.' }
      };
    }
    const cleanReason = String(reason || '').trim();
    try {
      const client = window.YumieSupabase.getClient();
      const response = await client.rpc('admin_remove_public_recipe', {
        p_recipe_id: recipe.id,
        p_expected_updated_at: recipe.updated_at,
        p_reason: cleanReason || null
      });
      if (response.error) {
        return { data: null, error: classifyCommunityError(response.error, 'admin_remove_public_recipe') };
      }
      return { data: response.data || { id: recipe.id, status: 'removed' }, error: null };
    } catch (error) {
      return { data: null, error: classifyCommunityError(error, 'admin_remove_public_recipe') };
    }
  }

  async function getRemovedCommunityRecipes(limit) {
    try {
      const client = window.YumieSupabase.getClient();
      const response = await client.rpc('admin_list_removed_community_recipes', {
        p_limit: Math.max(1, Math.min(100, Number(limit || 50)))
      });
      if (response.error) {
        return { data: null, error: classifyCommunityError(response.error, 'admin_list_removed_community_recipes') };
      }
      return { data: response.data || [], error: null };
    } catch (error) {
      return { data: null, error: classifyCommunityError(error, 'admin_list_removed_community_recipes') };
    }
  }

  window.YumieCommunityDao = {
    getPublicCommunityRecipes: getPublicCommunityRecipes,
    getPublicCommunityDetail: getPublicCommunityDetail,
    removePublicRecipe: removePublicRecipe,
    getRemovedCommunityRecipes: getRemovedCommunityRecipes
  };
})();

/* Read public.profiles and recipes only. No auth.users or private membership queries. */
(function () {
  'use strict';

  function escapeLike(value) {
    return String(value || '').trim().replace(/[%_\\]/g, '\\$&');
  }

  async function getUsers(options) {
    const params = options || {};
    const page = Math.max(1, Number(params.page) || 1);
    const pageSize = [8, 16, 24].indexOf(Number(params.pageSize)) !== -1 ? Number(params.pageSize) : 8;
    try {
      const client = window.YumieSupabase.getClient();
      let query = client.from('profiles').select('id, display_name, avatar_url, created_at', { count: 'exact' });
      if (String(params.search || '').trim()) {
        query = query.ilike('display_name', '%' + escapeLike(params.search) + '%');
      }
      if (params.sort === 'newest') {
        query = query.order('created_at', { ascending: false });
      } else {
        query = query.order('display_name', { ascending: true });
      }
      const response = await query.order('id', { ascending: true }).range((page - 1) * pageSize, page * pageSize - 1);
      if (response.error) return { data: null, error: window.YumieRecipeDao.classifyError(response.error) };
      const items = response.data || [];
      // Small paged directory: count only users on the visible page, no unbounded scans.
      const counts = await Promise.all(items.map(async function (profile) {
        const responses = await Promise.all([
          client.from('recipes').select('id', { count: 'exact', head: true }).eq('owner_id', profile.id),
          client.from('recipes').select('id', { count: 'exact', head: true }).eq('owner_id', profile.id).eq('status', 'pending')
        ]);
        for (let i = 0; i < responses.length; i += 1) {
          if (responses[i].error) throw responses[i].error;
        }
        return Object.assign({}, profile, { recipeCount: Number(responses[0].count || 0), pendingCount: Number(responses[1].count || 0) });
      }));
      return { data: { items: counts, totalCount: Number(response.count || 0), page: page, pageSize: pageSize }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  async function getUserSummary() {
    try {
      const client = window.YumieSupabase.getClient();
      const responses = await Promise.all([
        client.from('profiles').select('id', { count: 'exact', head: true }),
        client.from('recipes').select('id', { count: 'exact', head: true }).not('owner_id', 'is', null),
        client.from('recipes').select('id', { count: 'exact', head: true }).not('owner_id', 'is', null).eq('status', 'pending')
      ]);
      for (let i = 0; i < responses.length; i += 1) {
        if (responses[i].error) throw responses[i].error;
      }
      return { data: { profiles: Number(responses[0].count || 0), recipes: Number(responses[1].count || 0), pending: Number(responses[2].count || 0) }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  async function getUserRecipes(userId, page) {
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(String(userId || ''))) {
      return { data: null, error: { type: 'validation', message: 'Mã hồ sơ không hợp lệ.' } };
    }
    const currentPage = Math.max(1, Number(page) || 1);
    try {
      const response = await window.YumieSupabase.getClient().from('recipes')
        .select('id, title, status, created_at', { count: 'exact' }).eq('owner_id', userId)
        .order('created_at', { ascending: false }).order('id', { ascending: false }).range((currentPage - 1) * 6, currentPage * 6 - 1);
      if (response.error) throw response.error;
      return { data: { items: response.data || [], totalCount: Number(response.count || 0), page: currentPage }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  window.YumieUserDao = { getUsers: getUsers, getUserSummary: getUserSummary, getUserRecipes: getUserRecipes };
})();

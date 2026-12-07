/* Dashboard queries. Counts use HEAD requests; no illustrative data. */
(function () {
  'use strict';

  async function getDashboard() {
    try {
      const client = window.YumieSupabase.getClient();
      const results = await Promise.all([
        window.YumieRecipeDao.getRecipeStatusCounts(),
        client.from('ingredients').select('id', { count: 'exact', head: true }),
        client.from('profiles').select('id', { count: 'exact', head: true }),
        client.from('recipes').select('id, title, image_url, total_minutes, difficulty, dish_type, source_type, status, created_at')
          .order('created_at', { ascending: false }).order('id', { ascending: false }).limit(6),
        client.from('recipes').select('id, title, created_at').eq('status', 'pending')
          .order('created_at', { ascending: false }).order('id', { ascending: false }).limit(3)
      ]);
      for (let i = 0; i < results.length; i += 1) {
        if (results[i].error) {
          return { data: null, error: i === 0 ? results[i].error : window.YumieRecipeDao.classifyError(results[i].error) };
        }
      }
      return { data: {
        counts: results[0].data,
        ingredientCount: Number(results[1].count || 0),
        profileCount: Number(results[2].count || 0),
        latest: results[3].data || [],
        pending: results[4].data || []
      }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  async function getNavigationCounts() {
    try {
      const client = window.YumieSupabase.getClient();
      const responses = await Promise.all([
        client.from('recipes').select('id', { count: 'exact', head: true }),
        client.from('recipes').select('id', { count: 'exact', head: true }).eq('status', 'pending'),
        client.from('ingredients').select('id', { count: 'exact', head: true })
      ]);
      for (let i = 0; i < responses.length; i += 1) {
        if (responses[i].error) throw responses[i].error;
      }
      return { data: { recipes: Number(responses[0].count || 0), approvals: Number(responses[1].count || 0), ingredients: Number(responses[2].count || 0) }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  window.YumieDashboardDao = { getDashboard: getDashboard, getNavigationCounts: getNavigationCounts };
})();

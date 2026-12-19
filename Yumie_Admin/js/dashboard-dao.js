/* Dashboard queries (Phase 9.2: Wiki inventory + Public community preview; never reads Private user recipes). */
(function () {
  'use strict';

  function isMissingCommunityColumn(error) {
    if (!error) return false;
    const code = String(error.code || '').toUpperCase();
    const msg = String(error.message || '').toLowerCase();
    return code === '42703' || (msg.indexOf('column') !== -1 && (msg.indexOf('visibility') !== -1 || msg.indexOf('published_at') !== -1));
  }

  async function getDashboard() {
    try {
      const client = window.YumieSupabase.getClient();
      const results = await Promise.all([
        window.YumieRecipeDao.getRecipeStatusCounts('wiki'),
        client.from('ingredients').select('id', { count: 'exact', head: true }),
        client.from('profiles').select('id', { count: 'exact', head: true }),
        client.from('recipes').select('id, title, image_url, total_minutes, difficulty, dish_type, source_type, status, created_at')
          .eq('source_type', 'wiki')
          .order('created_at', { ascending: false }).order('id', { ascending: false }).limit(6),
        client.from('recipes').select('id', { count: 'exact', head: true })
          .eq('source_type', 'user').eq('status', 'published').eq('visibility', 'public'),
        client.from('recipes').select('id, title, published_at, created_at')
          .eq('source_type', 'user').eq('status', 'published').eq('visibility', 'public')
          .order('published_at', { ascending: false, nullsFirst: false }).order('id', { ascending: false }).limit(3)
      ]);

      for (let i = 0; i < 4; i += 1) {
        if (results[i].error) {
          return { data: null, error: i === 0 ? results[i].error : window.YumieRecipeDao.classifyError(results[i].error) };
        }
      }

      let communityCount = 0;
      let communityLatest = [];
      let communitySchemaReady = true;
      if (results[4].error) {
        if (isMissingCommunityColumn(results[4].error)) {
          communitySchemaReady = false;
        } else {
          return { data: null, error: window.YumieRecipeDao.classifyError(results[4].error) };
        }
      } else {
        communityCount = Number(results[4].count || 0);
      }

      if (results[5].error) {
        if (isMissingCommunityColumn(results[5].error)) {
          communitySchemaReady = false;
        } else {
          return { data: null, error: window.YumieRecipeDao.classifyError(results[5].error) };
        }
      } else {
        communityLatest = results[5].data || [];
      }

      return {
        data: {
          counts: results[0].data,
          ingredientCount: Number(results[1].count || 0),
          profileCount: Number(results[2].count || 0),
          latest: results[3].data || [],
          communityPublicCount: communityCount,
          communityLatest: communityLatest,
          communitySchemaReady: communitySchemaReady
        },
        error: null
      };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  async function getNavigationCounts() {
    try {
      const client = window.YumieSupabase.getClient();
      const responses = await Promise.all([
        client.from('recipes').select('id', { count: 'exact', head: true }).eq('source_type', 'wiki'),
        client.from('recipes').select('id', { count: 'exact', head: true }).eq('source_type', 'user').eq('status', 'published').eq('visibility', 'public'),
        client.from('ingredients').select('id', { count: 'exact', head: true })
      ]);
      if (responses[0].error) throw responses[0].error;
      if (responses[2].error) throw responses[2].error;

      let communityCount = 0;
      if (responses[1].error) {
        if (!isMissingCommunityColumn(responses[1].error)) throw responses[1].error;
      } else {
        communityCount = Number(responses[1].count || 0);
      }

      return {
        data: {
          recipes: Number(responses[0].count || 0),
          community: communityCount,
          ingredients: Number(responses[2].count || 0)
        },
        error: null
      };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  window.YumieDashboardDao = { getDashboard: getDashboard, getNavigationCounts: getNavigationCounts };
})();

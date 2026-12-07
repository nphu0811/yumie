/* Moderation changes status only. Ownership/source are never sent by the client. */
(function () {
  'use strict';

  async function getPendingRecipes(options) {
    const params = options || {};
    return window.YumieRecipeDao.getRecipes({
      status: 'pending', search: params.search || '', page: params.page || 1, pageSize: 10
    });
  }

  async function reviewRecipe(recipe, decision) {
    if (!recipe || !recipe.id || !recipe.updated_at || (decision !== 'published' && decision !== 'rejected')) {
      return { data: null, error: { type: 'validation', message: 'Thông tin duyệt không hợp lệ. Hãy tải lại công thức.' } };
    }
    try {
      const response = await window.YumieSupabase.getClient().rpc('admin_review_recipe', {
        p_recipe_id: recipe.id, p_decision: decision, p_expected_updated_at: recipe.updated_at
      });
      if (response.error) {
        const errCode = String(response.error.code || '').toUpperCase();
        const errStatus = Number(response.error.status || 0);
        if (errCode === 'PGRST202') {
          return { data: null, error: { type: 'missing_rpc', message: 'Chưa có RPC duyệt. Hãy kiểm tra và chạy sql/002_admin_review_recipe.sql trước khi duyệt/từ chối.' } };
        }
        if (errCode === 'PT409' || errCode === '40001' || (errStatus === 409 && !errCode)) {
          return { data: null, error: { type: 'conflict', message: 'Công thức đã thay đổi hoặc được xử lý ở phiên khác. Hãy tải lại trước khi duyệt.' } };
        }
        return { data: null, error: window.YumieRecipeDao.classifyError(response.error) };
      }
      return { data: { recipeId: response.data }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  window.YumieApprovalDao = { getPendingRecipes: getPendingRecipes, reviewRecipe: reviewRecipe };
})();

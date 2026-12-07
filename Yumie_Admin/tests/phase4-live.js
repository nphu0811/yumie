/* Load as a DevTools Snippet on pages/recipe-form.html after signing in yourself.
   No passwords/tokens are requested, printed, or exported. No schema changes.
   Run: await YumiePhase4Acceptance.runAdmin()
   Recovery: await YumiePhase4Acceptance.cleanup()
   Regular account (on login.html): await YumiePhase4Acceptance.checkNonAdmin()
*/
(function () {
  'use strict';
  const client = window.YumieSupabase.getClient();
  const ledgerKey = 'yumie.phase4.test-markers';
  const idsKey = 'yumie.phase4.test-recipe-ids';
  const results = [];
  const suffixes = ['', ' edited', ' bad-insert', ' forbidden'];

  function record(name, passed, detail) {
    results.push({ check: name, passed: passed, detail: detail || '' });
    console.table(results.slice(-1));
  }

  function expect(condition, message) {
    if (!condition) throw new Error(message);
  }

  function unwrap(result) {
    if (result.error) throw new Error(result.error.message);
    return result.data;
  }

  function markers() {
    const list = JSON.parse(localStorage.getItem(ledgerKey) || '[]');
    expect(Array.isArray(list) && list.every(m => /^\[YUMIE_P4_TEST_[0-9a-f-]{36}\]$/.test(m)), 'Test ledger không hợp lệ.');
    return list;
  }

  function newMarker() {
    const marker = '[YUMIE_P4_TEST_' + crypto.randomUUID() + ']';
    localStorage.setItem(ledgerKey, JSON.stringify(markers().concat(marker)));
    console.log('Test marker (không phải bí mật):', marker);
    return marker;
  }

  function rememberRecipe(marker, id) {
    const ledger = JSON.parse(localStorage.getItem(idsKey) || '{}');
    ledger[marker] = (ledger[marker] || []).concat(id);
    localStorage.setItem(idsKey, JSON.stringify(ledger));
  }

  async function identity() {
    const user = unwrap(await client.auth.getUser());
    expect(user && user.user, 'Hãy tự đăng nhập trước trong ứng dụng.');
    const status = unwrap(await client.rpc('my_admin_status'));
    const admin = status === true || status && (status.my_admin_status === true || status.is_admin === true);
    return { id: user.user.id, admin: Boolean(admin) };
  }

  function payload(marker, ingredientId) {
    return {
      id: null, title: marker, description: 'Dữ liệu nghiệm thu Giai đoạn 4, sẽ tự dọn.',
      image_url: null, prep_minutes: 5, cook_minutes: 10, servings: 2, difficulty: 'de',
      meal_types: ['trua'], dish_type: 'mon_chay', is_soup: false, cost_level: 'thap',
      tips: null, time_is_estimate: false, source_type: 'user', status: 'draft',
      source_url: null, source_author: null, source_license: null, source_changes: null,
      image_source_url: null, image_author: null, image_license: null,
      ingredients: ingredientId ? [{ ingredient_id: ingredientId, quantity_text: '100 g', note: 'TEST', is_optional: false }] : [],
      steps: ingredientId ? [{ title: 'TEST', instruction: 'Thực hiện bước kiểm thử đầu tiên.' }, { title: 'TEST 2', instruction: 'Thực hiện bước kiểm thử tiếp theo.' }] : []
    };
  }

  function rpcParams(body) {
    const params = {};
    Object.keys(body).forEach(function (key) {
      params[key === 'id' ? 'p_recipe_id' : 'p_' + key] = body[key];
    });
    expect(Object.keys(params).length === 25, 'RPC phải có đúng 25 tham số.');
    return params;
  }

  async function snapshot(id) {
    return unwrap(await window.YumieRecipeDao.getRecipeById(id));
  }

  async function expectRejected(body, code, name) {
    const response = await client.rpc('admin_save_recipe', rpcParams(body));
    expect(response.error && response.error.code === code, name + ': cần SQLSTATE ' + code + ', nhận ' + (response.error && response.error.code || 'SUCCESS'));
  }

  async function assertNoRecipe(title) {
    const rows = unwrap(await client.from('recipes').select('id').eq('title', title));
    expect(rows.length === 0, 'Còn recipe sau rollback: ' + title);
  }

  async function cleanup() {
    expect((await identity()).admin, 'Dọn dữ liệu bằng tài khoản Admin.');
    const pending = [];
    const failures = [];
    const idLedger = JSON.parse(localStorage.getItem(idsKey) || '{}');
    for (const marker of markers()) {
      try {
        const knownIds = new Set(idLedger[marker] || []);
        for (const suffix of suffixes) {
          const title = marker + suffix;
          const rows = unwrap(await client.from('recipes').select('id').eq('title', title));
          for (const row of rows) {
            knownIds.add(row.id);
            rememberRecipe(marker, row.id);
            // Exact marker AND ID: never delete ordinary application content.
            const deleted = await client.from('recipes').delete().eq('id', row.id).eq('title', title).select('id');
            if (deleted.error && deleted.error.code === '23503') {
              for (const table of ['recipe_ingredients', 'recipe_steps']) {
                unwrap(await client.from(table).delete().eq('recipe_id', row.id).select('id'));
              }
              unwrap(await client.from('recipes').delete().eq('id', row.id).eq('title', title).select('id'));
            } else {
              unwrap(deleted);
            }
            for (const table of ['recipe_ingredients', 'recipe_steps']) {
              let children = unwrap(await client.from(table).select('id').eq('recipe_id', row.id));
              if (children.length) {
                // Recovery only if live schema did not cascade. Scope to this test recipe.
                unwrap(await client.from(table).delete().eq('recipe_id', row.id).select('id'));
                children = unwrap(await client.from(table).select('id').eq('recipe_id', row.id));
              }
              expect(children.length === 0, 'Chưa dọn hết ' + table);
            }
          }
          await assertNoRecipe(title);
        }
        for (const id of knownIds) {
          expect(/^[0-9a-f-]{36}$/i.test(id), 'UUID trong test ledger không hợp lệ.');
          expect(unwrap(await client.from('recipes').select('id').eq('id', id)).length === 0, 'Công thức TEST đã đổi tên ngoài bộ kiểm thử; cần dọn bằng UUID đã ghi.');
          for (const table of ['recipe_ingredients', 'recipe_steps']) {
            unwrap(await client.from(table).delete().eq('recipe_id', id).select('id'));
            expect(unwrap(await client.from(table).select('id').eq('recipe_id', id)).length === 0, 'Còn dữ liệu TEST: ' + table);
          }
        }
        for (const name of [marker, marker + ' edited']) {
          unwrap(await client.from('ingredients').delete().eq('name', name).select('id'));
          expect(unwrap(await client.from('ingredients').select('id').eq('name', name)).length === 0, 'Còn nguyên liệu TEST.');
        }
      } catch (error) {
        pending.push(marker);
        failures.push(marker + ': ' + error.message);
      }
    }
    localStorage.setItem(ledgerKey, JSON.stringify(pending));
    const remainingIds = JSON.parse(localStorage.getItem(idsKey) || '{}');
    Object.keys(remainingIds).forEach(marker => { if (!pending.includes(marker)) delete remainingIds[marker]; });
    localStorage.setItem(idsKey, JSON.stringify(remainingIds));
    record('Cleanup: exact test markers and children', pending.length === 0, failures.join('; '));
    expect(pending.length === 0, 'Cleanup chưa xong. Giữ cùng origin/trình duyệt, đăng nhập Admin và chạy cleanup() lại.');
  }

  async function runAdmin() {
    expect(window.YumieRecipeDao && window.YumieIngredientDao, 'Mở pages/recipe-form.html để tải cả hai DAO.');
    expect((await identity()).admin, 'Phiên hiện tại không phải Admin; chưa tạo dữ liệu.');
    await cleanup(); // Clear any interrupted previous run before creating fixtures.
    results.length = 0;
    const marker = newMarker();
    try {
      const ingredient = unwrap(await window.YumieIngredientDao.createIngredient({ name: marker, ingredient_group: 'rau' }));
      let list = unwrap(await window.YumieIngredientDao.getIngredients({ search: marker }));
      expect(list.some(row => row.id === ingredient.id), 'Không đọc được nguyên liệu vừa tạo.');
      unwrap(await window.YumieIngredientDao.updateIngredient(ingredient.id, { name: marker + ' edited', ingredient_group: 'khac' }));
      list = unwrap(await window.YumieIngredientDao.getIngredients({ search: marker }));
      expect(list.some(row => row.id === ingredient.id && row.name === marker + ' edited' && row.ingredient_group === 'khac'), 'Sửa nguyên liệu chưa được lưu.');
      record('Ingredient create/read/update', true);

      let body = payload(marker, ingredient.id);
      const id = unwrap(await window.YumieRecipeDao.saveRecipeTransaction(body)).recipeId;
      rememberRecipe(marker, id);
      body.id = id;
      let detail = await snapshot(id);
      expect(detail.status === 'draft' && detail.total_minutes === 15, 'Nháp/thời gian tự tính không đúng.');
      expect(detail.owner_id === (await identity()).id && detail.source_type === 'user', 'Owner/source lúc tạo không đúng.');
      expect(detail.recipe_ingredients.length === 1 && detail.recipe_ingredients[0].position === 1 && detail.recipe_steps.length === 2, 'Thiếu dữ liệu con.');
      record('Draft: recipe, ingredient links and steps saved together', true);

      const used = await window.YumieIngredientDao.deleteIngredient(ingredient.id);
      expect(used.error && used.error.type === 'in_use', 'Phải chặn xóa nguyên liệu đang dùng.');
      record('Ingredient in-use deletion denied', true);

      const owner = detail.owner_id;
      body = { ...body, title: marker + ' edited', status: 'published', steps: [body.steps[1], body.steps[0]] };
      unwrap(await window.YumieRecipeDao.saveRecipeTransaction(body));
      detail = await snapshot(id);
      expect(detail.status === 'published' && detail.title === body.title, 'Xuất bản chưa được lưu.');
      expect(detail.owner_id === owner && detail.source_type === 'user', 'Owner/source bị thay đổi.');
      expect(detail.recipe_ingredients.length === 1 && detail.recipe_steps.length === 2 && detail.recipe_steps[0].instruction === body.steps[0].instruction && detail.recipe_steps[1].step_number === 2, 'Thứ tự hoặc thay thế dữ liệu con sai.');
      record('Publish/edit: children order, no duplicates, same owner/source', true);

      await expectRejected({ ...body, source_type: 'wiki' }, '22023', 'Nguồn bất biến');
      expect(JSON.stringify(await snapshot(id)) === JSON.stringify(detail), 'Đổi nguồn thất bại nhưng dữ liệu bị thay đổi.');
      record('RPC rejects changed source, preserves entire recipe', true);

      const missingIngredient = crypto.randomUUID();
      expect(unwrap(await client.from('ingredients').select('id').eq('id', missingIngredient)).length === 0, 'UUID kiểm thử FK đã tồn tại.');
      const failureCases = [
        { code: '23503', name: 'late ingredient FK', change: { ingredients: [...body.ingredients, { ingredient_id: missingIngredient, quantity_text: '1 g' }] } },
        { code: '23514', name: 'late step CHECK', change: { steps: [body.steps[0], { title: 'TEST', instruction: 'short' }] } }
      ];
      for (const failure of failureCases) {
        const before = JSON.stringify(await snapshot(id));
        await expectRejected({ ...body, description: 'MUST ROLLBACK', ...failure.change }, failure.code, failure.name);
        expect(JSON.stringify(await snapshot(id)) === before, 'Rollback update không đầy đủ: ' + failure.name);
        await expectRejected({ ...body, id: null, title: marker + ' bad-insert', ...failure.change }, failure.code, failure.name);
        await assertNoRecipe(marker + ' bad-insert');
        record('Rollback create/update: ' + failure.name, true);
      }

      unwrap(await window.YumieRecipeDao.deleteRecipe(id));
      await assertNoRecipe(body.title);
      for (const table of ['recipe_ingredients', 'recipe_steps']) {
        expect(unwrap(await client.from(table).select('id').eq('recipe_id', id)).length === 0, 'Xóa recipe còn dữ liệu con: ' + table);
      }
      record('Delete recipe and verify live cascade', true);
      unwrap(await window.YumieIngredientDao.deleteIngredient(ingredient.id));
      list = unwrap(await window.YumieIngredientDao.getIngredients({ search: marker }));
      expect(list.length === 0, 'Nguyên liệu TEST chưa xóa.');
      record('Ingredient delete after detaching recipe', true);
    } catch (error) {
      record('Admin suite stopped', false, error.message);
      throw error;
    } finally {
      await cleanup();
      console.table(results);
    }
    return results;
  }

  async function checkNonAdmin() {
    expect(!(await identity()).admin, 'Đây là Admin. Hãy tự đăng nhập tài khoản thường trên login.html.');
    const marker = newMarker();
    const response = await client.rpc('admin_save_recipe', rpcParams(payload(marker + ' forbidden')));
    if (!response.error && response.data) rememberRecipe(marker, response.data);
    const denied = Boolean(response.error && response.error.code === '42501');
    record('Real authenticated non-admin RPC denied', denied, response.error && response.error.code || 'UNEXPECTED SUCCESS');
    // Keep marker for Admin cleanup even if denial succeeds. Never call success a denial.
    expect(denied, 'RPC không trả 42501. Đăng nhập lại Admin trên cùng origin, chạy cleanup() và ghi nhận lỗi phân quyền.');
    return results.slice(-1);
  }

  window.YumiePhase4Acceptance = { runAdmin: runAdmin, checkNonAdmin: checkNonAdmin, cleanup: cleanup, results: results };
  console.log('Đã nạp bộ kiểm thử. Chưa ghi dữ liệu. Xem tests/phase4-live.js để chọn lệnh chạy.');
})();

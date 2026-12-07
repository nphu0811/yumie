// Real Supabase request with the project's public key. No session or writes.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const window = {};
vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../js/supabase-client.js'), 'utf8'), { window });
const source = fs.readFileSync(path.join(__dirname, '../js/supabase-client.js'), 'utf8');
const key = source.match(/DEFAULT_SUPABASE_PUBLISHABLE_KEY = '([^']+)'/)[1];
(async () => {
  const response = await fetch(window.YumieSupabase.SUPABASE_URL + '/rest/v1/rpc/admin_save_recipe', {
    method: 'POST', headers: { apikey: key, 'Content-Type': 'application/json' },
    body: JSON.stringify({ p_recipe_id: null, p_title: '[YUMIE_P4_TEST] Anonymous denied',
      p_description: null, p_image_url: null, p_prep_minutes: 5, p_cook_minutes: 10,
      p_servings: 2, p_difficulty: 'de', p_meal_types: ['trua'], p_dish_type: 'mon_man',
      p_is_soup: false, p_cost_level: null, p_tips: null, p_time_is_estimate: false,
      p_source_type: 'user', p_status: 'draft', p_source_url: null, p_source_author: null,
      p_source_license: null, p_source_changes: null, p_image_source_url: null,
      p_image_author: null, p_image_license: null, p_ingredients: [], p_steps: [] })
  });
  const body = await response.json();
  console.log(JSON.stringify({ check: 'real Supabase anonymous RPC denial', status: response.status, code: body.code, message: body.message }, null, 2));
  assert.ok([401, 403].includes(response.status));
  assert.equal(body.code, '42501');
})().catch(error => { console.error(error.message); process.exitCode = 1; });

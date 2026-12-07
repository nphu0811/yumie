// Read-only live baseline. Never logs request headers or credentials.
import fs from 'node:fs';
import path from 'node:path';
const root = path.resolve(import.meta.dirname, '../..');
const out = path.join(root, 'Yumie/docs/live-acceptance/20261204_81');
const config = fs.readFileSync(path.join(root, 'Yumie/app/src/main/java/com/example/yumie/network/SupabaseConfig.java'), 'utf8');
const base = config.match(/SUPABASE_URL\s*=\s*"([^"]+)"/)[1];
const key = config.match(/SUPABASE_PUBLISHABLE_KEY\s*=\s*"([^"]+)"/)[1];
const headers = {apikey:key, Authorization:`Bearer ${key}`, Prefer:'count=exact'};
const log = [];
async function get(route, options={}) {
  const start = performance.now();
  const res = await fetch(base+route, {headers, signal:AbortSignal.timeout(30000), ...options});
  const data = await res.json();
  log.push({route,status:res.status,sqlstate:data?.code??null,count:res.headers.get('content-range'),ms:Math.round(performance.now()-start)});
  return {data,status:res.status};
}
const recipes = await get('/rest/v1/recipes?select=*,recipe_ingredients(*,ingredients(*)),recipe_steps(*)&order=id');
if (!Array.isArray(recipes.data)) throw Error('Live recipes unavailable');
fs.writeFileSync(path.join(out,'data/public-recipes-before.json'),JSON.stringify(recipes.data,null,2));
for (const name of ['ingredients','favorites','profiles','recipe_ingredients','recipe_steps']) await get(`/rest/v1/${name}?select=*&limit=0`);
await get('/auth/v1/settings');
await get('/rest/v1/rpc/user_save_recipe',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({p_title:'[YUMIE_TEST_20261204_81] unauthorized probe'})});
await get('/storage/v1/object/list/recipe-images',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({prefix:'',limit:1000,offset:0})});
const rows=recipes.data;
const summary={timestamp:new Date().toISOString(),scope:'anonymous public visibility only; NOT authenticated acceptance',recipes:rows.length,published:rows.filter(x=>x.status==='published').length,wiki:rows.filter(x=>x.source_type==='wiki').length,nullTime:rows.filter(x=>x.total_minutes==null).length,estimatedTime:rows.filter(x=>x.time_is_estimate).length,withImage:rows.filter(x=>x.image_url).length,links:rows.reduce((n,x)=>n+x.recipe_ingredients.length,0),steps:rows.reduce((n,x)=>n+x.recipe_steps.length,0),requests:log};
fs.writeFileSync(path.join(out,'data/live-read-baseline.json'),JSON.stringify(summary,null,2));
console.log(JSON.stringify(summary,null,2));

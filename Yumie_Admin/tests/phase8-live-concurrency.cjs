// Real PostgreSQL, isolated local fixture only. No Supabase writes or secrets.
const {spawn,spawnSync}=require('node:child_process');
const assert=require('node:assert/strict');
const psql='C:/Program Files/PostgreSQL/18/bin/psql.exe';
const args=['-X','-q','-At','-h','127.0.0.1','-p','55481','-U','yumie_qa','-d','yumie_final','-v','ON_ERROR_STOP=1'];
function query(sql){const r=spawnSync(psql,[...args,'-c',sql],{encoding:'utf8'}); if(r.status!==0)throw Error(r.stderr); return r.stdout.trim();}
const uid='20000000-0000-4000-8000-000000000002';
const object='users/'+uid+'/40000000-0000-4000-8000-000000000088.jpg';
const url='https://example.supabase.co/storage/v1/object/public/recipe-images/'+object;
const recipe='99990000-0000-4000-8000-000000000088';
function writer(){const p=spawn(psql,args,{stdio:['pipe','pipe','pipe']});p.stdout.setEncoding('utf8');p.stderr.setEncoding('utf8');let output='';let errors='';p.stdout.on('data',s=>output+=s);p.stderr.on('data',s=>errors+=s);return{p,send:s=>p.stdin.write(s+'\n'),wait:async marker=>{const end=Date.now()+10000;while(!output.includes(marker)){if(Date.now()>end)throw Error('Writer marker timeout: '+errors);await new Promise(r=>setTimeout(r,50));}}};}
async function race(direct){
 query(`insert into storage.objects(bucket_id,name) values('recipe-images','${object}');`);
 const w=writer();
 w.send(`begin; select set_config('request.jwt.claim.sub','${uid}',false);set role authenticated;`);
 w.send(direct?`insert into public.recipes(id,owner_id,title,source_type,status,image_url) values('${recipe}','${uid}','Direct locked image','user','draft','${url}');`:
 `select public.user_save_recipe(p_recipe_id=>'${recipe}',p_title=>'RPC locked image',p_image_url=>'${url}');`);
 w.send("select 'SAVE_LOCKED';");await w.wait('SAVE_LOCKED');
 const d=spawn(psql,[...args,'-v','VERBOSITY=verbose','-c',`set application_name='yumie81_deleter';delete from storage.objects where bucket_id='recipe-images' and name='${object}';`]);
 let err='';d.stderr.on('data',s=>err+=s);let done=new Promise(resolve=>d.on('close',resolve));
 let blocked=false;for(let i=0;i<100;i++){if(query("select count(*) from pg_stat_activity where application_name='yumie81_deleter' and wait_event_type='Lock';")==='1'){blocked=true;break;}await new Promise(r=>setTimeout(r,50));}
 w.send('commit;');w.p.stdin.end();
 const code=await done;
 assert.equal(blocked,true,'Delete must wait for image row lock');assert.notEqual(code,0);assert.match(err,/23503/);
 assert.equal(query(`select count(*) from storage.objects where name='${object}';`),'1');
 assert.equal(query(`select count(*) from public.recipes where id='${recipe}';`),'1');
 console.log(JSON.stringify({test:direct?'DIRECT_SAVE_THEN_DELETE':'RPC_SAVE_THEN_DELETE',status:'PASS',deleteWaited:true,sqlstate:'23503',recipeAfter:1,objectAfter:1}));
  query(`delete from public.recipes where id='${recipe}';delete from storage.objects where name='${object}';`);
}
async function conflictPt409(){
 const adminUid='10000000-0000-4000-8000-000000000001';
 const rId='99990000-0000-4000-8000-000000000089';
 const ingId='aaaaaaaa-0000-4000-8000-000000000001';
 query(`delete from public.recipes where id='${rId}';`);
 const created=JSON.parse(query(`select set_config('request.jwt.claim.sub','${uid}',false);set role authenticated;select public.user_save_recipe('${rId}',null,'Concurrent PT409',null,null,5,5,1,'de',array['sang']::text[],'mon_man',false,'thap',null,false,'pending','[{"ingredient_id":"${ingId}","quantity_text":"1 qua"}]'::jsonb,'[{"instruction":"Buoc concurrent test hon 10 ky tu."}]'::jsonb)::text;`).split(/\r?\n/).pop());
 const a1=writer();
 a1.send(`begin; select set_config('request.jwt.claim.sub','${adminUid}',false); set role authenticated; select public.admin_review_recipe('${rId}','published','${created.updated_at}'::timestamptz); select 'ADMIN1_LOCKED';`);
 await a1.wait('ADMIN1_LOCKED');
 let a2Err=''; const d2=spawn(psql,[...args,'-v','VERBOSITY=verbose','-c',`select set_config('request.jwt.claim.sub','${adminUid}',false); set role authenticated; select public.admin_review_recipe('${rId}','rejected','${created.updated_at}'::timestamptz);`]);
 d2.stderr.on('data',s=>a2Err+=s); const done2=new Promise(r=>d2.on('close',r));
 await new Promise(r=>setTimeout(r,200));
 a1.send('commit;'); a1.p.stdin.end();
 const c2=await done2;
 assert.notEqual(c2,0); assert.match(a2Err,/PT409/);
 assert.equal(query(`select status from public.recipes where id='${rId}';`),'published');
 console.log(JSON.stringify({test:'ADMIN_CONCURRENT_REVIEW_PT409',status:'PASS',sqlstate:'PT409',statusAfter:'published'}));
 query(`delete from public.recipes where id='${rId}';`);
}
(async()=>{await race(false);await race(true);await conflictPt409();console.log('PHASE81_CONCURRENCY_PASS');})().catch(e=>{console.error(e.message);process.exitCode=1;});

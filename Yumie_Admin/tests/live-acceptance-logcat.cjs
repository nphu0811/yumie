// Keep raw logcat in memory only; persisted evidence excludes credential values.
const {spawnSync}=require('node:child_process');
const fs=require('node:fs');
const path=require('node:path');
const out=path.resolve(__dirname,'../../Yumie/docs/live-acceptance/20261204_81/logs');
const r=spawnSync('C:/Users/admin/AppData/Local/Android/Sdk/platform-tools/adb.exe',['logcat','-d','-v','threadtime'],{encoding:'utf8',maxBuffer:32*1024*1024});
if(r.status!==0)throw Error('Cannot read emulator logcat');
const raw=r.stdout;
const lines=raw.split(/\r?\n/);
const appLines=lines.filter(x=>/yumie|AndroidRuntime|FATAL EXCEPTION|Process: com\.example\.yumie/i.test(x));
const jwt=/eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g;
const secrets=appLines.filter(x=>x.match(jwt)||/(?:access_token|refresh_token|password)\s*[=:]\s*[^\s\[<]/i.test(x));
const crash=lines.filter(x=>/FATAL EXCEPTION|Process: com\.example\.yumie, PID:/.test(x));
const sanitized=appLines.map(x=>x.replace(jwt,'[JWT REDACTED]').replace(/[\w.+-]+@[\w.-]+\.[A-Za-z]+/g,'[EMAIL REDACTED]').replace(/((?:access_token|refresh_token|password)\s*[=:]\s*)\S+/gi,'$1[REDACTED]'));
fs.writeFileSync(path.join(out,'logcat-sanitized.log'),sanitized.join('\n'));
const result={capturedAt:new Date().toISOString(),crashHits:crash.length,possibleCredentialLines:secrets.length,appLines:appLines.length,scope:'Logcat for current device run only; raw data never persisted'};
fs.writeFileSync(path.join(out,'logcat-audit.json'),JSON.stringify(result,null,2));console.log(JSON.stringify(result));

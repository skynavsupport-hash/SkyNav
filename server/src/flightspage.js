// My flights: a pilot's archived flights on a computer. Signing in: the page shows a QR code and a 6-digit code, the
// SkyNav app confirms it (Settings → Flight archive → Sign in on the computer), and this browser stays signed in for 180 days.
// No passwords. See archive.js.

export function flightsPage(env) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>My flights · SkyNav</title>
<script src="/lib/qrcode-generator-1.4.4/qrcode.js"></script>
<style>
:root{--ink:#142235;--mute:#5a6b7f;--line:#e3e8ee;--blue:#1f4fd1;--bg:#f5f7fa}
*{box-sizing:border-box}
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;color:var(--ink);background:var(--bg)}
header{background:#fff;border-bottom:1px solid var(--line);padding:12px 20px;display:flex;align-items:center;gap:14px;flex-wrap:wrap}
header h1{font-size:20px;margin:0}header a{color:var(--blue);text-decoration:none;font-size:14px}
header .sp{flex:1}
main{max-width:1100px;margin:0 auto;padding:20px}
.card{background:#fff;border:1px solid var(--line);border-radius:12px;padding:20px}
.ipcard{display:flex;align-items:center;gap:16px;margin-bottom:18px;padding:16px 20px;border-radius:14px;text-decoration:none;color:#fff;
 background:linear-gradient(120deg,#1f4fd1,#3a7bf0);box-shadow:0 4px 14px rgba(31,79,209,.28);transition:transform .15s,box-shadow .15s}
.ipcard:hover{transform:translateY(-1px);box-shadow:0 6px 18px rgba(31,79,209,.38)}
.ipicon{flex:none;width:52px;height:52px;border-radius:12px;background:rgba(255,255,255,.16);display:flex;align-items:center;justify-content:center}
.iptext{flex:1;display:flex;flex-direction:column;gap:3px;line-height:1.4}.iptext b{font-size:18px}.iptext span{font-size:14px;opacity:.92}
.ipgo{flex:none;background:#fff;color:#1f4fd1;font-weight:700;font-size:15px;padding:10px 16px;border-radius:10px;white-space:nowrap}
@media (max-width:600px){.ipcard{flex-wrap:wrap;gap:12px;padding:14px 16px}.ipgo{width:100%;text-align:center}}
#link{max-width:560px;margin:30px auto;text-align:center}
#link h2{margin:0 0 6px;font-size:20px}#link p{color:var(--mute);margin:8px 0;line-height:1.5}
#qr{width:240px;height:240px;margin:16px auto 8px}#qr svg{width:100%;height:100%}
#code{font:700 38px ui-monospace,Consolas,monospace;letter-spacing:8px;margin:6px 0}
#left{color:var(--mute);font-size:13px}
.steps{text-align:left;display:inline-block;color:var(--ink);margin:10px 0 0;padding-left:20px;line-height:1.7}
button,.btn{font:inherit;border:1px solid #cfd6de;background:#fff;border-radius:8px;padding:6px 12px;cursor:pointer;color:var(--ink);text-decoration:none;display:inline-block}
button.pri{background:var(--blue);border-color:var(--blue);color:#fff;font-weight:600}
.stats{display:flex;gap:10px;flex-wrap:wrap;margin:0 0 16px}
.stat{background:#fff;border:1px solid var(--line);border-radius:10px;padding:10px 16px;min-width:140px}
.stat b{display:block;font-size:22px;font-variant-numeric:tabular-nums}.stat span{color:var(--mute);font-size:13px}
.bar{display:flex;align-items:center;gap:10px;margin:0 0 10px;flex-wrap:wrap}.bar .sp{flex:1}
select{font:inherit;padding:5px 8px;border:1px solid #cfd6de;border-radius:8px;background:#fff}
table{width:100%;border-collapse:collapse;background:#fff;border:1px solid var(--line);border-radius:12px;overflow:hidden}
th,td{padding:9px 10px;border-bottom:1px solid var(--line);text-align:left;font-size:14px;white-space:nowrap}
th{background:#f0f3f7;color:var(--mute);font-weight:600;font-size:13px;cursor:pointer;user-select:none}
td.n{text-align:right;font-variant-numeric:tabular-nums}th.n{text-align:right}
tr:hover td{background:#f7f9ff}
td.site{white-space:normal;min-width:120px}
.day{font-weight:600}.tm{color:var(--mute);font-size:12px}
.vis{border:0;background:none;padding:2px 4px;font-size:13px;color:var(--mute);border-radius:6px}
.vis.pub{color:#2e7d32}.vis:hover{background:#eef1f4}
.act{display:flex;gap:6px}.act a,.act button{padding:4px 9px;font-size:13px}
.act a.rp{background:var(--blue);border-color:var(--blue);color:#fff;font-weight:600}
.rti{display:inline-flex;vertical-align:middle;cursor:help}.rti svg{display:block}
.act a.rp{display:inline-flex;align-items:center;justify-content:center;width:34px;height:30px;padding:0;border-radius:15px}
.empty{color:var(--mute);text-align:center;padding:40px 10px;line-height:1.6}
footer{color:var(--mute);font-size:13px;margin:18px 0;line-height:1.6}
footer a{color:var(--blue);cursor:pointer}
#err{color:#b00020}
.cls{display:inline-block;font-size:11px;font-weight:700;color:#fff;background:#5a6b7f;border-radius:4px;padding:0 5px;margin-left:5px;vertical-align:1px}
.cls.A{background:#2e7d32}.cls.B{background:#1f4fd1}.cls.C{background:#ef6c00}.cls.D{background:#c62828}.cls.CCC{background:#212121}.cls.Tandem{background:#6a1b9a}.cls.HG{background:#00838f}
#ed{position:fixed;inset:0;background:#0006;display:none;align-items:center;justify-content:center;z-index:9;padding:16px}
#ed .box{background:#fff;border-radius:12px;padding:18px 20px;width:100%;max-width:420px;box-shadow:0 4px 24px #0004}
#ed h3{margin:0 0 4px;font-size:18px}#ed .sub{color:var(--mute);font-size:13px;margin:0 0 12px}
#ed label{display:block;font-size:13px;color:var(--mute);margin:10px 0 0}
#ed input,#ed select{display:block;width:100%;font:inherit;font-size:15px;color:var(--ink);padding:7px 9px;border:1px solid #cfd6de;border-radius:8px;margin-top:3px;background:#fff}
#ed .btns{display:flex;justify-content:flex-end;gap:8px;margin-top:16px}#ed .note{font-size:12px;color:var(--mute);margin-top:12px;line-height:1.5}
@media (max-width:760px){
 main{padding:12px}
 table,thead,tbody,tr,td{display:block}thead{display:none}
 table{border:0;background:none}
 tr{background:#fff;border:1px solid var(--line);border-radius:10px;margin-bottom:10px;padding:8px 12px;display:grid;grid-template-columns:1fr auto;gap:2px 10px}
 td{border:0;padding:2px 0;white-space:normal}
 td.no{display:none}td.n{text-align:left}
 td[data-l]:before{content:attr(data-l) " ";color:var(--mute);font-size:12px}
 td.acts{grid-column:1/-1;margin-top:6px}
}
</style></head><body>
<header><h1>My flights</h1><a href="/replay">Replay an IGC file</a><span class="sp"></span><span id="who"></span></header>
<main>
<a class="ipcard" href="/iphone">
 <span class="ipicon" aria-hidden="true"><svg viewBox="0 0 24 24" width="30" height="30"><rect x="6" y="1.5" width="12" height="21" rx="2.6" fill="none" stroke="#fff" stroke-width="1.8"/><rect x="10" y="3.6" width="4" height="1.1" rx=".55" fill="#fff"/><circle cx="12" cy="19.4" r="1" fill="#fff"/></svg></span>
 <span class="iptext"><b>SkyNav for iPhone is here</b><span>Test version: the same vario, map, task and live tracking as on Android. Free for SkyNav pilots and invited testers.</span></span>
 <span class="ipgo">Get the iPhone app →</span>
</a>
<div id="link" class="card" style="display:none">
 <h2>Sign in with your phone</h2>
 <p>No password: your SkyNav app signs this browser in.</p>
 <div id="qr"></div>
 <div id="code">······</div>
 <div id="left"></div>
 <ol class="steps"><li>Open <b>SkyNav</b> on your phone</li><li><b>Settings → Flight archive → Sign in on the computer</b></li><li>Scan this QR code, or type the 6 digits</li></ol>
 <p style="font-size:13px">This browser then stays signed in for 180 days. You can sign it out from the app at any time.</p>
 <p id="err"></p>
</div>
<div id="list" style="display:none">
 <div class="stats" id="stats"></div>
 <div class="bar"><select id="year" title="A season runs from 1 September to 31 August: season 2027 is Sep 2026 – Aug 2027"></select><span class="sp"></span><span id="cnt" class="tm"></span></div>
 <table><thead><tr><th class="no">No.</th><th data-k="t0">Date</th><th data-k="site">Takeoff</th><th data-k="rt">Route</th><th class="n" data-k="dur">Airtime</th><th class="n" data-k="rd" title="The scored route: open distance or triangle">Distance</th><th class="n" data-k="pts">Points</th><th class="n" data-k="maxalt">Max alt</th><th data-k="glider">Glider</th><th data-k="vis">Shown to</th><th></th></tr></thead><tbody id="rows"></tbody></table>
 <footer>Flights come from SkyNav: each flight's IGC file, sent by the app after a landing it judged a real flight, kept for 2 years.
 <b>Public</b> flights appear in the Air buddies list of pilots who took off within 1 km that day; <b>Only me</b> flights only here.
 Choose which in the app: Settings → Flight archive.<br>
 Signed in on this browser · <a href="/iphone" style="cursor:pointer">SkyNav for iPhone (test version)</a> · <a id="out">Sign out</a> · <a id="outall">Sign out everywhere</a></footer>
</div>
</main>
<div id="ed"><div class="box"><h3>Flight details</h3><p class="sub" id="eWhen"></p>
 <label>Takeoff<input id="eSite" maxlength="60" list="sites" placeholder="e.g. Tower Hill, Kamshet"></label><datalist id="sites"></datalist>
 <label>Glider<input id="eGl" maxlength="40" list="gliders" placeholder="e.g. Niviuk Artik R"></label><datalist id="gliders"></datalist>
 <label>Class<select id="eCls"><option value="">–</option><option value="A">EN A</option><option value="B">EN B</option><option value="C">EN C</option><option value="D">EN D</option><option value="CCC">CCC (competition)</option><option value="Tandem">Tandem</option><option value="HG">Hang glider</option></select></label>
 <div class="note">Shown on My flights, in other pilots' Air buddies lists and in the replay. The IGC file stays exactly as recorded, so its signature stays valid. A takeoff name you give changes only this flight.</div>
 <div class="btns"><button id="eCancel">Cancel</button><button class="pri" id="eSave">Save</button></div></div></div>
<script>
const $=id=>document.getElementById(id);
const esc=s=>String(s==null?'':s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const post=(u,b)=>fetch(u,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(b||{}),credentials:'same-origin'}).then(r=>r.json().then(j=>({ok:r.ok,status:r.status,j:j})));
const hm=s=>{ s=Math.round(s/60); return Math.floor(s/60)+':'+String(s%60).padStart(2,'0'); };
const loc=(t,tz)=>new Date((t+(tz||0)*60)*1000);   // a flight's local time, read with getUTC…
const MON=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
const CLS={A:'EN A',B:'EN B',C:'EN C',D:'EN D',CCC:'CCC',Tandem:'Tandem',HG:'Hang glider'};
const clsTag=c=>c?'<span class="cls '+esc(c)+'">'+esc(c==='HG'?'HG':c)+'</span>':'';
let FL=[], sortK='t0', sortD=-1;

// ---- signing in
let poll=null, until=0, lt='';
function qr(text){ if(!window.qrcode){ $('qr').innerHTML=''; return; }
  const q=qrcode(0,'M'); q.addData(text); q.make(); const n=q.getModuleCount(); let d='';
  for(let r=0;r<n;r++) for(let c=0;c<n;c++) if(q.isDark(r,c)) d+='M'+c+','+r+'h1v1h-1z';
  $('qr').innerHTML='<svg viewBox="-2 -2 '+(n+4)+' '+(n+4)+'" shape-rendering="crispEdges"><rect x="-2" y="-2" width="'+(n+4)+'" height="'+(n+4)+'" fill="#fff"/><path d="'+d+'" fill="#000"/></svg>'; }
async function newCode(){
  $('err').textContent=''; clearInterval(poll);
  const r=await post('/api/link/new').catch(()=>null);
  if(!r||!r.ok){ $('err').textContent='Could not get a code. Check your connection and reload the page.'; return; }
  lt=r.j.lt; until=Date.now()+r.j.exp*1000;
  $('code').textContent=r.j.code.slice(0,3)+' '+r.j.code.slice(3);
  qr(location.origin+'/link/'+r.j.code);
  waitFor(lt,true);
}
function waitFor(token,showLeft){
  clearInterval(poll);
  poll=setInterval(async()=>{
    const left=Math.max(0,Math.round((until-Date.now())/1000));
    if(showLeft) $('left').textContent=left?'Code works for '+left+' s more':'';
    if(!left && showLeft){ clearInterval(poll); newCode(); return; }   // a fresh code: the page can stay open
    const r=await post('/api/link/poll',{lt:token}).catch(()=>null);
    if(!r) return;
    if(r.j.ok){ clearInterval(poll); load(); }
    else if(r.j.expired && !showLeft){ clearInterval(poll); newCode(); }
  },2000);
}
function showLink(){ $('list').style.display='none'; $('link').style.display=''; $('who').textContent=''; newCode(); }

// ---- the list
async function load(){
  const r=await fetch('/api/arc/me',{credentials:'same-origin'}).then(r=>r.json().then(j=>({ok:r.ok,j:j}))).catch(()=>null);
  if(!r||!r.ok){ showLink(); return; }
  clearInterval(poll);
  $('link').style.display='none'; $('list').style.display='';
  $('who').textContent=r.j.name||'';
  FL=(r.j.flights||[]).map(f=>{ f.rt=route(f); f.rd=f.rt==='free'?(f.xc||0):f.tri; return f; });
  const years=[...new Set(FL.map(f=>season(f.day)))].sort().reverse();
  $('year').innerHTML='<option value="">All seasons</option>'+years.map(y=>'<option value="'+y+'">Season '+y+'</option>').join('');
  render();
}
function render(){
  const y=$('year').value, L=FL.filter(f=>!y||season(f.day)===y).slice();
  L.sort((a,b)=>{ const A=a[sortK],B=b[sortK]; return (typeof A==='string'?String(A).localeCompare(B):(A||0)-(B||0))*sortD; });
  const tot=L.reduce((s,f)=>s+f.dur,0), xc=L.reduce((s,f)=>s+(f.xc||0),0), best=L.reduce((m,f)=>Math.max(m,f.xc||0),0), top=L.reduce((m,f)=>Math.max(m,f.maxalt||0),0);
  $('stats').innerHTML=[[L.length,'flights'],[hm(tot)+' h','airtime'],[xc.toFixed(1)+' km','total XC distance'],[L.reduce((s,f)=>s+(f.pts||0),0).toFixed(1),'total points'],[best.toFixed(1)+' km','longest XC'],[top+' m','highest']]
    .map(s=>'<div class="stat"><b>'+s[0]+'</b><span>'+s[1]+'</span></div>').join('');
  $('cnt').textContent=L.length+' of '+FL.length+' flights';
  if(!L.length){ $('rows').innerHTML='<tr><td colspan="11" class="empty">No flights yet.<br>They appear here after you land, when live tracking is on and Settings → Flight archive is set to Public or Only me.</td></tr>'; return; }
  $('rows').innerHTML=L.map((f,i)=>{ const d=loc(f.t0,f.tz);
    return '<tr><td class="no">'+(i+1)+'</td>'+
      '<td><span class="day">'+d.getUTCDate()+' '+MON[d.getUTCMonth()]+' '+d.getUTCFullYear()+'</span> <span class="tm">'+String(d.getUTCHours()).padStart(2,'0')+':'+String(d.getUTCMinutes()).padStart(2,'0')+'</span></td>'+
      '<td class="site">'+esc(f.site||'–')+'</td>'+
      '<td class="rtc" data-l="Route">'+rtIcon(f)+'</td>'+
      '<td class="n" data-l="Airtime">'+hm(f.dur)+'</td>'+
      '<td class="n" data-l="Distance">'+(f.rd||0).toFixed(1)+' km</td>'+
      '<td class="n" data-l="Points">'+(f.pts||0).toFixed(1)+'</td>'+
      '<td class="n" data-l="Max">'+f.maxalt+' m</td>'+
      '<td data-l="Glider">'+esc(f.glider||'–')+clsTag(f.cls)+'</td>'+
      '<td><button class="vis '+f.vis+'" data-v="'+f.id+'" title="Public: in other pilots\\' Air buddies lists. Tap to change.">'+(f.vis==='pub'?'🌐 Public':'🔒 Only me')+'</button></td>'+
      '<td class="acts"><div class="act"><a class="btn rp" href="/replay?f='+f.id+'" title="Replay" aria-label="Replay">'+PLAY+'</a><a class="btn" href="/api/arc/igc/'+f.id+'?dl=1" title="Download the IGC file">IGC</a><button data-e="'+f.id+'" title="Change the takeoff name, glider or class">✎</button><button data-d="'+f.id+'" title="Delete this flight from the server">🗑</button></div></td></tr>';
  }).join('');
}
document.querySelectorAll('th[data-k]').forEach(th=>th.onclick=()=>{ const k=th.dataset.k; if(sortK===k) sortD=-sortD; else { sortK=k; sortD=k==='site'||k==='glider'||k==='vis'?1:-1; } render(); });
// the route each flight was scored on, as XContest shows it: open distance, flat triangle or FAI triangle (the one
// giving the most points: triangles count ×1.2 flat, ×1.4 FAI)
function route(f){ if(f.tt&&f.tri>0&&f.tri*(f.tt==='fai'?1.4:1.2)>=(f.xc||0)) return f.tt; return 'free'; }
const RT={free:['Open distance','#f07a1a','<polyline points="4,15 8,8 12,13 16,6 19,10" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round"/>'],
  flat:['Flat triangle','#22a05a','<polygon points="4,17 18,15 9,5" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round"/>'],
  fai:['FAI triangle','#2f6fd6','<polygon points="11.5,4.5 19,17 4,17" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round"/><circle cx="11.5" cy="4.5" r="1.8" fill="#fff"/><circle cx="19" cy="17" r="1.8" fill="#fff"/><circle cx="4" cy="17" r="1.8" fill="#fff"/>']};
function rtIcon(f){ const r=RT[f.rt]||RT.free; return '<span class="rti" title="'+r[0]+' · '+(f.rd||0).toFixed(1)+' km" aria-label="'+r[0]+'"><svg viewBox="0 0 23 22" width="26" height="25"><rect x=".5" y=".5" width="22" height="21" rx="5" fill="'+r[1]+'"/>'+r[2]+'</svg></span>'; }
const PLAY='<svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true"><path d="M8 5.5v13l10.5-6.5z" fill="currentColor"/></svg>';
// the flying season: 1 September to 31 August, named after the year it ends (season 2027: Sep 2026 – Aug 2027)
function season(d){ const y=+d.slice(0,4); return String(+d.slice(5,7)>=9?y+1:y); }
$('year').onchange=render;
$('rows').onclick=async e=>{
  const v=e.target.closest('[data-v]'), d=e.target.closest('[data-d]'), ed=e.target.closest('[data-e]');
  if(ed) openEdit(FL.find(x=>x.id===ed.dataset.e));
  if(v){ const f=FL.find(x=>x.id===v.dataset.v), to=f.vis==='pub'?'me':'pub';
    const r=await post('/api/arc/vis',{fid:f.id,vis:to}); if(r.ok){ f.vis=to; render(); } }
  if(d){ const f=FL.find(x=>x.id===d.dataset.d), dd=loc(f.t0,f.tz);
    if(!confirm('Delete your flight of '+dd.getUTCDate()+' '+MON[dd.getUTCMonth()]+' '+dd.getUTCFullYear()+' from '+(f.site||'this takeoff')+'?\\nIt is removed from the server for good (the IGC on your phone stays).')) return;
    const r=await post('/api/arc/del',{fid:f.id}); if(r.ok){ FL=FL.filter(x=>x!==f); render(); } }
};
// ---- a flight's details: takeoff name, glider, class
let EF=null;
function openEdit(f){ if(!f) return; EF=f; const d=loc(f.t0,f.tz);
  $('eWhen').textContent=d.getUTCDate()+' '+MON[d.getUTCMonth()]+' '+d.getUTCFullYear()+' · '+hm(f.dur)+' · '+(f.xc||0).toFixed(1)+' km';
  $('eSite').value=f.site||''; $('eGl').value=f.glider||''; $('eCls').value=f.cls||'';
  const uniq=a=>[...new Set(a.filter(Boolean))].sort();
  $('sites').innerHTML=uniq(FL.map(x=>x.site)).map(s=>'<option value="'+esc(s)+'">').join('');
  $('gliders').innerHTML=uniq(FL.map(x=>x.glider)).map(s=>'<option value="'+esc(s)+'">').join('');
  $('ed').style.display='flex'; $('eSite').focus(); }
function closeEdit(){ $('ed').style.display='none'; EF=null; }
$('eCancel').onclick=closeEdit;
$('ed').onclick=e=>{ if(e.target===$('ed')) closeEdit(); };
document.addEventListener('keydown',e=>{ if(e.key==='Escape' && EF) closeEdit(); if(e.key==='Enter' && EF && e.target.tagName==='INPUT') $('eSave').click(); });
$('eSave').onclick=async()=>{ if(!EF) return; const f=EF;
  const r=await post('/api/arc/edit',{fid:f.id,site:$('eSite').value,glider:$('eGl').value,cls:$('eCls').value}).catch(()=>null);
  if(!r){ alert('Could not save: no connection to the SkyNav server.'); return; }
  if(!r.ok){ alert('Could not save ('+r.status+(r.j&&r.j.error?': '+r.j.error:'')+').'+(r.status===404?'\\nIf the server was just updated, wait a minute and try again.':r.status===401?'\\nSign in again (reload this page).':'')); return; }
  f.site=r.j.site; f.glider=r.j.glider; f.cls=r.j.cls; closeEdit(); render(); };
$('out').onclick=async()=>{ await post('/api/link/logout'); showLink(); };
$('outall').onclick=async()=>{ if(confirm('Sign out on every computer and browser linked to your SkyNav app?')){ await post('/api/link/logout',{all:true}); showLink(); } };

// opened from the app ("My flights on web"): a one-time sign-in in the address after #
const m=/[#&]t=([A-Za-z0-9]{20,64})/.exec(location.hash);
// (and from a flight in the app's Tracklogs: then on to that flight's replay with its Air buddies)
const nx=/[#&]next=([^&]+)/.exec(location.hash), next=nx?decodeURIComponent(nx[1]):'';
if(m){ history.replaceState(null,'',location.pathname);
  post('/api/link/poll',{lt:m[1]}).then(r=>{ if((next.indexOf('/replay?f=')===0&&/^[A-Za-z0-9]{6,16}$/.test(next.slice(10)))||next==='/flights') location.replace(next); else load(); }).catch(()=>load()); }
else load();
</script></body></html>`;
}

/** What a phone's camera opens from the QR code on the sign-in page (the app's own scanner reads the code instead). */
export function linkPage(code) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Sign in on the computer · SkyNav</title><style>body{font-family:system-ui,sans-serif;max-width:480px;margin:40px auto;padding:0 20px;color:#142235;line-height:1.6}
.c{font:700 32px ui-monospace,monospace;letter-spacing:6px;margin:10px 0}</style></head><body>
<h2>Scan this from the SkyNav app</h2>
<p>To sign in on your computer, open <b>SkyNav → Settings → Flight archive → Sign in on the computer</b> and scan the QR code again there, or type this code:</p>
<div class="c">${code.slice(0, 3)} ${code.slice(3)}</div>
<p style="color:#5a6b7f">The code works for 2 minutes.</p></body></html>`;
}

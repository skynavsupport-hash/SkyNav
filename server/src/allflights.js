// All flights: every public flight in the archive, newest first, as on My flights but for everyone and without
// signing in. Search by pilot, takeoff or glider; filter by season (1 Sep – 31 Aug) and class; sort by any column; ▶ Replay opens the
// flight with its Air buddies. Data: /api/arc/public (archive.js).

export function allFlightsPage() {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>All flights · SkyNav</title>
<meta name="description" content="Public paragliding flights recorded with SkyNav, newest first, with replays.">
<style>
*{box-sizing:border-box}
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:var(--sn-ink);background:var(--sn-bg);-webkit-font-smoothing:antialiased}
.ah{background:linear-gradient(160deg,#0a1f4d,#061433 75%);color:#fff}
.ah .in{max-width:1240px;margin:0 auto;padding:34px 20px 30px}
.ah h1{margin:0;font-size:clamp(28px,4vw,40px);letter-spacing:-.01em}
.ah p{margin:6px 0 0;color:#b9c6e4}
.ah a{color:#ffc979}
main{max-width:1240px;margin:0 auto;padding:22px 20px 0}
.stats{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:12px;margin:0 0 16px}
.stat{background:#fff;border:1px solid var(--sn-line);border-radius:14px;padding:12px 16px}
.stat b{display:block;font-size:22px;font-variant-numeric:tabular-nums}.stat span{color:var(--sn-mut);font-size:13px}
.bar{display:flex;align-items:center;gap:10px;margin:0 0 12px;flex-wrap:wrap}
.bar input,.bar select{font:inherit;font-size:15px;padding:8px 12px;border:1px solid #cfd6e4;border-radius:10px;background:#fff;color:var(--sn-ink)}
.bar input{flex:1;min-width:200px}
.bar .cnt{color:var(--sn-mut);font-size:13px;margin-left:auto}
.tw{background:#fff;border:1px solid var(--sn-line);border-radius:14px;overflow:hidden}
table{width:100%;border-collapse:collapse}
th,td{padding:10px 12px;border-bottom:1px solid var(--sn-line);text-align:left;font-size:14px;white-space:nowrap}
th{background:#f4f6fb;color:var(--sn-mut);font-weight:650;font-size:12.5px;text-transform:uppercase;letter-spacing:.04em;cursor:pointer;user-select:none}
th.s::after{content:" ▾";color:var(--sn-or)}th.s.up::after{content:" ▴"}
td.n,th.n{text-align:right;font-variant-numeric:tabular-nums}
tbody tr:hover td{background:#fff8f1}
tbody tr:last-child td{border-bottom:0}
td.site{white-space:normal;min-width:140px}
.pil{font-weight:650}
.day{font-weight:600}.tm{color:var(--sn-mut);font-size:12px}
.cls{display:inline-block;font-size:11px;font-weight:700;color:#fff;background:#5a6b7f;border-radius:4px;padding:0 5px;margin-left:6px;vertical-align:1px}
.cls.A{background:#2e7d32}.cls.B{background:#1f4fd1}.cls.C{background:#ef6c00}.cls.D{background:#c62828}.cls.CCC{background:#212121}.cls.Tandem{background:#6a1b9a}.cls.HG{background:#00838f}
.act{display:flex;gap:6px}
.act a{display:inline-flex;align-items:center;font-size:13px;padding:5px 11px;border-radius:99px;text-decoration:none;border:1px solid #cfd6e4;color:var(--sn-ink);background:#fff}
.act a.rp{background:var(--sn-grad);border-color:transparent;color:var(--sn-n9);font-weight:700}
.rti{display:inline-flex;vertical-align:middle;cursor:help}.rti svg{display:block}
.act a.rp{display:inline-flex;align-items:center;justify-content:center;width:34px;height:30px;padding:0;border-radius:15px}
.empty{color:var(--sn-mut);text-align:center;padding:44px 10px;line-height:1.6;white-space:normal}
.more[hidden]{display:none}
.more{display:block;margin:14px auto 0;font:inherit;font-weight:650;border:1px solid #cfd6e4;background:#fff;border-radius:99px;padding:9px 20px;cursor:pointer;color:var(--sn-ink)}
.note{color:var(--sn-mut);font-size:13px;margin:16px 0 0;line-height:1.6}
.note a{color:var(--sn-link)}
@media (max-width:900px){.stats{grid-template-columns:repeat(3,minmax(0,1fr))}.stats .stat:nth-child(n+4){display:none}}
@media (max-width:760px){
 main{padding:14px 14px 0}
 .tw{background:none;border:0}
 table,thead,tbody,tr,td{display:block}thead{display:none}
 tbody tr{background:#fff;border:1px solid var(--sn-line);border-radius:14px;margin-bottom:10px;padding:12px 14px;display:flex;flex-wrap:wrap;gap:3px 14px;align-items:baseline}
 td{border:0!important;padding:0;white-space:normal}
 td.no{display:none}td.n{text-align:left}
 td.pilc{order:-2;flex:0 0 100%;font-size:17px}
 td.date{order:-1}td.site{order:-1;min-width:0;color:var(--sn-mut)}
 td[data-l]::before{content:attr(data-l) " ";color:var(--sn-mut);font-size:12px}
 td.gl{flex:0 0 100%}
 td.acts{flex:0 0 100%;margin-top:8px}
}
</style></head><body>
<div class="ah"><div class="in"><h1>All flights</h1><p>Public flights from SkyNav pilots, newest first. Yours: <a href="/flights">My flights</a>.</p></div></div>
<main>
 <div class="stats" id="stats"></div>
 <div class="bar"><input id="q" type="search" placeholder="Search pilot, takeoff or glider" aria-label="Search">
  <select id="year" aria-label="Season" title="A season runs from 1 September to 31 August: season 2027 is Sep 2026 – Aug 2027"></select><select id="cls" aria-label="Class"><option value="">All classes</option><option value="A">EN A</option><option value="B">EN B</option><option value="C">EN C</option><option value="D">EN D</option><option value="CCC">CCC</option><option value="Tandem">Tandem</option><option value="HG">Hang glider</option></select>
  <span class="cnt" id="cnt"></span></div>
 <div class="tw"><table><thead><tr><th class="no">No.</th><th data-k="t0" class="s">Date</th><th data-k="name">Pilot</th><th data-k="site">Takeoff</th><th data-k="rt">Route</th><th class="n" data-k="dur">Airtime</th><th class="n" data-k="rd" title="The scored route: open distance or triangle">Distance</th><th class="n" data-k="pts">Points</th><th data-k="glider">Glider</th><th></th></tr></thead>
 <tbody id="rows"><tr><td colspan="10" class="empty">Loading flights…</td></tr></tbody></table></div>
 <button class="more" id="more" hidden>Show more</button>
 <p class="note">A flight is here when its pilot chose <b>Public</b> in the SkyNav app (Settings → Flight archive). Flights are kept for 2 years. The ▶ button replays it with the pilots who took off from the same place that day.</p>
</main>
<script>
const $=id=>document.getElementById(id);
const esc=s=>String(s==null?'':s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const hm=s=>{ s=Math.round(s/60); return Math.floor(s/60)+':'+String(s%60).padStart(2,'0'); };
const loc=(t,tz)=>new Date((t+(tz||0)*60)*1000);
const MON=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
const CLS={A:'EN A',B:'EN B',C:'EN C',D:'EN D',CCC:'CCC',Tandem:'Tandem',HG:'HG'};
let FL=[], sortK='t0', sortD=-1, shown=100, moreOnServer=false;
async function load(before){
  const r=await fetch('/api/arc/public'+(before?'?before='+before:'')).then(r=>r.json()).catch(()=>null);
  if(!r){ $('rows').innerHTML='<tr><td colspan="10" class="empty">The flights could not be loaded just now. Try again in a moment.</td></tr>'; return; }
  FL=FL.concat((r.flights||[]).map(f=>{ f.rt=route(f); f.rd=f.rt==='free'?(f.xc||0):f.tri; return f; })); moreOnServer=!!r.more;
  const years=[...new Set(FL.map(f=>season(f.day)))].sort().reverse(), y=$('year').value;
  $('year').innerHTML='<option value="">All seasons</option>'+years.map(x=>'<option value="'+x+'"'+(x===y?' selected':'')+'>Season '+x+'</option>').join('');
  render();
}
function list(){
  const q=$('q').value.trim().toLowerCase(), y=$('year').value, c=$('cls').value;
  const L=FL.filter(f=>(!y||season(f.day)===y)&&(!c||f.cls===c)&&(!q||[f.name,f.site,f.glider].join(' ').toLowerCase().includes(q)));
  L.sort((a,b)=>{ const A=a[sortK],B=b[sortK]; return (typeof A==='string'||typeof B==='string'?String(A||'').localeCompare(String(B||'')):(A||0)-(B||0))*sortD; });
  return L;
}
function render(){
  const L=list();
  const pilots=new Set(L.map(f=>f.name)).size, tot=L.reduce((s,f)=>s+f.dur,0), best=L.reduce((m,f)=>Math.max(m,f.xc||0),0);
  $('stats').innerHTML=[[L.length,'flights'],[pilots,'pilots'],[hm(tot)+' h','airtime'],[best.toFixed(1)+' km','longest XC']]
    .map(s=>'<div class="stat"><b>'+s[0]+'</b><span>'+s[1]+'</span></div>').join('');
  $('cnt').textContent=L.length===FL.length?L.length+' flights':L.length+' of '+FL.length+' flights';
  document.querySelectorAll('th[data-k]').forEach(th=>{ th.classList.toggle('s',th.dataset.k===sortK); th.classList.toggle('up',th.dataset.k===sortK&&sortD>0); });
  if(!L.length){ $('rows').innerHTML='<tr><td colspan="10" class="empty">'+(FL.length?'No flights match.':'No public flights yet.<br>Pilots who choose Public in SkyNav → Settings → Flight archive appear here after landing.')+'</td></tr>'; $('more').hidden=true; return; }
  $('rows').innerHTML=L.slice(0,shown).map((f,i)=>{ const d=loc(f.t0,f.tz);
    return '<tr><td class="no">'+(i+1)+'</td>'+
      '<td class="date"><span class="day">'+d.getUTCDate()+' '+MON[d.getUTCMonth()]+' '+d.getUTCFullYear()+'</span> <span class="tm">'+String(d.getUTCHours()).padStart(2,'0')+':'+String(d.getUTCMinutes()).padStart(2,'0')+'</span></td>'+
      '<td class="pilc"><span class="pil">'+esc(f.name||'Pilot')+'</span></td>'+
      '<td class="site">'+esc(f.site||'–')+'</td>'+
      '<td class="rtc" data-l="Route">'+rtIcon(f)+'</td>'+
      '<td class="n" data-l="Airtime">'+hm(f.dur)+'</td>'+
      '<td class="n" data-l="Distance">'+(f.rd||0).toFixed(1)+' km</td>'+
      '<td class="n" data-l="Points">'+(f.pts||0).toFixed(1)+'</td>'+
      '<td class="gl" data-l="Glider">'+esc(f.glider||'–')+(f.cls?'<span class="cls '+esc(f.cls)+'">'+(CLS[f.cls]||esc(f.cls))+'</span>':'')+'</td>'+
      '<td class="acts"><div class="act"><a class="rp" href="/replay?f='+encodeURIComponent(f.id)+'" title="Replay" aria-label="Replay">'+PLAY+'</a><a href="/api/arc/igc/'+encodeURIComponent(f.id)+'?dl=1" title="Download the IGC file">IGC</a></div></td></tr>';
  }).join('');
  $('more').hidden=!(L.length>shown||moreOnServer);
}
document.querySelectorAll('th[data-k]').forEach(th=>th.onclick=()=>{ const k=th.dataset.k; if(sortK===k) sortD=-sortD; else { sortK=k; sortD=['name','site','glider'].includes(k)?1:-1; } render(); });
let qt; $('q').oninput=()=>{ clearTimeout(qt); qt=setTimeout(()=>{ shown=100; render(); },150); };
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
$('year').onchange=$('cls').onchange=()=>{ shown=100; render(); };
$('more').onclick=()=>{ if(list().length>shown){ shown+=100; render(); } else if(moreOnServer) load(FL[FL.length-1].t0); };
load();
</script>
</body></html>`;
}

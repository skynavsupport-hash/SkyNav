// SkyNav for iPhone, test version: not on the App Store, so testers download SkyNav.ipa from this site and install it
// with Sideloadly and their own Apple ID. Only for:
//   - pilots signed in on My flights (their SkyNav Android app signed this browser in), or
//   - anyone with an invite code (made on /iphone/admin with the ADMIN_KEY secret).
// The file itself stays in the private GitHub repository's release "iphone-latest"; the Worker fetches it with a
// read-only token (secret GH_IPA_TOKEN) and passes it on. Secrets: see server/README.md → "iPhone test version".

const ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // no 0/O, 1/I: easy to read out
const DEFAULT_REPO = "skynavsupport-hash/SkyNav";

function json(o, status = 200, headers = {}) {
  return new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", "cache-control": "no-store", ...headers } });
}
function newCode() {
  const a = crypto.getRandomValues(new Uint8Array(8));
  let s = ""; for (const b of a) s += ALPHA[b % ALPHA.length];
  return s.slice(0, 4) + "-" + s.slice(4);
}
/** As typed: any case, spaces, with or without the dash. */
export function normCode(c) {
  const s = String(c || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
  return s.length === 8 ? s.slice(0, 4) + "-" + s.slice(4) : "";
}
function sameKey(a, b) {
  a = String(a || ""); b = String(b || "");
  if (!a || !b || a.length !== b.length) return false;
  let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

export class IphoneTesters {
  /** arc: the flight archive (its SQLite and its browser sessions). */
  constructor(arc, env) {
    this.arc = arc; this.env = env || {};
    const sql = arc.sql;
    if (!sql) return;
    sql.exec("CREATE TABLE IF NOT EXISTS invites(code TEXT PRIMARY KEY, name TEXT, created REAL, uses INTEGER, maxuses INTEGER, revoked INTEGER)");
    sql.exec("CREATE TABLE IF NOT EXISTS ipadl(at REAL, who TEXT, how TEXT)");
  }
  rows(q, ...a) { return this.arc.rows(q, ...a); }
  invite(code) {
    const c = normCode(code);
    if (!c) return null;
    const r = this.rows("SELECT * FROM invites WHERE code = ?", c)[0];
    if (!r || r.revoked || (r.maxuses > 0 && r.uses >= r.maxuses)) return null;
    return r;
  }
  /** The latest release: name, the .ipa asset's id and size (null without a token or a release). */
  async release() {
    const tok = this.env.GH_IPA_TOKEN;
    if (!tok) return null;
    const repo = this.env.GH_IPA_REPO || DEFAULT_REPO;
    const r = await fetch(`https://api.github.com/repos/${repo}/releases/tags/iphone-latest`, {
      headers: { authorization: `Bearer ${tok}`, accept: "application/vnd.github+json", "user-agent": "skynav-server" } });
    if (!r.ok) return null;
    const j = await r.json();
    const a = (j.assets || []).find((x) => /\.ipa$/i.test(x.name));
    return a ? { name: j.name || "SkyNav for iPhone", published: j.published_at, id: a.id, size: a.size, repo } : null;
  }

  async handle(req, url, now) {
    const path = url.pathname;
    if (!path.startsWith("/api/ipa/")) return null;
    if (!this.arc.sql) return json({ error: "not available" }, 503);
    const ses = await this.arc.sessionOwner(req, now);
    const me = ses ? ses.owner : null;

    // who may download: a signed-in pilot, or a valid invite code
    if (path === "/api/ipa/status") {
      const inv = this.invite(url.searchParams.get("code"));
      const rel = (me || inv) ? await this.release().catch(() => null) : null;
      let name = "";
      if (me) { const a = this.rows("SELECT name FROM accts WHERE owner = ?", me)[0]; name = (a && a.name) || ""; }
      return json({ signedIn: !!me, name, code: inv ? { ok: true, name: inv.name } : (url.searchParams.get("code") ? { ok: false } : null),
        release: rel ? { name: rel.name, published: rel.published, size: rel.size } : null });
    }
    if (path === "/api/ipa/get") {
      const inv = me ? null : this.invite(url.searchParams.get("code"));
      if (!me && !inv) return json({ error: "Sign in on My flights with your SkyNav app, or use an invite code." }, 403);
      const rel = await this.release().catch(() => null);
      if (!rel) return json({ error: "The iPhone app isn't available right now. Please try again later." }, 503);
      // GitHub answers with a redirect to the file; follow it without the token
      const a = await fetch(`https://api.github.com/repos/${rel.repo}/releases/assets/${rel.id}`, { redirect: "manual",
        headers: { authorization: `Bearer ${this.env.GH_IPA_TOKEN}`, accept: "application/octet-stream", "user-agent": "skynav-server" } });
      let file = a;
      if (a.status >= 300 && a.status < 400 && a.headers.get("location")) file = await fetch(a.headers.get("location"));
      if (!file.ok || !file.body) return json({ error: "Download failed. Please try again." }, 502);
      if (inv) this.arc.sql.exec("UPDATE invites SET uses = uses + 1 WHERE code = ?", inv.code);
      this.arc.sql.exec("INSERT INTO ipadl(at, who, how) VALUES(?, ?, ?)", now, inv ? inv.code : me, inv ? "code" : "pilot");
      return new Response(file.body, { headers: { "content-type": "application/octet-stream", "cache-control": "private, no-store",
        "content-disposition": 'attachment; filename="SkyNav.ipa"', ...(rel.size ? { "content-length": String(rel.size) } : {}) } });
    }
    // the owner: invite codes (ADMIN_KEY secret, sent as x-admin-key)
    if (path === "/api/ipa/admin" && req.method === "POST") {
      if (!this.env.ADMIN_KEY || !sameKey(req.headers.get("x-admin-key"), this.env.ADMIN_KEY)) return json({ error: "Wrong admin key" }, 403);
      const body = await req.json().catch(() => ({}));
      if (body.op === "create") {
        let code = newCode();
        while (this.rows("SELECT 1 FROM invites WHERE code = ?", code).length) code = newCode();
        const name = String(body.name || "").replace(/[<>&"]/g, "").trim().slice(0, 60);
        const max = Math.max(0, Math.min(100, Math.floor(+body.maxuses || 0)));
        this.arc.sql.exec("INSERT INTO invites(code, name, created, uses, maxuses, revoked) VALUES(?, ?, ?, 0, ?, 0)", code, name, now, max);
      }
      if (body.op === "revoke") this.arc.sql.exec("UPDATE invites SET revoked = 1 WHERE code = ?", normCode(body.code));
      if (body.op === "restore") this.arc.sql.exec("UPDATE invites SET revoked = 0 WHERE code = ?", normCode(body.code));
      if (body.op === "delete") this.arc.sql.exec("DELETE FROM invites WHERE code = ?", normCode(body.code));
      const rel = await this.release().catch(() => null);
      return json({
        invites: this.rows("SELECT * FROM invites ORDER BY created DESC"),
        downloads: this.rows("SELECT at, who, how FROM ipadl ORDER BY at DESC LIMIT 50")
          .map((d) => ({ at: Math.round(d.at), how: d.how, who: d.how === "code" ? d.who : String(d.who).slice(0, 6) + "…" })),
        pilotDownloads: this.rows("SELECT COUNT(*) AS n FROM ipadl WHERE how = 'pilot'")[0].n,
        release: rel ? { name: rel.name, published: rel.published, size: rel.size } : null,
        token: !!this.env.GH_IPA_TOKEN,
      });
    }
    return json({ error: "not found" }, 404);
  }
}

const STYLE = `<style>
.ip{max-width:640px;margin:24px auto;padding:0 16px;color:#142235;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;line-height:1.55}
.ip h1{font-size:26px;margin:0 0 4px}.ip .sub{color:#5a6b7f;margin:0 0 18px}
.ip .card{background:#fff;border:1px solid #e3e8ee;border-radius:12px;padding:18px 20px;margin:0 0 14px}
.ip h2{font-size:18px;margin:0 0 8px}
.ip button,.ip .btn{font:inherit;border:1px solid #cfd6de;background:#fff;border-radius:8px;padding:8px 14px;cursor:pointer;color:#142235;text-decoration:none;display:inline-block}
.ip .btn2{display:inline-block;margin:6px 0 0;border:1.5px solid #1f4fd1;color:#1f4fd1;background:#fff;border-radius:10px;padding:7px 14px;font-weight:700;text-decoration:none;white-space:nowrap}.ip .btn2:hover{background:#eef3ff}
.ip .pri{background:#1f4fd1;border-color:#1f4fd1;color:#fff;font-weight:600}
.ip .big{font-size:17px;padding:12px 22px}
.ip input{font:inherit;font-size:17px;padding:8px 10px;border:1px solid #cfd6de;border-radius:8px;letter-spacing:2px;text-transform:uppercase;width:170px}
.ip ol,.ip ul{padding-left:20px}.ip li{margin:6px 0}.ip .mute{color:#5a6b7f;font-size:14px}.ip .err{color:#b00020}.ip .ok{color:#2e7d32;font-weight:600}
.ip table{width:100%;border-collapse:collapse;font-size:14px}.ip td,.ip th{padding:6px 8px;border-bottom:1px solid #e3e8ee;text-align:left}
.ip code{font:600 15px ui-monospace,Consolas,monospace}
</style>`;

/** /iphone: the testers' page. */
export function iphonePage() {
  return `${STYLE}<div class="ip">
<h1>SkyNav for iPhone</h1>
<p class="sub">Test version, for SkyNav pilots and invited testers. Not on the App Store yet.</p>
<div class="card" id="who"><p class="mute">Checking…</p></div>
<div class="card" id="dl" style="display:none"></div>
<div class="card">
<h2>Before you start</h2>
<ul>
<li>An iPhone with <b>iOS 16 or newer</b>, and its USB cable (a cable that carries data, not only charging).</li>
<li>A Windows PC (Windows 10 or 11) or a Mac.</li>
<li>An <b>Apple ID</b> (free is fine). Sideloadly signs SkyNav with it so your iPhone accepts it. You type its password and the 6-digit code only into Sideloadly on your computer, never on this site or in a message. Some pilots use a second Apple ID just for this.</li>
<li>Use the <b>same Apple ID every time</b>: then updates install over the old app and keep your settings and flights.</li>
</ul>
</div>
<div class="card">
<h2>Installing on a Windows PC</h2>
<ol>
<li>If iTunes or iCloud from the <b>Microsoft Store</b> is installed, uninstall both first (Settings → Apps). Sideloadly works only with Apple's own downloads.</li>
<li>Install <b>iTunes</b> from Apple: <a href="https://www.apple.com/itunes/download/win64" target="_blank" rel="noopener">iTunes for Windows 64-bit</a> (<a href="https://www.apple.com/itunes/download/win32" target="_blank" rel="noopener">32-bit</a> for old PCs).</li>
<li>Install <b>iCloud</b> from Apple: <a href="https://updates.cdn-apple.com/2020/windows/001-39935-20200911-1A70AA56-F448-11EA-8CC0-99D41950005E/iCloudSetup.exe" target="_blank" rel="noopener">iCloud for Windows (Apple's download)</a>. You don't need to sign in to it. Then <b>restart the PC</b>.</li>
<li>Install <b>Sideloadly</b>: <a href="https://sideloadly.io/SideloadlySetup64.exe" target="_blank" rel="noopener">Sideloadly for Windows 64-bit</a> (<a href="https://sideloadly.io/SideloadlySetup32.exe" target="_blank" rel="noopener">32-bit</a>), from <a href="https://sideloadly.io" target="_blank" rel="noopener">sideloadly.io</a>.</li>
<li>Download <b>SkyNav.ipa</b> with the button above.</li>
<li>Connect the iPhone with the cable, unlock it, tap <b>Trust</b> and type the iPhone's passcode. Open iTunes once: the iPhone's icon should appear at the top left (if not, try another cable or USB port).</li>
<li>Open Sideloadly. Choose your iPhone under <i>iDevice</i>, drag <b>SkyNav.ipa</b> onto the IPA icon, type your Apple ID email and press <b>Start</b>. When it asks, type your Apple ID password and the code Apple sends to your devices. Wait for <i>Done</i>.</li>
<li>Finish on the iPhone (below).</li>
</ol>
</div>
<div class="card">
<h2>Installing on a Mac</h2>
<ol>
<li>Install <b>Sideloadly</b>: <a href="https://sideloadly.io/SideloadlySetup.dmg" target="_blank" rel="noopener">Sideloadly for macOS</a>. Open the .dmg and drag Sideloadly into Applications. The first time, right-click it → <b>Open</b>. No iTunes or iCloud needed on a Mac.</li>
<li>Download <b>SkyNav.ipa</b> with the button above.</li>
<li>Connect the iPhone with the cable, unlock it, tap <b>Trust</b> and type the iPhone's passcode (the iPhone also shows up in Finder's sidebar).</li>
<li>Open Sideloadly, choose your iPhone, drag <b>SkyNav.ipa</b> onto the IPA icon, type your Apple ID email and press <b>Start</b>. Type your Apple ID password and code when it asks. Wait for <i>Done</i>.</li>
<li>Finish on the iPhone (below).</li>
</ol>
</div>
<div class="card">
<h2>Finishing on the iPhone (first time only)</h2>
<ol>
<li>Settings → Privacy &amp; Security → <b>Developer Mode</b> → on. The iPhone restarts; after it, tap <b>Turn On</b> and type the passcode. (If Developer Mode isn't in the list yet, install SkyNav with Sideloadly first, then look again.)</li>
<li>Settings → General → <b>VPN &amp; Device Management</b> → your Apple ID under <i>Developer App</i> → <b>Trust</b>.</li>
<li>Open SkyNav and allow <b>Location</b> (While Using is enough: it keeps tracking with the screen off), <b>Motion</b> (the vario) and, when you first use them, the <b>Microphone</b> and <b>Speech</b> (voice commands) and <b>Bluetooth</b> (a vario).</li>
</ol>
</div>
<div class="card">
<h2>Every 7 days, and updates</h2>
<ul>
<li>With a free Apple ID, Apple lets a self-installed app run for <b>7 days</b>; then SkyNav won't open until it's installed again. Connect the iPhone and press <b>Start</b> in Sideloadly again (settings and flights stay). Do it before a flying trip.</li>
<li>Sideloadly can do this by itself: in its <i>Advanced options</i> turn on automatic refresh, keep the PC or Mac on and the iPhone on the same Wi-Fi (on a Mac: Finder → your iPhone → <i>Show this iPhone when on Wi-Fi</i>).</li>
<li>A free Apple ID can have <b>3 such apps</b> installed at once.</li>
<li><b>Updates:</b> download the latest SkyNav.ipa here and install it the same way, with the same Apple ID.</li>
<li>Something wrong? Write to <a href="mailto:skynav.support@gmail.com">skynav.support@gmail.com</a> with what Sideloadly or the iPhone said.</li>
</ul>
</div>
</div>
<script>
const $=id=>document.getElementById(id);
const esc=s=>String(s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
let code=new URLSearchParams(location.search).get('code')||localStorage.getItem('skynavInvite')||'';
async function load(){
  const j=await fetch('/api/ipa/status'+(code?'?code='+encodeURIComponent(code):''),{credentials:'same-origin'}).then(r=>r.json()).catch(()=>null);
  if(!j){$('who').innerHTML='<p class="err">Can\\'t reach the server. Please try again.</p>';return;}
  const ok=j.signedIn||(j.code&&j.code.ok);
  if(j.code&&j.code.ok) localStorage.setItem('skynavInvite',code); else if(j.code) localStorage.removeItem('skynavInvite');
  if(j.signedIn) $('who').innerHTML='<p class="ok">Signed in as a SkyNav pilot'+(j.name?' ('+esc(j.name)+')':'')+'.</p>';
  else if(ok) $('who').innerHTML='<p class="ok">Invite code '+esc(code.toUpperCase())+' accepted'+(j.code.name?' – welcome, '+esc(j.code.name):'')+'.</p>';
  else $('who').innerHTML='<h2>Who can download it</h2>'+
    '<p><b>SkyNav pilots:</b> <a href="/flights">sign in on My flights</a> with your SkyNav Android app (Settings → Flight archive → Sign in on the computer), then come back here.</p>'+
    '<p><b>Invited testers:</b> type your invite code.</p>'+
    '<p><input id="c" placeholder="ABCD-EFGH" maxlength="9" autocomplete="off"> <button class="pri" id="go">Use code</button></p>'+
    '<p style="margin-top:14px">No invitation code yet? <a class="btn2" href="mailto:skynav.support@gmail.com?subject=SkyNav%20for%20iPhone%20%E2%80%93%20invitation%20code&amp;body=Please%20send%20me%20an%20invitation%20code%20for%20SkyNav%20for%20iPhone.%20My%20name%3A%20">✉ Get an invitation code</a></p>'+
    (j.code&&!j.code.ok?'<p class="err">That code isn\\'t valid (or was used up). Ask for a new one.</p>':'');
  if($('go')){ $('go').onclick=()=>{code=$('c').value.trim();load();}; $('c').onkeydown=e=>{if(e.key==='Enter')$('go').click();}; }
  if(!ok){$('dl').style.display='none';return;}
  $('dl').style.display='';
  if(!j.release){$('dl').innerHTML='<p class="err">The iPhone app isn\\'t available right now. Please try again later.</p>';return;}
  const mb=j.release.size?(j.release.size/1048576).toFixed(1)+' MB':'';
  const when=j.release.published?new Date(j.release.published).toLocaleDateString():'';
  $('dl').innerHTML='<h2>'+esc(j.release.name)+'</h2><p class="mute">'+[when,mb].filter(Boolean).join(' · ')+'</p>'+
    '<p><a class="btn pri big" href="/api/ipa/get'+(j.signedIn?'':'?code='+encodeURIComponent(code))+'">Download SkyNav.ipa</a></p>'+
    '<p class="mute">Download it on your computer: an iPhone can\\'t install it straight from the browser.</p>';
}
load();
</script>`;
}

/** /iphone/admin: make and withdraw invite codes, see downloads (needs the ADMIN_KEY secret). */
export function iphoneAdminPage() {
  return `${STYLE}<div class="ip">
<h1>iPhone testers</h1>
<p class="sub">Invite codes for SkyNav for iPhone. Signed-in SkyNav pilots don't need one.</p>
<div class="card" id="keyc"><h2>Admin key</h2><p class="mute">The ADMIN_KEY secret of the server. Kept only in this browser.</p>
<p><input id="k" type="password" style="width:260px;letter-spacing:0;text-transform:none"> <button class="pri" id="kgo">Open</button></p><p id="kerr" class="err"></p></div>
<div id="main" style="display:none">
<div class="card"><h2>New invite code</h2>
<p><input id="n" placeholder="Tester's name" style="width:220px;letter-spacing:0;text-transform:none"> uses <input id="m" type="number" min="0" max="100" value="3" style="width:70px;letter-spacing:0">
<button class="pri" id="mk">Make code</button></p><p class="mute">Uses: how many downloads the code allows (each update is a download); 0 = no limit.</p></div>
<div class="card"><h2>Codes</h2><div id="list"></div></div>
<div class="card"><h2>Latest downloads</h2><p id="rel" class="mute"></p><div id="dls"></div></div>
<p><button id="out">Forget the key on this browser</button></p>
</div></div>
<script>
const $=id=>document.getElementById(id);
const esc=s=>String(s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
let key=sessionStorage.getItem('skynavAdmin')||localStorage.getItem('skynavAdmin')||'';
async function call(b){
  const r=await fetch('/api/ipa/admin',{method:'POST',headers:{'content-type':'application/json','x-admin-key':key},body:JSON.stringify(b||{})});
  const j=await r.json().catch(()=>({error:'Server error'}));
  if(!r.ok){ $('main').style.display='none'; $('keyc').style.display=''; $('kerr').textContent=j.error||'Error'; return; }
  localStorage.setItem('skynavAdmin',key); $('keyc').style.display='none'; $('main').style.display=''; show(j);
}
function show(j){
  const link=c=>location.origin+'/iphone?code='+c;
  $('list').innerHTML=j.invites.length?'<table><tr><th>Code</th><th>Name</th><th>Used</th><th></th></tr>'+j.invites.map(i=>
    '<tr><td><code>'+esc(i.code)+'</code></td><td>'+esc(i.name)+'</td><td>'+i.uses+(i.maxuses?' / '+i.maxuses:'')+(i.revoked?' · withdrawn':'')+'</td><td>'+
    '<button data-copy="'+esc(link(i.code))+'">Copy link</button> '+
    (i.revoked?'<button data-op="restore" data-c="'+i.code+'">Restore</button> <button data-op="delete" data-c="'+i.code+'">Delete</button>':'<button data-op="revoke" data-c="'+i.code+'">Withdraw</button>')+
    '</td></tr>').join('')+'</table>':'<p class="mute">No codes yet.</p>';
  $('rel').textContent=j.release?j.release.name+' · '+(j.release.size/1048576).toFixed(1)+' MB':(j.token?'No iPhone release found on GitHub (run "iPhone app (.ipa)").':'GH_IPA_TOKEN secret not set: downloads won\\'t work.');
  $('dls').innerHTML=(j.downloads.length?'<table>'+j.downloads.map(d=>'<tr><td>'+new Date(d.at*1000).toLocaleString()+'</td><td>'+(d.how==='code'?'code <code>'+esc(d.who)+'</code>':'pilot '+esc(d.who))+'</td></tr>').join('')+'</table>':'<p class="mute">None yet.</p>')+
    '<p class="mute">Downloads by signed-in pilots: '+j.pilotDownloads+'</p>';
  document.querySelectorAll('[data-op]').forEach(b=>b.onclick=()=>{ if(b.dataset.op!=='delete'||confirm('Delete this code?')) call({op:b.dataset.op,code:b.dataset.c}); });
  document.querySelectorAll('[data-copy]').forEach(b=>b.onclick=()=>{ navigator.clipboard.writeText(b.dataset.copy); b.textContent='Copied'; });
}
$('kgo').onclick=()=>{ key=$('k').value.trim(); call({}); };
$('k').onkeydown=e=>{ if(e.key==='Enter') $('kgo').click(); };
$('mk').onclick=()=>call({op:'create',name:$('n').value,maxuses:+$('m').value});
$('out').onclick=()=>{ localStorage.removeItem('skynavAdmin'); key=''; location.reload(); };
if(key) call({});
</script>`;
}

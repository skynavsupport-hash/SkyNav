// The website's frame: one top bar with the logo and the menu on every page, the colours of the logo (deep navy sky,
// orange canopy) and a footer on the reading pages. site(html, key) puts it into a page made elsewhere, so the pages
// keep their own code. key: which menu item is lit; full: a full-screen map page (the page then sits under the bar).

export const MENU = [
  ["home", "/", "Home"],
  ["map", "/map", "Live tracking"],
  ["all", "/all-flights", "All flights"],
  ["flights", "/flights", "My flights"],
  ["replay", "/replay", "Replay"],
  ["task", "/task", "Task Builder"],
  // ["comp", "/comp", "Competitions"],   hidden for now (the pages still work for anyone with a comp link)
  ["guide", "/guide", "Guide"],
];
export const APP_LINK = "/guide#1-install";

// Colours: navy from the logo's sky, orange to amber from its canopy
export const SITE_CSS = `
:root{--sn-n9:#061433;--sn-n8:#0a1f4d;--sn-n7:#10307a;--sn-or:#ff7a1a;--sn-am:#ffb627;--sn-grad:linear-gradient(120deg,#ff5f00,#ff8a1f 45%,#ffc23a);
 --sn-ink:#0f1c3a;--sn-mut:#5b6782;--sn-bg:#f4f6fb;--sn-card:#fff;--sn-line:#e1e6f0;--sn-link:#1d48b0;--snh:58px}
@media (max-width:640px){:root{--snh:52px}}
.snbar{position:sticky;top:0;z-index:50;height:var(--snh);box-sizing:border-box;display:flex;align-items:center;gap:18px;padding:0 max(16px,calc((100% - 1240px)/2));
 background:linear-gradient(100deg,var(--sn-n9),var(--sn-n8) 55%,#0d2862);color:#fff;box-shadow:0 1px 0 #ffffff14,0 4px 18px #0610302e;
 font:500 15px/1 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;-webkit-font-smoothing:antialiased}
.snbar *{box-sizing:border-box}
.snbar a.snbrand{display:flex;align-items:center;gap:9px;color:#fff;text-decoration:none;flex:none;border:0}
.snbar .snbrand img{height:calc(var(--snh) - 18px);width:auto;display:block;filter:drop-shadow(0 2px 6px #ff7a1a40)}
.snbar .snbrand span{font:800 21px/1 system-ui,-apple-system,"Segoe UI",sans-serif;letter-spacing:.01em}
.snbar .snbrand span i{font-style:normal;background:var(--sn-grad);-webkit-background-clip:text;background-clip:text;color:transparent}
.snbar nav.snmenu{display:flex;align-items:stretch;gap:2px;height:100%;margin:0 0 0 auto;padding:0;background:none;border:0}
.snbar nav.snmenu a{display:flex;align-items:center;padding:0 11px;color:#c9d4ee;text-decoration:none;border:0;position:relative;white-space:nowrap;font-weight:500;font-size:15px;margin:0}
.snbar nav.snmenu a:hover{color:#fff}
.snbar nav.snmenu a.on{color:#fff;font-weight:650}
.snbar nav.snmenu a.on::after{content:"";position:absolute;left:11px;right:11px;bottom:0;height:3px;border-radius:3px 3px 0 0;background:var(--sn-grad)}
.snbar a.snapp{flex:none;display:inline-flex;align-items:center;gap:6px;height:36px;padding:0 15px;border-radius:99px;background:var(--sn-grad);color:var(--sn-n9);
 font-weight:700;font-size:14px;text-decoration:none;border:0;box-shadow:0 2px 10px #ff7a1a4d}
.snbar a.snapp:hover{filter:brightness(1.06)}
.snbar button.snham{display:none;margin:0 0 0 auto;width:42px;height:38px;border:1px solid #ffffff30;border-radius:9px;background:#ffffff0d;color:#fff;cursor:pointer;padding:0;
 align-items:center;justify-content:center;font:inherit}
.snbar button.snham span,.snbar button.snham span::before,.snbar button.snham span::after{display:block;width:18px;height:2px;border-radius:2px;background:#fff;position:relative;content:""}
.snbar button.snham span::before{position:absolute;top:-6px}.snbar button.snham span::after{position:absolute;top:6px}
.snbar a:focus-visible,.snbar button:focus-visible{outline:2px solid var(--sn-am);outline-offset:2px}
@media (max-width:1180px){
 .snbar{gap:10px}
 .snbar nav.snmenu{display:none;position:fixed;top:var(--snh);left:0;right:0;height:auto;max-height:calc(100dvh - var(--snh));overflow:auto;flex-direction:column;gap:0;
  background:var(--sn-n8);padding:6px 0 14px;box-shadow:0 14px 30px #06143366;border-top:1px solid #ffffff14}
 .snbar.open nav.snmenu{display:flex}
 .snbar nav.snmenu a{padding:14px 22px;font-size:16px}
 .snbar nav.snmenu a.on{background:#ffffff0f}
 .snbar nav.snmenu a.on::after{left:0;right:auto;top:10px;bottom:10px;width:4px;height:auto;border-radius:0 3px 3px 0}
 .snbar button.snham{display:inline-flex}
 .snbar a.snapp{margin-left:0}
}
@media (max-width:420px){.snbar a.snapp{display:none}.snbar .snbrand span{font-size:19px}}
/* full-screen map pages: the page sits under the bar */
body.snfull{position:fixed;top:var(--snh);left:0;right:0;bottom:0;margin:0;overflow:hidden}
body.snfull>.snbar{position:fixed;left:0;right:0;top:0}
/* footer of the reading pages */
.snfoot{background:var(--sn-n9);color:#b8c4df;font:14px/1.6 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;margin-top:56px}
.snfoot *{box-sizing:border-box}
.snfoot .in{max-width:1240px;margin:0 auto;padding:40px 20px 22px;display:grid;grid-template-columns:1.4fr 1fr 1fr;gap:28px}
.snfoot img{height:42px;display:block;margin-bottom:10px}
.snfoot b{color:#fff;display:block;margin-bottom:8px;font-size:15px}
.snfoot a{color:#dfe6f6;text-decoration:none;display:block;padding:2px 0}
.snfoot a:hover{color:var(--sn-am)}
.snfoot .fine{max-width:1240px;margin:0 auto;padding:14px 20px 26px;border-top:1px solid #ffffff14;font-size:12.5px;color:#8e9bbb}
@media (max-width:720px){.snfoot .in{grid-template-columns:1fr 1fr}.snfoot .in>div:first-child{grid-column:1/-1}}
`;

export function siteBar(key) {
  return `<div class="snbar" id="snbar"><a class="snbrand" href="/" aria-label="SkyNav home"><img src="/img/glider-120.png" alt="" width="52" height="42"><span>Sky<i>Nav</i></span></a>
<nav class="snmenu" aria-label="Main">${MENU.map(([k, h, t]) => `<a href="${h}"${k === key ? ' class="on" aria-current="page"' : ""}>${t}</a>`).join("")}</nav>
<a class="snapp" href="${APP_LINK}">Get the app</a>
<button class="snham" type="button" aria-label="Menu" aria-expanded="false"><span></span></button></div>
<script>(function(){var b=document.getElementById("snbar"),h=b.querySelector(".snham");h.addEventListener("click",function(e){e.stopPropagation();var o=b.classList.toggle("open");h.setAttribute("aria-expanded",o)});
document.addEventListener("click",function(e){if(!b.contains(e.target)){b.classList.remove("open");h.setAttribute("aria-expanded","false")}})})();</script>`;
}

export function siteFoot(mail) {
  return `<footer class="snfoot"><div class="in">
<div><img src="/img/glider-120.png" alt="SkyNav" width="52" height="42"><b>SkyNav</b>A free flight computer for paraglider and hang glider pilots, made in India. No ads, no accounts.</div>
<div><b>Fly</b><a href="/map">Live tracking</a><a href="/all-flights">All flights</a><a href="/flights">My flights</a><a href="/replay">Flight replay</a><a href="/task">Task Builder</a></div>
<div><b>Help</b><a href="/guide">Pilot guide</a><a href="${APP_LINK}">Get the app</a><a href="/privacy">Privacy</a>${mail ? `<a href="mailto:${mail}">${mail}</a>` : ""}</div>
</div><div class="fine">© ${new Date().getUTCFullYear()} SkyNav4All · Map data © OpenStreetMap contributors · Maps © OpenFreeMap · Elevation: Mapzen/AWS Terrain Tiles · Forecast adapted from ECMWF IFS data (CC BY 4.0) and Open-Meteo</div></footer>`;
}

const HEAD = `<link rel="icon" href="/favicon.ico" sizes="any"><link rel="icon" type="image/png" href="/img/favicon-32.png">
<link rel="apple-touch-icon" href="/img/apple-touch-icon.png"><meta name="theme-color" content="#0a1f4d">
<script>/* how far the page sits below the bar on full-screen map pages (0 elsewhere): for panels placed from screen positions */
window.snBT=function(){var b=document.body;return b&&b.classList.contains("snfull")?b.getBoundingClientRect().top:0};</script>`;

/** Puts the bar (and the footer, unless full) into a page's HTML. */
export function site(html, key, { full = false, foot = !full, mail = "", wrap = 0, css = "" } = {}) {
  // wrap: a page laid out as a narrow column on <body> (max-width …): that column moves into <main>, so the bar and
  // the footer can run the whole width
  const wcss = wrap ? `body{max-width:none!important;margin:0!important;padding:0!important;display:flex;flex-direction:column;min-height:100vh}
.snmain{box-sizing:border-box;width:100%;max-width:${wrap}px;margin:0 auto;padding:28px 20px 8px;flex:1}.snfoot{margin-top:40px}` : "";
  html = html.replace(/<\/head>/i, () => HEAD + `<style>${SITE_CSS}${wcss}${css}</style></head>`);
  html = html.replace(/<body([^>]*)>/i, (m, attrs) => {
    let a = attrs;
    if (full) a = /class\s*=\s*"/i.test(a) ? a.replace(/class\s*=\s*"/i, 'class="snfull ') : a + ' class="snfull"';
    return `<body${a}>` + siteBar(key) + (wrap ? '<main class="snmain">' : "");
  });
  const end = (wrap ? "</main>" : "") + (foot ? siteFoot(mail) : "");
  if (end) html = html.replace(/<\/body>(?![\s\S]*<\/body>)/i, () => end + "</body>");
  return html;
}

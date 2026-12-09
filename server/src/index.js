import { site } from "./site.js";
import { homePage } from "./home.js";
import { allFlightsPage } from "./allflights.js";
import { fcAnswer } from "./fctiles.js";
import taskPage from "./taskpage.js";
import { guidePage } from "./guidepage.js";
import { REPLAY_CORE, REPLAY_UI, REPLAY_BUILD } from "./replay.js";
import { LIVE3D } from "./deck3d.js";
import { Comps } from "./comps.js";
import { compPages } from "./comppages.js";
import { OtherPilots } from "./others.js";
import { AirTraffic } from "./traffic.js";
import { score, asStats } from "./xcscore.js";
import { Archive } from "./archive.js";
import { flightsPage, linkPage } from "./flightspage.js";
import { IphoneTesters, iphonePage, iphoneAdminPage } from "./iphone.js";
export { Comps };
// SkyNav live server: pilots post their position every ~10 s, get back all SkyNav pilots
// nearby, and anyone with a pilot's link can follow the flight on a web map.
//
//   POST /api/pos         {id,name,glider,lat,lon,alt,vario,spd,trk,t,share}
//                         -> {pilots:[{name,glider,lat,lon,alt,vario,t,id}]} within NEAR_KM
//                         + op:true -> others:[{id,src,type,name,lat,lon,alt,vario,trk,t}] (OGN paragliders/hang gliders, 60 km)
//                         + at:true -> traffic:[{id,cs,type,k,lat,lon,alt,vr,gs,trk,t}] (ADS-B aircraft, 50 km)
//   GET  /api/track/:id   -> {name,glider,points:[[t,lat,lon,alt,vario],...],last,spd (km/h)}
//   GET  /live/:id        -> web page with the live map (auto-refresh)
//   GET  /api/public      -> pilots who opted in to the public map (pub=true), with their track of the day (simplified)
//   GET  /map             -> the public SkyNav live map (opt-in pilots only)
//   GET  /task            -> Task Builder: make a task, show it as a QR code (built from taskbuilder/)
//   GET  /guide           -> Getting started guide (built from guide/guide.md)
//   GET  /privacy         -> SkyNav privacy policy (linked from the app and the Play Store listing)
//   GET  /gh/<file>       -> offline map packs from the GitHub release (GH_PACKS in wrangler.toml),
//                            relayed through Cloudflare – much faster in India than GitHub directly
//   GET  /packs/<file>    -> offline map packs from the R2 bucket "skynav-maps" (optional,
//                            see ../maps/README.md); supports Range so downloads can resume
//
// Privacy: a pilot is only visible while the app sends share=true (the app does that only
// when "share my position" is switched on AND you are flying). Positions older than
// STALE_S are dropped from "nearby"; tracks are kept (memory + Durable Object storage) until the pilot's local midnight.

const NEAR_KM = 60;
const STALE_S = 180;
const LANDED_S = 3600;   // fallback for records without an expiry time
const TRACK_HOURS = 12;
const MAX_POINTS = 40000;   // ~11 h at one point a second (apps from 0.9.45), 22 h at one every 2 s

// HTML pages: browsers may reuse them for 5 minutes and show the old copy while fetching a new one
const HTML = { "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=300, stale-while-revalidate=86400" };

// The pages search engines should list, with their one official address (sitemap.xml lists them; each answer
// carries it as its canonical address, so copies of the site on other host names aren't counted as duplicates).
const LISTED = [["/", "daily", "1.0"], ["/all-flights", "daily", "0.8"], ["/guide", "weekly", "0.8"], ["/iphone", "weekly", "0.7"],
  ["/task", "monthly", "0.7"], ["/map", "daily", "0.6"], ["/replay", "monthly", "0.6"], ["/privacy", "yearly", "0.2"]];

export default {
  async fetch(req, env) {
    const res = await handle(req, env);
    // a listed page: tell search engines its official address (Link header: works for every page builder)
    const path = new URL(req.url).pathname.replace(/\/+$/, "") || "/";
    if (req.method === "GET" && res.status === 200 && LISTED.some(([p]) => p === path) &&
        (res.headers.get("content-type") || "").startsWith("text/html")) {
      const r = new Response(res.body, res);
      r.headers.set("link", `<https://skynav.co.in${path === "/" ? "/" : path}>; rel="canonical"`);
      return r;
    }
    return res;
  },
};

async function handle(req, env) {
  {
    const url = new URL(req.url);
    if (req.method === "OPTIONS") return cors(new Response(null, { status: 204 }));
    // one address for people: www.skynav.co.in → skynav.co.in (also keeps one sign-in cookie for My flights)
    if (url.hostname === "www.skynav.co.in" && (req.method === "GET" || req.method === "HEAD"))
      return Response.redirect("https://skynav.co.in" + url.pathname + url.search, 301);
    // for search engines: what to list (only skynav.co.in; the server's first address stays out of search results) and
    // the pages there are
    if (url.pathname === "/robots.txt") {
      const main = url.hostname === "skynav.co.in";
      // AI training crawlers asked to keep out (a request: Cloudflare's hard "block training" also blocks Googlebot,
      // so it's off). Google-Extended = Google's AI training; Googlebot itself still indexes the site for Search.
      const noTrain = ["Google-Extended", "GPTBot", "ClaudeBot", "anthropic-ai", "CCBot", "Bytespider", "Applebot-Extended",
        "meta-externalagent", "Amazonbot", "cohere-ai", "PerplexityBot", "Diffbot", "omgili", "Timpibot"]
        .map(b => "User-agent: " + b + "\nDisallow: /\n").join("\n") + "\n";
      return new Response(main ? noTrain + "User-agent: *\nDisallow: /api/\nDisallow: /flights\nDisallow: /link\nDisallow: /kk7/\nDisallow: /om/\nDisallow: /comp\nAllow: /\n\nSitemap: https://skynav.co.in/sitemap.xml\n"
        : "User-agent: *\nDisallow: /\n", { headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=86400" } });
    }
    if (url.pathname === "/sitemap.xml") {
      const pages = LISTED;
      return new Response('<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' +
        pages.map(([p, f, pr]) => `<url><loc>https://skynav.co.in${p}</loc><changefreq>${f}</changefreq><priority>${pr}</priority></url>`).join("\n") + "\n</urlset>\n",
        { headers: { "content-type": "application/xml; charset=utf-8", "cache-control": "public, max-age=86400" } });
    }
    const hub = env.HUB.get(env.HUB.idFromName("global"));
    if (url.pathname === "/privacy" || url.pathname === "/privacy/") return new Response(site(privacyPage(env), "", { wrap: 800, mail: mailOf(env) }), { headers: HTML });
    // India airspace (OpenAir) converted from the official eAIP every week by .github/workflows/india-airspace.yml:
    // served from the repository, kept 6 h at the edge
    if (url.pathname === "/airspace/india.txt" || url.pathname === "/airspace/india-edition") {
      const cache = caches.default, key = new Request("https://skynav.co.in/airspace/india.txt");
      let r = await cache.match(key);
      if (!r) {
        const g = await fetch("https://raw.githubusercontent.com/skynavsupport-hash/SkyNav/main/airspace/india.txt");
        if (!g.ok) return new Response("India airspace not available right now", { status: 503 });
        r = new Response(await g.text(), { headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=21600", "access-control-allow-origin": "*" } });
        await cache.put(key, r.clone());
      }
      // the apps check this once a day (a few bytes) and download the file only when the edition changed
      if (url.pathname === "/airspace/india-edition") {
        const head = (await r.text()).slice(0, 400);
        const m = head.match(/effective (\d{4}-\d{2}-\d{2})/);
        return new Response(JSON.stringify({ effective: m ? m[1] : null }), { headers: { "content-type": "application/json", "cache-control": "public, max-age=3600" } });
      }
      return r;
    }
    if (url.pathname === "/delete-data" || url.pathname === "/delete-data/") return new Response(site(deleteDataPage(env), "", { wrap: 800, mail: mailOf(env) }), { headers: HTML });
    if (url.pathname === "/guide" || url.pathname === "/guide/" || url.pathname === "/help") return new Response(guideHtml(env), { headers: HTML });
    // kk7 thermal and skyway tiles for the web pages, through here and cached a week, so kk7 serves each tile once for
    // all pilots (same tiles, credited to thermal.kk7.ch on the map). kk7 blocks clients that don't name themselves:
    // a SkyNav user agent and ?src=skynav.co.in (the site's domain), as kk7 asked (Dec 2026)
    // what kk7 answers the server (status, server headers, start of the body): to see why its tiles stop coming
    if (url.pathname === "/kk7diag") {
      const tile = "https://thermal.kk7.ch/tiles/thermals_all_all/10/720/558.png?src=skynav.co.in", out = [];
      // ?img: the picture kk7 sends with its answer (a refusal comes as an image with its message)
      if (url.searchParams.has("img")) {
        const r = await fetch(tile, { cf: { cacheTtl: 0 } });
        return new Response(r.body, { headers: { "content-type": r.headers.get("content-type") || "application/octet-stream", "cache-control": "no-store" } });
      }
      for (const [label, headers] of [["plain", {}], ["named", { "user-agent": "SkyNav/1.0 (+https://skynav.co.in; skynav.support@gmail.com)", referer: "https://skynav.co.in/" }]]) {
        try {
          const r = await fetch(tile, { headers, cf: { cacheTtl: 0 } });
          const h = {}; for (const k of ["server", "content-type", "content-length", "cf-ray", "cf-mitigated", "access-control-allow-origin", "x-cache"]) if (r.headers.get(k)) h[k] = r.headers.get(k);
          const ct = r.headers.get("content-type") || "";
          out.push({ label, status: r.status, headers: h, body: ct.startsWith("image/") ? "(image)" : (await r.text()).slice(0, 400) });
        } catch (e) { out.push({ label, error: String(e) }); }
      }
      return new Response(JSON.stringify(out, null, 2), { headers: { "content-type": "application/json", "cache-control": "no-store" } });
    }
    const kk = /^\/kk7\/((?:thermals|skyways)_(?:all|jan|apr|jul|oct)_(?:all|04|07|10))\/(\d{1,2})\/(\d{1,6})\/(\d{1,6})\.png$/.exec(url.pathname);
    if (kk) {
      const up = `https://thermal.kk7.ch/tiles/${kk[1]}/${kk[2]}/${kk[3]}/${kk[4]}.png?src=skynav.co.in`;
      // a named client with the site as referer (kk7 refused bare requests from the server), and only good tiles
      // cached: a refusal is never kept for a week
      const cf = { cacheTtlByStatus: { "200-299": 604800, "404": 86400, "400-599": 0 }, cacheEverything: true };
      // a refusal (kk7's "pirate" picture, 403) is passed on as it is, never asked again in another guise
      const r = await fetch(up, { headers: { "user-agent": "SkyNav/1.0 (+https://skynav.co.in; skynav.support@gmail.com)", referer: "https://skynav.co.in/",
        accept: "image/png,image/*;q=0.8" }, cf }).catch(() => null);
      if (!r || !r.ok) return new Response(null, { status: r ? r.status : 502, headers: { "access-control-allow-origin": "*" } });
      return new Response(r.body, { headers: { "content-type": r.headers.get("content-type") || "image/png", "cache-control": "public, max-age=604800",
        "access-control-allow-origin": "*" } });
    }
    if (url.pathname === "/task" || url.pathname === "/task/") return new Response(site(taskPage.replace("__SKYNAV_MTK__", mapKey(env)), "task", { mail: mailOf(env), css: "nav.links a{display:none}" }), { headers: HTML });
    // XContest task code → task (for the Task Builder: the browser can't ask XContest itself)
    const xcm = /^\/xctsk\/([A-Za-z0-9_-]{1,40})$/.exec(url.pathname);
    if (xcm) {
      try {
        const r = await fetch("https://tools.xcontest.org/api/xctsk/load/" + xcm[1], { headers: { "user-agent": "SkyNav task builder" } });
        return new Response(r.status === 200 ? await r.text() : "", { status: r.status === 200 ? 200 : r.status === 404 ? 404 : 502, headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" } });
      } catch (e) { return new Response("", { status: 502 }); }
    }
    if (url.pathname === "/replay" || url.pathname === "/replay/") return new Response(site(replayPage(env), "replay", { full: true }), { headers: { ...HTML, "cache-control": "no-cache" } });   // always the latest after a deploy
    // My flights (signed in on this browser with the app's QR code), and what a phone's camera opens from that QR code
    if (url.pathname === "/flights" || url.pathname === "/flights/") return new Response(site(flightsPage(env), "flights", { mail: mailOf(env) }), { headers: { ...HTML, "cache-control": "no-cache" } });
    // SkyNav for iPhone, test version (signed-in pilots or an invite code), and its invite codes
    if (url.pathname === "/iphone" || url.pathname === "/iphone/") return new Response(site(iphonePage(), "flights", { mail: mailOf(env) }), { headers: { ...HTML, "cache-control": "no-cache" } });
    if (url.pathname === "/iphone/admin") return new Response(site(iphoneAdminPage(), "flights", { mail: mailOf(env) }), { headers: { ...HTML, "cache-control": "no-cache", "x-robots-tag": "noindex" } });
    if (url.pathname === "/all-flights" || url.pathname === "/all-flights/" || url.pathname === "/flights/all")
      return new Response(site(allFlightsPage(), "all", { mail: mailOf(env) }), { headers: HTML });
    if (/^\/link\/\d{6}$/.test(url.pathname)) return new Response(site(linkPage(url.pathname.slice(6)), "flights", { wrap: 560, mail: mailOf(env) }), { headers: HTML });
    if (url.pathname === "/map" || url.pathname === "/map/") return new Response(site(publicMapPage(env), "map", { full: true }), { headers: HTML });
    if (url.pathname.startsWith("/live/")) return new Response(site(livePage(url.pathname.slice(6), env), "map", { full: true }), { headers: HTML });
    // competitions: their own Durable Object (tasks, pilots, tracks, results)
    if (url.pathname === "/api/comp" || url.pathname.startsWith("/api/comp/")) {
      if (!env.COMPS) return cors(json({ error: "Competitions are not set up on this server yet (see wrangler.toml)" }, 503));
      return cors(await env.COMPS.get(env.COMPS.idFromName("all")).fetch(req));
    }
    if (url.pathname === "/comp" || url.pathname === "/comp/" || url.pathname.startsWith("/comp/")) return compPages(url, env);
    // live pages: one WebSocket per viewer, positions pushed as they arrive (passed through untouched)
    if (url.pathname === "/om/forecast" || url.pathname === "/om/historical") return omProxy(url, env);
    if (url.pathname === "/api/ws") return hub.fetch(req);
    if (url.pathname.startsWith("/api/")) return cors(await hub.fetch(req));
    if (url.pathname.startsWith("/packs/")) return packs(req, env, url);
    if (url.pathname.startsWith("/gh/")) return ghPacks(req, env, url);
    if (url.pathname === "/" || url.pathname === "") return new Response(homePage(env), { headers: HTML });
    return new Response(notFoundPage(env), { status: 404, headers: { "content-type": "text/html; charset=utf-8" } });
  }
}

// Open-Meteo through this server, with Cloudflare's cache: the replay and Task Builder ask here first, so many pilots
// opening the same flight or area cost Open-Meteo one request. Past days are kept 30 days (they never change), the
// rest an hour (the forecast updates hourly). A refusal (429) isn't kept: the page then asks Open-Meteo itself.
async function omProxy(url, env) {
  // first SkyNav's own forecast tiles (ECMWF open data, India, updated four times a day, the last 30 days kept): no request to Open-Meteo at all
  if (url.pathname === "/om/forecast") { const own = await fcAnswer(url, env).catch(() => null); if (own) return own; }
  const head = { "content-type": "application/json", "access-control-allow-origin": "*" };
  if (url.search.length < 20 || url.search.length > 6000) return new Response('{"error":true,"reason":"bad request"}', { status: 400, headers: head });
  const host = url.pathname.endsWith("historical") ? "historical-forecast-api.open-meteo.com" : "api.open-meteo.com";
  const today = new Date().toISOString().slice(0, 10);
  const end = url.searchParams.get("end_date") || (url.searchParams.get("end_hour") || "").slice(0, 10);
  const past = !!end && end < today;
  const ttl = past ? 30 * 86400 : 3600;
  const r = await fetch("https://" + host + "/v1/forecast" + url.search, {
    headers: { "user-agent": "SkyNav (+https://skynav.co.in; skynav.support@gmail.com)" },
    cf: { cacheEverything: true, cacheTtlByStatus: { "200-299": ttl, "400-599": 0 } },
  }).catch(() => null);
  if (!r) return new Response('{"error":true,"reason":"no answer"}', { status: 502, headers: head });
  return new Response(r.body, { status: r.status, headers: { ...head, "cache-control": r.ok ? "public, max-age=" + (past ? 86400 : 600) : "no-store",
    "x-om-cache": r.headers.get("cf-cache-status") || "" } });
}

// the contact address, when set in wrangler.toml
function mailOf(env) { return env.CONTACT_EMAIL && !env.CONTACT_EMAIL.startsWith("YOUR-") ? env.CONTACT_EMAIL : ""; }
// the pilot guide with the site's bar (made once: it doesn't change between deploys)
let guideMade = null;
function guideHtml(env) { return guideMade || (guideMade = site(guidePage, "guide", { mail: mailOf(env) })); }
function notFoundPage(env) {
  return site(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Not found · SkyNav</title>
<style>body{margin:0;background:var(--sn-bg);color:var(--sn-ink);font:16px/1.6 system-ui,sans-serif}.nf{text-align:center;padding:12vh 20px 6vh}.nf h1{font-size:44px;margin:0}.nf p{color:var(--sn-mut)}
.nf a.b{display:inline-block;margin-top:14px;background:var(--sn-grad);color:var(--sn-n9);font-weight:700;text-decoration:none;padding:12px 22px;border-radius:99px}</style></head>
<body><div class="nf"><h1>Lost the thermal?</h1><p>This page isn't here. It may have moved, or the link is incomplete.</p><a class="b" href="/">Back to SkyNav</a></div></body></html>`, "", { mail: mailOf(env) });
}

// Map packs relayed from the latest GitHub release. The phone only talks to Cloudflare (close and
// fast); Cloudflare fetches from GitHub over its own network. Range is passed on so downloads resume.
async function ghPacks(req, env, url) {
  const repo = env.GH_PACKS;
  if (!repo) return new Response("GH_PACKS is not set in wrangler.toml", { status: 404 });
  if (req.method !== "GET" && req.method !== "HEAD") return new Response("Method not allowed", { status: 405 });
  const key = decodeURIComponent(url.pathname.slice("/gh/".length));
  if (!/^[\w.-]+$/.test(key)) return new Response("Not found", { status: 404 });
  const isJson = key.endsWith(".json");
  const headers = { "user-agent": "SkyNav packs relay" };
  const range = req.headers.get("range");
  if (range) headers.range = range;
  // ?v=<build> (from packs.json) is passed on so each build is cached under its own address
  const v = url.searchParams.get("v");
  const upstream = await fetch(`https://github.com/${repo}/releases/latest/download/${key}${v && /^\d{8,14}$/.test(v) ? "?v=" + v : ""}`, {
    method: req.method, headers, redirect: "follow",
    cf: isJson ? { cacheTtl: 300, cacheEverything: true } : { cacheTtl: 86400, cacheEverything: true },
  });
  if (upstream.status === 404) return new Response("Not found", { status: 404 });
  const h = new Headers();
  for (const k of ["content-type", "content-length", "content-range", "etag", "last-modified"]) {
    const v = upstream.headers.get(k);
    if (v) h.set(k, v);
  }
  h.set("accept-ranges", "bytes");
  h.set("access-control-allow-origin", "*");
  h.set("cache-control", isJson ? "public, max-age=300" : "public, max-age=86400");
  if (isJson) h.set("content-type", "application/json");
  return new Response(upstream.body, { status: upstream.status, headers: h });
}

// Offline map packs stored in R2. Range requests let the app resume a broken download.
async function packs(req, env, url) {
  if (!env.MAPS) return new Response("Map packs are not set up on this server (see maps/README.md).", { status: 404 });
  if (req.method !== "GET" && req.method !== "HEAD") return new Response("Method not allowed", { status: 405 });
  const key = decodeURIComponent(url.pathname.slice("/packs/".length));
  if (!/^[\w.-]+$/.test(key)) return new Response("Not found", { status: 404 });
  const ranged = req.headers.has("range");
  const obj = req.method === "HEAD" ? await env.MAPS.head(key) : await env.MAPS.get(key, ranged ? { range: req.headers } : {});
  if (!obj) return new Response("Not found", { status: 404 });
  const h = new Headers();
  obj.writeHttpMetadata(h);
  h.set("etag", obj.httpEtag);
  h.set("accept-ranges", "bytes");
  h.set("access-control-allow-origin", "*");
  h.set("cache-control", key.endsWith(".json") ? "public, max-age=300" : "public, max-age=86400");
  if (req.method === "HEAD") { h.set("content-length", String(obj.size)); return new Response(null, { headers: h }); }
  if (ranged && obj.range && obj.range.offset !== undefined) {
    const start = obj.range.offset;
    const len = obj.range.length ?? obj.size - start;
    h.set("content-range", `bytes ${start}-${start + len - 1}/${obj.size}`);
    h.set("content-length", String(len));
    return new Response(obj.body, { status: 206, headers: h });
  }
  h.set("content-length", String(obj.size));
  return new Response(obj.body, { headers: h });
}

function cors(r) {
  const h = new Headers(r.headers);
  h.set("access-control-allow-origin", "*");
  h.set("access-control-allow-headers", "content-type, x-comp-pin");
  return new Response(r.body, { status: r.status, headers: h });
}

function json(o, status = 200) {
  return new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });
}

// Live thermals: shown for 2 hours after they were last climbed. Reports within 300 m of each other
// are one thermal (a good trigger works all afternoon); the newest report gives its position, climb and heights.
const THERMAL_S = 7200;
function mergeThermals(list, now) {
  const out = [];
  for (const t of list.sort((a, b) => b.t - a.t)) {
    const c = out.find((o) => km(o, t) < 0.3);
    // T thermal or L lift: one pilot's T makes it a thermal for everyone
    const kd = t.kd || thermalKind(t);
    if (c) { c._p.add(t.pid); c.top = Math.max(c.top, t.hi); c.n = c._p.size; if (kd === "T") c.kd = "T"; continue; }
    out.push({ lat: t.lat, lon: t.lon, avg: t.avg, alt: t.ca != null ? t.ca : Math.round((t.lo + t.hi) / 2), top: t.hi, age: Math.round(now - t.t), n: 1, _t: t.t, _p: new Set([t.pid]), kd,
      ...(t.we != null && t.wn != null ? { we: t.we, wn: t.wn } : {}) });
  }
  return out.slice(0, 100).map(({ _t, _p, ...o }) => o);
}

/**
 * Thermal (T) or lift (L) for a report from an app before 0.9.50, which doesn't say: from its average climb and how
 * long it took (height gained ÷ climb). T: 0.6 m/s or better for 2+ minutes or 150 m+, or 1.5 m/s for 75 s+.
 * The app's own rule also counts turns (5+ for a thermal), see LiveThermals.kt.
 */
function thermalKind(t) {
  const gain = Math.max(0, (t.hi || 0) - (t.lo || 0)), avg = t.avg || 0, secs = avg > 0 ? gain / avg : 0;
  return (avg >= 0.6 && (secs >= 120 || gain >= 150)) || (avg >= 1.5 && secs >= 75) ? "T" : "L";
}

function km(a, b) {
  const R = 6371, toR = Math.PI / 180;
  const dLat = (b.lat - a.lat) * toR, dLon = (b.lon - a.lon) * toR;
  const x = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * toR) * Math.cos(b.lat * toR) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(Math.min(1, x)));
}

/**
 * Douglas–Peucker on [t, lat, lon, …] points: keeps the points that carry the shape (turns, corners),
 * starting at 10 m and widening the tolerance until at most maxN points remain.
 */
/**
 * [t, lat, lon, alt] points split into flights: a break where the points stop for over 5 minutes on the ground
 * (between flights, the drive). A gap in signal while flying (both sides over 150 m above the day's lowest point,
 * up to an hour) doesn't break the flight: the track and its distance and time go on across it.
 */
const GAP_S = 300, AIR_GAP_S = 3600, AIR_M = 150;
function groundAlt(pts) { let g = Infinity; for (const q of pts) if (q[3] != null && q[3] < g) g = q[3]; return g; }
function isBreak(a, b, gnd) {
  const dt = b[0] - a[0];
  if (dt <= GAP_S) return false;
  return dt > AIR_GAP_S || !(Math.min(a[3] ?? -1e9, b[3] ?? -1e9) - gnd > AIR_M);
}
function splitAtGaps(pts) {
  const gnd = groundAlt(pts), out = []; let cur = [];
  for (const q of pts) { if (cur.length && isBreak(cur[cur.length - 1], q, gnd)) { out.push(cur); cur = []; } cur.push(q); }
  if (cur.length) out.push(cur);
  return out;
}

function simplify(pts, maxN) {
  if (pts.length <= 2) return pts;
  // long tracks: thin evenly to ~2500 points first (every 2 s → every few s keeps the shape), so this stays cheap
  if (pts.length > 2500) { const k = Math.ceil(pts.length / 2500); pts = pts.filter((_, i) => i % k === 0 || i === pts.length - 1); }
  const lat0 = pts[0][1] * Math.PI / 180, ky = 111195, kx = 111195 * Math.cos(lat0);
  const xy = pts.map((q) => [q[2] * kx, q[1] * ky]);
  const run = (tol) => {
    const keep = new Uint8Array(pts.length); keep[0] = keep[pts.length - 1] = 1;
    const stack = [[0, pts.length - 1]];
    while (stack.length) {
      const [a, b] = stack.pop(); if (b - a < 2) continue;
      const [ax, ay] = xy[a], [bx, by] = xy[b], dx = bx - ax, dy = by - ay, L = Math.hypot(dx, dy);
      let best = -1, bi = -1;
      for (let i = a + 1; i < b; i++) {
        const [px, py] = xy[i];
        // distance to the segment a–b (not the endless line through them): flying back and forth along a ridge
        // keeps its turns instead of folding onto one straight line
        let d;
        if (L < 1e-6) d = Math.hypot(px - ax, py - ay);
        else { const u = ((px - ax) * dx + (py - ay) * dy) / (L * L);
          d = u <= 0 ? Math.hypot(px - ax, py - ay) : u >= 1 ? Math.hypot(px - bx, py - by) : Math.abs(dy * px - dx * py + bx * ay - by * ax) / L; }
        if (d > best) { best = d; bi = i; }
      }
      if (best > tol) { keep[bi] = 1; stack.push([a, bi], [bi, b]); }
    }
    return pts.filter((_, i) => keep[i]);
  };
  let tol = 10, out = run(tol);
  while (out.length > maxN && tol < 5000) { tol *= 1.6; out = run(tol); }
  return out;
}

/** The default map code: the first three letters of a name ("Rohit Kawalay" → ROH; spaces and marks skipped). */
function code2(name) {
  return String(name || "").replace(/[^\p{L}\p{N}]/gu, "").slice(0, 3).toUpperCase();
}
const clean = (s, n) => String(s ?? "").replace(/[<>&"]/g, "").slice(0, n);

const TRAIL_N = 1500;      // public map: points per pilot's day track (simplified by shape)
const CHUNK = 500;          // track points per storage row
const SAVE_S = 30;         // a flying pilot's new points are saved at least this often

/** A pilot's flight so far for the live pages ({} for apps before 0.9.51, which don't send it). */
function flightStats(p) {
  // older apps don't send it: worked out here from the current flight's track (at most once a minute per pilot)
  if (p.ft == null) {
    if (!p.points || p.points.length < 2) return {};
    const now = Date.now() / 1000;
    if (!p._xs || now - p._xsAt >= 60 || (p.st === "landed" && !p._xsLanded)) {
      const parts = splitAtGaps(p.points), f = parts[parts.length - 1];
      p._xs = { ...asStats(score(f.map((q) => [q[1], q[2]]))), ft: Math.round(f[f.length - 1][0] - f[0][0]), srv: 1 };
      p._xsAt = now; p._xsLanded = p.st === "landed";
    }
    const o = { ...p._xs };
    if (p.st === "landed") { delete o.otr; delete o.oc; }
    return o;
  }
  const o = { xc: p.xc || 0, tri: p.tri || 0, ft: p.ft };
  if (p.tt) o.tt = p.tt;
  if (p.pts != null) o.pts = p.pts;
  if (p.otr && p.st !== "landed") { o.otr = p.otr; o.oc = p.oc; }
  // the day's best flight stays shown: a later short or accidental "flight" (the phone started recording on the
  // drive home, a hop) starts the app's numbers from zero and used to wipe out the real flight
  if (p.best && realFlight(p.best) && (!realFlight(o) || flightScore(p.best) > flightScore(o))) return { ...p.best };
  // no best kept yet (a flight wiped before this was added): the best flight in the day's track, worked out here
  if (!p.best && !realFlight(o) && p.points && p.points.length > 1) {
    const now = Date.now() / 1000;
    if (!p._db || now - p._dbAt >= 300) {
      p._dbAt = now; p._db = null;
      for (const f of splitAtGaps(p.points)) {
        if (f.length < 2 || f[f.length - 1][0] - f[0][0] < 300) continue;
        const st = { ...asStats(score(f.map((q) => [q[1], q[2]]))), ft: Math.round(f[f.length - 1][0] - f[0][0]), srv: 1 };
        delete st.otr; delete st.oc;
        if (realFlight(st) && (!p._db || flightScore(st) > flightScore(p._db))) p._db = st;
      }
    }
    if (p._db) return { ...p._db };
  }
  return o;
}
/** A flight worth showing: 5 minutes in the air and 1 km of XC distance (as the pages' own rule). */
function realFlight(f) { return !!f && f.ft >= 300 && f.xc >= 1; }
/** What "best" means: XContest points when the app sends them, else the XC distance. */
function flightScore(f) { return f.pts != null ? f.pts : f.xc || 0; }

export class Hub {
  constructor(state, env) {
    this.state = state; this.pilots = new Map();
    // Other Pilots (OGN; PureTrack once we have a key): fetched per area, only for phones with that layer on
    this.others = new OtherPilots(env);
    this.traffic = new AirTraffic();
    // Flight archive (My flights, Air buddies): kept for 2 years, see archive.js
    this.arc = new Archive(state, env, splitAtGaps);
    // SkyNav for iPhone, test version: download for signed-in pilots and invite codes (iphone.js)
    this.ipa = new IphoneTesters(this.arc, env);
    // Live thermals reported by sharing pilots (they matter for 2 hours)
    this.thermals = new Map();
    // Viewers' WebSockets use the hibernation API: the server may sleep between updates without
    // dropping them, and pings are answered without waking it.
    try { state.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong")); } catch (e) {}
    // Tracks are kept in storage as "m:<id>" (pilot) + "c:<id>:<n>" (500 points each), saved every 30 s
    // in flight and at landing, so they survive the server sleeping or a deploy, until local midnight.
    if (state && state.storage && state.blockConcurrencyWhile) state.blockConcurrencyWhile(async () => {
      try {
        const chunks = {};
        for (const [k, v] of await state.storage.list({ prefix: "c:" })) {
          const i = k.lastIndexOf(":"); (chunks[k.slice(2, i)] = chunks[k.slice(2, i)] || [])[+k.slice(i + 1)] = v;
        }
        for (const [k, v] of await state.storage.list({ prefix: "m:" })) {
          const id = k.slice(2); v.points = (chunks[id] || []).flatMap((c) => c || []); v._saved = v.points.length; this.pilots.set(id, v);
        }
        // records saved by older versions (one row with the whole track)
        for (const [k, v] of await state.storage.list({ prefix: "p:" })) if (!this.pilots.has(k.slice(2))) { v._saved = -1; this.pilots.set(k.slice(2), v); }
        const th = await state.storage.get("th"); if (Array.isArray(th)) for (const [k, v] of th) this.thermals.set(k, v);
      } catch (e) {}
    });
  }
  /** Saves the pilot and only the track chunks with new points (usually one row). */
  save(id, p) {
    try {
      if (!this.state || !this.state.storage) return;
      const { points, _ak, _akOk, _saved, _trail, _segs, _trailN, _trailAt, _xs, _xsAt, _xsLanded, _pushedAt, _db, _dbAt, ...meta } = p;
      const put = { ["m:" + id]: meta };
      const from = _saved == null || _saved < 0 ? 0 : Math.floor(_saved / CHUNK);
      for (let c = from; c * CHUNK < points.length; c++) put[`c:${id}:${c}`] = points.slice(c * CHUNK, (c + 1) * CHUNK);
      this.state.storage.put(put);
      if (_saved === -1 || _saved === -2) {          // old one-row record, or the track was trimmed
        this.state.storage.delete("p:" + id);
        const n = Math.ceil(points.length / CHUNK);
        this.state.storage.list({ prefix: `c:${id}:` }).then((m) => { const old = [...m.keys()].filter((k) => +k.slice(k.lastIndexOf(":") + 1) >= n); if (old.length) this.state.storage.delete(old); }).catch(() => {});
      }
      p._saved = points.length;
      if (this.thermalsDirty) { this.thermalsDirty = false; this.state.storage.put("th", [...this.thermals]); }
    } catch (e) {}
  }
  forget(id) {
    this.pilots.delete(id);
    try {
      if (!this.state || !this.state.storage) return;
      this.state.storage.delete(["p:" + id, "m:" + id]);
      this.state.storage.list({ prefix: `c:${id}:` }).then((m) => m.size && this.state.storage.delete([...m.keys()])).catch(() => {});
    } catch (e) {}
  }
  /** One pilot as the public map shows it. */
  pubEntry(p, now, light) {
    // The day's track, split where the points stop for over 5 minutes (between flights): "trail" is the
    // latest part (current flight), "segs" the earlier ones. Each is simplified by shape (turns kept,
    // straight runs thinned), TRAIL_N points in all (1500: ridge soaring and thermals keep their shape; 300
    // made long flights look like steps). That costs CPU, so it's redone at most once a minute per pilot; in
    // between, the newest points are added to the last result as they are. light: for the public map's live
    // updates, only the points since the last full shape ("inc"), unless the shape was just redone.
    const n = p.points.length;
    if (!p._trail || n < p._trailN || now - (p._trailAt || 0) >= 60) {
      const parts = splitAtGaps(p.points); p._gnd = groundAlt(p.points);
      const total = Math.max(1, n);
      const simp = parts.map((q) => simplify(q, Math.max(20, Math.round(TRAIL_N * q.length / total))));
      p._segs = simp.slice(0, -1); p._trail = simp.length ? simp[simp.length - 1] : []; p._trailN = n; p._trailAt = now;
    }
    const fresh = p.points.slice(p._trailN);
    if (light && p._pushedAt === p._trailAt) {
      const { trail, segs, ...rest } = this.pubEntry(p, now, false);
      return { ...rest, inc: 1, add: fresh.map((q) => [q[1], q[2], q[3]]) };
    }
    if (light) p._pushedAt = p._trailAt;
    let tail = p._trail, segs = p._segs || [];
    if (fresh.length && tail.length && isBreak(tail[tail.length - 1], fresh[0], Math.min(p._gnd ?? Infinity, groundAlt(fresh)))) { segs = segs.concat([tail]); tail = fresh; }
    else tail = tail.concat(fresh);
    return { id: p.pubId, name: p.name, sn: (p.sn || code2(p.name)).slice(0, 3), glider: p.glider, lat: p.lat, lon: p.lon, alt: p.alt, vario: p.vario,
      // the pilot's measured wind (m/s towards east, north; seconds old), for the wind arrow: up to 30 min old
      ...(p.w && now - p.w[2] < 1800 ? { w: [p.w[0], p.w[1], Math.round(now - p.w[2])] } : {}),
      spd: p.spd, trk: p.trk, t: Math.round(p.last), st: p.st === "landed" ? "landed" : now - p.last > STALE_S ? "nosignal" : "flying", landedAt: Math.round(p.landedAt || 0), ...flightStats(p),
      fn: fresh.length,   // the last fn points of "trail" are the raw newest ones (live updates then send only those)
      trail: tail.map((q) => [q[1], q[2], q[3]]),
      segs: segs.filter((g) => g.length > 1).map((g) => g.map((q) => [q[1], q[2], q[3]])),
      // the last 90 s as recorded (every 1 or 2 s, with times): pilot view plays these a few seconds behind, smoothly
      recent: p.points.slice(-100).filter((q) => q[0] > (p.points.length ? p.points[p.points.length - 1][0] : p.last) - 90).map((q) => [q[0], q[1], q[2], q[3]]) };
  }
  /** Thermals found by pilots who are on the public map. */
  pubThermals(now) {
    for (const [k, t] of this.thermals) if (now - t.t > THERMAL_S) this.thermals.delete(k);
    return mergeThermals([...this.thermals.values()].filter((t) => { const q = this.pilots.get(t.pid); return q && q.pub; }), now);
  }
  /** Pushes a pilot's update to the viewers of their live link and, if they're on it, the public map. */
  push(id, p, added, now) {
    if (!this.state || !this.state.getWebSockets) return;
    try {
      const trk = this.state.getWebSockets("trk:" + id);
      if (trk.length) {
        const m = JSON.stringify({ t: "trk", name: p.name, glider: p.glider, last: Math.round(p.last), st: p.st || "flying", landedAt: Math.round(p.landedAt || 0), trk: p.trk || 0, spd: p.spd || 0, ...flightStats(p), points: added });
        for (const ws of trk) try { ws.send(m); } catch (e) {}
      }
      if (p.pub) {
        const pub = this.state.getWebSockets("pub");
        if (pub.length) {
          const m = JSON.stringify({ t: "pub", now: Math.round(now), pilot: this.pubEntry(p, now, true), thermals: this.pubThermals(now) });
          for (const ws of pub) try { ws.send(m); } catch (e) {}
        }
      }
    } catch (e) {}
  }
  webSocketMessage(ws, msg) { /* viewers only listen; "ping" is answered automatically */ }
  webSocketClose(ws, code) { try { ws.close(code === 1005 || code === 1006 ? 1000 : code, "bye"); } catch (e) {} }
  webSocketError(ws) { try { ws.close(1011, "error"); } catch (e) {} }

  async fetch(req) {
    const url = new URL(req.url);
    const now = Date.now() / 1000;
    for (const [id, p] of this.pilots) if (now > (p.expires || p.last + TRACK_HOURS * 3600)) {
      // the day is over where the pilot is: their flights go to the archive (if they chose it), then the day is deleted
      this.arc.archiveDay(id, p).catch(() => {});
      this.forget(id);
    }
    const ar = await this.arc.handle(req, url, now);
    if (ar) return ar;
    const ip = await this.ipa.handle(req, url, now);
    if (ip) return ip;

    // a viewer's WebSocket: ?track=<id> for a live link, else the public map
    if (url.pathname === "/api/ws") {
      if ((req.headers.get("upgrade") || "").toLowerCase() !== "websocket") return json({ error: "WebSocket only" }, 426);
      if (this.state.getWebSockets().length >= 2000) return json({ error: "busy" }, 503);
      const tr = clean(url.searchParams.get("track"), 64);
      const pair = new WebSocketPair(); const [client, server] = Object.values(pair);
      this.state.acceptWebSocket(server, [tr ? "trk:" + tr : "pub"]);
      return new Response(null, { status: 101, webSocket: client });
    }

    if (req.method === "POST" && url.pathname === "/api/pos") {
      let b;
      try { b = await req.json(); } catch { return json({ error: "bad json" }, 400); }
      const id = clean(b.id, 64);
      const lat = +b.lat, lon = +b.lon;
      if (!id || !isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return json({ error: "bad position" }, 400);
      const me = { lat, lon };
      if (b.share) {
        let p = this.pilots.get(id);
        if (!p) { p = { points: [] }; this.pilots.set(id, p); }
        p.name = clean(b.name, 40) || "Pilot"; p.glider = clean(b.glider, 40);
        p.sn = (clean(b.sn, 5) || "").slice(0, 3).toUpperCase() || code2(p.name);   // code on maps, up to 3 letters (older apps: 2)
        p.lat = lat; p.lon = lon; p.alt = Math.round(+b.alt || 0); p.vario = Math.round((+b.vario || 0) * 10) / 10;
        p.spd = Math.round(+b.spd || 0); p.trk = Math.round(+b.trk || 0); p.last = now;
        // the flight so far (apps from 0.9.51): XC distance and best closed FAI triangle (km), flight time (s)
        if (isFinite(+b.xc) && b.xc !== null) p.xc = Math.max(0, Math.round(+b.xc * 10) / 10);
        if (isFinite(+b.tri) && b.tri !== null) p.tri = Math.max(0, Math.round(+b.tri * 10) / 10);
        if (isFinite(+b.ft) && b.ft !== null && +b.ft >= 0) p.ft = Math.round(+b.ft);
        // XContest style: kind of that triangle (fai / flat), points, and the open FAI triangle if they head back now
        p.tt = b.tt === "fai" || b.tt === "flat" ? b.tt : null;
        // points: "xp" (apps from 0.9.54); 0.9.51–0.9.53 sent them as "pts", which then replaced their track batch
        const xp = b.xp != null ? b.xp : Array.isArray(b.pts) ? null : b.pts;
        p.pts = xp !== null && xp !== undefined && isFinite(+xp) ? Math.round(+xp * 10) / 10 : null;
        p.otr = isFinite(+b.otr) && b.otr !== null && +b.otr > 0 ? Math.round(+b.otr * 10) / 10 : null;
        p.oc = p.otr && isFinite(+b.oc) ? Math.round(+b.oc * 10) / 10 : null;
        // the day's best flight so far, kept apart (see flightStats): a new flight never replaces a better one
        if (p.ft != null) {
          const cur = { xc: p.xc || 0, tri: p.tri || 0, ft: p.ft, ...(p.tt ? { tt: p.tt } : {}), ...(p.pts != null ? { pts: p.pts } : {}) };
          if (realFlight(cur) && (!p.best || flightScore(cur) >= flightScore(p.best))) p.best = cur;
        }
        // the pilot's measured wind [east, north (m/s it blows towards), age s, height m] (apps from 0.9.49): nearby
        // phones use it to find where winds meet (convergence). Kept with the time it was measured.
        const w = Array.isArray(b.w) ? b.w.map(Number) : null;
        p.w = w && w.length >= 4 && w.every(isFinite) && Math.abs(w[0]) < 40 && Math.abs(w[1]) < 40 && w[2] >= 0 && w[2] <= 1800
          ? [Math.round(w[0] * 10) / 10, Math.round(w[1] * 10) / 10, now - w[2], Math.round(w[3])] : null;
        // Status: "landed" comes once, with the landing position, when the flight ends
        const wasLanded = p.st === "landed";
        p.st = b.st === "landed" ? "landed" : "flying";
        // The whole day's track is kept (until the pilot's local midnight): a new flight is added to it,
        // not started afresh, so a later drive or a second flight never wipes the first. Pages draw a
        // break wherever the points stop for over 5 minutes (on the ground between flights).
        // Kept until midnight where the pilot is (tz = phone's UTC offset in minutes; India if not sent)
        p.tz = Math.max(-720, Math.min(840, Math.round(isFinite(+b.tz) && b.tz !== undefined ? +b.tz : 330)));
        p.expires = nextMidnight(now, p.tz);
        if (p.st === "landed" && !wasLanded) p.landedAt = now;
        if (p.st === "flying") p.landedAt = 0;
        // Public map: only while the pilot keeps "Show me on the public SkyNav map" switched on
        p.pub = b.pub === true;
        // Flight archive (apps from 0.9.57, only when the pilot chose it): "pub" public, "me" only me, "off". Older apps
        // send nothing: their flights aren't kept
        p.arc = b.arc === "pub" || b.arc === "me" ? b.arc : null;
        if (typeof b.cls === "string") p.cls = b.cls.slice(0, 10);   // the wing's class (A … D, CCC), for the archive
        // the phone's private key (apps from 0.9.57): the first one is kept; a different one later isn't this phone
        if (b.ak && p._ak !== b.ak) p._akOk = await this.arc.checkKey(id, b.ak, p.name);
        if (b.ak) p._ak = b.ak;
        if (p._akOk === false) p.arc = null;
        if (!p.pubId) p.pubId = crypto.randomUUID().slice(0, 8);
        // Batched track: points every ~2 s, each with its age in seconds ("pts", newer apps); else just this fix
        let lastT = p.points.length ? p.points[p.points.length - 1][0] : 0;
        const before = lastT;
        // after a gap in signal: newer apps send the backlog oldest first in parts ("more" = not the newest yet), older
        // ones all at once (up to an hour)
        const batch = Array.isArray(b.pts) ? b.pts.slice(-4000) : [];
        // Point times: the phone's own time of its newest fix ("t") minus each point's age, so a slow network or a
        // queued request doesn't shift a batch (that made batches overlap, get dropped and jump). The server's clock
        // only when the phone's is far off or not sent.
        const base = isFinite(+b.t) && Math.abs(+b.t - now) < 300 ? +b.t : now;
        for (const q of batch) {
          if (!Array.isArray(q) || q.length < 5) continue;
          const t = Math.round((base - Math.min(Math.max(+q[0] || 0, 0), 4.5 * 3600)) * 10) / 10;   // 0.1 s: newer apps send ages to 0.1 s
          const qa = +q[1], qo = +q[2];
          if (t <= lastT || !isFinite(qa) || !isFinite(qo) || Math.abs(qa) > 90 || Math.abs(qo) > 180) continue;
          p.points.push([t, +qa.toFixed(5), +qo.toFixed(5), Math.round(+q[3] || 0), Math.round((+q[4] || 0) * 10) / 10]);
          lastT = t;
        }
        const tNow = Math.round(base * 10) / 10;
        // the current position closes the batch, unless more of a backlog is still coming (its points are older and
        // would then all be dropped as out of order)
        if (b.more !== true && (!p.points.length || p.points[p.points.length - 1][0] < tNow))
          p.points.push([tNow, +lat.toFixed(5), +lon.toFixed(5), p.alt, p.vario]);
        if (p.points.length > MAX_POINTS) { p.points.splice(0, p.points.length - MAX_POINTS); p._saved = -2; p._trail = null; }
        if ((p.st === "landed" && !wasLanded) || now - (p.savedAt || 0) >= SAVE_S) { p.savedAt = now; this.save(id, p); }
        // landed: the flight goes to the archive now (again at midnight, with anything added later)
        if (p.st === "landed" && !wasLanded) this.arc.archiveDay(id, p).catch(() => {});
        // Live thermals from this pilot: {k: thermal key, lat, lon, avg, lo, hi (m), age (s since last climbed)}
        if (Array.isArray(b.th)) for (const r of b.th.slice(-5)) {
          const tl = +r.lat, to = +r.lon, avg = +r.avg;
          // L lift bands (straight-line lift held for a minute) can have about zero climb
          const kdIn = r.kd === "T" || r.kd === "L" ? r.kd : null;
          if (!isFinite(tl) || !isFinite(to) || Math.abs(tl) > 90 || Math.abs(to) > 180 || !(avg > 0 || (kdIn === "L" && avg >= -0.5)) || km(me, { lat: tl, lon: to }) > 20) continue;
          this.thermals.set(id + ":" + (Math.round(+r.k) || 0), { pid: id, lat: +tl.toFixed(5), lon: +to.toFixed(5),
            avg: Math.min(10, Math.round(avg * 10) / 10), lo: Math.round(+r.lo || 0), hi: Math.round(+r.hi || 0),
            // T thermal / L lift as the app classed it (turns counted; apps from 0.9.51); older apps: worked out in mergeThermals
            kd: kdIn, tn: isFinite(+r.tn) && r.tn !== null ? Math.round(+r.tn * 10) / 10 : null,
            // the core's height, where lat/lon are (the turn that climbed best; apps from 0.9.50), else the middle
            ca: isFinite(+r.ca) && r.ca !== null && +r.ca > 0 ? Math.round(+r.ca) : null,
            // the reporting pilot's wind while climbing it (m/s it blows towards; apps from 0.9.47): places the core right when the wind changes
            we: isFinite(+r.we) && r.we !== null && Math.abs(+r.we) < 40 ? Math.round(+r.we * 10) / 10 : null,
            wn: isFinite(+r.wn) && r.wn !== null && Math.abs(+r.wn) < 40 ? Math.round(+r.wn * 10) / 10 : null,
            t: now - Math.min(Math.max(+r.age || 0, 0), 900) });
          this.thermalsDirty = true;
        }
        // viewers get the new points straight away
        const added = []; for (let i = p.points.length - 1; i >= 0 && p.points[i][0] > before; i--) added.unshift(p.points[i]);
        this.push(id, p, added, now);
      }
      for (const [k, t] of this.thermals) if (now - t.t > THERMAL_S) this.thermals.delete(k);
      const pilots = [];
      for (const [pid, p] of this.pilots) {
        if (pid === id || now - p.last > STALE_S || p.st === "landed") continue;
        if (km(me, p) <= NEAR_KM) pilots.push({ id: pid.slice(0, 8), name: p.name, sn: (p.sn || code2(p.name)).slice(0, 3), glider: p.glider, lat: p.lat, lon: p.lon, alt: p.alt, vario: p.vario, trk: p.trk, t: Math.round(p.last),
          ...(p.w ? { w: [p.w[0], p.w[1], Math.max(0, Math.round(now - p.w[2])), p.w[3]] } : {}) });
      }
      const thermals = mergeThermals([...this.thermals.values()].filter((t) => t.pid !== id && km(me, t) <= NEAR_KM), now);
      // fast: someone is watching this pilot right now (their live link, or the public map with them on it): the app
      // then sends every 5 s instead of 10 s, so the live view is only ~6 s behind; otherwise it saves battery
      const pw = this.pilots.get(id);
      const fast = !!(pw && b.share && (this.state.getWebSockets("trk:" + id).length || now - (pw.watchedAt || 0) < 30 ||
        (pw.pub && (this.state.getWebSockets("pub").length || now - (this.pubWatchedAt || 0) < 30))));
      // Other Pilots layer on ("op", apps from 0.9.50): paragliders and hang gliders from OGN near you
      let others;
      // ("op":"all": everywhere OGN hears one, nearest first, for testing)
      if (b.op === true || b.op === "all") {
        const wu = (p) => { try { this.state.waitUntil(p); } catch (e) {} };
        try { others = b.op === "all" ? await this.others.everywhere(lat, lon, now, wu, pilots) : await this.others.near(lat, lon, now, wu, pilots); }
        catch (e) { others = []; }
      }
      // Air traffic layer on ("at", apps from 0.9.52): aircraft with ADS-B within 50 km (adsb.lol, airplanes.live and adsb.fi, combined)
      let traffic;
      if (b.at === true) {
        const wu = (p) => { try { this.state.waitUntil(p); } catch (e) {} };
        try { traffic = await this.traffic.near(lat, lon, now, wu); } catch (e) { traffic = []; }
      }
      return json({ pilots, thermals, fast, ...(others ? { others } : {}), ...(traffic ? { traffic } : {}) });
    }

    // Air traffic only, for a position that isn't stored or shared (the app's demo flight, with the layer on)
    if (req.method === "GET" && url.pathname === "/api/traffic") {
      const lat = +url.searchParams.get("lat"), lon = +url.searchParams.get("lon");
      if (!isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return json({ traffic: [] });
      const wu = (p) => { try { this.state.waitUntil(p); } catch (e) {} };
      let traffic = [];
      try { traffic = await this.traffic.near(lat, lon, now, wu); } catch (e) {}
      if (url.searchParams.get("debug")) return json({ traffic, debug: this.traffic.status(lat, lon, now) });
      return json({ traffic });
    }

    if (req.method === "GET" && url.pathname === "/api/public") {
      this.pubWatchedAt = now;   // someone has the public map open (without a WebSocket it asks every 10 s)
      const pilots = [];
      for (const [, p] of this.pilots) {
        // Pilots who chose the public map stay on it until their local midnight: flying, landed, or
        // "no signal" when updates stopped without a landing
        if (!p.pub || now > (p.expires || p.last + LANDED_S)) continue;
        pilots.push(this.pubEntry(p, now));
      }
      const thermals = this.pubThermals(now);
      return json({ now: Math.round(now), pilots, thermals });
    }

    // the public map's full-detail track for the pilot you tap (every point as recorded; the overview is simplified).
    // By the public id, and only while the pilot is on the public map. ?since=T: only the newer points.
    if (req.method === "GET" && url.pathname.startsWith("/api/ptrack/")) {
      const id = clean(url.pathname.slice(12), 16);
      let p = null;
      for (const [, q] of this.pilots) if (q.pubId === id && q.pub && now <= (q.expires || q.last + LANDED_S)) { p = q; break; }
      if (!p) return json({ error: "not on the public map" }, 404);
      const since = +url.searchParams.get("since") || 0;
      const pts = (since > 0 ? p.points.filter((q) => q[0] > since) : p.points).map((q) => [q[0], q[1], q[2], q[3]]);
      return json({ points: pts });
    }

    if (req.method === "GET" && url.pathname.startsWith("/api/track/")) {
      const p = this.pilots.get(clean(url.pathname.slice(11), 64));
      if (!p) return json({ error: "not flying" }, 404);
      p.watchedAt = now;   // someone has this pilot's live link open
      // ?since=T: only points newer than T (the live page fetches the whole track once, then just the new part)
      const since = +url.searchParams.get("since") || 0;
      const pts = since > 0 ? p.points.filter((q) => q[0] > since) : p.points;
      return json({ name: p.name, glider: p.glider, last: Math.round(p.last), st: p.st || "flying",
        landedAt: Math.round(p.landedAt || 0), trk: p.trk || 0, spd: p.spd || 0, ...flightStats(p), points: pts,
        ...(p.w && now - p.w[2] < 1800 ? { w: [p.w[0], p.w[1], Math.round(now - p.w[2])] } : {}) });
    }
    return json({ error: "not found" }, 404);
  }
}

// ---------------------------------------------------------------------------------------------
// Map-style switcher shared by the live pages: Streets / Light / Terrain / Topo / Satellite.
// All free, no keys. The chosen style is remembered in the browser. After a switch the page's own
// layers are added again by its addOverlays() (called on every 'style.load').
const LIVE_WS = `
// Live updates: one WebSocket to the server, which pushes each position as it arrives. If it can't
// connect (or drops), the page goes back to asking every 10 s and keeps trying to reconnect.
function liveSocket(q,onMsg,onState){
  let retry=2000,ping=null;
  function open(){
    let ws; try{ ws=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/api/ws'+q); }catch(e){ onState(false); return; }
    ws.onopen=()=>{ retry=2000; onState(true); ping=setInterval(()=>{ try{ ws.send('ping'); }catch(e){} },30000); };
    ws.onmessage=e=>{ if(e.data==='pong') return; let m; try{ m=JSON.parse(e.data); }catch(x){ return; } onMsg(m); };
    ws.onclose=()=>{ clearInterval(ping); onState(false); setTimeout(open,retry); retry=Math.min(retry*2,60000); };
  }
  if('WebSocket' in window) open(); else onState(false);
}
`;

// "XC 23.4 km · △ 18.2 km · 1:42": the flight so far (empty for apps before 0.9.51); while flying the time keeps
// counting from the last update
const WIND_JS = `
// Wind arrow on the map, like a weather vane seen from above: points where the wind blows to, turned with the map;
// under it where it comes from and how strong ("NE · 8 km/h") and whose wind or how old. Where it sits: window.WIND_AT
// (a page's own place, e.g. the replay's bottom right corner), else the left of the map. Drag it anywhere; it stays
// there on this page (double-click puts it back). It's under panels such as Insights, never drawn over them.
function windBox(){ let el=document.getElementById('windbox'); if(el) return el;
  el=document.createElement('div'); el.id='windbox';
  el.style.cssText='position:absolute;'+(window.WIND_AT||'left:12px;top:50%;transform:translateY(-50%)')+';z-index:2;display:none;cursor:move;touch-action:none;user-select:none;text-align:center;font:700 14px system-ui,sans-serif;color:#fff;text-shadow:0 1px 3px #000,0 0 6px #000a;min-width:90px';
  el.title='Drag to move · double-click to put it back';
  // a 3D arrow (cylinder shaft, cone head), shaded, drawn on a canvas: seen from above on a flat map, lying on the
  // ground and tilted with the map in 3D
  el.innerHTML='<canvas id="windcv" style="width:78px;height:78px;display:block;margin:0 auto"></canvas><div id="windtx"></div>';
  document.body.appendChild(el);
  const key='skyWindPos:'+location.pathname.split('/')[1];
  let pos={x:0,y:0};
  try{ pos=JSON.parse(localStorage.getItem(key))||pos; }catch(x){}
  const put=()=>{ el.style.translate=pos.x+'px '+pos.y+'px'; };
  put();
  let drag=null;
  el.addEventListener('pointerdown',e=>{ drag={sx:e.clientX,sy:e.clientY,x:pos.x,y:pos.y}; el.setPointerCapture(e.pointerId); e.preventDefault(); e.stopPropagation(); });
  el.addEventListener('pointermove',e=>{ if(!drag) return;
    pos={x:drag.x+e.clientX-drag.sx, y:drag.y+e.clientY-drag.sy};
    // keep it on the map (not under Insights or off the screen)
    put(); const r=el.getBoundingClientRect(), m=(document.getElementById('map')||document.body).getBoundingClientRect();
    const L=Math.max(0,m.left), T=Math.max(0,m.top), W=Math.min(innerWidth,m.right), H=Math.min(innerHeight,m.bottom);
    if(r.right>W) pos.x-=r.right-W; if(r.left<L) pos.x+=L-r.left; if(r.bottom>H) pos.y-=r.bottom-H; if(r.top<T) pos.y+=T-r.top;
    put(); });
  const end=()=>{ if(!drag) return; drag=null; try{ localStorage.setItem(key,JSON.stringify(pos)); }catch(x){} };
  el.addEventListener('pointerup',end); el.addEventListener('pointercancel',end);
  el.addEventListener('dblclick',()=>{ pos={x:0,y:0}; put(); try{ localStorage.removeItem(key); }catch(x){} });
  return el; }
let WIND=null;
/** e, n: m/s the wind blows towards (east, north); label: whose wind or how old. null hides it. */
function setWind(e,n,label){ WIND=(e==null||!isFinite(e)||!isFinite(n))?null:{e:e,n:n,label:label||''}; drawWind(); }
function drawWind(){ const el=windBox(); if(!WIND){ el.style.display='none'; return; }
  const sp=Math.hypot(WIND.e,WIND.n)*3.6, to=(Math.atan2(WIND.e,WIND.n)*180/Math.PI+360)%360, from=(to+180)%360;
  let b=0; try{ b=map.getBearing(); }catch(x){}
  el.style.display='block';
  let pt=0; try{ pt=map.getPitch(); }catch(x){}
  const cv=document.getElementById('windcv'); cv.style.visibility=sp<2?'hidden':'';
  if(sp>=2) arrow3d(cv,to-b,pt);
  const C=['N','NE','E','SE','S','SW','W','NW'][Math.round(from/45)%8];
  document.getElementById('windtx').innerHTML=(sp<2?'Calm':C+' · '+sp.toFixed(sp<10?1:0)+' km/h')+(WIND.label?'<br><span style="font-weight:500;font-size:11px">'+WIND.label+'</span>':'')+
    (window.CBTXT?'<br><span style="font-weight:600;font-size:12px">☁ '+window.CBTXT+'</span>':'');
}
// The 3D arrow: a mesh (cylinder + cone along +y, lying on the ground), turned by a (degrees, clockwise on screen) and
// seen with the map's pitch (0 = from straight above); faces sorted back to front and lit from the upper left.
let ARROW_MESH=null;
function arrowMesh(){ if(ARROW_MESH) return ARROW_MESH;
  const N=22, R=5.5, Y0=-27, Y1=3, RC=13, YT=30, Z=RC, F=[];
  const ring=(y,r)=>{ const o=[]; for(let i=0;i<N;i++){ const t=i/N*2*Math.PI; o.push([r*Math.cos(t),y,Z+r*Math.sin(t)]); } return o; };
  const a=ring(Y0,R), b=ring(Y1,R), c=ring(Y1,RC);
  const cs=RC/(YT-Y1);   // the cone's slope: its sides face outwards and a little forwards
  for(let i=0;i<N;i++){ const j=(i+1)%N, t=(i+0.5)/N*2*Math.PI, ct=Math.cos(t), st=Math.sin(t), l=Math.hypot(1,cs);
    F.push({p:[a[i],a[j],b[j],b[i]],c:0,n:[ct,0,st]});                       // shaft
    F.push({p:[c[i],c[j],[0,YT,Z]],c:1,n:[ct/l,cs/l,st/l]});                    // cone
  }
  F.push({p:a,c:0,n:[0,-1,0]}); F.push({p:c,c:2,n:[0,-1,0]});                 // shaft end, back of the cone
  F.forEach(f=>{ f.m=f.p.reduce((s,q)=>[s[0]+q[0]/f.p.length,s[1]+q[1]/f.p.length,s[2]+q[2]/f.p.length],[0,0,0]); });
  return ARROW_MESH=F; }
function arrow3d(cv,aDeg,pDeg){
  const dpr=Math.min(3,window.devicePixelRatio||1), S=78; if(cv.width!==S*dpr){ cv.width=cv.height=S*dpr; }
  const g=cv.getContext('2d'); g.setTransform(dpr,0,0,dpr,0,0); g.clearRect(0,0,S,S);
  const a=aDeg*Math.PI/180, p=Math.min(75,Math.max(0,pDeg))*Math.PI/180, ca=Math.cos(a), sa=Math.sin(a), cp=Math.cos(p), sp=Math.sin(p);
  const k=1.05, D=220, cx=S/2, cy=S/2+5*Math.sin(p);
  const rot=q=>[q[0]*ca+q[1]*sa,-q[0]*sa+q[1]*ca,q[2]];
  const view=q=>{ const r=rot(q), d=r[1]*sp-r[2]*cp, f=D/(D+d); return [cx+r[0]*f*k, cy-(r[1]*cp+r[2]*sp)*f*k, d]; };
  const L=[-0.45,0.55,0.70], ll=Math.hypot(...L); const Lv=L.map(v=>v/ll);
  const faces=arrowMesh().map(f=>{ const n=rot(f.n), nv=[n[0], n[1]*cp+n[2]*sp, -n[1]*sp+n[2]*cp];
      return { pts:f.p.map(view), nv, c:f.c, d:view(f.m)[2] }; })
    .filter(f=>f.nv[2]>-0.02).sort((x,y)=>y.d-x.d);
  // soft shadow on the ground under the arrow (3D only)
  if(p>0.05){ g.save(); g.globalAlpha=0.18*Math.sin(p); g.fillStyle='#000'; g.beginPath();
    [[0,-27,0],[5,-27,0],[5,3,0],[13,3,0],[0,30,0],[-13,3,0],[-5,3,0],[-5,-27,0]].map(view).forEach((v,i)=>i?g.lineTo(v[0]+2,v[1]+3):g.moveTo(v[0]+2,v[1]+3));
    g.closePath(); g.fill(); g.restore(); }
  const base=[[142,230,207],[120,222,196],[0,110,92]];
  faces.forEach(f=>{ const dl=Math.max(0,f.nv[0]*Lv[0]+f.nv[1]*Lv[1]+f.nv[2]*Lv[2]), b=base[f.c];
    const sh=0.38+0.62*dl, spec=Math.pow(Math.max(0,dl),18)*60;
    const col='rgb('+b.map(v=>Math.min(255,Math.round(v*sh+spec))).join(',')+')';
    g.beginPath(); f.pts.forEach((v,i)=>i?g.lineTo(v[0],v[1]):g.moveTo(v[0],v[1])); g.closePath();
    g.fillStyle=col; g.strokeStyle=col; g.lineWidth=0.6; g.fill(); g.stroke(); });
  // a thin dark outline round the whole arrow, so it reads on any map
  g.globalCompositeOperation='destination-over'; g.shadowColor='rgba(0,40,30,.85)'; g.shadowBlur=2.5; g.drawImage(cv,0,0,S,S); g.shadowBlur=0;
  g.globalCompositeOperation='source-over'; }
function windAgo(s){ return s<90?'now':Math.round(s/60)+' min ago'; }
`;
const FLIGHT_STATS_JS = `
function flightStatsTxt(d){
  if(d.ft==null) return '';
  // only real flights: at least 5 minutes in the air and 1 km of XC distance (not a hop, a walk, or a phone on the
  // ground); triangles and open triangles under 1 km aren't worth a line either
  if(d.ft<300 || !(d.xc>=1)) return '';
  if(!(d.tri>=1)) d=Object.assign({},d,{tri:0});
  if(!(d.otr>=1)) d=Object.assign({},d,{otr:0});
  var ft=d.ft+(d.st==='flying'&&d.last?Math.max(0,Math.min(600,Date.now()/1000-(d.last||d.t))):0);
  ft=Math.round(ft/60); var h=Math.floor(ft/60), m=ft%60;
  // as XContest shows them: free flight, FAI triangle (▲), flat triangle (△), and the open (not yet closed) FAI
  // triangle if the pilot heads back now
  var a=[], triBest=d.tri>0 && d.tri*(d.tt==='flat'?1.2:1.4)>=(d.xc||0);   // the one that scores more leads
  if(triBest) a.push((d.tt==='flat'?'△ flat ':'▲ FAI ')+d.tri.toFixed(1)+' km');
  else if(d.xc>0) a.push('Free '+d.xc.toFixed(1)+' km');
  if(d.pts>0) a.push(d.pts.toFixed(1)+' pts');
  a.push('⏱ '+h+':'+(m<10?'0':'')+m);
  var t=(d.srv?'≈ ':'')+a.join(' · ');   // ≈: worked out on the server from the track (older apps)
  if(d.tri>0&&d.xc>0) t+='<br><span style="font-weight:400">'+(triBest?'Free '+d.xc.toFixed(1):(d.tt==='flat'?'△ flat ':'▲ FAI ')+d.tri.toFixed(1))+' km</span>';
  if(d.otr>0) t+=(d.tri>0?' · ':'<br>')+'<span style="font-weight:400;color:#7b2fb5">▲ open '+d.otr.toFixed(1)+' km, '+(d.oc!=null?d.oc.toFixed(1):'?')+' km to close</span>';
  return t;
}
`;
const STYLE_CSS = `/* panels, banners and menus over the map: see-through (50% by default; the replay's See-through slider sets it) */
:root{--op:.5}
#styles,#info,#panel,#setpop{background:rgba(255,255,255,var(--op,.5))!important;text-shadow:0 0 3px #fff,0 0 2px #fff}
#styles select,#styles button:not(.on){background:transparent}
#styles{position:absolute;right:10px;bottom:30px;display:flex;gap:4px;background:#fff;padding:4px;border-radius:9px;box-shadow:0 1px 5px #0003;font:13px system-ui,sans-serif}
#styles button{border:0;background:none;padding:5px 8px;border-radius:6px;cursor:pointer;color:#142235}
#styles button.on{background:#142235;color:#fff}
#styles{align-items:center}
#styles select{border:0;background:none;font:inherit;color:#142235;padding:5px 4px;cursor:pointer;font-weight:600}
.cardbar{position:absolute;top:4px;right:4px;display:flex;gap:2px;align-items:center;z-index:2}
.cardbar .cg{cursor:move;touch-action:none;user-select:none;color:#5a6b7f;font-size:17px;padding:2px 6px}
.cardbar .co{border:0;background:none;cursor:pointer;color:#142235;font:19px/1 system-ui,sans-serif;padding:2px 6px}
.cardbar .cm{border:0;background:none;cursor:pointer;color:#142235;font:700 20px/1 system-ui,sans-serif;padding:2px 8px}
.cardchip{display:none;position:absolute;left:10px;top:10px;z-index:6;width:38px;height:38px;border-radius:19px;border:0;background:rgba(255,255,255,var(--op,.5));color:#142235;font:18px system-ui,sans-serif;box-shadow:0 1px 5px #0003;cursor:pointer}
body.pv .cardchip{z-index:6}
.cr{display:none;width:calc(100% - 170px);max-width:260px;margin:2px 0 6px}.cr.on{display:block}
@media (max-width:600px){
 #styles{font-size:13px;padding:3px;gap:2px}
 #styles button{padding:6px 8px;flex:none}
 .maplibregl-ctrl-zoom-in,.maplibregl-ctrl-zoom-out{display:none!important}
 .maplibregl-ctrl-top-right{top:auto;bottom:74px}
 #pvexit{left:8px!important;right:8px;transform:none!important;bottom:14px!important;font-size:13px!important;padding:5px 6px 5px 12px!important}
 #pvexit select{flex:1;min-width:0;max-width:none!important}
}`;
const STYLE_DEFS = `
// Pilot view gestures (replay and live map): one finger or the mouse drags the view around the glider
// (sideways = around, up/down = higher/lower), two fingers pinch and the mouse wheel zoom. MapLibre's own
// gestures are switched off meanwhile (mapGestures(false)), since pilot view sets the camera every frame.
function mapGestures(on){ ['dragPan','dragRotate','scrollZoom','touchZoomRotate','touchPitch','doubleClickZoom','boxZoom'].forEach(function(h){ try{ if(map[h]) on?map[h].enable():map[h].disable(); }catch(e){} }); }
function orbitGestures(active, change, onMap){
  var c=(onMap||map).getCanvasContainer(), pts={}, last=null;
  function st(){ var k=Object.keys(pts); if(k.length===1){ var p=pts[k[0]]; return {x:p.x,y:p.y,n:1}; }
    if(k.length>=2){ var a=pts[k[0]],b=pts[k[1]]; return {n:2,d:Math.max(1,Math.hypot(a.x-b.x,a.y-b.y))}; } return null; }
  c.addEventListener('pointerdown',function(e){ if(!active()) return; pts[e.pointerId]={x:e.clientX,y:e.clientY}; try{ c.setPointerCapture(e.pointerId); }catch(x){} last=st(); e.preventDefault(); },true);
  c.addEventListener('pointermove',function(e){ if(!active()||!pts[e.pointerId]) return; pts[e.pointerId]={x:e.clientX,y:e.clientY};
    var s=st(); if(s&&last&&s.n===last.n){ if(s.n===1) change(s.x-last.x,s.y-last.y,1); else change(0,0,last.d/s.d); } last=s; e.preventDefault(); },true);
  var up=function(e){ delete pts[e.pointerId]; last=st(); };
  c.addEventListener('pointerup',up,true); c.addEventListener('pointercancel',up,true);
  c.addEventListener('wheel',function(e){ if(!active()) return; e.preventDefault(); e.stopPropagation(); change(0,0,Math.exp(e.deltaY*0.0015)); },{passive:false,capture:true});
}
// Phones draw at up to 3× their screen size; 2× still looks sharp and needs less than half the graphics memory
// (iPhones stop a page's map graphics when it uses too much, and the map goes white)
const MAP_DPR=Math.min(window.devicePixelRatio||1,2);
// A short red note at the top when the map can't draw (tap it to hide): says why instead of a white page
function mapWarn(t){ let w=document.getElementById('mapwarn'); if(!w){ w=document.createElement('div'); w.id='mapwarn';
  w.style.cssText='position:fixed;left:50%;top:56px;transform:translateX(-50%);max-width:calc(100% - 24px);z-index:50;background:#fff;color:#b00020;border:1px solid #f1c0c8;border-radius:10px;padding:8px 12px;font:13px system-ui,sans-serif;box-shadow:0 2px 8px #0003';
  w.onclick=()=>w.remove(); document.body.appendChild(w); } w.textContent=t; }
(function(){ try{ const c=document.createElement('canvas'); if(!(c.getContext('webgl2')||c.getContext('webgl')))
  setTimeout(()=>mapWarn('This browser has map graphics (WebGL) switched off, so the map stays empty. On iPhone: Settings → Privacy & Security → Lockdown Mode makes Safari do this; a content blocker can too.'),300); }catch(e){} })();
window.addEventListener('error',e=>{ if(e&&e.message&&!/ResizeObserver/.test(e.message)) mapWarn('Page error: '+e.message+' (a screenshot of this helps)'); });
const OFM='https://tiles.openfreemap.org';
function rasterStyle(tiles,attr,max){return {version:8,glyphs:OFM+'/fonts/{fontstack}/{range}.pbf',
  sources:{r:{type:'raster',tiles:tiles,tileSize:256,maxzoom:max,attribution:attr}},layers:[{id:'r',type:'raster',source:'r'}]};}
// Satellite: MapTiler (sharp, ~1 m) when the server has a MAPTILER_KEY; otherwise, or when MapTiler refuses
// (key limit used up, wrong domain), Sentinel-2 cloudless (free, ~10 m, sharp only to zoom 14)
const SENTINEL=rasterStyle(['https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2020_3857/default/g/{z}/{y}/{x}.jpg'],
  'Sentinel-2 cloudless – s2maps.eu by EOX IT Services GmbH (contains modified Copernicus Sentinel data 2020)',14);
const STYLES={
  streets:{label:'Streets',style:OFM+'/styles/liberty'},
  light:{label:'Light',style:OFM+'/styles/positron'},
  terrain:{label:'Terrain',style:OFM+'/styles/liberty',relief:true},
  topo:{label:'Topo',style:rasterStyle(['https://tile.opentopomap.org/{z}/{x}/{y}.png'],
    'Map © OpenTopoMap (CC-BY-SA), © OpenStreetMap contributors',17)},
  satellite:{label:'Satellite',style:MTK
    ? rasterStyle(['https://api.maptiler.com/maps/satellite/256/{z}/{x}/{y}.jpg?key='+MTK],'© MapTiler © OpenStreetMap contributors',20)
    : SENTINEL},
};
let styleKey='streets'; try{ if(STYLES[localStorage.getItem('skynavStyle')]) styleKey=localStorage.getItem('skynavStyle'); }catch(e){}
// Pilot icons drawn on a canvas (no image files): a small paraglider for flying, a walking person
// for landed. Added as SDF images so each pilot's colour can be applied with icon-color.
function pilotIcons(){
  const mk=(draw)=>{const c=document.createElement('canvas');c.width=c.height=48;const g=c.getContext('2d');
    g.strokeStyle=g.fillStyle='#000';g.lineCap='round';g.lineJoin='round';draw(g);return g.getImageData(0,0,48,48);};
  const glider=mk(g=>{g.lineWidth=7;g.beginPath();g.arc(24,30,19,Math.PI*1.12,Math.PI*1.88);g.stroke();
    g.lineWidth=2.2;g.beginPath();g.moveTo(8,22);g.lineTo(24,40);g.moveTo(40,22);g.lineTo(24,40);g.stroke();
    g.beginPath();g.arc(24,41,4.5,0,7);g.fill();});
  const walker=mk(g=>{g.beginPath();g.arc(25,9,5.5,0,7);g.fill();g.lineWidth=5.5;g.beginPath();
    g.moveTo(24,17);g.lineTo(22,30);g.lineTo(15,43);g.moveTo(22,30);g.lineTo(30,42);
    g.moveTo(23,20);g.lineTo(14,28);g.moveTo(24,20);g.lineTo(33,27);g.stroke();});
  if(!map.hasImage('glider')) map.addImage('glider',glider,{sdf:true});
  if(!map.hasImage('walker')) map.addImage('walker',walker,{sdf:true});
}
// Terrain: hill shading plus contour lines, both made in the browser from the same free elevation tiles
// (contours by maplibre-contour; without that script the map still gets the shading)
let demSrc=null;
function addRelief(m,key){
  m=m||map; key=key||styleKey;
  if(!STYLES[key].relief||m.getSource('dem')) return;
  const DEM='https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png';
  if(!demSrc&&window.mlcontour){ try{ demSrc=new mlcontour.DemSource({url:DEM,encoding:'terrarium',maxzoom:13,worker:true}); demSrc.setupMaplibre(maplibregl);}catch(e){demSrc=null;} }
  m.addSource('dem',{type:'raster-dem',tiles:[demSrc?demSrc.sharedDemProtocolUrl:DEM],encoding:'terrarium',tileSize:256,maxzoom:13,
    attribution:'Elevation: Mapzen/AWS Terrain Tiles'});
  const firstSymbol=(m.getStyle().layers.find(l=>l.type==='symbol')||{}).id;
  m.addLayer({id:'relief',type:'hillshade',source:'dem',paint:{'hillshade-exaggeration':0.6,'hillshade-shadow-color':'#3a3020'}},firstSymbol);
  if(!demSrc) return;
  m.addSource('contours',{type:'vector',maxzoom:15,tiles:[demSrc.contourProtocolUrl({multiplier:1,
    thresholds:{9:[200,1000],10:[100,500],11:[50,250],12:[50,250],13:[20,100],14:[10,50]},
    elevationKey:'ele',levelKey:'level',contourLayer:'contours'})]});
  m.addLayer({id:'contour-lines',type:'line',source:'contours','source-layer':'contours',
    paint:{'line-color':'#7a5c3a','line-opacity':['match',['get','level'],1,0.55,0.3],
      'line-width':['match',['get','level'],1,1.1,0.6]}},firstSymbol);
  m.addLayer({id:'contour-labels',type:'symbol',source:'contours','source-layer':'contours',filter:['>',['get','level'],0],
    layout:{'symbol-placement':'line','text-field':['concat',['number-format',['get','ele'],{}],' m'],'text-size':10,'text-font':['Noto Sans Regular']},
    paint:{'text-color':'#6b4f30','text-halo-color':'#fff','text-halo-width':1.2}},firstSymbol);
}
// 3D: real terrain under the map (same free elevation tiles), tilted. Rotate and tilt with right-drag
// or Ctrl+drag on a computer, two fingers on a phone. Kept across map-style switches.
let is3d=false;
let EXAG3D=1.3;   // ridges a little higher; the replay page uses 1 so the flight in the air lines up with the terrain
function add3d(){
  if(!is3d) return;
  if(!map.getSource('dem3d')) map.addSource('dem3d',{type:'raster-dem',tiles:['https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png'],
    encoding:'terrarium',tileSize:256,maxzoom:13});
  map.setTerrain({source:'dem3d',exaggeration:EXAG3D});
  // a sky and haze behind the hills: tilted right down, the view reaches the horizon
  try{ map.setSky({'sky-color':'#7fb7e6','horizon-color':'#dbe9f4','fog-color':'#eef3f7','sky-horizon-blend':0.6,'horizon-fog-blend':0.7,'fog-ground-blend':0.9,'atmosphere-blend':0}); }catch(e){}
}
function set3d(on){
  is3d=on;
  if(on){ add3d(); map.easeTo({pitch:72,duration:800}); }   // tilt up to 85° by dragging (two fingers / right mouse)
  else { map.setTerrain(null); map.easeTo({pitch:0,bearing:0,duration:600}); }
  if(typeof on3d==='function') on3d(on);   // page hook (replay: flight drawn in the air)
  if(typeof trackVis==='function') trackVis();
}
// Pilot view's own map style: "Same as map" (default) or any style, remembered in this browser.
// PVMAP is the open pilot-view map (set by the page), or null.
let PVMAP=null, pvStyleSel='same';
try{ const v=localStorage.getItem('skynavPvStyle'); if(v==='same'||STYLES[v]) pvStyleSel=v; }catch(e){}
function pvStyleKey(){ return pvStyleSel==='same'||!STYLES[pvStyleSel]?styleKey:pvStyleSel; }
function pvStyleSelect(){
  const sel=document.createElement('select'); sel.title='Map style in pilot view';
  const o0=document.createElement('option'); o0.value='same'; o0.textContent='Same as map'; sel.appendChild(o0);
  Object.entries(STYLES).forEach(([k,v])=>{ const o=document.createElement('option'); o.value=k; o.textContent=v.label; sel.appendChild(o); });
  sel.value=pvStyleSel;
  sel.onchange=()=>{ pvStyleSel=sel.value; try{localStorage.setItem('skynavPvStyle',pvStyleSel);}catch(e){} if(PVMAP) PVMAP.setStyle(STYLES[pvStyleKey()].style,{diff:false}); };
  return sel;
}
// a pilot-view map after each style load: hill shading and contours (Terrain style), real terrain and a sky
// a phone (touch screen, small): too little graphics memory for two maps in 3D
function pvPhone(){ try{ return matchMedia('(pointer:coarse)').matches && Math.min(innerWidth,innerHeight)<700; }catch(e){ return false; } }
function pvDecorate(m){
  // map credits folded behind the ⓘ: in a small window they would cover the view
  setTimeout(()=>{ const a=m.getContainer().querySelector('.maplibregl-ctrl-attrib'); if(a) a.classList.remove('maplibregl-compact-show'); },50);
  try{ addRelief(m,pvStyleKey()); }catch(e){}
  if(!m.getSource('dem3d')) m.addSource('dem3d',{type:'raster-dem',tiles:['https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png'],encoding:'terrarium',tileSize:256,maxzoom:13});
  m.setTerrain({source:'dem3d',exaggeration:EXAG3D});
  try{ m.setSky({'sky-color':'#7fb7e6','horizon-color':'#dbe9f4','fog-color':'#eef3f7','sky-horizon-blend':0.6,'horizon-fog-blend':0.7,'fog-ground-blend':0.9,'atmosphere-blend':0}); }catch(e){}
}
// A card on the map (pilot card, pilot list): drag it by ⠿ anywhere on the screen, ◐ makes its background
// see-through (30–100 %). Both remembered in this browser under key.
function cardTools(el,key,chipIcon){
  const bar=document.createElement('div'); bar.className='cardbar';
  bar.innerHTML='<span class="cg" title="Drag to move">⠿</span><button class="co" type="button" title="See-through">◐</button><button class="cm" type="button" title="Hide (a small button stays in the corner)">—</button>';
  const rg=document.createElement('input'); rg.type='range'; rg.min=30; rg.max=100; rg.step=5; rg.className='cr'; rg.title='How solid the card is';
  el.prepend(bar); bar.after(rg);   // the slider opens at the top of the card
  el.style.boxSizing='border-box';   // a width set by dragging includes the padding
  let st={}; try{ st=JSON.parse(localStorage.getItem(key)||'{}'); }catch(e){}
  const save=()=>{ try{ localStorage.setItem(key,JSON.stringify(st)); }catch(e){} };
  // see-through: --op for this card (the page's panels use rgba(255,255,255,var(--op)))
  const setOp=v=>{ st.op=v; rg.value=v; el.style.setProperty('--op',v/100); el.style.boxShadow=v<60?'none':''; };
  // hide: the card folds into a small round button at the top left; tap it to bring the card back (remembered)
  const chip=document.createElement('button'); chip.type='button'; chip.className='cardchip'; chip.textContent=chipIcon||'☰'; chip.title='Show the card';
  document.body.appendChild(chip);
  const setMin=on=>{ st.min=on; el.style.display=on?'none':''; chip.style.display=on?'block':'none'; if(on) el.classList.remove('force'); };
  bar.querySelector('.cm').onclick=e=>{ e.stopPropagation(); setMin(true); save(); };
  // the page's own CSS may hide the card (pilot view on a phone): the button then shows it anyway
  chip.onclick=()=>{ setMin(false); if(getComputedStyle(el).display==='none') el.classList.add('force');
    if(st.w) el.style.width=Math.min(st.w,innerWidth)+'px'; else if(parseFloat(el.style.width)<1) el.style.width='';   // undo a stuck 0 width
    save(); fit(); };
  // keep a dragged card on the screen. Not while it's hidden: a hidden card measures 0 wide, and that width stuck
  // (phones resize the page as the address bar slides), so "show the card" brought back nothing until a reload
  const fit=()=>{ if(st.l==null) return; const r=el.getBoundingClientRect(), W=innerWidth, H=innerHeight-snBT();
    if(r.width<1||getComputedStyle(el).display==='none') return;
    st.l=Math.max(0,Math.min(W-Math.min(r.width,W),st.l)); st.t=Math.max(0,Math.min(H-40,st.t));
    el.style.left=st.l+'px'; el.style.top=st.t+'px'; el.style.right='auto'; el.style.width=Math.min(r.width,W)+'px'; };
  // 50% see-through by default (2026-11): a value saved before that starts at 50% once
  if(!st.op50){ st.op=50; st.op50=1; save(); }
  setOp(st.op||50); setMin(!!st.min); if(st.l!=null){ el.style.left=st.l+'px'; el.style.top=st.t+'px'; el.style.right='auto'; if(st.w) el.style.width=st.w+'px'; fit(); }
  bar.querySelector('.co').onclick=e=>{ e.stopPropagation(); rg.classList.toggle('on'); };
  rg.oninput=()=>{ setOp(+rg.value); save(); };
  const g=bar.querySelector('.cg');
  g.addEventListener('pointerdown',e=>{ const r=el.getBoundingClientRect(), sx=e.clientX, sy=e.clientY;
    el.style.width=r.width+'px'; el.style.right='auto'; g.setPointerCapture(e.pointerId); e.preventDefault(); e.stopPropagation();
    g.onpointermove=m=>{ st.l=r.left+m.clientX-sx; st.t=r.top-snBT()+m.clientY-sy; st.w=Math.round(r.width); el.style.left=st.l+'px'; el.style.top=st.t+'px'; };
    g.onpointerup=()=>{ g.onpointermove=g.onpointerup=null; fit(); save(); }; });
  addEventListener('resize',fit);
}
function styleBar(){
  // map style as a dropdown (small on any screen) and a 3D switch next to it
  const bar=document.createElement('div'); bar.id='styles';
  const sel=document.createElement('select'); sel.title='Map style';
  Object.entries(STYLES).forEach(([k,v])=>{ const o=document.createElement('option'); o.value=k; o.textContent=v.label; sel.appendChild(o); });
  sel.value=styleKey;
  sel.onchange=()=>{ const k=sel.value; if(k===styleKey) return; styleKey=k; try{localStorage.setItem('skynavStyle',k);}catch(e){}
    map.setStyle(STYLES[k].style,{diff:false});
    if(PVMAP && pvStyleSel==='same') PVMAP.setStyle(STYLES[k].style,{diff:false}); };   // pilot view following the main map  // diff:false: Streets→Terrain is the same base style, and a diffed switch would skip 'style.load' (no relief)
  bar.appendChild(sel);
  const d3=document.createElement('button'); d3.textContent='3D'; d3.title='Tilt the map over real terrain (rotate: right-drag, Ctrl+drag or two fingers)';
  d3.onclick=()=>{ set3d(!is3d); d3.className=is3d?'on':''; };
  bar.appendChild(d3);
  document.body.appendChild(bar);
}
`;
const STYLE_HOOKS = `
map.on('style.load',()=>{ addRelief(); add3d(); pilotIcons(); addOverlays(); if(typeof trackVis==='function') trackVis(); });
// MapTiler refusing the satellite images (key limit, or this site not among the key's allowed origins: a refusal
// without CORS headers shows as no status at all): Sentinel-2 instead, for good on this page
let mtFailed=false, mtOk=false, mtErr=0;
map.on('sourcedata',e=>{ if(e.sourceId==='r'&&e.tile&&styleKey==='satellite') mtOk=true; });
map.on('error',e=>{
  const st=e&&e.error&&e.error.status;
  if(mtFailed||!MTK||styleKey!=='satellite'||e.sourceId!=='r') return;
  mtErr++;
  if(st===401||st===403||st===429||(!mtOk&&mtErr>=3)){
    mtFailed=true; STYLES.satellite.style=SENTINEL; map.setStyle(SENTINEL,{diff:false});
    console.warn('MapTiler satellite refused (status '+(st||'none')+'): using Sentinel-2. Check the allowed origins of the key at cloud.maptiler.com.');
  }
});
styleBar();
// The phone stopped the map's graphics (short of memory, often in 3D): MapLibre brings them back by itself;
// leave 3D so it doesn't happen again straight away, and say what happened
map.getCanvas().addEventListener('webglcontextlost',()=>{ mapWarn('The phone stopped the map graphics (short of memory). Redrawing in 2D…'); });
map.on('webglcontextrestored',()=>{ if(is3d){ set3d(false); const b=Array.prototype.find.call(document.querySelectorAll('#styles button'),x=>x.textContent==='3D'); if(b) b.className=''; }
  const w=document.getElementById('mapwarn'); if(w) w.textContent='Map redrawn in 2D (3D needs more memory than this phone gave the page).'; });
// Nothing drawn after 12 s: the map style itself didn't load
setTimeout(()=>{ if(!(map.style&&map.style._loaded)) mapWarn("The map isn't loading: check the connection. On iPhone, Lockdown Mode or a content blocker can stop it too."); },12000);
`;

// MapTiler key for the live pages' satellite map (Worker secret MAPTILER_KEY; letters and digits only)
function mapKey(env) {
  const k = (env && env.MAPTILER_KEY) || "";
  return /^[A-Za-z0-9]{8,64}$/.test(k) ? k : "";
}

// Next local midnight (unix seconds) after t, for a UTC offset of tzMin minutes
function nextMidnight(t, tzMin) {
  const local = t + tzMin * 60;
  return (Math.floor(local / 86400) + 1) * 86400 - tzMin * 60;
}

function livePage(id, env) {
  id = clean(id, 64);
  return `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SkyNav live</title>
<link href="/lib/maplibre-gl-4.7.1/maplibre-gl.css" rel="stylesheet">
<script src="/lib/maplibre-gl-4.7.1/maplibre-gl.js"></script>
<script src="/lib/maplibre-contour-0.1.1/index.min.js"></script>
<style>body{margin:0;font-family:system-ui,sans-serif}#map{position:absolute;inset:0}
#info{position:absolute;top:10px;left:10px;background:#fff;padding:10px 14px;border-radius:10px;box-shadow:0 1px 4px #0003;font-size:14px;line-height:1.5}
#info b{font-size:16px}#info{padding-right:58px}${STYLE_CSS}
@media (max-width:600px){#info{left:8px;right:8px;top:8px;font-size:13px;padding:8px 12px}}</style></head><body><div id="map"></div><div id="info"><div id="ib">Loading…</div></div>
<script>
const id=${JSON.stringify(id)};
const MTK=${JSON.stringify(mapKey(env))};
${STYLE_DEFS}
${FLIGHT_STATS_JS}
${WIND_JS}
const map=new maplibregl.Map({container:'map',style:STYLES[styleKey].style,center:[78,20],zoom:4,maxPitch:85,pixelRatio:MAP_DPR});
map.on('rotate',drawWind); map.on('pitch',drawWind);
map.addControl(new maplibregl.NavigationControl({visualizePitch:true}),'top-right');
let first=true,last=null,all=[];
function addOverlays(){
  map.addSource('trk',{type:'geojson',data:last?last.trk:{type:'FeatureCollection',features:[]}});
  map.addLayer({id:'trk',type:'line',source:'trk',paint:{'line-color':'#b4119b','line-width':3}});
  map.addSource('me',{type:'geojson',data:last?last.me:{type:'FeatureCollection',features:[]}});
  map.addLayer({id:'me',type:'symbol',source:'me',layout:{'icon-image':['case',['==',['get','st'],'landed'],'walker','glider'],
    'icon-size':['case',['==',['get','st'],'landed'],0.75,0.8],'icon-allow-overlap':true,'icon-ignore-placement':true,
    'icon-rotation-alignment':'viewport'},
    paint:{'icon-color':['case',['==',['get','st'],'landed'],'#2e7d32','#1f4fd1'],'icon-halo-color':'#fff','icon-halo-width':2}});
  if(is3d && window.deck){ flatVis(['trk','me'],false); draw3d(tracks3d()); }
}
${LIVE3D}
// 3D: the track in the air at the pilot's altitude
function tracks3d(){
  if(!all.length) return [];
  const l=all[all.length-1];
  const g=parts(all);
  const hb=lastD&&lastD.st==='landed'?null:hdBank(all.slice(-4).map(q=>[q[0],q[1],q[2]]));
  return g.map((q,i)=>Object.assign({path:q.map(p=>[p[2],p[1],p[3]]), vs:q.map(p=>p[4]), head:i===g.length-1?[l[2],l[1],l[3]]:null, color:[180,17,155], label:''}, i===g.length-1?Object.assign({id:'me'},hb||{}):{}));
}
function on3d(on){
  if(!on){ clear3d(); flatVis(['trk','me'],true); return; }
  ensureDeck(()=>{ if(is3d){ flatVis(['trk','me'],false); draw3d(tracks3d()); } });
}
${STYLE_HOOKS}
cardTools(document.getElementById('info'),'skynavCardLive','ℹ');
var TRK_LAYERS=['trk'], TAIL_BEFORE='me'; trackButton(()=>draw3d(tracks3d())); followButton();
function followTarget(){ if(!all.length) return null; const l=all[all.length-1]; return {id:'me',c:[l[2],l[1]]}; }
function tails(){ if(!all.length) return []; const tn=all[all.length-1][0]; return [{id:'me', pts:all.filter(q=>q[0]>tn-TAIL_S-14).map(q=>[q[0],q[1],q[2],q[3]]), col:[180,17,155], css:'#b4119b'}]; }
// play-back (smooth, a few seconds behind live): this pilot while in the air
function playList(){ return all.length>1&&!(lastD&&lastD.st==='landed')?[{id:'me',P:all.slice(-150).map(q=>[q[0],q[1],q[2],q[3]]),css:'#b4119b'}]:[]; }
var PB2D={lineSrc:'trk',pointSrc:'me',lines:()=>last&&last.trkFc,points:()=>last&&last.meFc};
${LIVE_WS}
let wsUp=false, lastD=null;
// pilot view: the latest point, with heading and speed from the last two
function pvPilot(){
  if(all.length<2) return null; const a=all[all.length-2], b=all[all.length-1], dt=Math.max(1,b[0]-a[0]);
  const dy=(b[1]-a[1])*111320, dx=(b[2]-a[2])*111320*Math.cos(b[1]*Math.PI/180);
  return {lon:b[2],lat:b[1],alt:b[3],t:b[0],trk:(Math.atan2(dx,dy)*180/Math.PI+360)%360,spd:Math.min(120,Math.hypot(dx,dy)/dt*3.6),
    pts:all.slice(-150).map(q=>[q[0],q[1],q[2],q[3]])};
}
// the day's track in parts: a break where the points stop for over 5 minutes on the ground (between flights); a
// gap in signal in the air (both sides over 150 m above the day's lowest point) up to an hour is joined across
function parts(p){ let g=Infinity; p.forEach(q=>{ if(q[3]<g) g=q[3]; });
  const brk=(a,b)=>{ const dt=b[0]-a[0]; return dt>300&&(dt>3600||!(Math.min(a[3],b[3])-g>150)); };
  const out=[]; let cur=[]; for(const q of p){ if(cur.length&&brk(cur[cur.length-1],q)){ out.push(cur); cur=[]; } cur.push(q); } if(cur.length) out.push(cur); return out; }
map.on('load',()=>{ load(); liveSocket('?track='+encodeURIComponent(id),m=>{ if(m.t==='trk') apply(m); },up=>{ wsUp=up; if(up) load(); });
  setInterval(()=>{ if(!wsUp) load(); else if(lastD) apply({...lastD,points:[]}); },10000); });
async function load(){
  const since=all.length?all[all.length-1][0]:0;
  let r; try{ r=await fetch('/api/track/'+id+(since?'?since='+since:''),{cache:'no-store'}); }catch(e){ return; }
  if(!r.ok){ if(!all.length) document.getElementById('ib').innerHTML='<b>No live track right now</b><br>Tracks appear when the pilot is flying and stay until midnight. The page updates automatically.'; return; }
  apply(await r.json());
}
function apply(d){
  const info=document.getElementById('ib');
  lastD=d;
  if(d.w) setWind(d.w[0],d.w[1],'measured '+windAgo(d.w[2])); else if(d.points&&d.points.length||!WIND) setWind(null);
  const lt=all.length?all[all.length-1][0]:0; all=all.concat(d.points.filter(q=>q[0]>lt)); const pts=all; if(!pts.length)return; const l=pts[pts.length-1];
  last={trk:{type:'Feature',properties:{pid:'me'},geometry:{type:'MultiLineString',coordinates:parts(pts).map(g=>g.map(p=>[p[2],p[1]]))}},
        me:{type:'Feature',properties:{st:d.st||'flying',trk:d.trk||0,pid:'me'},geometry:{type:'Point',coordinates:[l[2],l[1]]}}};
  last.trkFc={type:'FeatureCollection',features:[last.trk]}; last.meFc={type:'FeatureCollection',features:[last.me]};
  // in the air the play-back draws the track and the glider (a few seconds behind); only otherwise straight from the data
  if(map.getSource('trk') && !(typeof PB!=='undefined' && PB.st.me)){ map.getSource('trk').setData(last.trk); map.getSource('me').setData(last.me); }
  draw3d(tracks3d());
  const ago=Math.round(Date.now()/1000-d.last);
  const agoTxt=s=>s<60?s+' s':s<3600?Math.round(s/60)+' min':Math.floor(s/3600)+' h '+Math.round(s%3600/60)+' min';
  const landed=d.st==='landed';
  const status=landed?'<span style="color:#2e7d32;font-weight:600">● Landed</span> '+(d.landedAt?agoTxt(Math.round(Date.now()/1000-d.landedAt))+' ago':'')
    :(ago>120?'<span style="color:#b26a00;font-weight:600">● No signal</span> for '+agoTxt(ago):'<span style="color:#1f4fd1;font-weight:600">● Flying</span>');
  const fs=flightStatsTxt(d);
  info.innerHTML='<b>'+d.name+'</b>'+(d.glider?' · '+d.glider:'')+'<br>'+status+(fs?'<br><b>'+fs+'</b>':'')+
   (landed?'<br>Landing position below':'<br>Altitude '+l[3]+' m · vario '+l[4]+' m/s'+(d.spd!=null?' · '+d.spd+' km/h':''))+'<br>Updated '+agoTxt(ago)+' ago'+
   '<br><a target="_blank" href="https://www.google.com/maps/dir/?api=1&destination='+l[1]+','+l[2]+'">Directions to pilot</a>'+
   (landed?'':' · <a href="#" id="pvgo">Pilot view</a>');
  const pg=document.getElementById('pvgo');
  if(pg) pg.onclick=e=>{ e.preventDefault(); pilotView(pvPilot, d.name||'pilot'); };
  if(first){first=false;map.jumpTo({center:[l[2],l[1]],zoom:11});}
}
</script></body></html>`;
}


// ---------------------------------------------------------------------------------------------
// Privacy policy. Keep it in step with what the app actually does (service/LiveTracker.kt etc.).
// The contact address comes from CONTACT_EMAIL in wrangler.toml.
/** /delete-data: how to have your SkyNav data deleted (linked from the Google Play Data safety section). */
function deleteDataPage(env) {
  const mail = mailOf(env) || "skynav.support@gmail.com";
  return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>SkyNav – Delete your data</title>
<meta name="description" content="How to delete the data SkyNav keeps on its server: in the app, on the website or by email.">
<style>
 body{font:16px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;max-width:46rem;margin:0 auto;padding:1.5rem;color:#1d2330;background:#fff}
 h1{font-size:1.7rem;margin:.2rem 0 0} h2{font-size:1.15rem;margin-top:1.8rem} li{margin:.35em 0}
 table{border-collapse:collapse;width:100%;font-size:.95rem} td,th{border-bottom:1px solid #e3e6ec;padding:.45rem .4rem;text-align:left;vertical-align:top} th{color:#556}
 .box{background:#f3f6fb;border-radius:12px;padding:10px 16px;margin:12px 0}
 @media (prefers-color-scheme:dark){body{background:#12151b;color:#e6e9ef}td,th{border-color:#2a303b}th{color:#9aa3b2}.box{background:#1b2029}}
</style></head><body>
<div class="dd">
<h1>Delete your SkyNav data</h1>
<p><strong>SkyNav: Paragliding Navigator</strong> (Android and iPhone), by Altaf H Shaikh. SkyNav keeps very little on its server, and most of it deletes itself. This page says how to delete the rest and what happens to each kind of data.</p>

<h2>1. In the app (immediate)</h2>
<div class="box"><ol>
<li>Open SkyNav, then <strong>☰ → Settings → Flight archive</strong>.</li>
<li>Tap <strong>Delete all my flights from the server</strong> and confirm.</li>
</ol>
<p>This deletes at once every flight the server kept for you, your pilot name and the app's record on the server, and signs out every computer linked to your phone. The flight files on your phone stay; delete them in the app's Tracklogs if you want.</p>
<p>To stop sending anything from now on: <strong>Settings → Flight archive → Keep my flights: Off</strong>, and <strong>Settings → Pilots nearby &amp; live tracking</strong>: turn off <strong>Share my position while flying</strong> and <strong>Show nearby SkyNav pilots</strong>.</p></div>

<h2>2. On a computer</h2>
<p>On <a href="/flights">skynav.co.in/flights</a> (signed in with the app), delete any single flight, or make it Only me.</p>

<h2>3. By email (if you no longer have the app)</h2>
<p>Write to <a href="mailto:${mail}?subject=Delete%20my%20SkyNav%20data">${mail}</a> with the subject <strong>Delete my SkyNav data</strong>, your pilot name as it appears in SkyNav, and roughly when and where you flew. We delete your flights and your record within 30 days and reply when it's done.</p>

<h2>What is deleted, and what is kept</h2>
<table>
<thead><tr><th>Data</th><th>Deleted by the steps above</th><th>Otherwise kept</th></tr></thead>
<tbody>
<tr><td>Archived flights (IGC track, pilot name, glider, takeoff, time, distance)</td><td>Yes, all of them</td><td>2 years, then deleted automatically</td></tr>
<tr><td>Your pilot name and the app's random ID on the server</td><td>Yes</td><td>Until you delete them</td></tr>
<tr><td>Computers signed in to My flights</td><td>Yes, all signed out</td><td>180 days after their last visit</td></tr>
<tr><td>Live tracking (position, track, climb, name, glider)</td><td>Not needed: never kept</td><td>Your track until midnight (your local time) on the day you flew; your live position 3 minutes after the last update</td></tr>
<tr><td>Thermals you climbed (shown to nearby pilots, without your name)</td><td>Not needed: never kept</td><td>2 hours</td></tr>
<tr><td>Your position for finding nearby pilots, air traffic and the weather forecast</td><td>Not needed: never kept</td><td>Not stored; used only to answer that request</td></tr>
</tbody></table>
<p>Data you sent to other services yourself (LiveTrack24, SkyLines, XContest) is kept by them: delete it with their own account settings.</p>
<p>More detail: <a href="/privacy">SkyNav privacy policy</a>.</p>
</div></body></html>`;
}

function privacyPage(env) {
  const contact = env.CONTACT_EMAIL || "(contact address not set)";
  return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>SkyNav – Privacy policy</title>
<style>
 body{font:16px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;max-width:46rem;margin:0 auto;padding:1.5rem;color:#1d2330;background:#fff}
 h1{font-size:1.7rem;margin:.2rem 0 0} h2{font-size:1.15rem;margin-top:1.8rem} .sub{color:#667;margin-top:.2rem}
 table{border-collapse:collapse;width:100%;font-size:.95rem} td,th{border-bottom:1px solid #e3e6ec;padding:.45rem .4rem;text-align:left;vertical-align:top}
 th{color:#556} code{background:#f2f4f7;padding:0 .25rem;border-radius:4px}
 @media (prefers-color-scheme:dark){body{background:#12151b;color:#e6e9ef}td,th{border-color:#2a303b}code{background:#1f2430}.sub,th{color:#9aa3b2}}
</style></head><body>
<h1>SkyNav privacy policy</h1>
<p class="sub">Paragliding flight computer for Android · Last updated 30 November 2026</p>

<p>SkyNav is a free, non-commercial app made by a pilot for pilots. It has <b>no user accounts or passwords, no advertising and no analytics</b>.
Almost everything stays on your phone. This page lists every case where data leaves it.</p>

<h2>What stays on your phone</h2>
<p>Your flights (IGC track files), tasks, waypoints, airspace, settings, downloaded maps and region packs are stored only on your phone.
They are sent nowhere unless you share them yourself (for example sharing an IGC file or a task), except the IGC files sent by the <i>Flight archive</i> setting below.</p>

<h2>Location</h2>
<p>SkyNav uses your phone's GPS to navigate and to record flights. While the app is open, or a flight is being recorded, it uses
location in a foreground service, shown by a permanent notification. It does not use location in the background otherwise.</p>

<h2>Data sent from your phone</h2>
<table>
<tr><th>When</th><th>What is sent</th><th>To</th><th>Kept</th></tr>
<tr><td>While GPS is on and <i>Show nearby SkyNav pilots</i> is on (default; can be turned off in Settings)</td>
<td>Your current position and a random app ID</td><td>The SkyNav server (Cloudflare)</td>
<td>Not stored when sharing is off: it is only used to find pilots near you</td></tr>
<tr><td>Only if you turn on <i>Share my position while flying</i>, and only while flying (plus one last update with your landing position when the flight ends)</td>
<td>Position, altitude, climb, speed, heading, flying/landed status, your pilot name and glider (as you entered them), random app ID, and the thermals you climb (core position, average climb, bottom and top height; shown to SkyNav pilots within 60 km for 2 hours, without your name)</td>
<td>The SkyNav server; visible to SkyNav pilots within 60 km and to anyone you send your live link to</td>
<td>Track until midnight (your local time) on the day you flew, then deleted; live position until 3 minutes after the last update</td></tr>
<tr><td>Only if you also turn on <i>Show me on the public SkyNav map</i>, and only while sharing and flying</td>
<td>Pilot name, glider, position, altitude, climb, speed and your track of that day (simplified; the last 90 seconds in full); shown until midnight (your local time) on the day you flew</td>
<td>Anyone who opens the public SkyNav map (skynav.co.in/map)</td>
<td>Shown while you fly; off the map 3 minutes after your last update</td></tr>
<tr><td>Only if you turn on the <b>Flight archive</b> (Settings → Flight archive: <i>Public</i> or <i>Only me</i>; <i>Off</i> until you choose). Apps before 0.9.57 never send flights to it</td>
<td>The flight's IGC file from the phone, sent after a landing the app judged a real flight (live tracking is not kept as a flight); pilot name, glider, takeoff place, time, duration, distance and highest point</td>
<td><i>Only me</i>: you, on My flights (skynav.co.in/flights) in a browser you signed in with the app. <i>Public</i>: also anyone opening the flight's link, and pilots who took off within 1 km on the same day, in their Air buddies list, and anyone visiting the website: the latest public flights on the home page (pilot's name, takeoff and a small map of the track) and every public flight on All flights (skynav.co.in/all-flights)</td>
<td>2 years, then deleted. You can change a flight between Public and Only me, or delete it, on My flights at any time; Settings → Flight archive → Delete all removes every one of your flights from the server</td></tr>
<tr><td>When you sign in to My flights on a computer (no password: you scan a code with the app)</td><td>A random private key made by the app (stored hashed, to recognise your phone), and for each signed-in browser a random cookie and the browser's name (such as "Chrome on Windows")</td><td>The SkyNav server</td><td>A browser stays signed in for 180 days after its last visit, or until you sign it out (on the page or in the app)</td></tr>
<tr><td>Only if you turn on <i>Send to SkyLines</i> and enter your SkyLines key</td>
<td>Position, altitude, speed, heading, climb</td><td>skylines.aero (public live tracking; also shown on FlyXC.app)</td><td>As set by SkyLines</td></tr>
<tr><td>Only if you set up LiveTrack24</td><td>Your LiveTrack24 user name and password, and your track while flying</td><td>livetrack24.com</td><td>As set by LiveTrack24</td></tr>
<tr><td>Only when you tap <i>XContest</i> on a flight in Tracklogs</td><td>Your XContest user name and password (kept on your phone encrypted, sent only to XContest), that flight's IGC file and the details you choose (glider, category, public or not)</td><td>xcontest.org</td><td>As set by XContest</td></tr>
<tr><td>Only when you send a flight to a competition (comp code in Settings → Competition)</td><td>That flight's IGC file, your pilot name and glider</td><td>The SkyNav server, for the comp's organiser and its results page</td><td>Until the organiser deletes it</td></tr>
</table>

<h2>Map data and downloads</h2>
<p>To show maps the app downloads map tiles, terrain heights and contour lines from OpenFreeMap, Amazon Web Services (terrain tiles),
MapTiler (only if you enter your own MapTiler key), thermal.kk7.ch (thermal and skyway layers, when switched on) and the SkyNav
server / GitHub (offline region packs). Like any website, these services receive your phone's internet address and the map area
requested. SkyNav sends them no personal data. The live tracking web pages load their maps the same way, from OpenFreeMap,
OpenTopoMap, EOX and MapTiler (satellite view).</p>
<p>Weather forecasts (wind, clouds, lift) come from ECMWF and Open-Meteo (open-meteo.com). The SkyNav server downloads
ECMWF's free forecast for India four times a day and answers the website's flight replay and Task Builder from it; for
anything else they ask Open-Meteo through the SkyNav server, which keeps the answers for a while so pilots looking at
the same place and day share one request. Only the map area, day and hour are sent, never who is asking; if the
server can't get an answer, your browser asks Open-Meteo itself. The app asks Open-Meteo from your phone.</p>

<h2>Bluetooth</h2>
<p>Bluetooth is used only to connect to a vario or flight instrument you choose. Its readings stay on your phone.</p>

<h2>Children</h2><p>SkyNav is not directed at children.</p>

<h2>Deleting your data</h2>
<p>Uninstalling the app deletes everything it stored on your phone. Live positions on the SkyNav server expire automatically
(see the table). To have anything removed sooner, write to the address below.</p>

<h2>Contact</h2><p>${contact}</p>
</body></html>`;
}


// Public home page (the website given on Google Play)


// Public live map: only pilots who switched on "Show me on the public SkyNav map" (and share while flying)
// Flight replay: drop an IGC file, watch it on the map with a height graph. Read in the browser, never uploaded.
function replayPage(env) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SkyNav replay</title>
<link href="/lib/maplibre-gl-4.7.1/maplibre-gl.css" rel="stylesheet">
<script src="/lib/maplibre-gl-4.7.1/maplibre-gl.js"></script>
<script src="/lib/maplibre-contour-0.1.1/index.min.js"></script>
<style>
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;color:#142235}
#map{position:absolute;inset:0}
#drop{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);background:#fff;border-radius:14px;box-shadow:0 2px 12px #0003;padding:24px 28px;text-align:center;max-width:360px}
#drop h1{font-size:20px;margin:0 0 6px}#drop p{color:#5a6b7f;font-size:14px;margin:6px 0}
.pick{display:inline-block;margin-top:10px;background:#1f4fd1;color:#fff;padding:9px 16px;border-radius:8px;cursor:pointer;font-weight:600}
.pick input,.small input[type=file]{display:none}
#bar{display:none;flex-direction:column;position:absolute;box-sizing:border-box;left:10px;right:10px;bottom:10px;background:rgba(255,255,255,var(--op,1));border-radius:12px;box-shadow:0 1px 8px #0003;padding:8px 12px;font-size:13px;resize:both;overflow:hidden;min-width:280px;min-height:44px;-webkit-backdrop-filter:blur(3px);backdrop-filter:blur(3px)}
#ins{display:none;flex-direction:column;position:absolute;box-sizing:border-box;z-index:3;top:56px;right:52px;width:340px;max-width:calc(100% - 20px);max-height:calc(100% - 230px);overflow:hidden;min-width:220px;min-height:120px;background:rgba(255,255,255,var(--op,1));-webkit-backdrop-filter:blur(3px);backdrop-filter:blur(3px);border-radius:12px;box-shadow:0 1px 8px #0003;padding:10px 14px;font-size:13px}
#ins h2{font-size:15px;margin:0;flex:1}
#ins .ih{display:flex;align-items:center;gap:6px;cursor:move;touch-action:none;user-select:none;margin-bottom:6px}
#ins .ig{color:#9aa6b2;font-size:16px}
#ins .ib{overflow:auto;flex:1 1 auto;min-height:0}
#ins .irs{position:absolute;right:2px;bottom:0;width:22px;height:22px;cursor:nwse-resize;touch-action:none;color:#9aa6b2;font-size:15px;line-height:22px;text-align:center;user-select:none}#ins h3{font-size:13px;margin:10px 0 4px}
#ins table{border-collapse:collapse;width:100%}#ins td{padding:2px 0;vertical-align:top}#ins td:first-child{color:#5a6b7f;padding-right:8px;white-space:nowrap}
#ins table.cmp td{padding:2px 6px 2px 0;white-space:nowrap;font-variant-numeric:tabular-nums}#ins table.cmp{display:block;overflow-x:auto}
#ins li{margin:4px 0}#ins li.t{cursor:pointer}#ins li.t:hover{background:#eef3ff}#ins li.t:after{content:" ▶";color:#1f4fd1;font-size:11px}
#ins .x{border:0;background:none;font-size:18px;cursor:pointer;color:#5a6b7f}#ins .note{color:#9aa6b2;font-size:11px;margin-top:8px}
#insb{border:1px solid #1f4fd1;color:#1f4fd1;background:#fff;border-radius:6px;padding:3px 8px;cursor:pointer;font-weight:600}
#bar.mini #g,#bar.mini #pilots,#bar.mini #info{display:none}
#bar.mini{min-height:0}
#grip{cursor:move;color:#9aa6b2;font-size:16px;user-select:none;touch-action:none;padding:0 2px}
#minb,#setb{border:1px solid #cfd6de;background:#fff;border-radius:6px;padding:2px 9px;cursor:pointer}
#setpop{display:none;position:fixed;flex-direction:column;gap:9px;background:#fff;border:1px solid #cfd6de;border-radius:10px;padding:10px 14px;box-shadow:0 4px 16px rgba(0,0,0,.18);z-index:40;white-space:nowrap;font-size:13px}#setpop.on{display:flex}#setpop .oprow{display:flex;align-items:center;gap:6px;color:#5a6b7f;border-top:1px solid #eef1f4;padding-top:8px}#setpop input[type=range]{width:110px}
#top{display:flex;align-items:center;gap:10px}
/* a wide panel: both lines in one row, see-through and minimise at the end */
#bar{container-type:inline-size}
@container (min-width:1000px){
 #ctl{display:flex;align-items:center;gap:10px}
 #top,#row{display:contents}
 #top #v{flex:0 1 auto}
 #minb{order:1}
 #ctl .small{margin-left:auto}
}
#top #v{flex:1 1 auto;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
#top #minb,#spdl{flex:none}
/* Insights side by side with the map: portrait = Insights on top, the map under it, the play panel at the bottom
   (it no longer covers the map); landscape and computers = Insights left, map and play panel right */
body.split #ins{display:flex!important;left:0!important;top:0!important;right:auto!important;bottom:auto!important;width:100%!important;height:calc((100% - var(--barh,200px) - 12px)*var(--insf,0.5))!important;max-width:none!important;max-height:none!important;border-radius:0;box-shadow:0 1px 0 #dde3ea;padding:10px 14px}
body.split #map{top:calc((100% - var(--barh,200px) - 12px)*var(--insf,0.5));bottom:calc(var(--barh,200px) + 12px);height:auto}
body.split #bar{left:6px!important;right:6px!important;top:auto!important;bottom:6px!important;width:auto!important;height:auto!important}
body.split #bar #info{display:none}
body.split #g{flex:0 0 auto;height:min(110px,18vh)}
body.split #styles{top:calc((100% - var(--barh,200px) - 12px)*var(--insf,0.5) + 8px)}
body.split #ins .irs{display:none}body.split #ins .ih{cursor:default}body.split #ins .ig{display:none}
body.split #pvz{top:calc((100% - var(--barh,200px) - 12px)*(1 + var(--insf,0.5))/2)}
/* Air buddies stay on the map, not over Insights (the wind arrow sits at the map's bottom right, under any panel) */
body.split #bud{top:calc((100% - var(--barh,200px) - 12px)*var(--insf,0.5) + 44px)!important;left:10px!important;max-height:calc((100% - var(--barh,200px) - 12px)*(1 - var(--insf,0.5)) - 60px)!important}
body.split #budg{display:none}
@media (orientation:landscape){
 body.split #bud{left:calc(100% * var(--insf,0.5) + 10px)!important;top:44px!important;max-width:min(560px,calc(100% * (1 - var(--insf,0.5)) - 70px));max-height:calc(100% - var(--barh,200px) - 80px)!important}
 body.split #ins{width:calc(100% * var(--insf,0.5))!important;height:100%!important;box-shadow:1px 0 0 #dde3ea}
 body.split #map{top:0;left:calc(100% * var(--insf,0.5))}
 body.split #bar{left:calc(100% * var(--insf,0.5) + 6px)!important;right:6px!important}
 body.split #styles{top:8px}
 body.split #pvz{top:calc((100% - var(--barh,200px))/2)}
}
/* divider: drag to give Insights or the map more room (snaps back to half and half near the middle) */
#ins .dv{display:none}
body.split #ins .dv{display:flex;position:absolute;left:0;right:0;bottom:0;height:16px;cursor:ns-resize;touch-action:none;align-items:center;justify-content:center;z-index:2}
body.split #ins .dv:after{content:"";width:48px;height:5px;border-radius:3px;background:#b8c2cc}
body.split #ins{padding-bottom:18px}
@media (orientation:landscape){
 body.split #ins .dv{left:auto;top:0;bottom:0;right:0;width:16px;height:auto;cursor:ew-resize}
 body.split #ins .dv:after{width:5px;height:48px}
 body.split #ins{padding-bottom:10px;padding-right:20px}
}
#ins .sp{border:0;background:none;font-size:16px;cursor:pointer;color:#5a6b7f;padding:0 4px}
#pvz{position:absolute;right:10px;top:50%;transform:translateY(-50%);display:flex;flex-direction:column;gap:6px;z-index:4}
#pvz button{width:40px;height:40px;border-radius:20px;border:0;background:#142235;color:#fff;font:600 22px system-ui,sans-serif;box-shadow:0 1px 5px #0005;cursor:pointer}
.fitc{font:600 17px system-ui,sans-serif!important}
#row{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin-top:6px}
#spd{border:1px solid #cfd6de;border-radius:6px;padding:2px 4px;background:#fff;font:inherit}
#bar.mini #row{margin-top:4px}
#play{background:#1f4fd1;color:#fff;border:0;border-radius:8px;padding:7px 14px;font-weight:600;cursor:pointer;min-width:70px}
#t{font-size:16px;font-weight:600;font-variant-numeric:tabular-nums}#v{color:#5a6b7f;font-variant-numeric:tabular-nums}
#g{width:100%;flex:1 1 110px;min-height:50px;height:0;display:block;margin-top:6px;cursor:pointer;touch-action:none}
#name{font-weight:600}#stats{color:#5a6b7f}
.small{color:#1f4fd1;cursor:pointer;margin-left:auto}
#pilots{display:flex;flex-wrap:wrap;gap:4px 12px;margin-top:4px}
.pl{cursor:pointer;white-space:nowrap}.pl b{display:inline-block;width:10px;height:10px;border-radius:5px;margin-right:4px;vertical-align:-1px}
.glab{font:700 13px system-ui,sans-serif;color:#142235;background:rgba(255,255,255,.5);border-left:4px solid #1f4fd1;border-radius:6px;padding:1px 6px 1px 5px;box-shadow:0 1px 3px rgba(0,0,0,.35);white-space:nowrap;pointer-events:none}
.pl i{color:#5a6b7f;font-style:normal;font-variant-numeric:tabular-nums}.pl.main{font-weight:600;cursor:default}
/* Air buddies: pilots who took off from the same place that day (a flight opened from the archive) */
#bud{display:none;flex-direction:column;position:absolute;z-index:3;left:10px;top:44px;max-width:min(560px,calc(100% - 70px));max-height:calc(100% - 290px);min-height:0;background:rgba(255,255,255,var(--op,1));-webkit-backdrop-filter:blur(3px);backdrop-filter:blur(3px);border-radius:12px;box-shadow:0 1px 8px #0003;padding:8px 12px;font-size:13px}
#bud .bh{display:flex;align-items:center;gap:8px}#bud .bh #budh{flex:1}
#budg{cursor:move;color:#9aa6b2;font-size:16px;user-select:none;touch-action:none;padding:0 2px}
#budx{border:0;background:none;font-size:15px;cursor:pointer;color:#5a6b7f;transition:transform .2s}
#bud.shut #budl,#bud.shut .bsub{display:none}#bud.shut #budh{flex:none}#bud.shut #budx{transform:rotate(-90deg)}
#budl{overflow:auto;margin-top:6px;min-height:0}
#bud .br,#bud .bhd{display:grid;grid-template-columns:18px minmax(90px,1.6fr) 46px 42px 58px 54px minmax(50px,1fr);gap:6px;align-items:center;padding:3px 2px;border-radius:6px;white-space:nowrap}
#bud .br{cursor:pointer}#bud .br:hover{background:#eef3ff}#bud .br.me{font-weight:600;cursor:default}
#bud .bhd{color:#9aa6b2;font-size:11px}#bud .bhd span:nth-child(n+3){text-align:right}#bud .bhd span:last-child{text-align:left}
#bud .br input{margin:0}
#bud .bn i{display:inline-block;width:10px;height:10px;border-radius:5px;flex:none}
#bud .bn{overflow:hidden;text-overflow:ellipsis;display:flex;align-items:center;gap:5px}
#bud .bt,#bud .bv{font-variant-numeric:tabular-nums;color:#33475b;text-align:right}
#bud .bg{color:#5a6b7f;overflow:hidden;text-overflow:ellipsis}
#bud .bft{color:#5a6b7f;margin-top:6px;white-space:normal}#bud .bft a{color:#1f4fd1;cursor:pointer;text-decoration:none}
@media (max-width:600px){ #bud{left:6px;right:46px;max-width:none;top:44px;max-height:38%} #bud .bg,#bud .bhd span:last-child{display:none}
 #bud .br,#bud .bhd{grid-template-columns:18px minmax(70px,1fr) 40px 38px 52px 46px} }
${STYLE_CSS}
#styles{bottom:auto;top:10px;right:50px}
@media (max-width:600px){
 #styles{right:8px;top:8px}
 .maplibregl-ctrl-top-right{top:46px;bottom:auto}
 #ins{top:50px;left:8px;right:46px;width:auto;max-width:none;padding:8px 10px}
 #ins td:first-child{white-space:normal}
 #bar{left:6px!important;right:6px!important;width:auto!important;bottom:6px;padding:6px 8px;min-width:0}
 #row{gap:4px 5px;font-size:12.5px;margin-top:4px}
 #row button{padding:3px 6px}
 #row input[type=checkbox]{margin:0 2px 0 0}
 #top{gap:8px}
 #top #v{display:none}
 #top #spdl{margin-left:auto}
 .lg{display:none}
 #play{min-width:56px;padding:6px 10px}
 #drop{width:calc(100% - 60px);padding:18px 18px}
}
</style></head><body><div id="map"></div>
<div id="drop"><h1>SkyNav replay</h1>
<p>Drop IGC files anywhere on this page, or choose them. Works with files from SkyNav, XCTrack, Flyskyhy, SeeYou and other loggers. Several files: compare pilots who flew together.</p>
<label class="pick">Choose IGC files<input type="file" id="file" multiple accept=".igc,.IGC,text/plain"></label>
<p style="font-size:12px">The file is read in your browser and is not uploaded anywhere.</p><p id="msg" style="color:#b00020"></p></div>
<div id="ins"></div>
<div id="bud"><div class="bh"><span id="budg" title="Drag to move this list (double-click: back in place)">⠿</span><span id="budh">Air buddies</span><button id="budx" title="Show or hide the list">▾</button></div><div id="budl"></div></div>
<div id="bar"><div id="ctl"><div id="top"><span id="grip" title="Drag to move this panel">⠿</span><button id="play">Play</button><span id="t">0:00:00</span><span id="v"></span>
<label id="spdl"><span class="lg">Speed </span><select id="spd" title="Replay speed"><option value="1">1×</option><option value="3">3×</option><option value="10">10×</option><option value="30" selected>30×</option><option value="60">60×</option><option value="120">120×</option></select></label>

<button id="minb" title="Minimise: hide the height chart; height and climb show next to the glider">▁</button></div>
<div id="row"><button id="setb" title="Follow, pilot view, thermals, tail, triggers, see-through">⚙ Settings</button>
<button id="insb" title="What went well and what to try next, from this flight">Insights</button>
<label class="small">+ <span class="lg">Add </span>pilot<input type="file" id="file3" multiple accept=".igc,.IGC,text/plain"></label>
<button id="clear" title="Remove all flights from the page">Clear</button></div></div>
<div id="setpop">
<label title="Keep the glider in the middle of the map"><input type="checkbox" id="follow"> Follow</label>
<label title="3D from the pilot's seat: facing the direction of flight, looking a little down"><input type="checkbox" id="pview"> Pilot view</label>
<label title="Each thermal as a golden T at its core, with its average climb (main map and pilot view)"><input type="checkbox" id="thchk" checked> Thermals</label>
<label title="While replaying, only the last 90 s of track behind each glider, fading out"><input type="checkbox" id="tailchk"> Tail</label>
<label title="3D view. A cloud over each thermal you climbed, at the cloud base; elsewhere scattered clouds as many as the forecast had (or as you choose: the model often misses fair-weather cumulus). The forecast knows how much cloud there was around, not where each cloud was">Clouds <select id="cloudsel"><option value="auto">Forecast</option><option value="few">Few</option><option value="sct">Scattered</option><option value="bkn">Broken</option><option value="off">Off</option></select></label>
<label title="Where each thermal you caught within 500 m of the ground probably left it: brown = one wind (the drift in the climb), teal = by height (forecast wind at each height + the drift). Tap a dot for details"><input type="checkbox" id="trchk"> Low triggers</label>
<label title="Triggers of thermals you joined more than 500 m above the ground, drawn lighter: the column is followed a long way down, so they're rough guesses"><input type="checkbox" id="trhigh"> High triggers</label>
<div class="oprow" title="See-through: how much of the map shows through this bar">See-through <input type="range" id="op" min="30" max="100" step="5" value="50"> <span id="opv">50%</span></div>
</div>
<div id="pilots"></div>
<div id="info"><span id="name"></span> · <span id="stats"></span> <span id="msg3d" style="color:#b00020"></span><span style="float:right;color:#9aa6b2;font-size:11px">replay ${REPLAY_BUILD}</span></div>
<canvas id="g"></canvas></div>
<script>
const MTK=${JSON.stringify(mapKey(env))};
${STYLE_DEFS}
window.WIND_AT='right:12px;bottom:var(--windb,230px)';   // the replay: bottom right of the map, above the play panel
${WIND_JS}
const map=new maplibregl.Map({container:'map',style:STYLES[styleKey].style,center:[73.85,18.3],zoom:7,maxPitch:85,pixelRatio:MAP_DPR,attributionControl:false});
map.on('rotate',drawWind); map.on('pitch',drawWind);
// map credits top left: the play panel sits along the bottom
map.addControl(new maplibregl.AttributionControl({compact:true}),'top-left');
map.addControl(new maplibregl.NavigationControl({visualizePitch:true}),'top-right');
${REPLAY_CORE}
${REPLAY_UI}
${STYLE_HOOKS}
</script><script>
// iPhone/iPad: the file picker greys out types it doesn't know (.igc, .cup, .xctsk…), so drop the type filter
// there just before it opens; the page checks every file it gets anyway.
if (/iP(hone|ad|od)/.test(navigator.userAgent) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1))
  document.addEventListener("click", function (e) { var i = e.target && e.target.closest && e.target.closest("input[type=file]"); if (i && (i.accept || "").indexOf("image") !== 0) i.removeAttribute("accept"); }, true);
</script>
</body></html>`;
}

function publicMapPage(env) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SkyNav live tracking</title>
<link href="/lib/maplibre-gl-4.7.1/maplibre-gl.css" rel="stylesheet">
<script src="/lib/maplibre-gl-4.7.1/maplibre-gl.js"></script>
<script src="/lib/maplibre-contour-0.1.1/index.min.js"></script>
<style>
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;color:#142235}
#map{position:absolute;inset:0}
#panel{position:absolute;top:10px;left:10px;width:310px;max-height:calc(100% - 20px);overflow:auto;background:#fff;border-radius:10px;box-shadow:0 1px 6px #0003;font-size:14px}
#panel h1{font-size:17px;margin:0;padding:10px 66px 2px 12px}
#panel .cr{width:calc(100% - 150px);max-width:240px;margin:10px 12px 0}
.pvb{border:1px solid #cfd6de;background:#fff;border-radius:6px;padding:1px 5px;cursor:pointer;margin-left:6px;font-size:14px}
#panel .sub{color:#5a6b7f;font-size:12px;padding:0 12px 8px;border-bottom:1px solid #e3e8ee}
.p{display:flex;gap:8px;align-items:center;padding:7px 12px;border-bottom:1px solid #eef1f4;cursor:pointer}
.p:hover{background:#f4eefa}.dot{width:12px;height:12px;border-radius:50%;flex:none;border:2px solid #fff;box-shadow:0 0 0 1px #0003}
.p .n{font-weight:600}.p .m{margin-left:auto;text-align:right;white-space:nowrap;font-variant-numeric:tabular-nums;color:#5a6b7f;font-size:13px}
.empty{padding:12px;color:#5a6b7f}
#panel h1{cursor:pointer}#panel h1:after{content:" ▴";font-size:12px;color:#9aa6b2}
#panel.col h1:after{content:" ▾"}#panel.col #list{display:none}#panel.col .sub{border-bottom:0}
@media (max-width:600px){#panel{width:auto;right:8px;left:8px;top:8px;max-height:38%}#panel h1{font-size:16px;padding:8px 12px 2px}
 .p{padding:6px 12px}body.pv #panel:not(.force){display:none}
 /* pilot view on a phone: the list makes room for the map; the 👥 button brings it back */
 body.pv #panel:not(.force)~.cardchip{display:block!important}}
${STYLE_CSS}
</style></head><body><div id="map"></div>
<div id="panel"><h1 title="Show or hide the pilot list" onclick="document.getElementById('panel').classList.toggle('col')">SkyNav live</h1><div class="sub" id="sub">Loading…</div><div id="list"></div></div>
<script>
const MTK=${JSON.stringify(mapKey(env))};
${STYLE_DEFS}
${FLIGHT_STATS_JS}
${WIND_JS}
const map=new maplibregl.Map({container:'map',style:STYLES[styleKey].style,center:[73.85,18.3],zoom:7,maxPitch:85,pixelRatio:MAP_DPR});
map.on('rotate',drawWind); map.on('pitch',drawWind);
// the wind arrow: the pilot you tapped, or else the newest wind measured by a pilot on the map
function pubWind(){
  const sel=data.find(p=>p.id===followId&&p.w);
  const p=sel||data.filter(p=>p.w&&p.st!=='landed').sort((a,b)=>a.w[2]-b.w[2])[0];
  if(!p) return setWind(null);
  setWind(p.w[0],p.w[1],'measured by '+(p.sn||p.name)+', '+windAgo(p.w[2]));
}
map.addControl(new maplibregl.NavigationControl({visualizePitch:true}),'top-right');
// One colour per pilot (kept while they stay on the map; a new pilot gets the first free colour)
const PAL=['#e6194b','#4363d8','#f58231','#2e9e4f','#911eb4','#0097a7','#f032e6','#9a6324','#800000','#469990','#000075','#808000'];
const colOf={};
function pilotCol(id){
  if(colOf[id]) return colOf[id];
  const used=new Set(Object.values(colOf));
  return colOf[id]=PAL.find(c=>!used.has(c))||PAL[Object.keys(colOf).length%PAL.length];
}
const varioTxt=v=>v>=0.2?'#2e9e4f':v<=-1?'#1e6fe0':'#5a6b7f';
const esc=s=>String(s||'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
let first=true,data=[],lastFc=null;
function addOverlays(){
  map.addSource('trails',{type:'geojson',data:lastFc?lastFc.trails:{type:'FeatureCollection',features:[]}});
  map.addLayer({id:'trails',type:'line',source:'trails',paint:{'line-color':['get','c'],'line-width':3,'line-opacity':.85}});
  map.addSource('pilots',{type:'geojson',data:lastFc?lastFc.pilots:{type:'FeatureCollection',features:[]}});
  // labels first, gliders last: a glider is always drawn on top of tracks and names
  map.addLayer({id:'labels',type:'symbol',source:'pilots',layout:{'text-field':['get','label'],'text-size':13,'text-offset':[0,1.6],'text-anchor':'top','text-font':['Noto Sans Bold']},paint:{'text-color':'#0b1626','text-halo-color':'#fff','text-halo-width':2.2,'text-halo-blur':0}});
  map.addLayer({id:'pilots',type:'symbol',source:'pilots',layout:{'icon-image':['case',['==',['get','st'],'landed'],'walker','glider'],
    'icon-size':0.7,'icon-allow-overlap':true,'icon-ignore-placement':true,'icon-rotation-alignment':'viewport'},
    paint:{'icon-color':['get','c'],'icon-halo-color':'#fff','icon-halo-width':2,'icon-opacity':['case',['==',['get','st'],'nosignal'],0.4,1]}});
  if(is3d && window.deck){ flatVis(FLAT,false); draw3d(tracks3d()); }
}
${LIVE3D}
// 3D: each pilot's track of the day in the air, with a dot and name at the current position
const FLAT=['trails','pilots','labels'];
function tracks3d(){
  return data.flatMap(p=>(p.segs||[]).map(g=>({path:g.map(q=>[q[1],q[0],q[2]]), head:null, color:hexRgb(pilotCol(p.id)), label:''})).concat([{path:p.trail.filter(q=>q.length>2).map(q=>[q[1],q[0],q[2]]).concat([[p.lon,p.lat,p.alt]]),
    id:p.id, head:[p.lon,p.lat,p.alt], color:hexRgb(pilotCol(p.id)), ...(p.st==='flying'?(hdBank(p.recent)||{hd:p.trk||0,bank:0}):{}),
    label:p.name+(p.st==='flying'?' '+p.alt+' '+(p.vario>0?'+':'')+(+p.vario).toFixed(1):'')}]));
}
function on3d(on){
  if(!on){ clear3d(); flatVis(FLAT,true); return; }
  ensureDeck(()=>{ if(is3d){ flatVis(FLAT,false); draw3d(tracks3d()); } });
}
${STYLE_HOOKS}
cardTools(document.getElementById('panel'),'skynavCardMap','👥');
// play-back (smooth, a few seconds behind live): pilots in the air with their recent 2 s points
function playList(){ return data.filter(p=>p.st==='flying'&&p.recent&&p.recent.length>1).map(p=>({id:p.id,P:p.recent,css:pilotCol(p.id)})); }
var PB2D={lineSrc:'trails',pointSrc:'pilots',lines:()=>lastFc&&lastFc.trails,points:()=>lastFc&&lastFc.pilots};
var TRK_LAYERS=['trails'], TAIL_BEFORE='labels'; trackButton(()=>draw3d(tracks3d())); followButton();
// the pilot tapped last (map, list or pilot view); none or gone: everyone in the air
let followId=null;
function followTarget(){ const p=followId&&data.find(x=>x.id===followId); if(p) return {id:p.id,c:[p.lon,p.lat]};
  const f=data.filter(x=>x.st!=='landed'); if(!f.length) return null; if(f.length===1) return {id:f[0].id,c:[f[0].lon,f[0].lat]};
  const b=new maplibregl.LngLatBounds(); f.forEach(x=>b.extend([x.lon,x.lat])); return {b}; }
function tails(){ return data.filter(p=>p.st!=='landed').map(p=>({id:p.id, pts:(p.recent||[]).concat(p.recent&&p.recent.length&&p.recent[p.recent.length-1][0]>=p.t?[]:[[p.t,p.lat,p.lon,p.alt]]), col:hexRgb(pilotCol(p.id)), css:pilotCol(p.id)})); }
map.on('click','pilots',e=>show(e.features[0].properties.id));
map.on('mouseenter','pilots',()=>map.getCanvas().style.cursor='pointer');
map.on('mouseleave','pilots',()=>map.getCanvas().style.cursor='');
${LIVE_WS}
let wsUp=false, pubTh=[], drawT=null;
map.on('load',()=>{ load();
  // pushed updates for one pilot at a time; a full refresh every minute catches pilots who stopped sending
  liveSocket('',m=>{ if(m.t!=='pub') return; const i=data.findIndex(p=>p.id===m.pilot.id);
    // "inc": only the points since the last full track shape: add them to that shape (kept as _base)
    if(m.pilot.inc){ const o=i>=0?data[i]:null; if(!o||!o._base){ load(); return; }
      m.pilot._base=o._base; m.pilot.segs=o._base.segs; m.pilot.trail=o._base.trail.concat(m.pilot.add||[]); }
    else { const t=m.pilot.trail||[]; m.pilot._base={trail:t.slice(0,Math.max(0,t.length-(m.pilot.fn||0))),segs:m.pilot.segs||[]}; }
    if(i>=0) data[i]=m.pilot; else data.push(m.pilot); pubTh=m.thermals||pubTh;
    if(!drawT) drawT=setTimeout(()=>{ drawT=null; apply({pilots:data,thermals:pubTh}); },400); },up=>{ wsUp=up; });
  setInterval(()=>{ if(!wsUp) load(); },10000); setInterval(()=>{ if(wsUp) load(); },60000); });
// Full detail for the pilot you tap: their whole day at every recorded point (the overview is simplified to keep
// it light). Only one pilot at a time; kept up to date from the live updates' recent points, and from the server
// every minute (that also brings in points sent late after a gap in signal).
const FULL={};
async function loadFull(id){
  Object.keys(FULL).forEach(k=>{ if(k!==id) delete FULL[k]; });
  const f=FULL[id], since=f&&f.pts.length?f.pts[f.pts.length-1][0]:0;
  let r; try{ r=await (await fetch('/api/ptrack/'+encodeURIComponent(id)+(since?'?since='+since:''),{cache:'no-store'})).json(); }catch(e){ return; }
  if(!r||!Array.isArray(r.points)||followId!==id) return;
  if(f && since){
    // points sent late (after a gap in signal) can be older than ones already here: merge by time
    const late=r.points.some(q=>q[0]<=since);
    f.pts=f.pts.concat(r.points); if(late){ f.pts.sort((a,b)=>a[0]-b[0]); f.pts=f.pts.filter((q,i,a)=>!i||q[0]>a[i-1][0]); }
  } else FULL[id]={pts:r.points};
  FULL[id].n=-1;
  apply({pilots:data,thermals:pubTh});
}
setInterval(()=>{ if(followId&&FULL[followId]) loadFull(followId); },60000);
// the full track as [lat,lon,alt] parts, split where points stop for over 5 minutes (between flights), with the
// newest live points added
function fullTrack(f,p){
  (p.recent||[]).forEach(q=>{ if(q[0]>(f.pts.length?f.pts[f.pts.length-1][0]:0)) f.pts.push(q); });
  if(f.n!==f.pts.length){
    // breaks between flights only: a gap in signal in the air (both sides over 150 m above the day's lowest point,
    // up to an hour) is joined across, as on the server
    let g=Infinity; f.pts.forEach(q=>{ if(q[3]<g) g=q[3]; });
    const brk=(a,b)=>{ const dt=b[0]-a[0]; return dt>300&&(dt>3600||!(Math.min(a[3],b[3])-g>150)); };
    const parts=[]; let cur=[];
    f.pts.forEach((q,i)=>{ if(i&&brk(f.pts[i-1],q)){ parts.push(cur); cur=[]; } cur.push([q[1],q[2],q[3]]); });
    parts.push(cur); f.parts=parts; f.n=f.pts.length;
  }
  return {segs:f.parts.slice(0,-1), trail:f.parts[f.parts.length-1]};
}
let popup=null;
function show(id){
  const p=data.find(x=>x.id===id); if(!p) return;
  followId=id; loadFull(id); pubWind();
  if(popup) popup.remove();
  const ago=Math.max(0,Math.round(Date.now()/1000-p.t));
  popup=new maplibregl.Popup({offset:12}).setLngLat([p.lon,p.lat]).setHTML(
    '<b>'+esc(p.name)+'</b>'+(p.glider?'<br>'+esc(p.glider):'')+'<br>'+(p.st==='nosignal'?'<span style="color:#b26a00;font-weight:600">No signal</span> since '+Math.round((Date.now()/1000-p.t)/60)+' min · last '+p.alt+' m':p.st==='landed'?'<span style="color:#2e7d32;font-weight:600">Landed</span>'+
      (p.landedAt?' '+Math.round((Date.now()/1000-p.landedAt)/60)+' min ago':''):p.alt+' m · '+(p.vario>0?'+':'')+p.vario+' m/s · '+p.spd+' km/h')+
    (flightStatsTxt(p)?'<br><b>'+flightStatsTxt(p)+'</b>':'')+
    '<br><span style="color:#5a6b7f">updated '+(ago<60?ago+' s':Math.round(ago/60)+' min')+' ago</span>'+
    '<br><a target="_blank" rel="noopener" href="https://www.google.com/maps/dir/?api=1&destination='+p.lat+','+p.lon+'">Directions</a>'+
    (p.st==='flying'?' · <a href="#" id="pvgo">Pilot view</a>':'')).addTo(map);
  const pg=document.getElementById('pvgo');
  if(pg) pg.onclick=e=>{ e.preventDefault(); popup.remove(); pilotViewOn(id); };
  map.easeTo({center:[p.lon,p.lat],zoom:Math.max(map.getZoom(),11)});
}
// pilot view on one pilot; the bar lets you switch to any other pilot in the air
function pilotViewOn(id){
  const p=data.find(z=>z.id===id); if(!p) return; followId=id;
  pilotView(()=>{ const x=data.find(z=>z.id===id); return x&&x.st!=='landed'?Object.assign({},x,{pts:x.recent||null}):null; }, p.name,
    ()=>data.filter(z=>z.st!=='landed').map(z=>({id:z.id,name:z.name})), pilotViewOn, id);
}
async function load(){
  let d; try{ d=await (await fetch('/api/public',{cache:'no-store'})).json(); }catch(e){ document.getElementById('sub').textContent="Can't reach the server; retrying…"; return; }
  pubTh=d.thermals||[]; apply(d);
}
function apply(d){
  data=d.pilots.slice().sort((a,b)=>b.alt-a.alt);
  data.forEach(p=>{ const t=p.trail||[]; p._base={trail:t.slice(0,Math.max(0,t.length-(p.fn||0))),segs:p.segs||[]}; });
  data.forEach(p=>{ const f=p.id===followId&&FULL[p.id]; if(f){ const x=fullTrack(f,p); p.segs=x.segs; p.trail=x.trail; } });
  pubWind();
  const ids=new Set(data.map(p=>p.id)); Object.keys(colOf).forEach(k=>{ if(!ids.has(k)) delete colOf[k]; });
  [...data].sort((a,b)=>a.id<b.id?-1:1).forEach(p=>pilotCol(p.id));
  lastFc={pilots:{type:'FeatureCollection',features:data.map(p=>({type:'Feature',geometry:{type:'Point',coordinates:[p.lon,p.lat]},properties:{id:p.id,pid:p.id,c:pilotCol(p.id),st:p.st,trk:p.trk||0,label:p.name+(p.st==='flying'?' '+p.alt+' '+(p.vario>0?'+':'')+(+p.vario).toFixed(1):'')}}))},
    trails:{type:'FeatureCollection',features:data.map(p=>({type:'Feature',geometry:{type:'MultiLineString',coordinates:(p.segs||[]).map(g=>g.map(q=>[q[1],q[0]])).concat([p.trail.map(q=>[q[1],q[0]]).concat([[p.lon,p.lat]])])},properties:{c:pilotCol(p.id),pid:p.id}}))}};
  // pilots in the air are placed by the play-back (pb2d, called from draw3d below): drawing them here at their newest
  // position first made them flash ahead for a moment
  if(map.getSource('pilots') && !(typeof PB!=='undefined' && Object.keys(PB.st).length)){ map.getSource('pilots').setData(lastFc.pilots); map.getSource('trails').setData(lastFc.trails); }
  draw3d(tracks3d());
  const nFly=data.filter(p=>p.st!=='landed').length, nLand=data.length-nFly;
  const parts=[]; if(nFly) parts.push(nFly+' flying'); if(nLand) parts.push(nLand+' landed');
  document.getElementById('sub').textContent=(parts.length?parts.join(' · ')+' · ':'')+(wsUp?'live':'updates every 10 s');
  document.getElementById('list').innerHTML=data.length?data.map(p=>'<div class="p" data-id="'+p.id+'"><span class="dot" style="background:'+pilotCol(p.id)+'"></span><span><span class="n">'+esc(p.name)+'</span><br><span style="color:#5a6b7f;font-size:12px">'+esc(p.glider)+'</span>'+(flightStatsTxt(p)?'<br><span style="color:#142235;font-size:12px;font-weight:600">'+flightStatsTxt(p)+'</span>':'')+'</span><span class="m">'+(p.st==='nosignal'?'<span style="color:#b26a00">no signal</span>':p.st==='landed'?'<span style="color:#2e7d32">landed</span>':p.alt+' m<br><span style="color:'+varioTxt(p.vario)+'">'+(p.vario>0?'+':'')+p.vario+' m/s</span> · '+(p.spd||0)+' km/h')+'</span>'+(p.st==='flying'?'<button class="pvb" data-pv="'+p.id+'" title="Pilot view: ride along with '+esc(p.name)+' in 3D">🎥</button>':'')+'</div>').join('')
    :'<div class="empty">Nobody on the public map right now. Pilots appear here while flying with <b>Share my position</b> and <b>Show me on the public SkyNav map</b> switched on in SkyNav.</div>';
  if(first&&data.length){first=false;const b=new maplibregl.LngLatBounds();data.forEach(p=>b.extend([p.lon,p.lat]));map.fitBounds(b,{padding:80,maxZoom:11,duration:0});}
}
document.getElementById('list').addEventListener('click',e=>{ const b=e.target.closest('.pvb'); if(b){ pilotViewOn(b.dataset.pv); return; } const el=e.target.closest('.p');if(el)show(el.dataset.id);});
</script></body></html>`;
}

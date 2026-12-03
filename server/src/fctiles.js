// Forecast from SkyNav's own tiles (forecast/build_forecast.py: ECMWF IFS open data for India, four times a day, on
// the "forecast" branch of the skynav-maps repository), answered in Open-Meteo's format so the pages need no change.
// The tiles are kept by day, every 3 hours: the next 4 days (the latest forecast) and the last 30 days (the best
// forecast there was for each hour), so the Task Builder, the live map and the replay of recent flights all come from
// here. fcAnswer(url, env) gives a Response when the tiles cover the request (ECMWF or no model named, fields we have,
// hours we keep, places in India), else null: the request then goes on to Open-Meteo as before.

const BBOX = { lat0: 6, lat1: 38, lon0: 66, lon1: 98 };
const LEVELS = [1000, 925, 850, 700, 600];
// the levels the replay asks for that ECMWF's free data doesn't have: between which two kept levels (linear in log p)
const BETWEEN = { 975: [1000, 925], 950: [1000, 925], 900: [925, 850], 800: [850, 700] };
// Open-Meteo field → [how, u or value, v]
const FIELDS = {
  wind_speed_10m: ["ws", "u10", "v10"], wind_direction_10m: ["wd", "u10", "v10"],
  temperature_2m: ["v", "t2"], dew_point_2m: ["v", "d2"], cloud_cover_low: ["v", "lcc"],
  shortwave_radiation: ["sw", "sw"], boundary_layer_height: ["v", "top"],
};
for (const l of [...LEVELS, ...Object.keys(BETWEEN).map(Number)]) {
  FIELDS["wind_speed_" + l + "hPa"] = ["ws", "u" + l, "v" + l];
  FIELDS["wind_direction_" + l + "hPa"] = ["wd", "u" + l, "v" + l];
  FIELDS["geopotential_height_" + l + "hPa"] = ["v", "gh" + l];
}
const UNITS = { temperature_2m: "°C", dew_point_2m: "°C", cloud_cover_low: "%", shortwave_radiation: "W/m²", boundary_layer_height: "m" };
const MODELS = ["", "best_match", "ecmwf_ifs025", "ecmwf_ifs"];

function base(env) {
  return env.FC_BASE || "https://raw.githubusercontent.com/" + (env.GH_PACKS || "skynavsupport-hash/skynav-maps") + "/forecast";
}
const memo = { index: null, at: 0, tiles: new Map() };
async function fetchOk(u, ttl) {
  const r = await fetch(u, { cf: { cacheEverything: true, cacheTtlByStatus: { "200-299": ttl, "400-599": 0 } } }).catch(() => null);
  return r && r.ok ? r : null;
}
async function index(env) {
  if (memo.index && Date.now() - memo.at < 300000) return memo.index;
  const r = await fetchOk(base(env) + "/index.json?m=" + Math.floor(Date.now() / 600000), 600);
  const ix = r ? await r.json().catch(() => null) : null;
  if (ix && ix.v === 2) { if (!memo.index || memo.index.t0 !== ix.t0) memo.tiles = new Map(); memo.index = ix; memo.at = Date.now(); }
  return memo.index;
}
async function gunzipJson(r) {
  const buf = new Uint8Array(await r.arrayBuffer());
  if (buf[0] !== 0x1f || buf[1] !== 0x8b) return JSON.parse(new TextDecoder().decode(buf));     // already unpacked on the way
  const s = new Response(new Blob([buf]).stream().pipeThrough(new DecompressionStream("gzip")));
  return JSON.parse(await s.text());
}
/** one tile for one day (a promise; null when it isn't there) */
function dayTile(env, ix, day, k) {
  const id = day + "/" + k;
  if (memo.tiles.has(id)) return memo.tiles.get(id);
  // days gone by (before yesterday) don't change any more; the others change with every run
  const final = day < new Date(ix.t0 * 1000 - 86400000).toISOString().slice(0, 10);
  const p = fetchOk(base(env) + "/d/" + id + ".json.gz?r=" + (final ? "f" : ix.t0), final ? 30 * 86400 : 86400)
    .then((r) => (r ? gunzipJson(r) : null)).then((t) => (t && t.v === 2 ? t : null)).catch(() => null);
  memo.tiles.set(id, p);
  if (memo.tiles.size > 600) memo.tiles.delete(memo.tiles.keys().next().value);
  return p;
}

const dayOf = (t) => new Date(t * 1000).toISOString().slice(0, 10);
/** the requested hours (unix s, UTC): start_hour/end_hour, whole days start_date/end_date, or forecast_days from today */
function hoursOf(q) {
  let a, b;
  if (q.get("start_hour") && q.get("end_hour")) { a = Date.parse(q.get("start_hour") + "Z"); b = Date.parse(q.get("end_hour") + "Z"); }
  else if (q.get("start_date") && q.get("end_date")) { a = Date.parse(q.get("start_date") + "T00:00Z"); b = Date.parse(q.get("end_date") + "T23:00Z"); }
  else if (q.get("forecast_days") && !q.get("past_days")) {
    const n = +q.get("forecast_days"); if (!(n >= 1 && n <= 4)) return null;
    a = Date.parse(new Date().toISOString().slice(0, 10) + "T00:00Z"); b = a + (n * 24 - 1) * 3600000;
  } else return null;
  if (!isFinite(a) || !isFinite(b) || b < a || b - a > 10 * 86400000) return null;
  const out = []; for (let t = a; t <= b; t += 3600000) out.push(t / 1000);
  return out;
}

export async function fcAnswer(url, env) {
  const q = url.searchParams;
  if (!MODELS.includes(q.get("models") || "")) return null;                       // another model asked for: Open-Meteo
  const tz = (q.get("timezone") || "GMT").toUpperCase();
  if (tz !== "GMT" && tz !== "UTC") return null;
  const unit = q.get("wind_speed_unit") || "kmh";
  if (unit !== "ms" && unit !== "kmh") return null;
  const vars = (q.get("hourly") || "").split(",").filter(Boolean);
  if (!vars.length || vars.some((v) => !FIELDS[v]) || q.get("daily") || q.get("current") || q.get("minutely_15")) return null;
  const lats = (q.get("latitude") || "").split(",").map(Number), lons = (q.get("longitude") || "").split(",").map(Number);
  if (!lats.length || lats.length !== lons.length || lats.length > 400) return null;
  if (lats.some((v, i) => !(v >= BBOX.lat0 && v < BBOX.lat1 && lons[i] >= BBOX.lon0 && lons[i] < BBOX.lon1))) return null;
  const hours = hoursOf(q);
  if (!hours) return null;
  const ix = await index(env);
  if (!ix || !ix.days || !ix.days.length) return null;
  if (hours[hours.length - 1] > ix.last) return null;                             // beyond the latest forecast

  // the day tiles needed (with the day either side, for the hours between two slots)
  const days = [];
  for (let t = hours[0] - 3 * 3600; t <= hours[hours.length - 1] + 3 * 3600; t += 86400) days.push(dayOf(t));
  const dl = dayOf(hours[hours.length - 1] + 3 * 3600); if (!days.includes(dl)) days.push(dl);
  const T = ix.tile, keyOf = (la, lo) => (BBOX.lat0 + Math.floor((la - BBOX.lat0) / T) * T) + "_" + (BBOX.lon0 + Math.floor((lo - BBOX.lon0) / T) * T);
  const series = new Map();
  for (const k of new Set(lats.map((la, i) => keyOf(la, lons[i])))) {
    const tiles = await Promise.all(days.filter((d) => ix.days.includes(d)).map((d) => dayTile(env, ix, d, k)));
    const sl = [];
    let meta = null;
    for (const t of tiles) {
      if (!t) continue;
      meta = meta || t;
      for (const [h, s] of Object.entries(t.h)) sl.push({ t: Date.parse(t.day + "T00:00Z") / 1000 + +h * 3600, f: s.f, run: s.run });
    }
    sl.sort((a, b) => a.t - b.t);
    if (!meta || !sl.length) return null;
    series.set(k, { meta, sl });
  }

  // each requested hour: between which two slots, and how far (every hour must have slots at most 6 h apart around it)
  const fmtTime = q.get("timeformat") === "unixtime" ? (t) => t : (t) => new Date(t * 1000).toISOString().slice(0, 16);
  const weights = new Map();
  for (const [k, { sl }] of series) {
    const w = [];
    let j = 0;
    for (const t of hours) {
      while (j < sl.length - 2 && sl[j + 1].t < t) j++;
      const a = sl[j], b = sl[Math.min(j + 1, sl.length - 1)];
      if (t < a.t || t > b.t || b.t - a.t > 6 * 3600) return null;                 // not kept, or a gap: Open-Meteo
      w.push([j, b.t > a.t ? (t - a.t) / (b.t - a.t) : 0]);
    }
    weights.set(k, w);
  }

  const runs = new Set();
  const locs = lats.map((la, i) => {
    const lo = lons[i], k = keyOf(la, lo), { meta, sl } = series.get(k), tw = weights.get(k);
    const n = meta.n, d = meta.d, scale = meta.scale;
    const fy = (la - meta.lat0) / d, fx = (lo - meta.lon0) / d, r0 = Math.min(n - 2, Math.floor(fy)), c0 = Math.min(n - 2, Math.floor(fx)), wy = fy - r0, wx = fx - c0;
    const corner = [[r0, c0, (1 - wy) * (1 - wx)], [r0, c0 + 1, (1 - wy) * wx], [r0 + 1, c0, wy * (1 - wx)], [r0 + 1, c0 + 1, wy * wx]];
    // one field at this place in slot s (null when missing); levels not kept come from the two around them
    const at = (name, s) => {
      const m = /^(u|v|gh)(\d+)$/.exec(name);
      if (m && BETWEEN[m[2]]) {
        const [pa, pb] = BETWEEN[m[2]], w = Math.log(pa / +m[2]) / Math.log(pa / pb);
        const a = at(m[1] + pa, s), b = at(m[1] + pb, s);
        return a == null || b == null ? null : a + (b - a) * w;
      }
      const arr = sl[s].f[name]; if (!arr) return null; let v = 0;
      for (const [r, c, w] of corner) { const x = arr[r * n + c]; if (x == null) return null; v += x * w; }
      return v / (scale[name] || 1);
    };
    const atT = (name, h, mean) => { const [j, f] = tw[h];
      if (mean) return at(name, f > 0 ? j + 1 : j);                                   // 3-hour means (sunshine): the slot ending it
      const a = at(name, j), b = at(name, Math.min(j + 1, sl.length - 1)); return a == null || b == null ? (a ?? b) : a + (b - a) * f; };
    for (const [j] of tw) runs.add(sl[j].run);
    const hourly = { time: hours.map(fmtTime) }, units = { time: q.get("timeformat") === "unixtime" ? "unixtime" : "iso8601" };
    for (const v of vars) {
      const [how, a, b] = FIELDS[v];
      hourly[v] = hours.map((_, h) => {
        if (how === "v") { const x = atT(a, h); return x == null ? null : Math.round(x * 10) / 10; }
        if (how === "sw") { const x = atT(a, h, true); return x == null ? null : Math.round(x); }
        const u = atT(a, h), w = atT(b, h); if (u == null || w == null) return null;
        if (how === "ws") { const sp = Math.hypot(u, w) * (unit === "kmh" ? 3.6 : 1); return Math.round(sp * 10) / 10; }
        return Math.round(((Math.atan2(-u, -w) * 180 / Math.PI) + 360) % 360);   // where the wind comes from
      });
      units[v] = how === "ws" ? (unit === "kmh" ? "km/h" : "m/s") : how === "wd" ? "°" : v.startsWith("geopotential") ? "m" : UNITS[v] || "";
    }
    let el = 0; for (const [r, c, w] of corner) el += meta.el[r * n + c] * w;
    return { latitude: la, longitude: lo, elevation: Math.round(el), generationtime_ms: 0, utc_offset_seconds: 0, timezone: "GMT",
      timezone_abbreviation: "GMT", hourly_units: units, hourly };
  });
  const past = hours[hours.length - 1] < ix.t0 - 86400;
  const body = JSON.stringify(locs.length === 1 ? locs[0] : locs);
  return new Response(body, { headers: { "content-type": "application/json", "access-control-allow-origin": "*",
    "cache-control": "public, max-age=" + (past ? 86400 : 600), "x-om-source": "skynav-ecmwf " + [...runs].sort().pop() } });
}

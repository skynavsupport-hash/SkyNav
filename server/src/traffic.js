// Air traffic: airliners, helicopters and other aircraft with ADS-B transponders near SkyNav pilots
// (Layers → Air traffic in the app). An awareness aid, not collision avoidance: many helicopters and light
// aircraft in India carry no ADS-B, low-level coverage depends on volunteer receivers, and positions can be
// seconds to a minute old.
//
// Sources (free community ADS-B networks, asked together and combined: each has its own volunteer receivers, so
// together they see more aircraft): adsb.lol (ODbL), airplanes.live and adsb.fi (personal, non-commercial use,
// credited with a link: https://adsb.fi). An aircraft seen by several keeps its freshest position. adsb.fi allows one
// request a second: SkyNav asks once per grid square every REFRESH_S, far below that.
//
// How it runs: pilots are grouped by a 0.25° grid; one request per grid square covers every pilot in it (its
// centre, radius TRAFFIC_KM + half the square's diagonal). A square is fetched again after REFRESH_S, in the
// background (the phone gets the new list on its next update). Kept in caches.default across the hub's sleep.

export const TRAFFIC_KM = 50;     // aircraft shown within this distance of the phone
const REFRESH_S = 12;
const MAX_AGE_S = 60;             // positions older than this are dropped
const GRID = 0.25;                // degrees
const IDLE_S = 600;
const CACHE_URL = "https://skynav-traffic.internal/";

function km(a, b) {
  const r = Math.PI / 180, dLat = (b.lat - a.lat) * r, dLon = (b.lon - a.lon) * r;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dLon / 2) ** 2;
  return 12742 * Math.asin(Math.sqrt(h));
}
async function cacheGet(key) {
  try { const r = await caches.default.match(CACHE_URL + encodeURIComponent(key)); return r ? await r.json() : null; } catch (e) { return null; }
}
async function cachePut(key, obj) {
  try { await caches.default.put(CACHE_URL + encodeURIComponent(key), new Response(JSON.stringify(obj), { headers: { "content-type": "application/json", "cache-control": "max-age=120" } })); } catch (e) {}
}

/** Helicopter types (ICAO designators) commonly seen in India, for the icon when the category doesn't say. */
const HELI_TYPES = new RegExp("^(" + [
  // Airbus / Eurocopter
  "AS50", "AS55", "AS3B", "AS32", "AS65", "EC20", "EC25", "EC30", "EC35", "EC45", "EC55", "EC75", "EC2P", "EC4P",
  "H120", "H125", "H130", "H135", "H145", "H155", "H160", "H175", "H215", "H225", "BK17", "SA31", "SA32", "SA33", "SA34", "SA36", "ALO2", "ALO3",
  // Bell
  "B06", "B06T", "B105", "B205", "B206", "B212", "B222", "B230", "B407", "B412", "B427", "B429", "B430", "B47G", "B505", "UH1", "UH1Y",
  // Leonardo / Agusta / Westland
  "A109", "A119", "A129", "A139", "A149", "A169", "A189", "AW09", "LYNX", "EH10", "MRLN",
  // Sikorsky, Robinson, MD, Enstrom, Schweizer, Russian, Indian (HAL Dhruv, Chetak, Cheetah, LCH, LUH)
  "S61", "S64", "S70", "S76", "S92", "H60", "R22", "R44", "R66", "MD52", "MD60", "MD90", "H500", "EN28", "EN48", "S300", "S330",
  "MI8", "MI17", "MI24", "MI26", "MI35", "KA32", "ALH", "DHRV", "LCH", "LUH",
].join("|") + ")$");

/**
 * One aircraft from an ADS-B Exchange v2–style record (adsb.lol, airplanes.live, adsb.fi) → the app's form, or null
 * (on the ground, no position, or too old). alt: geometric (GPS) height in m, else barometric; vr m/s; gs km/h.
 */
export function parseAc(a, nowS) {
  if (!a || typeof a.lat !== "number" || typeof a.lon !== "number") return null;
  if (a.alt_baro === "ground" || a.alt_geom === "ground") return null;
  const age = +(a.seen_pos ?? a.seen ?? 0);
  if (!(age >= 0) || age > MAX_AGE_S) return null;
  const ft = typeof a.alt_geom === "number" ? a.alt_geom : typeof a.alt_baro === "number" ? a.alt_baro : null;
  if (ft == null) return null;
  const rate = typeof a.geom_rate === "number" ? a.geom_rate : typeof a.baro_rate === "number" ? a.baro_rate : null;
  const type = String(a.t || "").toUpperCase();
  // helicopter: ADS-B emitter category A7 (rotorcraft), a known helicopter type, or "helicopter" in the description
  const heli = a.category === "A7" || HELI_TYPES.test(type) || /helicopter|rotorcraft/i.test(String(a.desc || ""));
  return {
    id: String(a.hex || "").toLowerCase(),
    cs: String(a.flight || a.r || "").trim().slice(0, 10),
    type: type.slice(0, 6),
    k: heli ? "H" : a.category === "B1" || a.category === "B4" ? "G" : "A",   // helicopter, glider/ultralight, aircraft
    lat: +a.lat.toFixed(5), lon: +a.lon.toFixed(5),
    alt: Math.round(ft * 0.3048),
    vr: rate == null ? null : Math.round(rate * 0.00508 * 10) / 10,
    gs: typeof a.gs === "number" ? Math.round(a.gs * 1.852) : null,
    trk: Math.round(+(a.track ?? a.true_heading ?? a.calc_track ?? 0)),
    t: Math.round(nowS - age),
  };
}

async function fetchJson(url) {
  const r = await fetch(url, { headers: { "user-agent": "SkyNav-live (paragliding; skynav.support@gmail.com)" }, cf: { cacheTtl: 5 },
    signal: AbortSignal.timeout(8000) });   // a slow network must not hold up the others
  if (!r.ok) throw new Error("http " + r.status);
  return r.json();
}

/** The networks asked, as URLs for a point and a radius in nautical miles (at most 250). */
export function trafficUrls(la, lo, nm) {
  return [
    `https://api.adsb.lol/v2/lat/${la}/lon/${lo}/dist/${nm}`,
    `https://api.airplanes.live/v2/point/${la}/${lo}/${nm}`,
    `https://opendata.adsb.fi/api/v2/lat/${la}/lon/${lo}/dist/${nm}`,
  ];
}

/** Aircraft within rKm of (lat, lon) from all the networks that answer, combined (freshest position of each). */
export async function fetchTraffic(lat, lon, rKm, nowS, info = {}, get = fetchJson) {
  const nm = Math.min(250, Math.ceil(rKm / 1.852));
  const urls = trafficUrls(lat.toFixed(4), lon.toFixed(4), nm);
  info.errors = []; info.src = []; info.raw = 0;
  const answers = await Promise.allSettled(urls.map((u) => get(u)));
  const byId = new Map();
  answers.forEach((r, i) => {
    const host = new URL(urls[i]).host;
    if (r.status !== "fulfilled") { info.errors.push(host + ": " + (r.reason && r.reason.message || r.reason)); return; }
    const j = r.value || {};
    const list = Array.isArray(j.ac) ? j.ac : Array.isArray(j.aircraft) ? j.aircraft : null;
    if (!list) { info.errors.push(host + ": no aircraft list"); return; }
    info.src.push(host + " " + list.length); info.raw += list.length;
    for (const a of list) {
      const p = parseAc(a, nowS);
      if (!p) continue;
      const key = p.id || (p.cs + "@" + p.lat + "," + p.lon);
      const had = byId.get(key);
      if (!had || p.t > had.t) byId.set(key, had && !p.type ? { ...p, type: had.type, cs: p.cs || had.cs } : p);
    }
  });
  if (!info.src.length) throw new Error("no traffic source answered");
  info.src = info.src.join(", ");
  return [...byId.values()];
}

export class AirTraffic {
  constructor() { this.cells = new Map(); }

  /** For checking from a browser (/api/traffic?…&debug=1): where the last list came from, how old it is, errors. */
  status(lat, lon, nowS) {
    const c = this.cells.get(Math.floor(lat / GRID) + ":" + Math.floor(lon / GRID));
    if (!c) return { cell: "new" };
    return { ageS: c.at ? Math.round(nowS - c.at) : null, inCell: c.ac.length, busy: c.busy, ...(c.info || {}) };
  }

  /** Aircraft within TRAFFIC_KM of (lat, lon), nearest first; starts a background refresh where due. */
  async near(lat, lon, nowS, waitUntil) {
    const a = Math.floor(lat / GRID), b = Math.floor(lon / GRID), key = a + ":" + b;
    let cell = this.cells.get(key);
    if (!cell) {
      cell = { lat: (a + 0.5) * GRID, lon: (b + 0.5) * GRID, ac: [], at: 0, busy: false };
      this.cells.set(key, cell);
      const kept = await cacheGet(key);
      if (kept && Array.isArray(kept.ac)) { cell.ac = kept.ac; cell.at = kept.at || 0; }
    }
    cell.asked = nowS;
    if (!cell.busy && nowS - cell.at >= REFRESH_S) {
      cell.busy = true;
      const halfDiag = km({ lat: cell.lat, lon: cell.lon }, { lat: cell.lat + GRID / 2, lon: cell.lon + GRID / 2 });
      const info = {};
      cell.info = info;
      const job = fetchTraffic(cell.lat, cell.lon, TRAFFIC_KM + halfDiag, nowS, info)
        .then((ac) => { cell.ac = ac; return cachePut(key, { at: nowS, ac }); })
        .catch(() => {})
        .finally(() => { cell.busy = false; cell.at = Date.now() / 1000; });
      if (waitUntil) waitUntil(job);
    }
    for (const [k, c] of this.cells) if (nowS - (c.asked || 0) > IDLE_S) this.cells.delete(k);
    const me = { lat, lon };
    return cell.ac
      .filter((x) => nowS - x.t <= MAX_AGE_S)
      .map((x) => ({ x, d: km(me, x) }))
      .filter((o) => o.d <= TRAFFIC_KM)
      .sort((p, q) => p.d - q.d).slice(0, 60)
      .map((o) => o.x);
  }
}

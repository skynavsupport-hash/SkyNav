// Other Pilots: paragliders and hang gliders flying with other apps or trackers, near SkyNav pilots.
//
// Sources
//   OGN (Open Glider Network): FLARM, FANET and OGN trackers, received by OGN ground stations and relayed on
//   its APRS servers. Free and open. We keep OGN's privacy rules: a device that asks not to be tracked
//   (no-track bit) or hides itself (stealth bit) is never shown, and no device is shown by name.
//   PureTrack: not used. Its Traffic API needs each pilot's own PureTrack Pro login and must not be pulled into a
//   backend; leave env PURETRACK_KEY unset.
//
// How it runs: the map is split into cells of 0.5°. When a SkyNav phone with the Other Pilots layer on asks,
// the cells around it are answered from memory straight away; a cell older than REFRESH_S is refreshed in the
// background (the phone gets the new pilots on its next update, 5–10 s later). One refresh per cell at a time,
// however many SkyNav pilots are in it. Cells nobody asked about for CELL_IDLE_S are forgotten.
import { connect } from "cloudflare:sockets";

export const OTHERS_KM = 60;      // pilots shown within this distance of the phone
export const STALE_S = 180;       // dropped this long after their last position (as SkyNav buddies)
const REFRESH_S = 45;             // a cell is fetched again after this
const LISTEN_MS = 6000;           // how long we listen to the OGN stream per refresh
const CELL = 0.5;                 // degrees
const CELL_IDLE_S = 900;
const OGN_HOST = "aprs.glidernet.org", OGN_PORT = 14580;

/** OGN aircraft types we show: 6 hang glider, 7 paraglider. */
const TYPES = { 6: "HG", 7: "PG" };

function km(a, b) {
  const r = Math.PI / 180, dLat = (b.lat - a.lat) * r, dLon = (b.lon - a.lon) * r;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dLon / 2) ** 2;
  return 12742 * Math.asin(Math.sqrt(h));
}

/**
 * One OGN APRS line → {id, type, lat, lon, alt (m), vario (m/s), trk, t (s)} or null (not a paraglider/hang
 * glider, no-track or stealth, or not a position). nowS: the server's time, used for the date of the hhmmss stamp.
 */
export function parseOgn(line, nowS) {
  if (!line || line[0] === "#") return null;
  const gt = line.indexOf(">"), colon = line.indexOf(":");
  if (gt < 1 || colon < gt) return null;
  const body = line.slice(colon + 1);
  const m = /^[\/@](\d{6})h(\d{2})(\d{2}\.\d{2})([NS]).(\d{3})(\d{2}\.\d{2})([EW]).(?:(\d{3})\/(\d{3}))?\/A=(-?\d{6})(.*)$/.exec(body);
  if (!m) return null;
  const rest = m[11] || "";
  const idm = /\bid([0-9A-Fa-f]{2})([0-9A-Fa-f]{6})\b/.exec(rest);
  if (!idm) return null;
  const flags = parseInt(idm[1], 16);
  if (flags & 0x80 || flags & 0x40) return null;        // stealth or no-track: never shown
  const type = TYPES[(flags >> 2) & 0x0f];
  if (!type) return null;
  let latMin = +m[3], lonMin = +m[6];
  const pe = /!W(\d)(\d)!/.exec(rest);                    // extra precision: the 3rd decimal of the minutes
  if (pe) { latMin += +pe[1] / 1000; lonMin += +pe[2] / 1000; }
  let lat = +m[2] + latMin / 60, lon = +m[5] + lonMin / 60;
  if (m[4] === "S") lat = -lat;
  if (m[7] === "W") lon = -lon;
  if (!isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null;
  const fpm = /(-?\d+)fpm/.exec(rest);
  // the time of the fix (UTC hhmmss of today; a stamp "in the future" is from yesterday)
  const hh = +m[1].slice(0, 2), mm = +m[1].slice(2, 4), ss = +m[1].slice(4, 6);
  const day = Math.floor(nowS / 86400) * 86400;
  let t = day + hh * 3600 + mm * 60 + ss;
  if (t > nowS + 300) t -= 86400;
  return {
    id: "ogn:" + idm[2].toUpperCase(), src: "OGN", type,
    lat: Math.round(lat * 1e5) / 1e5, lon: Math.round(lon * 1e5) / 1e5,
    alt: Math.round(+m[10] * 0.3048),
    vario: fpm ? Math.round(+fpm[1] * 0.00508 * 10) / 10 : 0,
    trk: m[8] ? +m[8] % 360 : 0,
    t: Math.min(t, nowS),
  };
}

/** Quick check before the full parse: only lines whose device id says hang glider or paraglider (most of the
 *  worldwide feed is gliders, tow planes and ground stations). */
function maybePgHg(line) {
  const i = line.indexOf(" id");
  if (i < 0) return false;
  const f = parseInt(line.substr(i + 3, 2), 16);
  if (!(f >= 0)) return false;
  const t = (f >> 2) & 0x0f;
  return (t === 6 || t === 7) && !(f & 0xc0);
}

/** Listen to OGN for a few seconds around a point (radius km): the paragliders and hang gliders heard.
 *  radiusKm 0: the whole world (testing). */
async function fetchOgn(lat, lon, radiusKm, nowS, listenMs = LISTEN_MS) {
  const out = new Map();
  let sock;
  try {
    sock = connect({ hostname: OGN_HOST, port: OGN_PORT });
    const w = sock.writable.getWriter();
    await w.write(new TextEncoder().encode(
      `user SKYNAV pass -1 vers SkyNav 1.0 filter ${radiusKm > 0 ? `r/${lat.toFixed(3)}/${lon.toFixed(3)}/${Math.round(radiusKm)}` : "r/0/0/20000"}\r\n`));
    w.releaseLock();
    const reader = sock.readable.getReader();
    const dec = new TextDecoder();
    const end = Date.now() + listenMs;
    let buf = "";
    while (Date.now() < end) {
      const left = end - Date.now();
      const r = await Promise.race([reader.read(), new Promise((res) => setTimeout(() => res({ timeout: true }), left))]);
      if (r.timeout || r.done) break;
      buf += dec.decode(r.value, { stream: true });
      let i;
      while ((i = buf.indexOf("\n")) >= 0) {
        const ln = buf.slice(0, i);
        const p = maybePgHg(ln) ? parseOgn(ln.trim(), nowS) : null;
        buf = buf.slice(i + 1);
        if (p) out.set(p.id, p);       // newest position of each device
      }
    }
    try { reader.releaseLock(); } catch (e) {}
  } catch (e) {
    // no connection: the cell keeps what it had
  } finally {
    try { sock && (await sock.close()); } catch (e) {}
  }
  return [...out.values()];
}

/** PureTrack: switched on when env.PURETRACK_KEY is set and the request below is filled in from their API docs. */
async function fetchPureTrack(env, lat, lon, radiusKm, nowS) {
  if (!env || !env.PURETRACK_KEY) return [];
  return [];   // to do: their live-traffic request, mapped to {id: "pt:…", src: "PT", type, lat, lon, alt, vario, trk, t, name?}
}

export const WORLD_MAX = 300;     // worldwide (testing): at most this many, nearest first
const WORLD_REFRESH_S = 60, WORLD_LISTEN_MS = 10000;

// The Hub may be put to sleep between phone updates (it uses hibernating WebSockets), which empties its memory: the
// pilots heard were then missing until the next listen, so the Other Pilots dots came and went every few seconds.
// Each area's pilots are therefore also kept in Cloudflare's cache for a few minutes and read back after a wake-up.
const CACHE_URL = "https://skynav-others.internal/";
async function cacheGet(key) {
  try { const r = await caches.default.match(CACHE_URL + encodeURIComponent(key)); return r ? await r.json() : null; } catch (e) { return null; }
}
async function cachePut(key, obj) {
  try { await caches.default.put(CACHE_URL + encodeURIComponent(key), new Response(JSON.stringify(obj), { headers: { "content-type": "application/json", "cache-control": "max-age=" + STALE_S } })); } catch (e) {}
}

export class OtherPilots {
  constructor(env) { this.env = env; this.cells = new Map(); this.world = { pilots: new Map(), at: 0, busy: false }; }

  /** Testing: every paraglider and hang glider OGN hears worldwide, nearest to (lat, lon) first. One shared
   *  listen of 10 s every minute, whoever asks. */
  async everywhere(lat, lon, nowS, waitUntil, skip = []) {
    const w = this.world;
    if (!w.loaded) { w.loaded = true; const kept = await cacheGet("world");
      if (kept && Array.isArray(kept.p)) { kept.p.forEach((p) => w.pilots.set(p.id, p)); w.at = kept.at || 0; } }
    if (!w.busy && nowS - w.at >= WORLD_REFRESH_S) {
      w.busy = true;
      const job = fetchOgn(0, 0, 0, nowS, WORLD_LISTEN_MS).then((list) => {
        for (const p of list) { const o = w.pilots.get(p.id); if (!o || p.t >= o.t) w.pilots.set(p.id, p); }
      }).catch(() => {}).finally(() => {
        const t = Date.now() / 1000;
        for (const [id, p] of w.pilots) if (t - p.t > STALE_S) w.pilots.delete(id);
        w.busy = false; w.at = t;
        return cachePut("world", { at: t, p: [...w.pilots.values()] });
      });
      if (waitUntil) waitUntil(job);
    }
    const me = { lat, lon };
    const out = [];
    for (const p of w.pilots.values()) {
      if (nowS - p.t > STALE_S) continue;
      if (skip.some((s) => km(s, p) < 0.15 && Math.abs((s.alt || 0) - p.alt) < 60)) continue;
      out.push({ id: p.id, src: p.src, type: p.type, name: p.name || "", lat: p.lat, lon: p.lon, alt: p.alt,
        vario: p.vario, trk: p.trk, t: Math.round(p.t), d: km(me, p) });
    }
    return out.sort((a, b) => a.d - b.d).slice(0, WORLD_MAX).map(({ d, ...p }) => p);
  }

  cellOf(lat, lon) {
    const a = Math.floor(lat / CELL), b = Math.floor(lon / CELL);
    return { key: a + ":" + b, lat: (a + 0.5) * CELL, lon: (b + 0.5) * CELL };
  }

  /** Other pilots within OTHERS_KM of (lat, lon), from memory; starts background refreshes where due (waitUntil). */
  async near(lat, lon, nowS, waitUntil, skip = []) {
    const me = { lat, lon };
    const keys = new Set();
    // the cells the 60 km circle touches (a cell is ~55 km: usually 4–9)
    const steps = [-1, -0.5, 0, 0.5, 1];   // a cell is narrower than the circle's radius: half steps miss none
    for (const dLat of steps) for (const dLon of steps) {
      const c = this.cellOf(lat + dLat * OTHERS_KM / 111, lon + dLon * OTHERS_KM / (111 * Math.max(0.2, Math.cos(lat * Math.PI / 180))));
      if (keys.has(c.key)) continue;
      keys.add(c.key);
      let cell = this.cells.get(c.key);
      if (!cell) { cell = { lat: c.lat, lon: c.lon, pilots: new Map(), at: 0, busy: false }; this.cells.set(c.key, cell);
        // after a wake-up: what was heard here before, and when
        const kept = await cacheGet("cell:" + c.key);
        if (kept && Array.isArray(kept.p)) { kept.p.forEach((p) => cell.pilots.set(p.id, p)); cell.at = kept.at || 0; } }
      cell.asked = nowS;
      if (!cell.busy && nowS - cell.at >= REFRESH_S) {
        cell.busy = true;
        const job = this.refresh(cell, nowS).finally(() => { cell.busy = false; cell.at = Date.now() / 1000; });
        if (waitUntil) waitUntil(job);
      }
    }
    for (const [k, c] of this.cells) if (nowS - (c.asked || 0) > CELL_IDLE_S) this.cells.delete(k);
    const out = [];
    for (const k of keys) {
      const cell = this.cells.get(k);
      for (const p of cell.pilots.values()) {
        if (nowS - p.t > STALE_S || km(me, p) > OTHERS_KM) continue;
        // one of the SkyNav pilots already shown (e.g. also carries a FANET tracker): keep the SkyNav dot
        if (skip.some((s) => km(s, p) < 0.15 && Math.abs((s.alt || 0) - p.alt) < 60)) continue;
        out.push({ id: p.id, src: p.src, type: p.type, name: p.name || "", lat: p.lat, lon: p.lon, alt: p.alt,
          vario: p.vario, trk: p.trk, t: Math.round(p.t) });
      }
    }
    return dedupe(out);
  }

  async refresh(cell, nowS) {
    const radius = CELL * 111 * 0.75 + 5;     // covers the whole cell from its centre
    const [ogn, pt] = await Promise.all([
      fetchOgn(cell.lat, cell.lon, radius, nowS),
      fetchPureTrack(this.env, cell.lat, cell.lon, radius, nowS),
    ]);
    for (const p of [...ogn, ...pt]) {
      const old = cell.pilots.get(p.id);
      if (!old || p.t >= old.t) cell.pilots.set(p.id, p);
    }
    for (const [id, p] of cell.pilots) if (nowS - p.t > STALE_S) cell.pilots.delete(id);
    const k = [...this.cells].find(([, c]) => c === cell);
    if (k) await cachePut("cell:" + k[0], { at: Date.now() / 1000, p: [...cell.pilots.values()] });
  }
}

/** The same pilot from two sources (PureTrack also carries OGN): keep the newer position. */
export function dedupe(list) {
  const out = [];
  for (const p of list.sort((a, b) => b.t - a.t)) {
    if (out.some((q) => q.id === p.id || (q.src !== p.src && km(q, p) < 0.15 && Math.abs(q.alt - p.alt) < 60 && Math.abs(q.t - p.t) < 60))) continue;
    out.push(p);
  }
  return out;
}

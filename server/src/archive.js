// Flight archive: pilots' flights kept for 2 years, listed in "My flights" and, for public ones, as "Air buddies" of
// everyone who took off from the same place that day.
//
// Where flights come from: the day's live track (1–2 s points as the app sends them while flying), saved when the
// pilot lands and again at local midnight, when the live server forgets the day. Only for pilots whose app says so:
//   arc: "pub"  public: in other pilots' Air buddies lists and anyone with the link can replay it
//   arc: "me"   only the pilot sees it (My flights, signed in)
//   arc: "off"  not kept (the day is deleted at midnight, as before)
// Off until the pilot chooses. Older apps don't send "arc": nothing of theirs is kept.
//
// Files: one gzipped IGC per flight, in the R2 bucket bound as FLIGHTS (else in the Durable Object's own SQLite).
// Index: the Hub Durable Object's SQLite (flights, accounts, browser sessions, link codes, place names).
//
// Signing in on a laptop, without passwords: the page shows a QR code and a 6-digit code; the app (which holds a
// private key "ak" for this phone, never shown anywhere) confirms it, and the browser gets a cookie for 180 days.
// The phone's id isn't enough: it's in the pilot's live link, which they share.
import { score, asStats } from "./xcscore.js";
import { TAKEOFFS } from "./takeoffs.js";

/** Keep live tracks as flights (at landing and midnight) until the IGC file arrives: off, flights come only from the app. */
const ARCHIVE_LIVE = false;
export const KEEP_DAYS = 730;           // flights are deleted after 2 years
const MIN_FLIGHT_S = 180;               // shorter "flights" (a hop, the phone moving at takeoff) aren't kept
const SAME_SITE_KM = 1;                 // Air buddies: took off within this distance, the same day
const TAKEOFF_KM = 1;                   // a flight starting within this distance of a known takeoff gets its name
/** Glider classes (EN A–D, CCC competition wings, tandems, hang gliders): what the app's wing class or an edit becomes. */
export const CLASSES = ["A", "B", "C", "D", "CCC", "Tandem", "HG"];
export function normClass(c) {
  c = String(c || "").trim();
  if (/^ccc/i.test(c)) return "CCC";
  if (/^tandem/i.test(c)) return "Tandem";
  if (/^(hg|hang)/i.test(c)) return "HG";
  const m = /^(?:en[\s-]*)?([abcd])/i.exec(c);
  return m ? m[1].toUpperCase() : "";
}
const CODE_S = 120;                     // a link code works for 2 minutes, once
const SESSION_S = 180 * 86400;          // a linked browser stays signed in for 180 days (from its last visit)
const COOKIE = "skyf";

const enc = new TextEncoder();
async function sha(s) {
  const h = await crypto.subtle.digest("SHA-256", enc.encode(String(s)));
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
const B62 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
function rid(n) { const a = crypto.getRandomValues(new Uint8Array(n)); let s = ""; for (const b of a) s += B62[b % 62]; return s; }
function code6() { const a = crypto.getRandomValues(new Uint32Array(1)); return String(a[0] % 1000000).padStart(6, "0"); }
function km(a, b) {
  const R = 6371, la1 = a.lat * Math.PI / 180, la2 = b.lat * Math.PI / 180, dl = la2 - la1, dn = (b.lon - a.lon) * Math.PI / 180;
  return 2 * R * Math.asin(Math.sqrt(Math.sin(dl / 2) ** 2 + Math.cos(la1) * Math.cos(la2) * Math.sin(dn / 2) ** 2));
}
function json(o, status = 200, headers = {}) {
  return new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", "cache-control": "no-store", ...headers } });
}
const clean = (s, n) => String(s ?? "").replace(/[<>&"]/g, "").slice(0, n);
/** The local date (YYYY-MM-DD) of unix time t for a UTC offset of tz minutes. */
export function localDay(t, tz) { return new Date((t + (tz || 0) * 60) * 1000).toISOString().slice(0, 10); }

async function gzip(text) {
  return new Uint8Array(await new Response(new Blob([text]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer());
}
async function gunzip(buf) {
  return await new Response(new Blob([buf]).stream().pipeThrough(new DecompressionStream("gzip"))).text();
}

/** A small copy of a track for a preview: at most about 160 points [lat, lon, alt], keeping the turns
 *  (Douglas–Peucker, tolerance raised until it fits). */
export function previewTrack(pts, max = 160) {
  if (!pts || pts.length < 2) return [];
  let p = pts;
  if (p.length > 4000) { const st = Math.ceil(p.length / 4000); p = p.filter((q, i) => i % st === 0 || i === p.length - 1); }
  const lat0 = p[0][1] * Math.PI / 180, kx = Math.cos(lat0);
  const xy = p.map((q) => [q[2] * kx, q[1]]);
  const keep = (tol) => {
    const k = new Uint8Array(p.length); k[0] = k[p.length - 1] = 1;
    const st = [[0, p.length - 1]];
    while (st.length) {
      const [a, b] = st.pop(); let md = -1, mi = -1;
      const [ax, ay] = xy[a], [bx, by] = xy[b], dx = bx - ax, dy = by - ay, L = dx * dx + dy * dy || 1e-12;
      for (let i = a + 1; i < b; i++) {
        let t = ((xy[i][0] - ax) * dx + (xy[i][1] - ay) * dy) / L; t = Math.max(0, Math.min(1, t));
        const ex = ax + t * dx - xy[i][0], ey = ay + t * dy - xy[i][1], d = ex * ex + ey * ey;
        if (d > md) { md = d; mi = i; }
      }
      if (mi > 0 && md > tol * tol) { k[mi] = 1; st.push([a, mi], [mi, b]); }
    }
    // each point: lat, lon, height, and the climb (m/s ×10) over the stretch from the point before it (as the replay colours it)
    const alt = (q) => q[3] || q[4] || 0;
    const o = []; let pi = -1;
    for (let i = 0; i < p.length; i++) if (k[i]) {
      const dt = pi >= 0 ? p[i][0] - p[pi][0] : 0;
      o.push([+p[i][1].toFixed(5), +p[i][2].toFixed(5), Math.round(alt(p[i])), dt > 0 ? Math.round((alt(p[i]) - alt(p[pi])) / dt * 10) : 0]);
      pi = i;
    }
    return o;
  };
  let tol = 0.00005, o = keep(tol);
  while (o.length > max && tol < 1) { tol *= 1.6; o = keep(tol); }
  return o;
}

/** IGC text from [t, lat, lon, alt, …] points (unix s): B records once a second at most, heights as GPS above sea level. */
export function toIgc(f, meta) {
  const pad = (n, w) => String(Math.abs(Math.round(n))).padStart(w, "0");
  const d0 = new Date(f[0][0] * 1000);
  const L = [
    "AXSNARC SkyNav live track archive",
    `HFDTEDATE:${pad(d0.getUTCDate(), 2)}${pad(d0.getUTCMonth() + 1, 2)}${pad(d0.getUTCFullYear() % 100, 2)},01`,
    `HFPLTPILOTINCHARGE:${(meta.name || "Pilot").replace(/[\r\n]/g, " ")}`,
    `HFGTYGLIDERTYPE:${(meta.glider || "").replace(/[\r\n]/g, " ")}`,
    "HFFTYFRTYPE:SkyNav,live tracking archive",
    "HFALGALTGPS:GEO",
    "LSKYARC,points as sent by SkyNav live tracking while flying (every 1-2 s; gaps where there was no signal)",
  ];
  const ll = (v, degW, pos, neg) => {
    const a = Math.abs(v), d = Math.floor(a); let m = Math.round((a - d) * 60000);
    let dd = d; if (m >= 60000) { dd += 1; m -= 60000; }
    return pad(dd, degW) + pad(m, 5) + (v < 0 ? neg : pos);
  };
  const alt = (a) => (a < 0 ? "-" + pad(Math.min(-a, 9999), 4) : pad(Math.min(a, 99999), 5));
  let lastS = -1;
  for (const q of f) {
    const s = Math.floor(q[0]); if (s <= lastS) continue; lastS = s;
    const d = new Date(s * 1000);
    L.push(`B${pad(d.getUTCHours(), 2)}${pad(d.getUTCMinutes(), 2)}${pad(d.getUTCSeconds(), 2)}${ll(q[1], 2, "N", "S")}${ll(q[2], 3, "E", "W")}A00000${alt(q[3] || 0)}`);
  }
  return L.join("\r\n") + "\r\n";
}

/** [t, lat, lon, alt] points (unix s) from an IGC file's B records: pressure height when the file has it, else GPS. */
export function igcPoints(text) {
  let date = null, last = -1, off = 0; const out = [];
  let press = false;
  for (const l of text.split(/\r?\n/)) {
    if (l.startsWith("HFDTE")) { const m = /(\d{2})(\d{2})(\d{2})/.exec(l); if (m) date = Date.UTC(2000 + +m[3], +m[2] - 1, +m[1]) / 1000; }
    else if (l[0] === "B" && l.length >= 35 && date != null) {
      const sec = +l.substr(1, 2) * 3600 + +l.substr(3, 2) * 60 + +l.substr(5, 2);
      if (!Number.isFinite(sec)) continue;
      if (last >= 0 && sec < last - 3600) off += 86400;   // past midnight UTC
      last = sec;
      if (out.length && date + sec + off <= out[out.length - 1][0]) continue;   // same second again, or out of order
      let lat = +l.substr(7, 2) + +l.substr(9, 5) / 60000; if (l[14] === "S") lat = -lat;
      let lon = +l.substr(15, 3) + +l.substr(18, 5) / 60000; if (l[23] === "W") lon = -lon;
      if (!Number.isFinite(lat) || !Number.isFinite(lon) || (lat === 0 && lon === 0)) continue;
      const pa = parseInt(l.substr(25, 5), 10) || 0, ga = parseInt(l.substr(30, 5), 10) || 0;
      if (pa) press = true;
      out.push([date + sec + off, +lat.toFixed(5), +lon.toFixed(5), pa, ga]);
    }
  }
  return out.map((q) => [q[0], q[1], q[2], press ? q[3] : q[4]]);
}

/** Live points that aren't a flight: the height hardly changed (under 60 m between low and high: a walk, a drive on the
 *  flat, a phone on the ground), or most of the time faster than a paraglider goes (a drive, also up to takeoff).
 *  Only the live track is checked: the app's own IGC files have passed its checks already. */
function notAFlight(f) {
  const alt = f.map((q) => q[3] || q[4] || 0).sort((a, b) => a - b);
  const range = alt[Math.floor(alt.length * 0.98)] - alt[Math.floor(alt.length * 0.02)];
  if (range < 60) return true;
  const r = Math.PI / 180, sp = [];
  for (let i = 0, j = 0; i < f.length; i++) {
    const dt = f[i][0] - f[j][0];
    if (dt < 20) continue;
    const dy = (f[i][1] - f[j][1]) * r, dx = (f[i][2] - f[j][2]) * r * Math.cos(f[i][1] * r);
    sp.push(6371000 * Math.hypot(dx, dy) / dt * 3.6); j = i;
  }
  if (sp.length >= 5) { sp.sort((a, b) => a - b); if (sp[Math.floor(sp.length / 2)] > 60) return true; }
  return false;
}

export class Archive {
  /** split: the live server's own splitAtGaps (flights in a day's points). */
  constructor(state, env, split) {
    this.state = state; this.env = env; this.split = split;
    this.sql = state && state.storage && state.storage.sql;
    this.cleanedAt = 0;
    if (!this.sql) return;
    this.sql.exec(`CREATE TABLE IF NOT EXISTS flights(id TEXT PRIMARY KEY, owner TEXT, day TEXT, t0 REAL, t1 REAL, tz INTEGER,
      lat REAL, lon REAL, llat REAL, llon REAL, site TEXT, name TEXT, glider TEXT, dur INTEGER, xc REAL, tri REAL, tt TEXT, pts REAL,
      maxalt INTEGER, toalt INTEGER, n INTEGER, vis TEXT, src TEXT, bytes INTEGER, created REAL)`);
    this.sql.exec("CREATE INDEX IF NOT EXISTS fl_day ON flights(day)");
    // added later: the glider class, and whether the pilot edited the takeoff name, glider or class (kept then when the
    // same flight is saved again, e.g. its IGC file replacing the live track)
    // prev: a small copy of the track for the home page's latest flights (made the first time it's asked for; a new
    // file for the flight replaces the row, and with it this copy)
    for (const c of ["cls TEXT", "edited INTEGER", "prev TEXT"]) try { this.sql.exec("ALTER TABLE flights ADD COLUMN " + c); } catch (e) {}
    this.sql.exec("CREATE INDEX IF NOT EXISTS fl_owner ON flights(owner, t0)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS accts(owner TEXT PRIMARY KEY, akh TEXT, name TEXT, created REAL)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS sess(sidh TEXT PRIMARY KEY, owner TEXT, created REAL, seen REAL, ua TEXT)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS links(lth TEXT PRIMARY KEY, code TEXT, created REAL, owner TEXT)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS places(k TEXT PRIMARY KEY, name TEXT, t REAL)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS blobs(id TEXT PRIMARY KEY, data BLOB)");
    // times a pilot threw away (a recording discarded in the app, a flight deleted): the live track of that time is
    // never saved again (it would come back at the next landing or at midnight, from the day's live points)
    this.sql.exec("CREATE TABLE IF NOT EXISTS gone(owner TEXT, t0 REAL, t1 REAL, at REAL)");
  }
  rows(q, ...a) { return this.sql.exec(q, ...a).toArray(); }
  bucket() { return this.env && this.env.FLIGHTS; }
  async putFile(id, gz) {
    const b = this.bucket();
    if (b) await b.put("f/" + id + ".igc.gz", gz, { httpMetadata: { contentType: "application/gzip" } });
    else this.sql.exec("INSERT OR REPLACE INTO blobs(id, data) VALUES(?, ?)", id, gz.buffer.slice(gz.byteOffset, gz.byteOffset + gz.byteLength));
  }
  async getFile(id) {
    const b = this.bucket();
    if (b) { const o = await b.get("f/" + id + ".igc.gz"); if (o) return await o.arrayBuffer(); }
    const r = this.rows("SELECT data FROM blobs WHERE id = ?", id)[0];
    return r ? r.data : null;
  }
  async delFile(id) {
    const b = this.bucket();
    if (b) try { await b.delete("f/" + id + ".igc.gz"); } catch (e) {}
    this.sql.exec("DELETE FROM blobs WHERE id = ?", id);
  }

  // ---- the phone's private key: the first one a phone sends is kept (hashed); after that it has to match
  async checkKey(owner, ak, name) {
    if (!this.sql || !owner || typeof ak !== "string" || ak.length < 20 || ak.length > 100) return false;
    const h = await sha("ak:" + ak);
    const r = this.rows("SELECT akh FROM accts WHERE owner = ?", owner)[0];
    if (!r) { this.sql.exec("INSERT INTO accts(owner, akh, name, created) VALUES(?, ?, ?, ?)", owner, h, clean(name, 40), Date.now() / 1000); return true; }
    if (r.akh !== h) return false;
    if (name) this.sql.exec("UPDATE accts SET name = ? WHERE owner = ?", clean(name, 40), owner);
    return true;
  }

  // ---- saving flights
  /** All flights in a pilot's day of points (live server record p), as their archive setting says. */
  async archiveDay(owner, p) {
    // Since Dec 2026 live tracks aren't kept as flights: My flights and All flights take only the app's own IGC file,
    // sent after a landing the app judged a real flight. (Kept here, unused, in case it's ever wanted again.)
    if (!ARCHIVE_LIVE) return 0;
    if (!this.sql || !p || !p.points || p.points.length < 30) return 0;
    const vis = p.arc === "pub" ? "pub" : p.arc === "me" ? "me" : null;
    if (!vis) return 0;
    let n = 0;
    for (const f of this.split(p.points.slice())) {
      if (f.length < 30 || f[f.length - 1][0] - f[0][0] < MIN_FLIGHT_S) continue;
      try { if (await this.saveFlight(owner, p, f, vis)) n++; } catch (e) {}
    }
    return n;
  }
  async saveFlight(owner, p, f, vis) {
    const t0 = f[0][0], t1 = f[f.length - 1][0];
    if (notAFlight(f)) return false;   // a walk or a drive with sharing on (the app keeps those out of Tracklogs too)
    // the same flight saved before (at landing, then again at midnight): same id, replaced only if it grew
    const old = this.rows("SELECT id, src, t1, n, vis, site, glider, cls, edited FROM flights WHERE owner = ? AND t0 <= ? AND t1 >= ?", owner, t1 + 60, t0 - 60);
    if (old.some((o) => o.src === "igc")) return false;        // the phone's own IGC is better than the live points
    if (this.rows("SELECT 1 FROM gone WHERE owner = ? AND t0 <= ? AND t1 >= ? LIMIT 1", owner, t1 + 60, t0 - 60).length) return false;   // thrown away
    if (old.length === 1 && old[0].n >= f.length && Math.abs(old[0].t1 - t1) < 2) return false;
    const meta = { name: p.name || "Pilot", glider: p.glider || "", cls: normClass(p.cls) };
    await this.store(owner, old, f, await gzip(toIgc(f, meta)), meta, vis, "live", Number.isFinite(p.tz) ? p.tz : 330);
    return true;
  }
  /** The phone's own IGC file of a flight (uploaded after landing, or earlier flights sent from Settings): replaces the
   *  live-track version of the same flight. Returns {fid, vis} or an error message. */
  async saveIgc(owner, b) {
    const text = String(b.igc || "");
    const f = igcPoints(text);
    if (f.length < 30 || f[f.length - 1][0] - f[0][0] < MIN_FLIGHT_S) return { error: "Too short to keep (under 3 minutes)" };
    if (f[f.length - 1][0] < Date.now() / 1000 - KEEP_DAYS * 86400) return { error: "Older than 2 years" };
    const t0 = f[0][0], t1 = f[f.length - 1][0];
    const old = this.rows("SELECT id, src, t1, n, vis, site, glider, cls, edited FROM flights WHERE owner = ? AND t0 <= ? AND t1 >= ?", owner, t1 + 60, t0 - 60);
    const hd = (re) => { const m = re.exec(text); return m ? clean(m[1].trim(), 40) : ""; };
    const meta = { name: clean(b.name, 40) || hd(/^HFPLT[^:\r\n]*:(.*)$/m) || "Pilot", glider: clean(b.glider, 40) || hd(/^HFGTY[^:\r\n]*:(.*)$/m),
      cls: normClass(b.cls) };
    let gz = await gzip(text);
    // without R2 a file has to fit in one database row (2 MB): then only the track (H, B and G records) is kept
    if (!this.bucket() && gz.byteLength > 1900000) gz = await gzip(text.split(/\r?\n/).filter((l) => /^[AHBG]/.test(l)).join("\r\n") + "\r\n");
    const vis = b.vis === "pub" ? "pub" : "me";
    const tz = Number.isFinite(+b.tz) && b.tz !== null ? Math.max(-720, Math.min(840, Math.round(+b.tz))) : 330;
    const id = await this.store(owner, old, f, gz, meta, vis, "igc", tz);
    return { fid: id, vis: old.length ? old[0].vis : vis, replaced: old.length > 0 };
  }
  /** Saves a flight's file and its row; old: rows of the same flight (overlapping in time), replaced by this one. */
  async store(owner, old, f, gz, meta, vis, src, tz) {
    const t0 = f[0][0], t1 = f[f.length - 1][0];
    const id = old.length ? old[0].id : rid(10);
    for (const o of old.slice(1)) { this.sql.exec("DELETE FROM flights WHERE id = ?", o.id); await this.delFile(o.id); }
    // a flight already kept keeps its Public / Only me, as the pilot may have changed it on My flights
    if (old.length) vis = old[0].vis;
    const st = asStats(score(f.map((q) => [q[1], q[2]])));
    let maxalt = -1e9; for (const q of f) if (q[3] > maxalt) maxalt = q[3];
    await this.putFile(id, gz);
    // the pilot's own edits (takeoff name, glider, class) stay
    const ed = old.length && old[0].edited ? old[0] : null;
    const site = ed ? ed.site : await this.siteName(f[0][1], f[0][2]);
    this.sql.exec(`INSERT OR REPLACE INTO flights(id, owner, day, t0, t1, tz, lat, lon, llat, llon, site, name, glider, dur, xc, tri, tt, pts,
      maxalt, toalt, n, vis, src, bytes, created, cls, edited) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)`,
      id, owner, localDay(t0, tz), t0, t1, tz, f[0][1], f[0][2], f[f.length - 1][1], f[f.length - 1][2], site, meta.name, ed ? ed.glider : meta.glider,
      Math.round(t1 - t0), st.xc || 0, st.tri || 0, st.tt || null, st.pts || 0, Math.round(maxalt), Math.round(f[0][3] || 0), f.length,
      vis, src, gz.byteLength, Date.now() / 1000, ed ? ed.cls : meta.cls || "", ed ? 1 : 0);
    return id;
  }
  /** A name for a takeoff: the known takeoff within 1 km (takeoffs.js), else the nearest village or town (OSM).
   *  Never a name a pilot typed for their own flight: that stays theirs. */
  async siteName(lat, lon) {
    let best = null, bd = TAKEOFF_KM;
    for (const t of TAKEOFFS) { const d = km(t, { lat, lon }); if (d <= bd) { bd = d; best = t; } }
    if (best) return best.name;
    const k = lat.toFixed(2) + "," + lon.toFixed(2);
    const c = this.rows("SELECT name FROM places WHERE k = ?", k)[0];
    if (c) return c.name;
    let name = "";
    try {
      const r = await fetch(`https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=14&accept-language=en&lat=${lat.toFixed(5)}&lon=${lon.toFixed(5)}`,
        { headers: { "user-agent": "SkyNav flight archive (skynav.support@gmail.com)" } });
      if (r.ok) { const j = await r.json(), a = j.address || {};
        name = clean(a.village || a.hamlet || a.suburb || a.town || a.city || a.municipality || a.county || a.state || "", 60); }
    } catch (e) {}
    this.sql.exec("INSERT OR REPLACE INTO places(k, name, t) VALUES(?, ?, ?)", k, name, Date.now() / 1000);
    return name;
  }
  /** Once a day: flights older than 2 years, old sessions and link codes. */
  async cleanup(now) {
    if (!this.sql || now - this.cleanedAt < 86400) return;
    this.cleanedAt = now;
    const old = this.rows("SELECT id FROM flights WHERE t1 < ? LIMIT 500", now - KEEP_DAYS * 86400);
    for (const o of old) { this.sql.exec("DELETE FROM flights WHERE id = ?", o.id); await this.delFile(o.id); }
    this.sql.exec("DELETE FROM sess WHERE seen < ?", now - SESSION_S);
    this.sql.exec("DELETE FROM links WHERE created < ?", now - 3600);
    this.sql.exec("DELETE FROM gone WHERE at < ?", now - 3 * 86400);      // the live points are long gone by then
  }

  // ---- browser sessions
  async sessionOwner(req, now) {
    const m = /(?:^|;\s*)skyf=([A-Za-z0-9]{20,64})/.exec(req.headers.get("cookie") || "");
    if (!m) return null;
    const h = await sha("sid:" + m[1]);
    const r = this.rows("SELECT owner, seen FROM sess WHERE sidh = ?", h)[0];
    if (!r || now - r.seen > SESSION_S) return null;
    if (now - r.seen > 3600) this.sql.exec("UPDATE sess SET seen = ? WHERE sidh = ?", now, h);
    return { owner: r.owner, sidh: h };
  }
  async newSession(owner, req, now) {
    const sid = rid(32);
    const ua = (req.headers.get("user-agent") || "").replace(/[<>&"]/g, "");
    this.sql.exec("INSERT INTO sess(sidh, owner, created, seen, ua) VALUES(?, ?, ?, ?, ?)", await sha("sid:" + sid), owner, now, now, uaShort(ua));
    return `${COOKIE}=${sid}; Path=/; Max-Age=${SESSION_S}; HttpOnly; Secure; SameSite=Lax`;
  }
  flightRow(r, mine) {
    return { id: r.id, day: r.day, t0: Math.round(r.t0), t1: Math.round(r.t1), tz: r.tz, site: r.site || "", name: r.name, glider: r.glider,
      dur: r.dur, xc: r.xc, tri: r.tri, tt: r.tt, pts: r.pts, maxalt: r.maxalt, gain: r.maxalt - r.toalt, lat: r.lat, lon: r.lon, cls: r.cls || "",
      ...(mine ? { vis: r.vis, mine: true } : {}) };
  }

  /** /api/link/… and /api/arc/…: a Response, or null if it isn't one of these. */
  async handle(req, url, now) {
    const path = url.pathname;
    if (!path.startsWith("/api/link/") && !path.startsWith("/api/arc/")) return null;
    if (!this.sql) return json({ error: "archive not available" }, 503);
    await this.cleanup(now);
    const body = req.method === "POST" ? await req.json().catch(() => ({})) : {};
    // the app: its phone id + private key
    const app = async () => (body.id && (await this.checkKey(clean(body.id, 64), body.ak, body.name)) ? clean(body.id, 64) : null);

    // a browser asks for a code to show (QR + 6 digits); it keeps "lt", a secret only it has, to collect the result
    if (path === "/api/link/new" && req.method === "POST") {
      let code = code6();
      for (let i = 0; i < 5 && this.rows("SELECT 1 FROM links WHERE code = ? AND created > ?", code, now - CODE_S).length; i++) code = code6();
      const lt = rid(32);
      this.sql.exec("INSERT INTO links(lth, code, created, owner) VALUES(?, ?, ?, NULL)", await sha("lt:" + lt), code, now);
      return json({ code, lt, exp: CODE_S });
    }
    // the app confirms the code it scanned or that was typed in
    if (path === "/api/link/confirm" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "This phone isn't recognised. Update SkyNav and try again." }, 403);
      const code = String(body.code || "").replace(/\D/g, "").slice(-6);
      const r = this.rows("SELECT lth FROM links WHERE code = ? AND created > ? AND owner IS NULL", code, now - CODE_S)[0];
      if (!r) return json({ error: "That code has expired or was already used. Refresh the page on your computer for a new one." }, 404);
      this.sql.exec("UPDATE links SET owner = ? WHERE lth = ?", owner, r.lth);
      return json({ ok: true });
    }
    // the app opens "My flights" in the phone's browser: a one-time code that's already confirmed. next: a page of this
    // site to go on to once signed in (a flight's replay with its Air buddies)
    if (path === "/api/link/open" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "not recognised" }, 403);
      const lt = rid(32);
      this.sql.exec("INSERT INTO links(lth, code, created, owner) VALUES(?, '', ?, ?)", await sha("lt:" + lt), now, owner);
      const next = /^\/(replay\?f=[A-Za-z0-9]{6,16}|flights)$/.test(String(body.next || "")) ? body.next : "";
      return json({ url: `${url.origin}/flights#t=${lt}${next ? "&next=" + encodeURIComponent(next) : ""}` });
    }
    // the app sends a flight's IGC file (after landing; earlier flights from Settings → Flight archive)
    if (path === "/api/arc/upload" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "This phone isn't recognised" }, 403);
      if (String(body.igc || "").length > 12e6) return json({ error: "File too big" }, 413);
      const r = await this.saveIgc(owner, body);
      return r.error ? json(r, 422) : json(r);
    }
    // the browser collects the result: signed in (cookie) once the app has confirmed
    if (path === "/api/link/poll" && req.method === "POST") {
      const lth = await sha("lt:" + String(body.lt || ""));
      const r = this.rows("SELECT owner, created FROM links WHERE lth = ?", lth)[0];
      if (!r || now - r.created > CODE_S + 30) return json({ expired: true });
      if (!r.owner) return json({ wait: true });
      this.sql.exec("DELETE FROM links WHERE lth = ?", lth);
      return json({ ok: true }, 200, { "set-cookie": await this.newSession(r.owner, req, now) });
    }
    // the app: browsers signed in with this phone, and signing them out
    if (path === "/api/link/list" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "not recognised" }, 403);
      return json({ sessions: this.rows("SELECT sidh, created, seen, ua FROM sess WHERE owner = ? ORDER BY seen DESC", owner)
        .map((s) => ({ id: s.sidh.slice(0, 16), created: Math.round(s.created), seen: Math.round(s.seen), ua: s.ua })) });
    }
    if (path === "/api/link/revoke" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "not recognised" }, 403);
      if (body.all) this.sql.exec("DELETE FROM sess WHERE owner = ?", owner);
      else this.sql.exec("DELETE FROM sess WHERE owner = ? AND substr(sidh, 1, 16) = ?", owner, String(body.sid || ""));
      return json({ ok: true });
    }

    // the home page: the latest public flights, each with a small copy of its track (no sign-in)
    if (path === "/api/arc/latest") {
      const n = Math.max(1, Math.min(12, +url.searchParams.get("n") || 6));
      // the latest day first; on a day with more flights than fit, the longest XC ones (then the latest)
      const rows = this.rows("SELECT * FROM flights WHERE vis = 'pub' AND dur >= ? ORDER BY day DESC, COALESCE(xc, 0) DESC, t0 DESC LIMIT ?", MIN_FLIGHT_S, n);
      const out = [];
      for (const r of rows) {
        let prev = null;
        try { prev = r.prev ? JSON.parse(r.prev) : null; } catch (e) {}
        if (prev && prev.length && prev[0].length < 4) prev = null;   // made before the climb was kept: make it again
        if (!prev) {
          const buf = await this.getFile(r.id);
          if (buf) {
            prev = previewTrack(igcPoints(await gunzip(buf)));
            this.sql.exec("UPDATE flights SET prev = ? WHERE id = ?", JSON.stringify(prev), r.id);
          }
        }
        if (!prev || prev.length < 2) continue;
        out.push({ ...this.flightRow(r, false), track: prev });
      }
      return json({ flights: out }, 200, { "cache-control": "public, max-age=120" });
    }

    // All flights: every public flight, newest first (no tracks; 1000 at a time, older ones with ?before=<t0>)
    if (path === "/api/arc/public") {
      const before = +url.searchParams.get("before") || 4e9;
      const rows = this.rows("SELECT * FROM flights WHERE vis = 'pub' AND t0 < ? ORDER BY t0 DESC LIMIT 1000", before);
      return json({ flights: rows.map((r) => this.flightRow(r, false)), more: rows.length === 1000 }, 200, { "cache-control": "public, max-age=60" });
    }

    const ses = await this.sessionOwner(req, now);
    const me = ses ? ses.owner : null;
    if (path === "/api/link/logout" && req.method === "POST") {
      if (ses) { if (body.all) this.sql.exec("DELETE FROM sess WHERE owner = ?", me); else this.sql.exec("DELETE FROM sess WHERE sidh = ?", ses.sidh); }
      return json({ ok: true }, 200, { "set-cookie": `${COOKIE}=; Path=/; Max-Age=0; HttpOnly; Secure; SameSite=Lax` });
    }
    // My flights (signed-in browser, or the app with its key)
    if (path === "/api/arc/me") {
      const owner = me || (req.method === "POST" ? await app() : null);
      if (!owner) return json({ error: "not signed in" }, 401);
      const a = this.rows("SELECT name FROM accts WHERE owner = ?", owner)[0];
      const fl = this.rows("SELECT * FROM flights WHERE owner = ? ORDER BY t0 DESC LIMIT 2000", owner);
      return json({ name: (a && a.name) || (fl[0] && fl[0].name) || "", keepDays: KEEP_DAYS, flights: fl.map((r) => this.flightRow(r, true)) });
    }
    // one flight and its Air buddies: public flights, or your own
    let m = /^\/api\/arc\/flight\/([A-Za-z0-9]{6,16})$/.exec(path);
    if (m) {
      const r = this.rows("SELECT * FROM flights WHERE id = ?", m[1])[0];
      if (!r || (r.vis !== "pub" && r.owner !== me)) return json({ error: "This flight isn't public, or it was deleted." }, 404);
      const day = this.rows("SELECT * FROM flights WHERE day = ? AND id != ? AND lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? ORDER BY t0",
        r.day, r.id, r.lat - 0.03, r.lat + 0.03, r.lon - 0.04, r.lon + 0.04);
      const buddies = day.filter((b) => (b.vis === "pub" || b.owner === me) && km(b, r) <= SAME_SITE_KM).map((b) => this.flightRow(b, b.owner === me));
      return json({ flight: this.flightRow(r, r.owner === me), buddies, signedIn: !!me });
    }
    m = /^\/api\/arc\/igc\/([A-Za-z0-9]{6,16})$/.exec(path);
    if (m) {
      const r = this.rows("SELECT * FROM flights WHERE id = ?", m[1])[0];
      if (!r || (r.vis !== "pub" && r.owner !== me)) return json({ error: "not found" }, 404);
      const buf = await this.getFile(r.id);
      if (!buf) return json({ error: "file missing" }, 404);
      const fn = `${r.day}-${(r.name || "pilot").replace(/[^A-Za-z0-9]+/g, "-")}-${r.id}.igc`;
      return new Response(await gunzip(buf), { headers: { "content-type": "text/plain; charset=utf-8", "cache-control": r.vis === "pub" ? "public, max-age=3600" : "private, no-store",
        ...(url.searchParams.get("dl") ? { "content-disposition": `attachment; filename="${fn}"` } : {}) } });
    }
    // your own flight: public / only me, or delete it (signed-in browser, or the app)
    if ((path === "/api/arc/vis" || path === "/api/arc/del") && req.method === "POST") {
      const owner = me || (await app());
      if (!owner) return json({ error: "not signed in" }, 401);
      const r = this.rows("SELECT id, t0, t1 FROM flights WHERE id = ? AND owner = ?", String(body.fid || ""), owner)[0];
      if (!r) return json({ error: "not found" }, 404);
      if (path === "/api/arc/del") this.sql.exec("INSERT INTO gone(owner, t0, t1, at) VALUES(?, ?, ?, ?)", owner, r.t0, r.t1, Date.now() / 1000);
      if (path === "/api/arc/vis") this.sql.exec("UPDATE flights SET vis = ? WHERE id = ?", body.vis === "pub" ? "pub" : "me", r.id);
      else { this.sql.exec("DELETE FROM flights WHERE id = ?", r.id); await this.delFile(r.id); }
      return json({ ok: true });
    }
    // the app threw a recording away (Discard: not a flight, or not a flight by its own checks: a walk, a drive): the
    // live track of that time goes too, and isn't saved again
    if (path === "/api/arc/discard" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "not recognised" }, 403);
      const t0 = +body.t0, t1 = +body.t1;
      if (!(t0 > 1e9 && t1 >= t0 && t1 - t0 < 86400)) return json({ error: "bad times" }, 400);
      this.sql.exec("INSERT INTO gone(owner, t0, t1, at) VALUES(?, ?, ?, ?)", owner, t0, t1, Date.now() / 1000);
      const rs = this.rows("SELECT id FROM flights WHERE owner = ? AND src = 'live' AND t0 <= ? AND t1 >= ?", owner, t1 + 60, t0 - 60);
      for (const o of rs) { this.sql.exec("DELETE FROM flights WHERE id = ?", o.id); await this.delFile(o.id); }
      return json({ ok: true, deleted: rs.length });
    }
    // your own flight's details: takeoff name, glider, class (signed-in browser, or the app). The IGC file stays as it
    // was recorded (its signature must stay valid); these are what My flights, Air buddies and the replay show
    if (path === "/api/arc/edit" && req.method === "POST") {
      const owner = me || (await app());
      if (!owner) return json({ error: "not signed in" }, 401);
      const r = this.rows("SELECT id FROM flights WHERE id = ? AND owner = ?", String(body.fid || ""), owner)[0];
      if (!r) return json({ error: "not found" }, 404);
      const site = clean(body.site, 60).trim(), glider = clean(body.glider, 40).trim(), cls = CLASSES.includes(body.cls) ? body.cls : "";
      this.sql.exec("UPDATE flights SET site = ?, glider = ?, cls = ?, edited = 1 WHERE id = ?", site, glider, cls, r.id);
      return json({ ok: true, site, glider, cls });
    }
    // the app deletes all your flights from the server (Settings → Flight archive → Delete all)
    if (path === "/api/arc/delall" && req.method === "POST") {
      const owner = await app(); if (!owner) return json({ error: "not recognised" }, 403);
      for (const r of this.rows("SELECT id FROM flights WHERE owner = ?", owner)) { this.sql.exec("DELETE FROM flights WHERE id = ?", r.id); await this.delFile(r.id); }
      this.sql.exec("DELETE FROM sess WHERE owner = ?", owner);
      // everything else about this phone too: its record (pilot name, hashed key), pending sign-in codes and the
      // notes of flights deleted one by one. It's made again only if the app sends a flight later.
      this.sql.exec("DELETE FROM links WHERE owner = ?", owner);
      this.sql.exec("DELETE FROM gone WHERE owner = ?", owner);
      this.sql.exec("DELETE FROM accts WHERE owner = ?", owner);
      return json({ ok: true });
    }
    return json({ error: "not found" }, 404);
  }
}

/** "Chrome on Windows" from a browser's user agent (shown in the app's list of signed-in browsers). */
function uaShort(ua) {
  const b = /Edg\//.test(ua) ? "Edge" : /OPR\//.test(ua) ? "Opera" : /Firefox\//.test(ua) ? "Firefox" : /Chrome\//.test(ua) ? "Chrome" : /Safari\//.test(ua) ? "Safari" : "Browser";
  const o = /Windows/.test(ua) ? "Windows" : /Android/.test(ua) ? "Android" : /iPhone|iPad/.test(ua) ? "iPhone/iPad" : /Mac OS X/.test(ua) ? "Mac" : /Linux/.test(ua) ? "Linux" : "";
  return o ? `${b} on ${o}` : b;
}

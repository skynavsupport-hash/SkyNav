// SkyNav Task Builder core: waypoint parsers, route optimiser, XCTrack task QR (v2) and .xctsk (v1).
// Pure functions, no DOM: shared by the page and the Node tests.
(function (root) {
  "use strict";
  const R = 6371000;
  const rad = (d) => (d * Math.PI) / 180, deg = (r) => (r * 180) / Math.PI;

  function dist(a, b) {
    const dLat = rad(b.lat - a.lat), dLon = rad(b.lon - a.lon);
    const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(dLon / 2) ** 2;
    return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
  }
  function bearing(a, b) {
    const y = Math.sin(rad(b.lon - a.lon)) * Math.cos(rad(b.lat));
    const x = Math.cos(rad(a.lat)) * Math.sin(rad(b.lat)) - Math.sin(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.cos(rad(b.lon - a.lon));
    return (deg(Math.atan2(y, x)) + 360) % 360;
  }
  function angleDiff(a, b) { let d = (a - b) % 360; if (d > 180) d -= 360; if (d < -180) d += 360; return d; }
  // point at distance d (m), bearing b (deg) from c (flat-earth, fine for task sizes)
  function offset(c, d, b) {
    const br = rad(b);
    return { lat: c.lat + deg((d * Math.cos(br)) / R), lon: c.lon + deg((d * Math.sin(br)) / (R * Math.cos(rad(c.lat)))) };
  }

  // ---------------- waypoint files ----------------
  const wp = (name, lat, lon, ele, desc) => ({ name: String(name || "").trim(), lat, lon, ele: Math.round(ele || 0), desc: String(desc || "").trim() });

  function splitCsv(line) {
    const out = []; let sb = "", q = false;
    for (let i = 0; i < line.length; i++) {
      const c = line[i];
      if (c === '"' && q && line[i + 1] === '"') { sb += '"'; i++; }
      else if (c === '"') q = !q;
      else if (c === "," && !q) { out.push(sb.trim()); sb = ""; }
      else sb += c;
    }
    out.push(sb.trim()); return out;
  }
  function cupCoord(s, degDigits, pos, neg) {
    const m = new RegExp(`^(\\d{${degDigits}})(\\d{2}\\.\\d+)([${pos}${neg}])$`, "i").exec(String(s).trim());
    if (!m) return null;
    const v = +m[1] + +m[2] / 60; return m[3].toUpperCase() === neg ? -v : v;
  }
  function elev(s) {
    const m = /^\s*(-?[\d.]+)\s*(m|ft)?\s*$/i.exec(String(s || "")); if (!m) return 0;
    return (m[2] || "").toLowerCase() === "ft" ? +m[1] * 0.3048 : +m[1];
  }
  function parseCup(t) {
    const out = []; let h = null;
    for (const raw of t.split(/\r?\n/)) {
      const line = raw.trim(); if (!line) continue;
      if (/^-----Related Tasks/i.test(line)) break;
      const f = splitCsv(line);
      if (!h && (f[0] || "").toLowerCase() === "name") { h = f.map((x) => x.toLowerCase()); continue; }
      const H = h || ["name", "code", "country", "lat", "lon", "elev", "style", "rwdir", "rwlen", "freq", "desc"];
      const col = (n) => { const i = H.indexOf(n); return i >= 0 && i < f.length ? f[i] : undefined; };
      const lat = cupCoord(col("lat"), 2, "N", "S"), lon = cupCoord(col("lon"), 3, "E", "W");
      if (lat == null || lon == null) continue;
      out.push(wp(col("name") || col("code"), lat, lon, elev(col("elev")), col("desc")));
    }
    return out;
  }
  function parseOzi(t) {
    return t.split(/\r?\n/).slice(4).map((l) => l.split(",").map((x) => x.trim())).filter((f) => f.length >= 4 && isFinite(+f[2]) && isFinite(+f[3]) && f[2] !== "")
      .map((f) => { const ft = +f[14]; return wp(f[1], +f[2], +f[3], isFinite(ft) && ft > -777 ? ft * 0.3048 : 0, f[10]); });
  }
  function parseCompe(t) {
    const re = /^W\s+(\S+)\s+A\s+(-?[\d.]+)\D*([NS])\s+(-?[\d.]+)\D*([EW])\s+\S+\s+\S+\s+(-?[\d.]+)\s*(.*)$/;
    return t.split(/\r?\n/).map((l) => re.exec(l.trim())).filter(Boolean)
      .map((g) => wp(g[1], g[3] === "S" ? -g[2] : +g[2], g[5] === "W" ? -g[4] : +g[4], +g[6], g[7]));
  }
  function parseGeo(t) {
    const re = /^(\S+)\s+([NS])\s+(\d+)\s+(\d+)\s+([\d.]+)\s+([EW])\s+(\d+)\s+(\d+)\s+([\d.]+)\s+(-?\d+)\s*(.*)$/;
    const dms = (d, m, s) => +d + m / 60 + s / 3600;
    return t.split(/\r?\n/).map((l) => re.exec(l.trim())).filter(Boolean).map((g) => {
      const lat = dms(g[3], g[4], g[5]) * (g[2] === "S" ? -1 : 1), lon = dms(g[7], g[8], g[9]) * (g[6] === "W" ? -1 : 1);
      return wp(g[1], lat, lon, +g[10], g[11]);
    });
  }
  function utmToLatLon(zone, north, E, N) {
    const a = 6378137, f = 1 / 298.257223563, k0 = 0.9996, n = f / (2 - f);
    const A = (a / (1 + n)) * (1 + (n * n) / 4 + n ** 4 / 64);
    const beta = [n / 2 - (2 * n * n) / 3 + (37 * n ** 3) / 96, (n * n) / 48 + n ** 3 / 15, (17 * n ** 3) / 480];
    const delta = [2 * n - (2 * n * n) / 3 - 2 * n ** 3, (7 * n * n) / 3 - (8 * n ** 3) / 5, (56 * n ** 3) / 15];
    const xi = (north ? N : N - 1e7) / (k0 * A), eta = (E - 5e5) / (k0 * A);
    let xiP = xi, etaP = eta;
    for (let j = 1; j <= 3; j++) {
      xiP -= beta[j - 1] * Math.sin(2 * j * xi) * Math.cosh(2 * j * eta);
      etaP -= beta[j - 1] * Math.cos(2 * j * xi) * Math.sinh(2 * j * eta);
    }
    const chi = Math.asin(Math.sin(xiP) / Math.cosh(etaP));
    let lat = chi; for (let j = 1; j <= 3; j++) lat += delta[j - 1] * Math.sin(2 * j * chi);
    const lon = rad(zone * 6 - 183) + Math.atan(Math.sinh(etaP) / Math.cos(xiP));
    return [deg(lat), deg(lon)];
  }
  function parseUtm(t) {
    const re = /^(\S+)\s+(\d{1,2})([C-HJ-NP-X])\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s*(.*)$/i;
    return t.split(/\r?\n/).map((l) => re.exec(l.trim())).filter(Boolean).map((g) => {
      const [lat, lon] = utmToLatLon(+g[2], g[3].toUpperCase() >= "N", +g[4], +g[5]);
      return wp(g[1], lat, lon, +g[6], g[7]);
    });
  }
  function parseGpx(t) {
    const out = [], re = /<wpt\b([^>]*)>([\s\S]*?)<\/wpt>/gi; let m;
    const attr = (a, n) => { const x = new RegExp(`\\b${n}\\s*=\\s*["']([^"']+)["']`).exec(a); return x ? +x[1] : null; };
    const tag = (b, n) => { const x = new RegExp(`<${n}>([\\s\\S]*?)</${n}>`).exec(b); return x ? x[1].replace("<![CDATA[", "").replace("]]>", "").trim() : ""; };
    while ((m = re.exec(t))) {
      const lat = attr(m[1], "lat"), lon = attr(m[1], "lon"); if (lat == null || lon == null) continue;
      out.push(wp(tag(m[2], "name"), lat, lon, +tag(m[2], "ele") || 0, tag(m[2], "desc")));
    }
    return out;
  }
  /** Any supported waypoint file → [{name, lat, lon, ele, desc}]. A task file gives its turnpoints. */
  function parseWaypoints(fileName, text) {
    const t = text.replace(/^﻿/, ""), lower = (fileName || "").toLowerCase();
    if (lower.endsWith(".xctsk") || lower.endsWith(".json") || /^\s*\{/.test(t) || /^XCTSK/.test(t.trim()))
      return parseTask(t).points.map((p) => p.wp);
    if (lower.endsWith(".gpx") || t.includes("<gpx")) return parseGpx(t);
    if (lower.endsWith(".cup") || /^name,/i.test(t.split(/\r?\n/)[0] || "")) return parseCup(t);
    if (t.includes("OziExplorer")) return parseOzi(t);
    if (t.includes("$FormatGEO")) return parseGeo(t);
    if (t.includes("$FormatUTM")) return parseUtm(t);
    const c = parseCompe(t); return c.length ? c : parseCup(t);
  }

  // ---------------- task model ----------------
  // task = { points: [{wp, type: "TAKEOFF"|"SSS"|"TURNPOINT"|"ESS", radius, shape: "CYLINDER"|"SECTOR"}],
  //          sssType: "RACE"|"ELAPSED-TIME", sssDirection: "EXIT"|"ENTER", gates: [sec UTC], goalType: "CYLINDER"|"LINE",
  //          deadline: sec UTC|null, takeoffOpen: sec|null, takeoffClose: sec|null }
  const fmtTime = (s) => { s = ((s % 86400) + 86400) % 86400; const p = (n) => String(n).padStart(2, "0"); return `${p(Math.floor(s / 3600))}:${p(Math.floor((s % 3600) / 60))}:${p(s % 60)}Z`; };
  const parseTime = (s) => { const m = /^(\d{1,2}):(\d{2})(?::(\d{2}))?Z?$/.exec(String(s || "").trim()); return m ? +m[1] * 3600 + +m[2] * 60 + (+m[3] || 0) : null; };

  function sectorAxis(task, i) {
    const c = task.points[i] && task.points[i].wp; if (!c) return null;
    const prev = task.points[i - 1] && task.points[i - 1].wp, next = task.points[i + 1] && task.points[i + 1].wp;
    if (prev && next) {
      const a = rad(bearing(c, prev)), b = rad(bearing(c, next));
      return (deg(Math.atan2(Math.sin(a) + Math.sin(b), Math.cos(a) + Math.cos(b))) + 180 + 360) % 360;
    }
    if (prev) return bearing(prev, c);
    if (next) return (bearing(c, next) + 180) % 360;
    return null;
  }

  function bestOnCircle(tp, prev, next) {
    const c = tp.wp; if (tp.radius <= 1) return { lat: c.lat, lon: c.lon };
    const at = (a) => offset(c, tp.radius, deg(a));
    const cost = (a) => { const x = at(a); return dist(prev, x) + (next ? dist(x, next) : 0); };
    let best = 0, bestC = Infinity; const steps = 72;
    for (let k = 0; k < steps; k++) { const a = (2 * Math.PI * k) / steps, cc = cost(a); if (cc < bestC) { bestC = cc; best = a; } }
    let lo = best - (2 * Math.PI) / steps, hi = best + (2 * Math.PI) / steps; const g = 0.6180339887;
    for (let k = 0; k < 30; k++) { const a1 = hi - g * (hi - lo), a2 = lo + g * (hi - lo); if (cost(a1) < cost(a2)) hi = a2; else lo = a1; }
    return at((lo + hi) / 2);
  }
  /**
   * The point p the goal line is perpendicular to (S7F 2026 6.2.3.1): the optimised route's touch
   * point on the last control zone before goal. Falls back to the last centre over 50 m away.
   */
  function goalLineFrom(task) {
    const n = task.points.length, g = task.points[n - 1].wp;
    if (n >= 2) {
      try {
        const route = optimize({ ...task, goalType: "CYLINDER", points: task.points.map((q, i) => (i === n - 1 ? { ...q, radius: 0 } : q)) });
        const p = route[n - 2];
        if (p && dist(p, g) > 50) return { ...task.points[n - 2].wp, lat: p.lat, lon: p.lon };
      } catch (e) { /* fall through */ }
    }
    for (let i = n - 2; i >= 0; i--) { const w = task.points[i].wp; if (dist(w, g) > 50) return w; }
    return task.points[Math.max(0, n - 2)].wp;
  }
  function goalLineEnds(task) {
    const n = task.points.length, g = task.points[n - 1], before = goalLineFrom(task), leg = bearing(before, g.wp);
    return [offset(g.wp, g.radius, leg - 90), offset(g.wp, g.radius, leg + 90)];
  }
  function closestOnSegment(a, b, p) {
    // flat projection around a
    const k = Math.cos(rad(a.lat));
    const bx = (b.lon - a.lon) * k, by = b.lat - a.lat, px = (p.lon - a.lon) * k, py = p.lat - a.lat;
    const t = Math.max(0, Math.min(1, (px * bx + py * by) / (bx * bx + by * by || 1)));
    return { lat: a.lat + by * t, lon: a.lon + (bx * t) / k };
  }
  /** Optimised touch points, starting at point 0's centre (like SkyNav / XCTrack task distance). */
  function optimize(task) {
    const pts = task.points; if (!pts.length) return [];
    const route = pts.map((p) => ({ lat: p.wp.lat, lon: p.wp.lon }));
    const line = task.goalType === "LINE" && pts.length >= 2;
    for (let pass = 0; pass < 12; pass++) {
      for (let i = 1; i < route.length; i++) {
        const tp = pts[i], prev = route[i - 1], next = route[i + 1];
        if (i === route.length - 1 && line) { const [a, b] = goalLineEnds(task); route[i] = closestOnSegment(a, b, prev); }
        else if (tp.shape === "SECTOR") route[i] = { lat: tp.wp.lat, lon: tp.wp.lon };
        else route[i] = bestOnCircle(tp, prev, next);
      }
    }
    return route;
  }
  function routeLength(route) { let d = 0; for (let i = 1; i < route.length; i++) d += dist(route[i - 1], route[i]); return d; }

  // ---------------- XCTrack formats ----------------
  function encodeZ(lon, lat, alt, radius) {
    let s = "";
    for (const v0 of [Math.round(lon * 1e5), Math.round(lat * 1e5), Math.round(alt), Math.round(radius)]) {
      let x = v0 < 0 ? ~(v0 << 1) : v0 << 1;
      while (x >= 0x20) { s += String.fromCharCode((0x20 | (x & 0x1f)) + 63); x >>= 5; }
      s += String.fromCharCode(x + 63);
    }
    return s;
  }
  function decodeZ(z) {
    const out = []; let i = 0;
    for (let k = 0; k < 4; k++) {
      let result = 0, shift = 0, b;
      do { if (i >= z.length) throw new Error("truncated z"); b = z.charCodeAt(i++) - 63; result |= (b & 0x1f) << shift; shift += 5; } while (b >= 0x20);
      out.push(result & 1 ? ~(result >> 1) : result >> 1);
    }
    return out;
  }
  const goalIndex = (task) => task.points.length - 1;

  /** "XCTSK:" + compact JSON v2 — what XCTrack and SkyNav scan. */
  function toQr(task) {
    const root = { taskType: "CLASSIC", version: 2 };
    root.t = task.points.map((p, i) => {
      const o = { z: encodeZ(p.wp.lon, p.wp.lat, p.wp.ele || 0, p.radius), n: p.wp.name };
      if (p.wp.desc) o.d = p.wp.desc;
      if (p.type === "SSS") o.t = 2; else if (p.type === "ESS" && i !== goalIndex(task)) o.t = 3;
      if (p.shape === "SECTOR") o.sx = 1; // SkyNav extension (XCTrack ignores it)
      return o;
    });
    if (task.takeoffOpen != null) root.to = fmtTime(task.takeoffOpen);
    if (task.takeoffClose != null) root.tc = fmtTime(task.takeoffClose);
    if (task.points.some((p) => p.type === "SSS"))
      root.s = { g: (task.gates || []).map(fmtTime), d: task.sssDirection === "ENTER" ? 1 : 2, t: task.sssType === "ELAPSED-TIME" ? 2 : 1 };
    root.g = {}; if (task.deadline != null) root.g.d = fmtTime(task.deadline); root.g.t = task.goalType === "LINE" ? 1 : 2;
    root.e = 0;
    return "XCTSK:" + JSON.stringify(root);
  }
  /** .xctsk version 1 (the file XCTrack and SkyNav import). */
  function toXctsk(task) {
    const root = { taskType: "CLASSIC", version: 1, earthModel: "WGS84" };
    root.turnpoints = task.points.map((p, i) => {
      const o = {};
      if (p.type === "TAKEOFF") o.type = "TAKEOFF"; else if (p.type === "SSS") o.type = "SSS"; else if (p.type === "ESS" && i !== goalIndex(task)) o.type = "ESS";
      o.radius = Math.round(p.radius);
      if (p.shape === "SECTOR") o.shape = "SECTOR";
      o.waypoint = { name: p.wp.name, description: p.wp.desc || "", lat: p.wp.lat, lon: p.wp.lon, altSmoothed: Math.round(p.wp.ele || 0) };
      return o;
    });
    if (task.takeoffOpen != null || task.takeoffClose != null) {
      root.takeoff = {}; if (task.takeoffOpen != null) root.takeoff.timeOpen = fmtTime(task.takeoffOpen);
      if (task.takeoffClose != null) root.takeoff.timeClose = fmtTime(task.takeoffClose);
    }
    if (task.points.some((p) => p.type === "SSS"))
      root.sss = { type: task.sssType === "ELAPSED-TIME" ? "ELAPSED-TIME" : "RACE", direction: task.sssDirection === "ENTER" ? "ENTER" : "EXIT", timeGates: (task.gates || []).map(fmtTime) };
    root.goal = { type: task.goalType === "LINE" ? "LINE" : "CYLINDER" }; if (task.deadline != null) root.goal.deadline = fmtTime(task.deadline);
    return JSON.stringify(root, null, 2);
  }
  function emptyTask() { return { points: [], sssType: "RACE", sssDirection: "EXIT", gates: [], goalType: "CYLINDER", deadline: null, takeoffOpen: null, takeoffClose: null }; }

  /** Reads .xctsk v1 JSON, v2 JSON, or an XCTSK: QR string. (XCTSKZ: needs zlib: not supported here.) */
  function parseTask(text) {
    let s = String(text).trim().replace(/^﻿/, "");
    if (s.startsWith("XCTSKZ:")) throw new Error("Compressed (XCTSKZ) task codes aren't supported here: export the task as .xctsk instead.");
    if (s.startsWith("XCTSK:")) s = s.slice(6);
    const r = JSON.parse(s), task = emptyTask();
    if ((r.version || 1) >= 2 && r.t) {
      task.points = r.t.map((o) => {
        const z = decodeZ(o.z);
        return { wp: wp(o.n, z[1] / 1e5, z[0] / 1e5, z[2], o.d), type: o.t === 2 ? "SSS" : o.t === 3 ? "ESS" : "TURNPOINT", radius: z[3], shape: o.sx === 1 ? "SECTOR" : "CYLINDER" };
      });
      const sss = task.points.findIndex((p) => p.type === "SSS");
      if (sss > 0 && task.points[0].type === "TURNPOINT") task.points[0].type = "TAKEOFF";
      const S = r.s || {}, G = r.g || {};
      task.sssType = S.t === 2 ? "ELAPSED-TIME" : "RACE"; task.sssDirection = S.d === 1 ? "ENTER" : "EXIT";
      task.gates = (S.g || []).map(parseTime).filter((x) => x != null);
      task.goalType = G.t === 1 ? "LINE" : "CYLINDER"; task.deadline = parseTime(G.d);
      task.takeoffOpen = parseTime(r.to); task.takeoffClose = parseTime(r.tc);
    } else {
      task.points = (r.turnpoints || []).map((o) => {
        const w = o.waypoint || {};
        return { wp: wp(w.name, +w.lat, +w.lon, +w.altSmoothed || 0, w.description), type: o.type === "TAKEOFF" || o.type === "SSS" || o.type === "ESS" ? o.type : "TURNPOINT", radius: +o.radius || 400, shape: o.shape === "SECTOR" ? "SECTOR" : "CYLINDER" };
      });
      const S = r.sss || {}, G = r.goal || {}, T = r.takeoff || {};
      task.sssType = S.type === "ELAPSED-TIME" ? "ELAPSED-TIME" : "RACE"; task.sssDirection = S.direction === "ENTER" ? "ENTER" : "EXIT";
      task.gates = (S.timeGates || []).map(parseTime).filter((x) => x != null);
      task.goalType = G.type === "LINE" ? "LINE" : "CYLINDER"; task.deadline = parseTime(G.deadline);
      task.takeoffOpen = parseTime(T.timeOpen); task.takeoffClose = parseTime(T.timeClose);
    }
    return task;
  }

  /** Problems that make a task unflyable (shown before export). */
  function problems(task) {
    const out = [], p = task.points;
    if (p.length < 2) out.push("Add at least two points.");
    const sss = p.filter((x) => x.type === "SSS").length, ess = p.filter((x) => x.type === "ESS").length;
    if (sss > 1) out.push("Only one point can be the start (SSS).");
    if (ess > 1) out.push("Only one point can be ESS.");
    p.forEach((x, i) => { if (x.type === "TAKEOFF" && i !== 0) out.push(`"${x.wp.name}": takeoff must be the first point.`); });
    const si = p.findIndex((x) => x.type === "SSS"), ei = p.findIndex((x) => x.type === "ESS");
    if (si >= 0 && ei >= 0 && ei < si) out.push("ESS must come after the start.");
    if (sss && !(task.gates || []).length) out.push("Set a start time (start gate).");
    p.forEach((x) => { if (!(x.radius > 0)) out.push(`"${x.wp.name}": radius must be more than 0.`); });
    return out;
  }

  /**
   * Biggest triangles a pilot can score flying the optimised route, scored like XContest: three corners
   * anywhere along the route in flying order; closed when the route comes back to within 20 % of the
   * perimeter of where the triangle started (closing gap = nearest pair of route points, one before
   * the first corner and one after the last); score = perimeter − gap. FAI: every side ≥ 28 % of the
   * perimeter. The route is sampled at up to ~300 points (every 100 m or more).
   * → { free: {score, perimeter, gap, corners:[{lat,lon}×3]} | null, fai: … | null }
   */
  function triangles(route, maxN) {
    if (!route || route.length < 2) return { free: null, fai: null };
    const total = routeLength(route); if (total < 300) return { free: null, fai: null };
    const step = Math.max(100, total / (maxN || 300)), P = [route[0]];
    for (let i = 1; i < route.length; i++) {
      const a = route[i - 1], b = route[i], d = dist(a, b), n = Math.max(1, Math.round(d / step));
      for (let k = 1; k <= n; k++) P.push({ lat: a.lat + ((b.lat - a.lat) * k) / n, lon: a.lon + ((b.lon - a.lon) * k) / n });
    }
    const n = P.length, D = new Float64Array(n * n);
    for (let i = 0; i < n; i++) for (let j = i + 1; j < n; j++) { const d = dist(P[i], P[j]); D[i * n + j] = d; D[j * n + i] = d; }
    // G[i][k] = smallest distance between a point at or before i and one at or after k
    const G = new Float64Array(n * n);
    for (let i = 0; i < n; i++) for (let k = n - 1; k >= i; k--) {
      let g = D[i * n + k];
      if (i > 0 && G[(i - 1) * n + k] < g) g = G[(i - 1) * n + k];
      if (k < n - 1 && G[i * n + k + 1] < g) g = G[i * n + k + 1];
      G[i * n + k] = g;
    }
    let free = null, fai = null, bf = 0, bF = 0;
    for (let i = 0; i < n - 2; i++) for (let k = i + 2; k < n; k++) {
      const c = D[i * n + k], gap = G[i * n + k];
      for (let j = i + 1; j < k; j++) {
        const a = D[i * n + j], b = D[j * n + k], per = a + b + c;
        if (gap > 0.2 * per) continue;
        const sc = per - gap;
        if (sc > bf) { bf = sc; free = { score: sc, perimeter: per, gap, corners: [P[i], P[j], P[k]] }; }
        if (sc > bF && Math.min(a, b, c) >= 0.28 * per) { bF = sc; fai = { score: sc, perimeter: per, gap, corners: [P[i], P[j], P[k]] }; }
      }
    }
    return { free, fai };
  }

  /**
   * FAI triangle areas on both sides of the leg A→B: where a third corner C makes every side at least
   * 28 % of the perimeter P. With d = |AB| that needs d/0.44 ≤ P ≤ d/0.28; for each P, C lies on the
   * ellipse |CA| + |CB| = P − d, between |CB| = 0.28 P and |CA| = 0.28 P.
   * → { sides: [{ area: [{lat,lon}…] (closed ring), rings: [{ km, pts: [{lat,lon}…] }] }×2], min: km, max: km }
   */
  function faiAreas(A, B, ringsWanted) {
    const d = dist(A, B); if (d < 200) return null;
    const brg = bearing(A, B), Pmin = d / 0.44, Pmax = d / 0.28;
    // flat frame: A at 0,0, B at d,0; y to the left (side 1) or right (side −1)
    const at = (P, t, side) => {
      const s = P - d, a = 0.28 * P + t * (s - 0.56 * P), b = s - a;   // a = |CB|, b = |CA|
      const x = (b * b - a * a + d * d) / (2 * d), y = Math.sqrt(Math.max(0, b * b - x * x)) * side;
      const r = Math.hypot(x, y), ang = brg + (Math.atan2(-y, x) * 180) / Math.PI;   // −y: left of the leg is anticlockwise
      return offset(A, r, ang);
    };
    const NP = 40, NT = 30, sides = [];
    for (const side of [1, -1]) {
      const area = [];
      for (let k = 0; k <= NP; k++) area.push(at(Pmin + ((Pmax - Pmin) * k) / NP, 0, side));
      for (let k = 1; k <= NT; k++) area.push(at(Pmax, k / NT, side));
      for (let k = NP - 1; k >= 0; k--) area.push(at(Pmin + ((Pmax - Pmin) * k) / NP, 1, side));
      area.push(area[0]);
      // rings: round perimeters (km) inside the range, at most ~5
      const span = (Pmax - Pmin) / 1000, steps = [1, 2, 5, 10, 20, 25, 50, 100, 200];
      const st = steps.find((x) => span / x <= (ringsWanted || 5)) || 500, rings = [];
      for (let km = Math.ceil(Pmin / 1000 / st) * st; km * 1000 <= Pmax; km += st) {
        const pts = []; for (let k = 0; k <= NT; k++) pts.push(at(km * 1000, k / NT, side));
        rings.push({ km, pts });
      }
      sides.push({ area, rings });
    }
    return { sides, min: Pmin / 1000, max: Pmax / 1000, leg: d / 1000 };
  }

  root.TaskCore = { faiAreas, triangles, goalLineFrom, dist, bearing, angleDiff, offset, parseWaypoints, parseCup, parseOzi, parseUtm, parseGpx, parseGeo, parseCompe, utmToLatLon,
    sectorAxis, optimize, routeLength, goalLineEnds, toQr, toXctsk, parseTask, encodeZ, decodeZ, fmtTime, parseTime, emptyTask, problems };
})(typeof window !== "undefined" ? window : globalThis);

// SkyNav competition scoring, part 1: evaluating one pilot's track against a task
// (FAI Sporting Code S7A/S7F definitions, paragliding): start, turnpoints, ESS, goal, flown
// distance, speed-section time and the distance-to-ESS curve used for leading points.
// Pure functions, no DOM: shared by the comp admin page and the Node tests. Needs TaskCore.
(function (root) {
  "use strict";
  const TC = root.TaskCore;
  const N_CAND = 180;      // candidate touch points per cylinder (2° apart)
  const N_LINE = 41;       // candidate points along a goal line
  const RAD = Math.PI / 180;

  // ---------------- WGS84 distances ----------------
  // S7F 7.1 measures on the WGS84 ellipsoid. Within a task area (≤ ~100 km) the local meridional (M) and
  // prime-vertical (N) radii at the task centre with the pair's mid latitude are accurate to a few cm per km,
  // and far cheaper than a full geodesic, which matters with ~10⁷ distance evaluations per pilot.
  const WGS_A = 6378137, WGS_E2 = 0.00669437999014;
  let M_R = 6367000, N_R = 6389000;
  function setOrigin(lat) {
    const s = Math.sin(lat * RAD), w = 1 - WGS_E2 * s * s;
    M_R = WGS_A * (1 - WGS_E2) / Math.pow(w, 1.5); N_R = WGS_A / Math.sqrt(w);
  }
  function dist(a, b) {
    const dy = (b.lat - a.lat) * RAD * M_R, dx = (b.lon - a.lon) * RAD * N_R * Math.cos((a.lat + b.lat) * 0.5 * RAD);
    return Math.sqrt(dx * dx + dy * dy);
  }
  function offset(c, d, brg) {
    const b = brg * RAD;
    return { lat: c.lat + (d * Math.cos(b)) / M_R / RAD, lon: c.lon + (d * Math.sin(b)) / (N_R * Math.cos(c.lat * RAD)) / RAD };
  }

  // ---------------- IGC ----------------
  /** B records as {t (s of day UTC, continuing past midnight), lat, lon, alt (GNSS, m), pa (pressure, m)}. */
  function parseIgc(text) {
    const pts = []; let last = -1, add = 0, date = null, pilot = "", glider = "", geo = false;
    for (const l of String(text).split(/\r?\n/)) {
      if (l.startsWith("HFDTE")) { const m = /(\d{2})(\d{2})(\d{2})/.exec(l); if (m) date = `20${m[3]}-${m[2]}-${m[1]}`; }
      else if (/^HFPLT/i.test(l)) pilot = (l.split(":")[1] || "").trim();
      else if (/^HFGTY/i.test(l)) glider = (l.split(":")[1] || "").trim();
      else if (/^HFALG/i.test(l)) geo = /GEO|MSL/i.test(l.split(":")[1] || "");
      else if (l[0] === "B" && l.length >= 35) {
        let t = +l.substr(1, 2) * 3600 + +l.substr(3, 2) * 60 + +l.substr(5, 2);
        if (isNaN(t)) continue;
        if (last >= 0 && t + add < last - 3600) add += 86400;
        t += add; if (t < last) continue; last = t;
        let lat = +l.substr(7, 2) + +l.substr(9, 5) / 60000; if (l[14] === "S") lat = -lat;
        let lon = +l.substr(15, 3) + +l.substr(18, 5) / 60000; if (l[23] === "W") lon = -lon;
        if (!isFinite(lat) || !isFinite(lon) || (lat === 0 && lon === 0)) continue;
        if (l[24] !== "A" && l[24] !== "V") continue;
        pts.push({ t, lat, lon, pa: parseInt(l.substr(25, 5), 10) || 0, alt: parseInt(l.substr(30, 5), 10) || 0, valid: l[24] === "A" });
      }
    }
    return { date, pilot, glider, gpsGeoid: geo, fixes: pts };
  }

  // ---------------- task geometry ----------------
  /** Cylinder tolerance (S7F 2026 9.1.1): rel 0 %, abs 5 m; inner = min(r(1−rel), r−abs), outer = max(r(1+rel), r+abs). */
  function radii(r, P) {
    const tol = Math.max(r * (P.tolerance ?? 0), P.minTolerance ?? 5);
    return { inner: Math.max(0, r - tol), outer: r + tol, tol };
  }

  /** Goal line geometry (S7F 2026 6.2.3.1 / 9.1.3): perpendicular to p→c, p the optimised touch point on the
   *  last control zone before goal; its control zone is the line plus the semicircle behind it. */
  function goalLine(task, P) {
    const g = task.points[task.points.length - 1], c = g.wp, p = TC.goalLineFrom(task);
    const dy = (c.lat - p.lat) * RAD * M_R, dx = (c.lon - p.lon) * RAD * N_R * Math.cos(c.lat * RAD), n = Math.hypot(dx, dy) || 1;
    const ex = dx / n, ey = dy / n, r = g.radius, tol = radii(r, P).tol;
    const brg = Math.atan2(ex, ey) / RAD;
    return { c, r, tol, ex, ey, a: offset(c, r, brg - 90), b: offset(c, r, brg + 90) };
  }
  /** Whether p lies inside the outer boundary of the goal line's tolerance zone. */
  function inGoalZone(G, q) {
    const y = (q.lat - G.c.lat) * RAD * M_R, x = (q.lon - G.c.lon) * RAD * N_R * Math.cos(G.c.lat * RAD);
    const s = x * G.ex + y * G.ey, u = -x * G.ey + y * G.ex;      // s: beyond the line (+), u: along it
    if (s >= -G.tol && s <= 0 && Math.abs(u) <= G.r) return true;
    if (s >= 0 && s * s + u * u <= (G.r + G.tol) * (G.r + G.tol)) return true;
    const dA = Math.hypot(s, u - G.r), dB = Math.hypot(s, u + G.r);
    return dA <= G.tol || dB <= G.tol;
  }

  /** Candidate touch points for task point i: its cylinder edge, the goal line, or the centre. */
  function candidates(task, i, G) {
    const tp = task.points[i], last = i === task.points.length - 1;
    if (last && task.goalType === "LINE" && G) {
      const out = [];
      for (let k = 0; k < N_LINE; k++) { const f = k / (N_LINE - 1); out.push({ lat: G.a.lat + (G.b.lat - G.a.lat) * f, lon: G.a.lon + (G.b.lon - G.a.lon) * f }); }
      return out;
    }
    if (!(tp.radius > 1) || tp.type === "TAKEOFF") return [{ lat: tp.wp.lat, lon: tp.wp.lon }];
    const out = [];
    for (let k = 0; k < N_CAND; k++) out.push(offset(tp.wp, tp.radius, (360 * k) / N_CAND));
    return out;
  }

  /**
   * Shortest-route tables: rest[k][j] = shortest distance from candidate j of point k on to point
   * [to] (inclusive, through every point between), via[k][j] = the best candidate of point k+1. Built backwards.
   */
  function routeTables(task, to, G) {
    const cands = task.points.map((_, i) => candidates(task, i, G));
    const rest = new Array(task.points.length), via = new Array(task.points.length);
    rest[to] = cands[to].map(() => 0);
    for (let k = to - 1; k >= 0; k--) {
      via[k] = [];
      rest[k] = cands[k].map((c, ci) => {
        let best = Infinity, bj = 0; const nx = cands[k + 1], rn = rest[k + 1];
        for (let j = 0; j < nx.length; j++) { const d = dist(c, nx[j]) + rn[j]; if (d < best) { best = d; bj = j; } }
        via[k][ci] = bj;
        return best;
      });
    }
    return { cands, rest, via, to };
  }
  /** Shortest distance from position p to point [to], with point k the next one to reach. */
  function remaining(tables, p, k) {
    if (k > tables.to) return 0;
    const c = tables.cands[k], r = tables.rest[k];
    let best = Infinity;
    for (let j = 0; j < c.length; j++) { const d = dist(p, c[j]) + r[j]; if (d < best) best = d; }
    return best;
  }
  /** The optimised route from p (next point k) as a list of touch points, with cumulative distances. */
  function route(tables, p, k) {
    const out = [{ ...p, cum: 0 }];
    if (k > tables.to) return out;
    let bj = 0, best = Infinity;
    tables.cands[k].forEach((c, j) => { const d = dist(p, c) + tables.rest[k][j]; if (d < best) { best = d; bj = j; } });
    let cum = 0, prev = p;
    for (let i = k; i <= tables.to; i++) {
      const c = tables.cands[i][bj]; cum += dist(prev, c); out.push({ lat: c.lat, lon: c.lon, i, cum }); prev = c;
      if (i < tables.to) bj = tables.via[i][bj];
    }
    return out;
  }

  /**
   * Task distances (S7F 7.2): task distance = optimised route from launch (point 0's centre) to goal;
   * speed-section distance = launch → ESS minus the pre-start part (launch → the route's SSS touch point).
   */
  function prepare(task, P) {
    P = P || {};
    setOrigin(task.points.reduce((s, x) => s + x.wp.lat, 0) / task.points.length);
    const goal = task.points.length - 1;
    const ess0 = task.points.findIndex((x) => x.type === "ESS");
    const ess = ess0 >= 0 ? ess0 : goal;
    const sss = task.points.findIndex((x) => x.type === "SSS");
    const G = task.goalType === "LINE" ? goalLine(task, P) : null;
    const toGoal = routeTables(task, goal, G);
    const toEss = routeTables(task, ess, G);
    const start = { lat: task.points[0].wp.lat, lon: task.points[0].wp.lon };
    const first = Math.min(1, goal);
    const distance = remaining(toGoal, start, first);
    const essRoute = route(toEss, start, first);
    const essDistance = essRoute[essRoute.length - 1].cum;
    const sssAt = sss > 0 ? essRoute.find((x) => x.i === sss) : null;
    const preStart = sssAt ? sssAt.cum : 0;
    const R = radii(0, P);
    return { task, P, goal, ess, sss, G, toGoal, toEss, distance, essDistance, preStart, ssLength: essDistance - preStart,
      launchToSss: preStart, rad: task.points.map((x) => radii(x.radius, P)), _r: R };
  }

  // ---------------- crossings (S7F 2026 9.2) ----------------
  /** Cylinder crossing: into or out of the tolerance zone, in any direction (both boundaries count). */
  function cylCross(prep, i, a, b) {
    const tp = prep.task.points[i], rr = prep.rad[i];
    const da = dist(a, tp.wp), db = dist(b, tp.wp);
    return (da < rr.inner) !== (db < rr.inner) || (da <= rr.outer) !== (db <= rr.outer);
  }
  /** Goal line crossing: the segment a→b meets the outer boundary of the goal zone (any direction). */
  function goalLineCross(prep, a, b) {
    const G = prep.G, ia = inGoalZone(G, a), ib = inGoalZone(G, b);
    if (ia !== ib) return true;
    if (ia) return false;
    if (dist(a, G.c) > dist(a, b) + G.r + G.tol + 50) return false;        // too far to pass through
    for (let k = 1; k < 16; k++) { const f = k / 16; if (inGoalZone(G, { lat: a.lat + (b.lat - a.lat) * f, lon: a.lon + (b.lon - a.lon) * f })) return true; }
    return false;
  }
  function crosses(prep, i, a, b) {
    return i === prep.goal && prep.G ? goalLineCross(prep, a, b) : cylCross(prep, i, a, b);
  }

  /**
   * Follows the task from fix i0 with point `next` the next to validate. Every validation needs a crossing on a
   * later fix than the previous one; its time is the second fix's (9.2.1). Returns validations, best remaining
   * distance to goal and, once started (fromStart), the distance-to-ESS curve for leading points.
   */
  function walk(prep, F, i0, next, curveFrom) {
    const tags = []; let bestRem = Infinity, bestIdx = -1, essMin = prep.ssLength, essTime = null, goalTime = null;
    const curve = [];
    const essI = prep.ess, goalI = prep.goal;
    for (let i = i0; i < F.length; i++) {
      const b = F[i];
      if (i > i0 && next <= goalI && next !== prep.sss && crosses(prep, next, F[i - 1], b)) {
        tags.push({ i: next, t: b.t, alt: b.alt, name: prep.task.points[next].wp.name });
        if (next === essI) essTime = b.t;
        if (next === goalI) goalTime = b.t;
        next++;
      }
      if (goalTime != null) { bestRem = 0; bestIdx = i; break; }
      const rem = remaining(prep.toGoal, b, next);
      if (rem < bestRem) { bestRem = rem; bestIdx = i; }
      if (curveFrom != null && i >= curveFrom && essTime == null) {
        const re = remaining(prep.toEss, b, Math.min(next, essI));
        if (re < essMin) essMin = re;
        curve.push([b.t, essMin]);
      }
    }
    if (curveFrom != null && essTime != null) curve.push([essTime, 0]);
    return { tags, next, bestRem, bestIdx, essTime, goalTime, curve };
  }

  /**
   * Evaluates one track. Returns the pilot's result for the task:
   *  launched, started (time, gate), tagged points, essTime, goal, timeToEss (s), flown distance (m),
   *  landing time, leading curve [[t, distToEss m], …] from the start, notes.
   * opts.cutoff (s of day): scoring stops there (stopped tasks: the task stop time or the pilot's time window).
   */
  function evaluate(prep, igc, opts) {
    opts = opts || {};
    const { task } = prep;
    setOrigin(task.points.reduce((s, x) => s + x.wp.lat, 0) / task.points.length);
    const tr = typeof igc === "string" ? parseIgc(igc) : igc;
    const fx = tr.fixes.filter((f) => f.valid !== false);
    const res = { fixes: fx.length, launched: false, started: false, earlyStart: false, startTime: null, gate: null, startCrossing: null, tagged: [],
      essTime: null, goalTime: null, goal: false, ess: false, timeToEss: null, distance: 0, landed: null, curve: [], notes: [], date: tr.date };
    if (fx.length < 10) { res.notes.push("Too few track points"); return res; }
    const cutoff = Math.min(task.deadline != null ? task.deadline : Infinity, opts.cutoff != null ? opts.cutoff : Infinity);
    const gates = (task.gates || []).slice().sort((a, b) => a - b);
    const elapsed = task.sssType === "ELAPSED-TIME";
    const sssI = prep.sss;

    // launch: first moment the pilot is clearly flying (≥ 5 m/s over 10 s, or 300 m from the first fix)
    let launchIdx = -1;
    for (let i = 1; i < fx.length; i++) {
      const j = Math.max(0, i - 10), dt = fx[i].t - fx[j].t;
      if ((dt > 0 && dist(fx[j], fx[i]) / dt > 5) || dist(fx[0], fx[i]) > 300) { launchIdx = Math.max(0, j); break; }
    }
    if (launchIdx < 0) { res.notes.push("No flight found in the track"); return res; }
    res.launched = true; res.launchTime = fx[launchIdx].t;
    // landing: last moment of movement (over 1.5 m/s across ~30 s)
    let landIdx = fx.length - 1;
    for (let i = fx.length - 1; i > launchIdx; i--) {
      const j = Math.max(launchIdx, i - 30), dt = fx[i].t - fx[j].t;
      if (dt > 0 && dist(fx[j], fx[i]) / dt > 1.5) { landIdx = i; break; }
    }
    res.landed = fx[landIdx].t;
    // fixes in flight, up to the deadline / stop
    const F = fx.slice(launchIdx, landIdx + 1).filter((f) => f.t <= cutoff);
    if (F.length < 2) { res.notes.push("No flight before the deadline"); res.distance = 0; return res; }
    if (opts.cutoff != null && res.landed > opts.cutoff) {
      res.flyingAtStop = true; const L = F[F.length - 1]; res.stopFix = { t: L.t, lat: L.lat, lon: L.lon, alt: L.alt };
    }

    // before the start: points ahead of SSS, and progress towards it
    const firstNext = Math.min(1, prep.goal);
    let pre;
    if (sssI < 0) pre = walk(prep, F, 0, firstNext, 0);
    else pre = walk(prep, F, 0, sssI <= firstNext ? sssI : firstNext, null);
    let best = pre, bestDist = Math.max(0, prep.distance - pre.bestRem), chosen = null;

    if (sssI >= 0 && pre.next === sssI) {
      const from = pre.tags.length ? F.findIndex((f) => f.t >= pre.tags[pre.tags.length - 1].t) : 0;
      const xs = [];
      for (let i = Math.max(1, from + 1); i < F.length; i++) if (cylCross(prep, sssI, F[i - 1], F[i])) xs.push(i);
      const open = gates.length ? gates[0] : -Infinity;
      const valid = xs.filter((i) => F[i].t >= open);
      if (!valid.length && xs.length) {
        // S7F 13.3: early start — scored only for launch → SSS control zone
        res.earlyStart = true;
        res.notes.push("Early start: crossed the start only before the first gate");
        bestDist = Math.min(bestDist, prep.launchToSss); best = pre;
      } else if (valid.length) {
        let cands;
        if (!elapsed && gates.length <= 1) cands = [{ from: valid[0], at: valid[0] }];   // race, one gate: first crossing after it
        else {
          // multiple gates / time trial (8.1, 9.2.4): one candidate per flight segment, timed at its last SSS crossing
          const nx = sssI + 1, groups = new Map();
          for (const c of valid) {
            let v = -1;
            for (let i = c + 1; i < F.length; i++) if (nx <= prep.goal && crosses(prep, nx, F[i - 1], F[i])) { v = i; break; }
            const g = groups.get(v); if (g) g.at = c; else groups.set(v, { from: c, at: c });
          }
          cands = [...groups.values()].slice(-12);
        }
        let top = null;
        for (const c of cands) {
          const w = walk(prep, F, c.at, sssI + 1, c.at);
          const pre2 = c.from < c.at ? walk(prep, F.slice(0, c.at + 1), c.from, sssI + 1, null) : null;   // ground covered before the last re-cross
          const rem = Math.min(w.bestRem, pre2 ? pre2.bestRem : Infinity);
          const d = w.goalTime != null ? prep.distance : Math.max(0, prep.distance - rem);
          // biggest distance; among goal starts (or ties) the later one
          if (!top || d > top.d + 0.5 || (Math.abs(d - top.d) <= 0.5)) top = { c, w, d };
        }
        chosen = top;
        best = top.w; bestDist = Math.max(bestDist, top.d);
      }
    }

    if (chosen) {
      const xt = F[chosen.c.at].t;
      res.started = true; res.startCrossing = xt;
      if (elapsed) res.startTime = xt;
      else { const g = gates.filter((x) => x <= xt).pop(); res.gate = g ?? null; res.startTime = g ?? xt; }
      res.tagged = pre.tags.concat([{ i: sssI, t: xt, alt: F[chosen.c.at].alt, name: task.points[sssI].wp.name }], chosen.w.tags);
      res.curve = chosen.w.curve;
    } else if (sssI < 0) {
      res.started = true; res.startTime = F[0].t; res.tagged = pre.tags; res.curve = pre.curve;
    } else {
      res.tagged = pre.tags;
      if (!res.earlyStart) res.notes.push("No valid start");
    }
    if (best.essTime != null && (res.started)) { res.ess = true; res.essTime = best.essTime; }
    if (best.goalTime != null && (res.started)) { res.goal = true; res.goalTime = best.goalTime; }
    if (res.started && res.ess) res.timeToEss = res.essTime - res.startTime;
    res.distance = res.goal ? prep.distance : Math.min(prep.distance, bestDist);
    if (res.goal && res.goalTime > cutoff) res.goal = false;
    res.reachedPoints = res.tagged.length;
    res.essRemaining = res.ess ? 0 : (res.curve.length ? res.curve[res.curve.length - 1][1] : prep.ssLength);
    if (res.flyingAtStop) {
      // 13.4.6: remaining distance and altitude at the stop, for the altitude bonus
      res.stopRemaining = res.goal ? 0 : remaining(prep.toGoal, res.stopFix, chosen ? best.next : pre.next);
    }
    if (best.bestIdx >= 0) res.bestFix = { t: F[best.bestIdx].t, lat: F[best.bestIdx].lat, lon: F[best.bestIdx].lon };
    // fixes kept for display: every fix as [t, lat, lon, alt]
    res.track = fx.slice(launchIdx, landIdx + 1).map((f) => [f.t, f.lat, f.lon, f.alt]);
    return res;
  }

  /**
   * Stopped tasks (S7F 13.4.1, 13.4.4): the scoring cut-off for each pilot. stopTime = announcement − score-back.
   * Race with one gate: everyone up to stopTime. Multiple gates / time trial: each pilot gets the window
   * stopTime − lastOfficialStart after his own start. evs: {id: first-pass evaluation (cut at stopTime)}.
   */
  function stopCutoffs(task, evs, stopTime) {
    const gates = (task.gates || []).slice().sort((a, b) => a - b);
    const out = {};
    const ids = Object.keys(evs);
    if (task.sssType !== "ELAPSED-TIME" && gates.length <= 1) { ids.forEach((id) => (out[id] = stopTime)); return { cutoffs: out, lastOfficialStart: gates[0] ?? null, scoreTime: null }; }
    const used = ids.map((id) => evs[id]).filter((e) => e && e.started).map((e) => {
      if (!gates.length) return e.startTime;
      const g = gates.filter((x) => x <= e.startCrossing).pop(); return g != null ? g : e.startTime;
    });
    const last = used.length ? Math.max(...used) : (gates[0] ?? stopTime);
    const scoreTime = Math.max(0, stopTime - last);
    ids.forEach((id) => { const e = evs[id]; out[id] = e && e.started ? Math.min(stopTime, e.startTime + scoreTime) : stopTime; });
    return { cutoffs: out, lastOfficialStart: last, scoreTime };
  }

  /**
   * SkyNav's IGC signature (G01/G02 = ECDSA P-256 r, s over every non-G, non-empty line + "\n").
   * Resolves to "valid", "invalid" (edited after the flight) or "none" (not a signed SkyNav file).
   */
  const SKYNAV_KEY_V1 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE4TZDiu3DoalxoTh7yF3zWJbIf7VoI/TyFutayA2LWT5JDKDVjwmdAaTyvz3gT4p8nXixb5czsASHmIBk37zI9w==";
  async function checkSignature(text) {
    const lines = String(text).split("\n").map((l) => l.replace(/\r$/, ""));
    const g1 = lines.find((l) => /^G01[0-9A-Fa-f]{64}$/.test(l)), g2 = lines.find((l) => /^G02[0-9A-Fa-f]{64}$/.test(l));
    if (!g1 || !g2) return "none";
    try {
      const subtle = (root.crypto || {}).subtle; if (!subtle) return "none";
      const spki = Uint8Array.from(atob(SKYNAV_KEY_V1), (c) => c.charCodeAt(0));
      const key = await subtle.importKey("spki", spki, { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
      const sig = new Uint8Array(64);
      for (let i = 0; i < 32; i++) { sig[i] = parseInt(g1.substr(3 + 2 * i, 2), 16); sig[32 + i] = parseInt(g2.substr(3 + 2 * i, 2), 16); }
      const data = new TextEncoder().encode(lines.filter((l) => l && l[0] !== "G").map((l) => l + "\n").join(""));
      return (await subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, sig, data)) ? "valid" : "invalid";
    } catch (e) { return "invalid"; }
  }

  root.ScoreEval = { checkSignature, stopCutoffs, parseIgc, prepare, evaluate, remaining, route, routeTables, radii, candidates, dist, inGoalZone };
})(typeof window !== "undefined" ? window : globalThis);

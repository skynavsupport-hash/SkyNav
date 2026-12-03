// SkyNav competition scoring, part 2: CIVL GAP for paragliding (FAI Sporting Code S7F).
// Takes the per-pilot evaluations (scoreeval.js) and the comp parameters, returns task results.
// Pure functions, no DOM: shared by the comp admin page and the Node tests.
(function (root) {
  "use strict";
  const clamp01 = (x) => Math.max(0, Math.min(1, x));
  const round1 = (x) => Math.round(x * 10) / 10;

  /** S7F 10.1 launch validity (nominal launch fixed at 96 %). */
  function launchValidity(flying, present, nomLaunch) {
    if (!(present > 0)) return 0;
    const lvr = Math.min(1, flying / (present * nomLaunch));
    return clamp01(0.028 * lvr + 2.917 * lvr * lvr - 1.944 * lvr * lvr * lvr);
  }
  /** S7F 10.2 distance validity (km). */
  function distanceValidity(dists, flying, P, bestDist) {
    const sum = dists.reduce((s, d) => s + Math.max(0, d - P.minDist), 0);
    const area = ((P.nomGoal + 1) * (P.nomDist - P.minDist) + Math.max(0, P.nomGoal * (bestDist - P.nomDist))) / 2;
    if (!(flying > 0) || !(area > 0)) return 0;
    return Math.min(1, sum / (flying * area));
  }
  /** S7F 10.3 time validity (hours, km). */
  function timeValidity(bestTimeH, bestDist, P) {
    const tvr = bestTimeH != null ? Math.min(1, bestTimeH / P.nomTime) : Math.min(1, bestDist / P.nomDist);
    return clamp01(-0.271 + 2.912 * tvr - 2.098 * tvr * tvr + 0.457 * tvr * tvr * tvr);
  }
  /** S7F 11 weights, paragliding: GoalRatio 0 → leading takes all non-distance points; no arrival points. */
  function weights(goalRatio, P) {
    const gr = goalRatio;
    const dw = 0.9 - 1.665 * gr + 1.713 * gr * gr - 0.587 * gr * gr * gr;
    const lw = gr > 0 ? (1 - dw) * P.ltr : 1 - dw;
    return { distance: dw, leading: lw, time: 1 - dw - lw, arrival: 0 };
  }
  /** S7F 12.2 speed fraction (hours). */
  function speedFraction(tH, bestH) {
    if (tH == null || !(bestH > 0)) return 0;
    const x = (tH - bestH) / Math.sqrt(bestH);
    return Math.max(0, 1 - Math.pow(Math.max(0, x), 5 / 6));
  }

  // S7F 12.3.1 paragliding leading weight over the speed section: rises over the first ~20 %, falls to 0 at ESS.
  const weightAt = (v) => Math.pow(1 - Math.pow(10, -9 * v), 5) * Math.pow(1 - Math.pow(10, -3 * (1 - v)), 2);
  const W_N = 4000, W_CUM = (function () {        // cumulative integral of the weight, trapezoid on 4000 steps
    const c = new Float64Array(W_N + 1);
    for (let k = 1; k <= W_N; k++) c[k] = c[k - 1] + (weightAt((k - 1) / W_N) + weightAt(k / W_N)) / (2 * W_N);
    return c;
  })();
  function wInt(v) {   // ∫₀^v weight(x) dx
    v = Math.max(0, Math.min(1, v)); const f = v * W_N, k = Math.floor(f);
    return k >= W_N ? W_CUM[W_N] : W_CUM[k] + (W_CUM[k + 1] - W_CUM[k]) * (f - k);
  }
  /**
   * S7F 12.3.1 leading coefficient, paragliding:
   *   leadingArea = Σ minToESS(tpᵢ) · taskTime(tpᵢ) · ∫[done(tpᵢ₋₁), done(tpᵢ)] weight
   *   missingArea = minToESS(best) · maxTime · ∫[done(best), 1] weight
   *   LC = (leadingArea + missingArea) / (1800 · speedSectionDistance)
   * curve: [[t (s of day), minToESS (m)], …] from the start; times from the first start gate, capped at the
   * deadline; distances in km.
   */
  function leadingCoefficient(curve, taskStart, L, maxTime, deadline) {
    if (!curve.length || !(L > 0)) return null;
    const tt = (t) => Math.max(0, Math.min(t, deadline != null ? deadline : Infinity) - taskStart);
    let area = 0, dPrev = L, donePrev = 0;
    for (const [t, dm] of curve) {
      const d = Math.max(0, Math.min(dPrev, dm / 1000)), done = 1 - d / L;
      if (done > donePrev) area += d * tt(t) * (wInt(done) - wInt(donePrev));
      dPrev = d; donePrev = Math.max(donePrev, done);
    }
    area += dPrev * maxTime * (wInt(1) - wInt(donePrev));
    return area / (1800 * L);
  }
  /** S7F 12.3 leading factor: max(0, 1 − ((LC − LCmin) / √LCmin)^(2/3)). */
  function leadingFraction(lc, lcMin) {
    if (lc == null || !(lcMin > 0)) return 0;
    const x = (lc - lcMin) / Math.sqrt(lcMin);
    return Math.max(0, 1 - Math.pow(Math.max(0, x), 2 / 3));
  }
  function stdev(a) { if (!a.length) return 0; const m = a.reduce((s, x) => s + x, 0) / a.length; return Math.sqrt(a.reduce((s, x) => s + (x - m) * (x - m), 0) / a.length); }

  /**
   * Scores one task (S7F 2026, paragliding).
   *  prep    – ScoreEval.prepare(task)
   *  pilots  – [{id, name, ..., state: null|'ABS'|'DNF'|'MD', penalty, penaltyPct, ev: ScoreEval.evaluate result or null}]
   *            MD = launch verified by officials but no valid track: minimum distance (9.3)
   *  P       – comp parameters (km, hours, fractions)
   * task.stopped (s of day, the stop announcement) makes it a stopped task (13.4); evaluate the tracks with
   * ScoreEval.stopCutoffs() first.
   */
  function scoreTask(prep, pilots, P) {
    const task = prep.task;
    const gates = (task.gates || []).slice().sort((a, b) => a - b);
    const present = pilots.filter((p) => p.state !== "ABS");
    const flown = present.filter((p) => p.state === "MD" || (p.state !== "DNF" && p.ev && p.ev.launched));
    const nFly = flown.length, nPresent = present.length;
    const minDist = P.minDist, taskKm = prep.distance / 1000;
    const stopped = task.stopped != null;
    const stopTime = stopped ? task.stopped - (P.scoreBack != null ? P.scoreBack : 5) * 60 : null;

    // distances (km): best along the course, at least the minimum, goal = task distance; stopped tasks add the
    // altitude bonus (13.4.6) for pilots still flying at the stop
    const goalAlt = (task.points[prep.goal].wp.ele || 0);
    for (const p of flown) {
      const ev = p.state === "MD" ? null : p.ev;
      p._flown = ev ? (ev.distance || 0) / 1000 : 0;
      let d = ev && ev.goal ? taskKm : Math.max(minDist, p._flown);
      p._bonus = null;
      if (stopped && ev && ev.flyingAtStop && !ev.goal && ev.stopFix) {
        const bonus = Math.max(0, ev.stopFix.alt - goalAlt) * (P.bonusGlide != null ? P.bonusGlide : 2.5);
        const bd = Math.min(prep.distance, prep.distance - ev.stopRemaining + bonus) / 1000;
        if (bd > d) { d = bd; p._bonus = bd; }
      }
      p._d = Math.min(taskKm, d);
    }
    const best = flown.reduce((m, p) => Math.max(m, p._d), 0);
    const isEss = (p) => p.state !== "MD" && p.ev && p.ev.ess && p.ev.started && p.ev.timeToEss != null;
    const essPilots = flown.filter(isEss);
    const goalPilots = flown.filter((p) => isEss(p) && p.ev.goal);
    // paragliding: the best time is the fastest pilot who also made goal
    const bestTime = goalPilots.length ? Math.min(...goalPilots.map((p) => p.ev.timeToEss)) / 3600 : null;

    const lv = launchValidity(nFly, nPresent, 0.96);
    const dv = distanceValidity(flown.map((p) => p._d), nFly, P, best);
    const tv = timeValidity(bestTime, best, P);
    let stv = 1, stoppedInfo = null;
    if (stopped) {
      // 13.4.3 stopped task validity
      const starts = flown.filter((p) => p.ev && p.ev.started).map((p) => p.ev.startTime);
      const duration = starts.length ? stopTime - Math.max(...starts) : 0;
      const durV = duration >= 0 ? 1 : 0;
      const ds = flown.map((p) => p._flown);
      const avg = ds.length ? ds.reduce((s, x) => s + x, 0) / ds.length : 0;
      const bestFlown = ds.length ? Math.max(...ds) : 0;
      const essKm = prep.essDistance / 1000;
      const distV = Math.sqrt(Math.max(0, (bestFlown - avg) / (essKm - bestFlown + 1)) * Math.sqrt(stdev(ds) / 5));
      const landed = flown.filter((p) => !(p.ev && p.ev.flyingAtStop)).length;
      const flyV = nFly ? Math.pow(landed / nFly, 3) : 0;
      stv = essPilots.length > 0 ? 1 : durV * Math.min(1, distV + flyV);
      stoppedInfo = { announced: task.stopped, stopTime, duration, distanceValidity: distV, flyingValidity: flyV, validity: stv };
    }
    const validity = lv * dv * tv * stv;
    const W = weights(nFly ? goalPilots.length / nFly : 0, P);
    const avail = {
      distance: Math.round(1000 * validity * W.distance), time: Math.round(1000 * validity * W.time),
      leading: Math.round(1000 * validity * W.leading), arrival: 0,
    };

    // leading: times from the first start gate (or the first start), the graph ends at the last landing / ESS, at most the deadline
    const starters = flown.filter((p) => p.ev && p.ev.started && p.state !== "MD");
    const taskStart = gates.length ? gates[0] : (starters.length ? Math.min(...starters.map((p) => p.ev.startTime)) : null);
    const endCap = stopped ? stopTime : task.deadline;
    const lastOut = Math.max(0, ...flown.filter((p) => p.ev && !p.ev.ess).map((p) => Math.min(p.ev.landed || 0, endCap != null ? endCap : Infinity)));
    const lastEss = Math.max(0, ...essPilots.map((p) => p.ev.essTime));
    const maxTime = taskStart != null ? Math.max(0, Math.min(Math.max(lastOut, lastEss), endCap != null ? endCap : Infinity) - taskStart) : 0;
    const L = prep.ssLength / 1000;
    for (const p of flown) p.lc = taskStart != null && p.ev && p.ev.started && p.state !== "MD" ? leadingCoefficient(p.ev.curve, taskStart, L, maxTime, endCap) : null;
    const lcs = flown.map((p) => p.lc).filter((x) => x != null && x > 0);
    const lcMin = lcs.length ? Math.min(...lcs) : null;

    // stopped tasks with pilots in goal: time points reduction (13.4.5)
    const timePts = (sH) => avail.time * speedFraction(sH, bestTime);
    let reduction = 0;
    if (stopped && goalPilots.length) {
      const between = essPilots.filter((p) => !p.ev.goal && p.ev.flyingAtStop);
      if (between.length) reduction = Math.max(...between.map((p) => timePts((stopTime - p.ev.startTime) / 3600)));
      else {
        const single = task.sssType !== "ELAPSED-TIME" && gates.length <= 1;
        const st = single ? (gates[0] != null ? gates[0] : taskStart) : Math.max(...starters.map((p) => p.ev.startTime));
        reduction = timePts((stopTime - st) / 3600);
      }
      reduction = round1(reduction);
    }
    const availDist = avail.distance + reduction;

    const out = pilots.map((p) => {
      const r = { id: p.id, name: p.name, glider: p.glider, nat: p.nat, sex: p.sex, state: p.state || null, distance: 0, time: null, start: null, ess: null,
        goal: false, lc: null, distPts: 0, timePts: 0, leadPts: 0, penalty: 0, total: 0, notes: [] };
      if (p.state === "ABS" || p.state === "DNF") { r.status = p.state; return r; }
      if (p.state === "MD") {
        r.distance = minDist; r.notes.push("Launch verified, no valid track: minimum distance");
        r.distPts = best > 0 ? round1(availDist * minDist / best) : 0; r.total = Math.max(0, round1(applyPen(r.distPts, p))); setPen(r, p); return r;
      }
      if (!p.ev) { r.status = "NYP"; r.notes.push("No track yet"); return r; }   // not yet processed
      if (!p.ev.launched) { r.status = "DNF"; r.notes.push(...p.ev.notes); return r; }
      r.distance = p._d; r.goal = p.ev.goal; r.start = p.ev.startTime; r.ess = p.ev.essTime; r.early = !!p.ev.earlyStart;
      r.time = p.ev.timeToEss; r.lc = p.lc; r.notes = p.ev.notes.slice();
      if (p._bonus != null) r.notes.push(`Altitude bonus: ${p._bonus.toFixed(2)} km`);
      r.distPts = best > 0 ? round1(availDist * (r.distance / best)) : 0;
      // paragliding: time points only for pilots who also made goal (ESS without goal gets none, 13.2)
      if (p.ev.goal && p.ev.ess && r.time != null) r.timePts = round1(Math.max(0, timePts(r.time / 3600) - reduction));
      else if (p.ev.ess && !p.ev.goal) r.notes.push("ESS but not goal: no time points");
      r.leadPts = round1(avail.leading * leadingFraction(p.lc, lcMin));
      r.total = Math.max(0, round1(applyPen(round1(r.distPts + r.timePts + r.leadPts), p)));
      setPen(r, p);
      return r;
    });
    // 13.5: percentage first, then absolute; rounded, never below 0
    function applyPen(total, p) {
      if (p.penaltyPct) total = round1(total * (1 - p.penaltyPct / 100));
      if (p.penalty) total -= p.penalty;
      return total;
    }
    function setPen(r, p) { r.penalty = p.penalty || 0; r.penaltyPct = p.penaltyPct || 0; }
    out.sort((a, b) => b.total - a.total || b.distance - a.distance);
    let rank = 0, prev = null;
    out.forEach((r, i) => { if (r.total !== prev) { rank = i + 1; prev = r.total; } r.rank = r.status ? null : rank; });
    return {
      formula: "CIVL GAP 2026 (S7F) paragliding", params: P,
      validity: { launch: lv, distance: dv, time: tv, stopped: stopped ? stv : null, task: validity },
      weights: W, available: { distance: availDist, time: avail.time, leading: avail.leading, total: availDist + avail.time + avail.leading - reduction },
      stopped: stoppedInfo ? { ...stoppedInfo, timePointsReduction: reduction } : null,
      stats: { present: nPresent, flying: nFly, ess: essPilots.length, goal: goalPilots.length, bestDistance: best, bestTime, lcMin,
        taskDistance: taskKm, ssLength: L },
      pilots: out,
    };
  }

  /**
   * Overall results. Plain sum of task scores, or FTV (S7F 15) when P.ftv is 0.2 / 0.25:
   * the pilot keeps his best performances (score / day winner) until the sum of their task
   * validities reaches FTV = (1 − ftv) × Σ validities; the last one counts in part.
   */
  function overall(taskResults, pilots, P) {
    // S7F 15: a stopped task counts only with a task validity of at least 0.05
    const tasks = taskResults.filter(Boolean).map((t) => (t.stopped && t.validity.task < 0.05 ? { excluded: true, validity: { task: 0 }, pilots: [] } : t));
    const valid = tasks.map((t) => t.validity.task);
    const ftvTotal = P.ftv > 0 ? (1 - P.ftv) * valid.reduce((s, v) => s + v, 0) : null;
    const rows = pilots.map((p) => {
      const perTask = tasks.map((t) => { const r = t.pilots.find((x) => x.id === p.id); return r ? r.total : 0; });
      let total;
      if (ftvTotal == null) total = perTask.reduce((s, v) => s + v, 0);
      else {
        const flights = tasks.map((t, i) => {
          const win = Math.max(0, ...t.pilots.map((x) => x.total));
          return { score: perTask[i], validity: valid[i], perf: win > 0 ? perTask[i] / win : 0 };
        }).sort((a, b) => b.perf - a.perf);
        let left = ftvTotal; total = 0;
        for (const f of flights) {
          if (left <= 0) break;
          if (f.validity <= left) { total += f.score; left -= f.validity; }
          else { total += f.score * (left / f.validity); left = 0; }
        }
      }
      return { id: p.id, name: p.name, glider: p.glider, nat: p.nat, sex: p.sex, perTask, total: round1(total) };
    });
    rows.sort((a, b) => b.total - a.total);
    let rank = 0, prev = null;
    rows.forEach((r, i) => { if (r.total !== prev) { rank = i + 1; prev = r.total; } r.rank = rank; });
    return { ftv: P.ftv || 0, ftvTotal, rows };
  }

  root.Gap = { weightAt, wInt, launchValidity, distanceValidity, timeValidity, weights, speedFraction, leadingCoefficient, leadingFraction, scoreTask, overall };
})(typeof window !== "undefined" ? window : globalThis);

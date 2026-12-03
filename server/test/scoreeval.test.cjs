// node server/test/scoreeval.test.cjs
const assert = require("assert");
require("../taskbuilder/taskcore.js"); require("../taskbuilder/scoreeval.js");
const { TaskCore: TC, ScoreEval: SE } = globalThis;
const deg = 111195;
const at = (x, y) => ({ lat: 18.7 + y / deg, lon: 73.4 + x / (deg * Math.cos(18.7 * Math.PI / 180)) }); // metres east/north
const wp = (n, x, y) => ({ name: n, ...at(x, y), ele: 600 });
const task = { ...TC.emptyTask(), sssType: "RACE", sssDirection: "EXIT", gates: [12 * 3600], goalType: "LINE", deadline: 17 * 3600,
  points: [
    { wp: wp("TO", 0, 0), type: "TAKEOFF", radius: 400, shape: "CYLINDER" },
    { wp: wp("SSS", 0, 0), type: "SSS", radius: 2000, shape: "CYLINDER" },
    { wp: wp("TP1", 10000, 0), type: "TURNPOINT", radius: 400, shape: "CYLINDER" },
    { wp: wp("ESS", 20000, 0), type: "ESS", radius: 1000, shape: "CYLINDER" },
    { wp: wp("GOAL", 20000, 0), type: "TURNPOINT", radius: 200, shape: "CYLINDER" },
  ] };
const P = { tolerance: 0, minTolerance: 5 };
const prep = SE.prepare(task, P);
// optimised: SSS edge at 2 km, TP1 edge at 9.6 km → 10.4 back out, ESS edge at 19 km, goal line at 20 km: 20 km
assert(Math.abs(prep.distance - 20000) < 30, "task distance " + prep.distance);

function igc(points) {   // points: [t (s), x, y, alt]
  const pad = (n, w) => String(Math.round(n)).padStart(w, "0");
  const lines = ["AXXX", "HFDTE191126", "HFPLTPILOT:Test"];
  for (const [t, x, y, alt] of points) {
    const p = at(x, y);
    const la = Math.abs(p.lat), lo = Math.abs(p.lon);
    const lam = Math.round((la - Math.floor(la)) * 60000), lom = Math.round((lo - Math.floor(lo)) * 60000);
    lines.push("B" + pad(Math.floor(t / 3600), 2) + pad(Math.floor(t % 3600 / 60), 2) + pad(t % 60, 2) + pad(Math.floor(la), 2) + pad(lam, 5) + "N" +
      pad(Math.floor(lo), 3) + pad(lom, 5) + "EA" + pad(alt, 5) + pad(alt, 5));
  }
  return lines.join("\n");
}
// fly: wait inside start until 12:00:30, then straight east at 10 m/s to x=20500, 1 fix/s
function flight(stopX, t0 = 11 * 3600 + 3000, startT = 12 * 3600 + 30) {
  const pts = [];
  for (let t = t0; t < startT; t++) pts.push([t, ((t * 37) % 900) - 450, 300 * Math.sin(t / 50), 1200]);   // milling around inside the start
  let x = pts[pts.length - 1][1], t = startT;
  while (x < stopX) { x += 10; t++; pts.push([t, x, 0, 1200 - (x / 20)]); }
  for (let k = 0; k < 120; k++) pts.push([t + k + 1, x, 0, 600]);    // landed
  return igc(pts);
}
const goalPilot = SE.evaluate(prep, flight(20500));
assert(goalPilot.started && goalPilot.goal && goalPilot.ess, JSON.stringify(goalPilot.notes));
assert.strictEqual(goalPilot.startTime, 12 * 3600);          // race: timed from the gate
assert(Math.abs(goalPilot.distance - prep.distance) < 1);
const expEss = 12 * 3600 + 30 + (19000 - (-450 + ((12 * 3600 + 29) * 37) % 900)) / 10;
assert(Math.abs(goalPilot.essTime - (12 * 3600 + 30 + (19000 - goalPilot.track[0][0] * 0) / 10)) < 400);  // sanity
assert(goalPilot.curve.length > 100 && goalPilot.curve[goalPilot.curve.length - 1][1] === 0);

const outPilot = SE.evaluate(prep, flight(15000));
assert(outPilot.started && !outPilot.goal && !outPilot.ess);
assert(Math.abs(outPilot.distance - 15000) < 60, "landed-out distance " + outPilot.distance);

// jumped the gun: crossed the start only before 12:00 and never came back
const early = SE.evaluate(prep, flight(15000, 11 * 3600, 11 * 3600 + 1800));
assert(!early.started, "early start must not count");
console.log("scoreeval tests passed:", { task: Math.round(prep.distance), goalTime: goalPilot.timeToEss, out: Math.round(outPilot.distance), early: Math.round(early.distance) });

// ---- GAP scoring of the three pilots above, plus one absent and one DNF
require("../taskbuilder/gap.js");
const G = globalThis.Gap;
const P2 = { nomLaunch: 0.96, nomDist: 15, minDist: 5, nomGoal: 0.3, nomTime: 1, ltr: 0.26, ftv: 0 };
const res = G.scoreTask(prep, [
  { id: "a", name: "Goal", ev: goalPilot }, { id: "b", name: "Out", ev: outPilot }, { id: "c", name: "Early", ev: early },
  { id: "d", name: "Absent", state: "ABS" }, { id: "e", name: "Did not fly", state: "DNF" },
], P2);
assert.strictEqual(res.stats.present, 4); assert.strictEqual(res.stats.flying, 3); assert.strictEqual(res.stats.goal, 1);
assert(res.validity.task > 0 && res.validity.task <= 1);
const w = res.pilots[0];
assert.strictEqual(w.name, "Goal"); assert(w.timePts > 0 && Math.abs(w.distPts - res.available.distance) < 0.01);
assert(Math.abs(w.timePts - res.available.time) < 0.01, "fastest gets all time points");
assert(Math.abs(w.leadPts - res.available.leading) < 0.01, "only one with a leading coefficient this low");
const o = res.pilots.find((x) => x.name === "Out");
assert(Math.abs(o.distPts - res.available.distance * 15.004 / 20) < 0.5 && o.timePts === 0);
const e = res.pilots.find((x) => x.name === "Early");
assert.strictEqual(e.distance, 5);   // minimum distance
// weights add up
assert(Math.abs(res.weights.distance + res.weights.time + res.weights.leading - 1) < 1e-9);
// known values: launch validity at 3/4 flying with nominal 96%
const lvr = Math.min(1, 3 / (4 * 0.96));
assert(Math.abs(res.validity.launch - (0.028 * lvr + 2.917 * lvr ** 2 - 1.944 * lvr ** 3)) < 1e-12);
// overall with FTV 25 %: one task, keeps 75 % of its validity
const ov = G.overall([res], [{ id: "a", name: "Goal" }, { id: "b", name: "Out" }], { ftv: 0.25 });
assert(Math.abs(ov.rows[0].total - Math.round(w.total * 0.75 * 10) / 10) < 0.2);
console.log("gap tests passed:", res.validity, res.weights, res.pilots.map((p) => [p.name, p.total, p.status || ""]));

// ---- S7F 2026 specifics
// 1. multiple gates and a re-start: first attempt from 12:00 lands at 8 km... no: flies 6 km out, comes back into the
//    start, re-starts after the 12:30 gate and reaches goal → scored from the 12:30 gate
{
  const t2 = { ...task, gates: [12 * 3600, 12 * 3600 + 1800] };
  const pr2 = SE.prepare(t2, P);
  const pts = []; let t = 11 * 3600 + 3000;
  for (; t < 12 * 3600 + 30; t++) pts.push([t, 0, 0, 1200]);
  let x = 0; while (x < 6000) { x += 10; t++; pts.push([t, x, 0, 1200]); }
  while (x > 0) { x -= 10; t++; pts.push([t, x, 0, 1200]); }
  while (t < 12 * 3600 + 1900) { t++; pts.push([t, 0, 0, 1200]); }
  while (x < 20500) { x += 10; t++; pts.push([t, x, 0, 1100]); }
  for (let k = 0; k < 120; k++) pts.push([t + k + 1, x, 0, 600]);
  const r = SE.evaluate(pr2, igc(pts));
  assert(r.goal && r.started, "re-start reaches goal");
  assert.strictEqual(r.startTime, 12 * 3600 + 1800, "scored from the later gate");
}
// 2. any direction: an ENTER-direction pilot who exits counts too (2026 ignores the direction)
{
  const t3 = { ...task, sssDirection: "ENTER" };
  const r = SE.evaluate(SE.prepare(t3, P), flight(20500));
  assert(r.started && r.goal);
}
// 3. goal line reached from behind (through the semicircle)
{
  const pr = SE.prepare(task, P);
  const pts = []; let t = 11 * 3600 + 3000;
  for (; t < 12 * 3600 + 30; t++) pts.push([t, 0, 0, 1200]);
  let x = 0, y = 0;
  while (x < 20000) { x += 10; t++; pts.push([t, x, 1500, 1200]); }     // pass north of everything... ESS (1 km) is missed
  const r = SE.evaluate(pr, igc(pts.concat([[t + 1, x, 1500, 600]])));
  assert(!r.ess && !r.goal);
  // now one that tags ESS, overshoots east and comes back west into the goal semicircle
  const q = []; t = 11 * 3600 + 3000;
  for (; t < 12 * 3600 + 30; t++) q.push([t, 0, 0, 1200]);
  x = 0; while (x < 19500) { x += 10; t++; q.push([t, x, x > 11000 ? 700 : 0, 1100]); }   // TP1, ESS (r 1 km) yes, goal half-disc (r 200) no
  while (x < 20800) { x += 10; t++; q.push([t, x, 700, 1100]); }
  y = 700; while (y > 0) { y -= 10; t++; q.push([t, x, y, 1100]); }
  while (x > 20100) { x -= 10; t++; q.push([t, x, 0, 1100]); }
  for (let k = 0; k < 120; k++) q.push([t + k + 1, x, 0, 600]);
  const r2 = SE.evaluate(pr, igc(q));
  assert(r2.ess && r2.goal, "goal from behind: " + JSON.stringify(r2.notes));
}
// 4. leading weight: zero at both ends, ~1 at 30 %
assert(G.weightAt(0) === 0 && Math.abs(G.weightAt(1)) < 1e-12 && G.weightAt(0.3) > 0.95);
// 5. stopped task: stop announced 12:25, scored to 12:20 → nobody at goal; altitude bonus 2.5 × height above goal
{
  const t4 = { ...task, stopped: 12 * 3600 + 1500 };
  const pr = SE.prepare(t4, P);
  const a = SE.evaluate(pr, flight(20500), { cutoff: 12 * 3600 + 1200 });
  assert(a.flyingAtStop && !a.goal && a.stopFix);
  const r = G.scoreTask(pr, [{ id: "a", name: "A", ev: a }, { id: "b", name: "B", ev: SE.evaluate(pr, flight(9000), { cutoff: 12 * 3600 + 1200 }) }], P2);
  const pa = r.pilots.find((p) => p.id === "a");
  const expect = (pr.distance - a.stopRemaining + (a.stopFix.alt - 600) * 2.5) / 1000;
  assert(Math.abs(pa.distance - Math.min(pr.distance / 1000, expect)) < 1e-9, "bonus distance");
  assert(r.validity.stopped > 0 && r.validity.stopped <= 1 && r.stopped.stopTime === 12 * 3600 + 1200);
  console.log("stopped:", r.validity, pa.distance.toFixed(2), pa.notes);
}
// 6. speed: a 5-hour 1 Hz flight
{
  const pts = []; let t = 10 * 3600;
  for (let k = 0; k < 18000; k++, t++) pts.push([t, 1500 * Math.sin(k / 300) + k * 0.8, 1500 * Math.cos(k / 300), 1200]);
  const t0 = Date.now(); SE.evaluate(prep, igc(pts)); console.log("5 h track evaluated in", Date.now() - t0, "ms");
}
console.log("2026 tests passed");

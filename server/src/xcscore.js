// The flight so far, scored the XContest way, from a live track on the server (for pilots whose app doesn't send it,
// apps before 0.9.51). The same rules as the app (FaiOptimizer.kt):
//  - free distance: start → up to 3 turnpoints → end, all in order along the track (×1.0)
//  - a triangle counts once closed: some point before its first corner and some point after its last are within
//    20 % of its perimeter of each other; its distance is perimeter − that closing gap
//  - FAI triangle: every leg at least 28 % of the perimeter (×1.4); flat triangle: any shape (×1.2)
//  - open FAI triangle: the best FAI triangle with the current position as the third corner, not closed yet, and
//    how far it is still to fly to close it
// The track is thinned to at most MAX_PTS points (evenly by distance) so this stays a few milliseconds.

const MAX_PTS = 100;
const CLOSE = 0.2;

function dist(a, b) {
  const r = Math.PI / 180, dLat = (b[0] - a[0]) * r, dLon = (b[1] - a[1]) * r;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a[0] * r) * Math.cos(b[0] * r) * Math.sin(dLon / 2) ** 2;
  return 12742000 * Math.asin(Math.min(1, Math.sqrt(h)));
}
const isFai = (a, b, c) => { const p = a + b + c; return p > 0 && Math.min(a, b, c) >= 0.28 * p; };

/** [[lat, lon], …] thinned to ≤ MAX_PTS points spaced evenly by distance (first and last kept). */
export function thin(pts) {
  if (pts.length <= MAX_PTS) return pts.slice();
  let len = 0;
  for (let i = 1; i < pts.length; i++) len += dist(pts[i - 1], pts[i]);
  let spacing = len / (MAX_PTS - 1), out;
  for (;;) {
    out = [pts[0]];
    for (let i = 1; i < pts.length - 1; i++) if (dist(out[out.length - 1], pts[i]) >= spacing) out.push(pts[i]);
    out.push(pts[pts.length - 1]);
    if (out.length <= MAX_PTS) return out;
    spacing *= 1.25;
  }
}

/** pts: [[lat, lon], …] in time order (the current flight). Distances in metres. */
export function score(pts) {
  const p = thin(pts), n = p.length;
  const res = { free: 0, fai: 0, flat: 0, open: 0, openClose: 0 };
  if (n < 2) return res;
  const d = Array.from({ length: n }, () => new Float64Array(n));
  for (let i = 0; i < n; i++) for (let j = i + 1; j < n; j++) d[i][j] = d[j][i] = dist(p[i], p[j]);

  // free distance: best path of up to 4 legs
  let best = new Float64Array(n);
  for (let leg = 0; leg < 4; leg++) {
    const next = new Float64Array(n);
    for (let j = 0; j < n; j++) { let m = best[j]; for (let i = 0; i < j; i++) { const v = best[i] + d[i][j]; if (v > m) m = v; } next[j] = m; }
    best = next;
  }
  for (let j = 0; j < n; j++) if (best[j] > res.free) res.free = best[j];

  // gap[i][k]: smallest distance between a point at or before i and one at or after k
  const gap = Array.from({ length: n }, () => new Float64Array(n));
  for (let i = 0; i < n; i++) for (let k = n - 1; k >= i; k--) {
    let g = d[i][k];
    if (i > 0 && gap[i - 1][k] < g) g = gap[i - 1][k];
    if (k < n - 1 && gap[i][k + 1] < g) g = gap[i][k + 1];
    gap[i][k] = g;
  }
  for (let i = 0; i < n - 2; i++) for (let j = i + 1; j < n - 1; j++) {
    const ab = d[i][j];
    for (let k = j + 1; k < n; k++) {
      const per = ab + d[j][k] + d[i][k], g = gap[i][k];
      if (g > CLOSE * per) continue;
      const sc = per - g;
      if (sc > res.flat) res.flat = sc;
      if (sc > res.fai && isFai(ab, d[j][k], d[i][k])) res.fai = sc;
    }
  }

  // open FAI triangle with the current position as the third corner
  const cur = n - 1;
  for (let i = 0; i < cur - 1; i++) for (let j = i + 1; j < cur; j++) {
    const ab = d[i][j], bc = d[j][cur], ca = d[i][cur], per = ab + bc + ca;
    if (per <= res.open || !isFai(ab, bc, ca)) continue;
    let g = Infinity; for (let s = 0; s <= i; s++) if (d[s][cur] < g) g = d[s][cur];
    if (g <= CLOSE * per) continue;    // already closed: it's counted above
    res.open = per; res.openClose = g;
  }
  return res;
}

/** The fields the app sends ("xc", "tri", "tt", "pts", "otr", "oc", in km), from a score. */
export function asStats(s) {
  const km = (m) => Math.round(m / 100) / 10;
  const o = { xc: km(s.free), tri: 0 };
  if (s.fai > 0 && s.fai * 1.4 >= s.flat * 1.2) { o.tri = km(s.fai); o.tt = "fai"; }
  else if (s.flat > 0) { o.tri = km(s.flat); o.tt = "flat"; }
  o.pts = km(Math.max(s.free, s.fai * 1.4, s.flat * 1.2));
  if (s.open > 0) { o.otr = km(s.open); o.oc = km(s.openClose); }
  return o;
}

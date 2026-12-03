// Competition scoring: comps, tasks, pilots, the track inbox and published results.
// One Durable Object ("Comps", SQLite storage) keeps every comp. Scoring itself runs in the
// organiser's browser (the admin page) and the results are published here, so nothing heavy runs
// on the server.
//
// Storage keys:
//   comp:<CODE>            comp record: name, PIN hash, parameters, tasks, pilots, statuses, inbox index
//   igc:<CODE>:<n>:<pid>   one pilot's track for task n, gzip-compressed IGC (Uint8Array)
//   res:<CODE>:<n>         published results of task n (JSON from the admin page)

const CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // no 0/O, 1/I
const MAX_IGC = 6 * 1024 * 1024;
const MAX_PILOTS = 400;
const MAX_TASKS = 30;

/** Default GAP parameters for paragliding (the organiser can change them per comp). */
export const DEFAULT_PARAMS = {
  nomDist: 35, minDist: 5, nomGoal: 0.3, nomTime: 1.5,   // km, km, fraction, hours (S7F 2026: nominal launch fixed at 96 %)
  ltr: 0.26, scoreBack: 5, bonusGlide: 2.5, ftv: 0,         // ftv 0 = off, else 0.2 / 0.25
  tolerance: 0, minTolerance: 5,                           // S7F 2026 9.1: 0 % and 5 m
};

const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });
const bad = (msg, status = 400) => json({ error: msg }, status);

async function sha256(s) {
  const b = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
}
function randomCode(n, chars = CODE_CHARS) {
  const r = crypto.getRandomValues(new Uint8Array(n));
  return [...r].map((x) => chars[x % chars.length]).join("");
}
async function gzip(text) {
  const cs = new CompressionStream("gzip");
  const buf = await new Response(new Blob([text]).stream().pipeThrough(cs)).arrayBuffer();
  return new Uint8Array(buf);
}
async function gunzip(bytes) {
  const ds = new DecompressionStream("gzip");
  return await new Response(new Blob([bytes]).stream().pipeThrough(ds)).text();
}
const norm = (s) => String(s || "").toLowerCase().normalize("NFKD").replace(/[^a-z0-9]+/g, " ").trim();
const clip = (s, n) => String(s ?? "").slice(0, n);

/** Date of an IGC file (HFDTE), as YYYY-MM-DD, or null. */
export function igcDate(text) {
  const m = /^HFDTE(?:DATE:)?(\d{2})(\d{2})(\d{2})/m.exec(text);
  return m ? `20${m[3]}-${m[2]}-${m[1]}` : null;
}
/** Pilot and glider named in an IGC header. */
export function igcPilot(text) {
  const g = (re) => { const m = re.exec(text); return m ? m[1].trim() : ""; };
  return { name: g(/^HFPLT[^:]*:(.*)$/m), glider: g(/^HFGTY[^:]*:(.*)$/m) };
}

export class Comps {
  constructor(state) { this.state = state; }

  async load(code) { return (await this.state.storage.get("comp:" + code)) || null; }
  async save(c) { await this.state.storage.put("comp:" + c.code, c); }

  /** What anyone may see of a comp: no PIN hash, no pilots' app ids. */
  publicView(c) {
    return {
      code: c.code, name: c.name, place: c.place, created: c.created, params: c.params,
      tasks: c.tasks.map((t) => ({ n: t.n, name: t.name, date: t.date, task: t.task, stopped: t.stopped || null, published: !!t.published, publishedAt: t.publishedAt || 0 })),
      pilots: c.pilots.map((p) => ({ id: p.id, name: p.name, glider: p.glider, nat: p.nat || "", civl: p.civl || "", sex: p.sex || "" })),
      inbox: Object.fromEntries(Object.entries(c.inbox || {}).map(([n, m]) => [n, Object.keys(m).length])),
    };
  }

  async fetch(req) {
    const url = new URL(req.url);
    const parts = url.pathname.split("/").filter(Boolean);   // api, comp, CODE, ...
    // Create a comp: returns its public code and the organiser PIN (shown once)
    if (req.method === "POST" && parts.length === 2) {
      let b; try { b = await req.json(); } catch { return bad("bad json"); }
      const name = clip(b.name, 80).trim();
      if (!name) return bad("Give the competition a name");
      let code; do { code = randomCode(6); } while (await this.load(code));
      const pin = String(b.pin || "").trim() || randomCode(8, "0123456789");
      if (pin.length < 6) return bad("The organiser PIN needs at least 6 characters");
      const c = { code, name, place: clip(b.place, 80), created: Date.now(), pinHash: await sha256(code + ":" + pin),
        params: { ...DEFAULT_PARAMS }, tasks: [], pilots: [], status: {}, inbox: {} };
      await this.save(c);
      return json({ code, pin });
    }
    const code = String(parts[2] || "").toUpperCase();
    if (!/^[A-Z0-9]{6}$/.test(code)) return bad("No such competition", 404);
    const c = await this.load(code);
    if (!c) return bad("No such competition", 404);
    const sub = parts[3] || "";

    if (req.method === "GET" && !sub) return json(this.publicView(c));
    if (req.method === "GET" && sub === "results") {
      const out = {};
      for (const t of c.tasks) if (t.published) out[t.n] = await this.state.storage.get(`res:${code}:${t.n}`);
      return json({ results: out });
    }

    // ---- Track upload: SkyNav app or anyone with the comp code
    if (req.method === "POST" && sub === "track") {
      let b; try { b = await req.json(); } catch { return bad("bad json"); }
      const igc = String(b.igc || "");
      if (!/^A/m.test(igc) || !/^B\d{6}/m.test(igc)) return bad("That isn't an IGC track file");
      if (igc.length > MAX_IGC) return bad("Track file too large");
      // which task: given, else the task flown on the IGC's date
      const date = igcDate(igc);
      let task = b.task != null ? c.tasks.find((t) => t.n === +b.task) : null;
      if (!task) {
        const same = c.tasks.filter((t) => t.date === date);
        task = same[same.length - 1];
      }
      if (!task) return bad(date ? `No task on ${date} in this competition` : "The track has no date; choose the task", 404);
      // which pilot: given id, else the app's id, else the name (from the form or the IGC header)
      const head = igcPilot(igc);
      const name = clip(b.name || head.name, 60).trim();
      const appId = clip(b.appId, 40);
      let p = b.pilotId ? c.pilots.find((x) => x.id === b.pilotId) : null;
      if (!p && appId) p = c.pilots.find((x) => x.appId === appId);
      if (!p && name) p = c.pilots.find((x) => norm(x.name) === norm(name));
      if (!p) {
        if (!name) return bad("Choose your name or type it");
        if (c.pilots.length >= MAX_PILOTS) return bad("This competition is full");
        p = { id: randomCode(5), name, glider: clip(b.glider || head.glider, 60), added: Date.now(), selfAdded: true };
        c.pilots.push(p);
      }
      if (appId && !p.appId) p.appId = appId;
      if (!p.glider && (b.glider || head.glider)) p.glider = clip(b.glider || head.glider, 60);
      const gz = await gzip(igc);
      c.inbox[task.n] = c.inbox[task.n] || {};
      const replaced = !!c.inbox[task.n][p.id];
      await this.state.storage.put(`igc:${code}:${task.n}:${p.id}`, gz);
      c.inbox[task.n][p.id] = { at: Date.now(), src: b.src === "app" ? "app" : "web", bytes: igc.length, file: clip(b.file, 80) };
      await this.save(c);
      return json({ ok: true, task: task.n, taskName: task.name, pilot: p.name, replaced });
    }

    // ---- Organiser actions: PIN in the x-comp-pin header
    const pin = req.headers.get("x-comp-pin") || "";
    const authed = pin && (await sha256(code + ":" + pin)) === c.pinHash;
    if (sub === "admin" || sub === "igc") {
      if (!authed) return bad("Wrong organiser PIN", 403);
    }
    if (req.method === "GET" && sub === "admin") {
      return json({ ...this.publicView(c), status: c.status, inboxDetail: c.inbox,
        pilots: c.pilots.map((p) => ({ ...p, appId: p.appId ? "app" : "" })) });
    }
    if (req.method === "GET" && sub === "igc") {
      const n = +parts[4], pid = parts[5];
      const gz = await this.state.storage.get(`igc:${code}:${n}:${pid}`);
      if (!gz) return bad("No track", 404);
      return new Response(await gunzip(gz), { headers: { "content-type": "text/plain; charset=utf-8" } });
    }
    if (req.method === "POST" && sub === "admin") {
      let b; try { b = await req.json(); } catch { return bad("bad json"); }
      const r = await this.admin(c, b);
      if (r instanceof Response) return r;
      await this.save(c);
      return json({ ok: true, ...(r || {}) });
    }
    return bad("Not found", 404);
  }

  /** One organiser action; changes c in place. */
  async admin(c, b) {
    const task = (n) => c.tasks.find((t) => t.n === +n);
    switch (b.action) {
      case "meta":
        if (b.name != null) c.name = clip(b.name, 80).trim() || c.name;
        if (b.place != null) c.place = clip(b.place, 80);
        if (b.params) for (const k of Object.keys(DEFAULT_PARAMS)) if (b.params[k] != null && isFinite(+b.params[k])) c.params[k] = +b.params[k];
        return;
      case "pin": {
        const p = String(b.newPin || "").trim();
        if (p.length < 6) return bad("The new PIN needs at least 6 characters");
        c.pinHash = await sha256(c.code + ":" + p); return;
      }
      case "task-add": {
        if (c.tasks.length >= MAX_TASKS) return bad("Too many tasks");
        if (!b.task || !Array.isArray(b.task.points) || b.task.points.length < 2) return bad("The task needs at least two points");
        const n = c.tasks.reduce((m, t) => Math.max(m, t.n), 0) + 1;
        c.tasks.push({ n, name: clip(b.name, 40) || `Task ${n}`, date: clip(b.date, 10), task: b.task, created: Date.now() });
        return { n };
      }
      case "task-update": {
        const t = task(b.n); if (!t) return bad("No such task", 404);
        if (b.name != null) t.name = clip(b.name, 40);
        if (b.date != null) t.date = clip(b.date, 10);
        if (b.task) t.task = b.task;
        if (b.stopped !== undefined) t.stopped = b.stopped == null || b.stopped === "" || !isFinite(+b.stopped) ? null : Math.round(+b.stopped);   // stop announcement, s of day UTC
        return;
      }
      case "task-delete": {
        const t = task(b.n); if (!t) return bad("No such task", 404);
        c.tasks = c.tasks.filter((x) => x !== t);
        for (const pid of Object.keys(c.inbox[t.n] || {})) await this.state.storage.delete(`igc:${c.code}:${t.n}:${pid}`);
        delete c.inbox[t.n]; delete c.status[t.n];
        await this.state.storage.delete(`res:${c.code}:${t.n}`);
        return;
      }
      case "pilot-save": {
        const list = Array.isArray(b.pilots) ? b.pilots : [b.pilot];
        for (const q of list) {
          if (!q || !String(q.name || "").trim()) continue;
          let p = q.id ? c.pilots.find((x) => x.id === q.id) : c.pilots.find((x) => norm(x.name) === norm(q.name));
          if (!p) { if (c.pilots.length >= MAX_PILOTS) return bad("This competition is full"); p = { id: randomCode(5), added: Date.now() }; c.pilots.push(p); }
          p.name = clip(q.name, 60).trim(); p.glider = clip(q.glider, 60); p.nat = clip(q.nat, 3).toUpperCase();
          p.civl = clip(q.civl, 10); p.sex = q.sex === "F" ? "F" : q.sex === "M" ? "M" : ""; delete p.selfAdded;
        }
        return;
      }
      case "pilot-delete": {
        c.pilots = c.pilots.filter((p) => p.id !== b.id);
        for (const n of Object.keys(c.inbox)) if (c.inbox[n][b.id]) { delete c.inbox[n][b.id]; await this.state.storage.delete(`igc:${c.code}:${n}:${b.id}`); }
        return;
      }
      case "status": {   // per task and pilot: ABS (absent), DNF (did not fly), MD (launch seen, no track: minimum distance), or null; penalties
        const t = task(b.n); if (!t) return bad("No such task", 404);
        c.status[t.n] = c.status[t.n] || {};
        const s = { ...(c.status[t.n][b.id] || {}) };
        if (b.state !== undefined) s.state = ["ABS", "DNF", "MD"].includes(b.state) ? b.state : null;
        if (b.penalty !== undefined) s.penalty = +b.penalty || 0;          // points
        if (b.penaltyPct !== undefined) s.penaltyPct = +b.penaltyPct || 0; // %
        if (b.note !== undefined) s.note = clip(b.note, 120);
        c.status[t.n][b.id] = s;
        return;
      }
      case "track-delete": {
        if (c.inbox[b.n]) delete c.inbox[b.n][b.id];
        await this.state.storage.delete(`igc:${c.code}:${b.n}:${b.id}`);
        return;
      }
      case "publish": {
        const t = task(b.n); if (!t) return bad("No such task", 404);
        const s = JSON.stringify(b.results || null);
        if (s.length > 1_500_000) return bad("Results too large");
        await this.state.storage.put(`res:${c.code}:${t.n}`, b.results);
        t.published = !!b.results; t.publishedAt = Date.now();
        return;
      }
      default:
        return bad("Unknown action");
    }
  }
}

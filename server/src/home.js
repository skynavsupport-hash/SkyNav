// The home page: what SkyNav is, the latest public flights (from the flight archive), what the app does and the
// tools on this website. The flights come from /api/arc/latest after the page loads, so the page itself can be cached.
import { site, APP_LINK } from "./site.js";

const I = {   // line icons, 24 × 24, drawn in currentColor
  vario: '<path d="M4 17c3 0 3-10 6-10s3 10 6 10 3-6 4-6"/><path d="M4 21h16"/>',
  map: '<path d="M9 4 3 6v14l6-2 6 2 6-2V4l-6 2-6-2z"/><path d="M9 4v14M15 6v14"/>',
  task: '<circle cx="6" cy="17" r="3"/><circle cx="18" cy="7" r="3"/><path d="M8.5 15 15.5 9"/><path d="M18 14v6M15 17h6"/>',
  thermal: '<path d="M12 21v-6"/><path d="M8 15c0-3 8-3 8-6s-8-3-8-6"/><path d="M5 12c0 2 3 3 7 3s7-1 7-3"/>',
  live: '<circle cx="12" cy="10" r="3"/><path d="M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11z"/>',
  plane: '<path d="M21 15.5 13.5 11V5.5a1.5 1.5 0 0 0-3 0V11L3 15.5V17l7.5-2.2V19L8.5 20.5V22l3.5-1 3.5 1v-1.5L13.5 19v-4.2L21 17z"/>',
  voice: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',
  archive: '<path d="M4 7h16v13H4z"/><path d="M3 3h18v4H3zM10 11h4"/>',
  replay: '<circle cx="12" cy="12" r="9"/><path d="m10 8 6 4-6 4z"/>',
  trophy: '<path d="M8 4h8v5a4 4 0 0 1-8 0z"/><path d="M8 6H4a3 3 0 0 0 4 4M16 6h4a3 3 0 0 1-4 4M12 13v4M8 21h8M9 17h6"/>',
  book: '<path d="M4 4h6a3 3 0 0 1 3 3v13a2 2 0 0 0-2-2H4z"/><path d="M20 4h-6a3 3 0 0 0-3 3v13a2 2 0 0 1 2-2h7z"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
  arrow: '<path d="M5 12h14M13 6l6 6-6 6"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13"/><circle cx="4" cy="6" r="1"/><circle cx="4" cy="12" r="1"/><circle cx="4" cy="18" r="1"/>',
};
const icon = (k, cls = "ic") => `<svg class="${cls}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${I[k]}</svg>`;

// The showcase after the latest flights: a screenshot and a few points each. Screenshots: public/img/shots/<key>.webp
// (app: a phone screenshot, web: a browser one); one that isn't there yet shows a placeholder.
const SHOW = [
  ["thermal", "app", "Thermal assistant", "Centre thermals faster with a live picture of the lift as you circle.", [
    "Coloured bubbles round your circles show where the climb was strongest",
    "A magenta ring marks the estimated core and how far away it is",
    "The map zooms in by itself while you circle in lift",
    "A ding when it's time to shift your turn, plus thermal average, gain and time tiles"]],
  ["lee", "app", "Lee-side shading", "See at a glance which slopes are in the lee of today's wind.", [
    "Slopes facing away from the wind turn red: steeper and more downwind is redder",
    "Uses your measured wind from circles and landing patterns, else the forecast at your height",
    "Wind arrow in bright blue when measured, navy when it's the forecast",
    "The forecast for your area is saved on the phone and works without signal"]],
  ["traffic", "app", "Air-traffic alerts", "Airliners and helicopters with ADS-B on your map, with a clear way out.", [
    "Aircraft within 50 km, labelled with height relative to you and drawn where they are now",
    "Flight alert for anything within your chosen radius, 5 to 50 km",
    "Red and amber warnings when a path enters your Pilot Red or Amber Zone in the next 3 minutes",
    "Spoken advice: turn right, turn left or go down, with an alarm and a buzz"]],
  ["livethermals", "app", "Live thermals", "Thermals found by other SkyNav pilots appear on your map as they climb.", [
    "T for real thermals, L for weaker lift and lift bands",
    "Shared with every SkyNav pilot within 60 km and on live tracking",
    "Tap one for the climb, its top and how long ago; Go to allows for the wind's lean",
    "Convergence lines where measured and forecast winds meet"]],
  ["landing", "app", "Landing assist", "Low down, SkyNav shows where you can still land safely.", [
    "Below 100 m above the ground, rings show where you can reach in a straight glide",
    "Green towards the wind for a safe into-wind landing, amber downwind",
    "Wind measured from your landing pattern, low down where it matters",
    "Satellite map when low and a side view of the terrain ahead with your glide line"]],
  ["task", "app", "Task flying", "Everything for competition tasks, from the start gate to goal.", [
    "Load a task by QR code, XContest code or .xctsk file",
    "Optimised route to the best point of each cylinder, worked out again at every fix",
    "Start window OPEN or CLOSED, and STARTED, ESS and GOAL banners with voice",
    "Arrival height at goal, and skip or go back a turnpoint with a long press"]],
  ["xc", "app", "XC flying", "Plan your triangle in the air and see your score as you fly.", [
    "FAI areas show where your third turnpoint must be for an FAI triangle",
    "Your best triangle so far, and where to close it if you turn back now",
    "Live XContest-style score: free distance, flat and FAI triangles, with points",
    "XC instrument page, Go to any spot, and a side view of the terrain ahead"]],
  ["voice", "pic", "Voice commands, readouts & Zello", "Keep your hands on the brakes and your eyes outside.", [
    "Ask for height, glide, wind or the way to goal by voice or a Bluetooth button",
    "The 🔊 readout speaks the values you chose, on a tap or every few minutes",
    "Hold the mic to talk on your Zello channel, like a radio's talk button",
    "Works offline with the English speech pack"]],
  ["livetracking", "app", "Live tracking: public and personal", "Your retrieve, your friends or everyone: you choose who follows you.", [
    "Share a private live link with your retrieve, with directions to you",
    "Show yourself on public live tracking only if you want to",
    "SkyNav Buddies on your map with height and climb; Where? leads you to one",
    "Also LiveTrack24, SkyLines and FlyXC, plus Send my location when you land out"]],
  ["replay", "web", "Realistic replay & insights", "Relive the flight in 2D or 3D and learn from every thermal.", [
    "Replay on the map or in 3D over the real terrain, in the app and on the web",
    "Add the Air buddies who took off with you and compare your flights",
    "Insights: what went well and what to try next, thermal by thermal",
    "Wind from your turns, a height graph with the ground, and Google Earth export"]],
  ["taskbuilder", "web", "Task Builder with weather & hotspots", "Plan tasks with the forecast, thermal hotspots and the right map.", [
    "Build a task on the map, by coordinates or from a QR code, XContest code or file",
    "Forecast layers: wind at height, lift top and updraft, with a day and hour bar",
    "kk7 thermal hotspots and skyways, and FAI areas for triangles",
    "Streets, terrain, topo or satellite maps; share as a QR code for SkyNav and XCTrack"]],
];
const WHERE = { app: "In the app", web: "On the web", pic: "In the app" };   // pic: a ready-made picture, shown as it is

const TOOLS = [
  ["live", "/map", "Live tracking", "Pilots flying right now who chose to be shown, with their tracks and thermals."],
  ["list", "/all-flights", "All flights", "Every public flight, newest first: search by pilot or takeoff and replay any of them."],
  ["user", "/flights", "My flights", "Your flights kept for 2 years. Sign in by scanning a QR code with the app, no password."],
  ["replay", "/replay", "Flight replay", "Drop an IGC file to watch the flight on a 2D or 3D map, with insights on every thermal."],
  ["task", "/task", "Task Builder", "Plan a competition or XC task and share it as a QR code for SkyNav and XCTrack."],
  ["book", "/guide", "Pilot guide", "Install, set up and use every feature, step by step."],
];

const CSS = `
body{margin:0;background:var(--sn-bg);color:var(--sn-ink);font:16px/1.6 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;-webkit-font-smoothing:antialiased}
*{box-sizing:border-box}
a{color:var(--sn-link)}
.w{max-width:1240px;margin:0 auto;padding:0 20px}
.hero{position:relative;overflow:hidden;color:#fff;background:radial-gradient(1200px 600px at 15% -10%,#1a3f8f 0%,transparent 60%),radial-gradient(900px 500px at 100% 110%,#0e2a6b 0%,transparent 60%),linear-gradient(160deg,#0a1f4d,#061433 70%)}
.hero::after{content:"";position:absolute;inset:auto 0 0 0;height:1px;background:linear-gradient(90deg,transparent,#ff8a1f80,transparent)}
.hero .w{display:grid;grid-template-columns:1.15fr .85fr;align-items:center;gap:40px;padding-top:64px;padding-bottom:72px}
.kick{display:inline-flex;align-items:center;gap:8px;font-size:13px;font-weight:600;letter-spacing:.06em;text-transform:uppercase;color:#ffc979;background:#ffffff0f;border:1px solid #ffffff1f;padding:6px 12px;border-radius:99px}
.kick i{width:7px;height:7px;border-radius:50%;background:#3ddc84;box-shadow:0 0 0 3px #3ddc8433}
h1{font-size:clamp(34px,5vw,58px);line-height:1.05;margin:18px 0 18px;letter-spacing:-.02em;font-weight:800}
h1 span{background:var(--sn-grad);-webkit-background-clip:text;background-clip:text;color:transparent}
.lead{font-size:clamp(17px,1.6vw,19px);color:#c9d4ee;max-width:600px;margin:0 0 28px}
.cta{display:flex;flex-wrap:wrap;gap:12px}
.btn{display:inline-flex;align-items:center;gap:8px;height:48px;padding:0 22px;border-radius:99px;font-weight:700;font-size:16px;text-decoration:none;transition:transform .15s,filter .15s}
.btn:hover{transform:translateY(-1px)}
.btn.or{background:var(--sn-grad);color:var(--sn-n9);box-shadow:0 6px 22px #ff7a1a55}
.btn.gh{color:#fff;border:1.5px solid #ffffff4d}
.btn.gh:hover{background:#ffffff12}
.btn .ic{width:18px;height:18px}
.chips{display:flex;flex-wrap:wrap;gap:8px 18px;margin-top:30px;color:#9fb0d6;font-size:14px}
.chips span::before{content:"✓";color:var(--sn-am);font-weight:700;margin-right:6px}
.art{position:relative;display:flex;justify-content:center}
.art img{width:min(100%,460px);height:auto;filter:drop-shadow(0 18px 40px #ff6a0040);animation:fly 7s ease-in-out infinite}
.art::before{content:"";position:absolute;width:70%;aspect-ratio:1;border-radius:50%;background:radial-gradient(#ff8a1f2e,transparent 65%);top:5%}
@keyframes fly{0%,100%{transform:translate(0,0) rotate(-1deg)}50%{transform:translate(8px,-14px) rotate(1.5deg)}}
@media (prefers-reduced-motion:reduce){.art img{animation:none}}
section.s{padding:64px 0 8px}
.sh{display:flex;align-items:flex-end;justify-content:space-between;gap:16px;flex-wrap:wrap;margin-bottom:24px}
.sh h2{font-size:clamp(26px,3vw,34px);line-height:1.15;margin:0;letter-spacing:-.01em}
.sh h2 .hl{background:var(--sn-grad);-webkit-background-clip:text;background-clip:text;color:transparent;white-space:nowrap}
.sh p{margin:6px 0 0;color:var(--sn-mut);max-width:640px}
.more{display:inline-flex;align-items:center;gap:6px;font-weight:650;text-decoration:none;color:var(--sn-link);white-space:nowrap}
.more .ic{width:18px;height:18px}
.mores{display:flex;gap:22px;flex-wrap:wrap}
/* latest flights: 3 across on computers, 2 on tablets, one after another on phones */
.flights{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:22px}
@media (max-width:1000px){.flights{grid-template-columns:repeat(2,minmax(0,1fr))}}
@media (max-width:640px){.flights{grid-template-columns:minmax(0,1fr)}}
.fc{display:flex;flex-direction:column;background:var(--sn-card);border:1px solid var(--sn-line);border-radius:16px;overflow:hidden;text-decoration:none;color:inherit;
 box-shadow:0 1px 2px #0a1f4d0d,0 8px 24px #0a1f4d0f;transition:transform .18s,box-shadow .18s}
.fc:hover{transform:translateY(-3px);box-shadow:0 2px 4px #0a1f4d14,0 16px 34px #0a1f4d1f}
.fm{position:relative;height:210px;background:#dfe7dd;overflow:hidden}
.fm .tiles{position:absolute;inset:0;opacity:0;transition:opacity .3s}.fm.ok .tiles{opacity:1}.fm .tiles img{display:block;width:100%;height:100%;object-fit:cover}
.fm:not(.ok){background:linear-gradient(90deg,#e3e9e0,#f0f4ee,#e3e9e0);background-size:200% 100%;animation:sk 1.4s linear infinite}
.fm .tiles canvas{outline:none}
.fm .att{position:absolute;z-index:2;right:6px;bottom:4px;font-size:10px;color:#3b4660;background:#ffffffc0;padding:0 4px;border-radius:3px}
.fm .pl{position:absolute;z-index:2;left:12px;top:12px;display:inline-flex;align-items:center;gap:6px;background:#061433d9;color:#fff;font-size:12px;font-weight:650;padding:5px 10px;border-radius:99px;-webkit-backdrop-filter:blur(4px);backdrop-filter:blur(4px)}
.fm .pl svg{width:14px;height:14px}
.fb{padding:16px 18px 18px;display:flex;flex-direction:column;gap:6px;flex:1}
.fp{display:flex;align-items:center;gap:8px;justify-content:space-between}
.fp b{font-size:18px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.tag{flex:none;font-size:12px;font-weight:700;color:#9a3d00;background:#fff1e4;border:1px solid #ffd7b3;padding:2px 8px;border-radius:99px}
.fs{color:var(--sn-mut);font-size:14px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.fn b.pts{display:inline-flex;align-items:center;gap:6px}.rti{display:inline-flex}.rti svg{display:block}
.fn{display:grid;grid-template-columns:repeat(3,1fr);margin-top:8px;border-top:1px solid var(--sn-line);padding-top:12px}
.fn div{display:flex;flex-direction:column}
.fn div+div{padding-left:12px;border-left:1px solid var(--sn-line)}
.fn b{font-size:19px;font-variant-numeric:tabular-nums;color:var(--sn-ink)}
.fn small{font-size:12px;color:var(--sn-mut);text-transform:uppercase;letter-spacing:.05em}
.sk .fm{background:linear-gradient(90deg,#e8edf5,#f3f6fb,#e8edf5);background-size:200% 100%;animation:sk 1.4s linear infinite}
.sk .fb i{display:block;height:14px;border-radius:7px;background:#eef1f6}
@keyframes sk{to{background-position:-200% 0}}
.empty{grid-column:1/-1;background:var(--sn-card);border:1px dashed #c9d2e3;border-radius:16px;padding:32px;text-align:center;color:var(--sn-mut)}
/* feature showcase: computers = list on the left, the chosen feature on the right; phones = swipe through them */
.sc{display:grid;grid-template-columns:300px minmax(0,1fr);gap:28px;align-items:start}
.scn{display:flex;flex-direction:column;gap:4px;position:sticky;top:calc(var(--snh) + 16px)}
.scn button{all:unset;cursor:pointer;display:flex;flex-direction:column;padding:11px 16px;border-radius:12px;border-left:3px solid transparent;transition:background .15s}
.scn button b{font-size:15.5px;font-weight:650;color:var(--sn-ink)}
.scn button small{font-size:12.5px;color:var(--sn-mut)}
.scn button:hover{background:#fff}
.scn button.on{background:#fff;border-left-color:var(--sn-or);box-shadow:0 4px 16px #0a1f4d12}
.scn button:focus-visible{outline:2px solid var(--sn-or)}
.pn{display:none;grid-template-columns:auto minmax(0,1fr);gap:36px;align-items:center;background:var(--sn-card);border:1px solid var(--sn-line);border-radius:20px;padding:30px;box-shadow:0 8px 28px #0a1f4d0f;min-height:620px}
.pn.on{display:grid}
.pn.web,.pn.pic{grid-template-columns:minmax(0,1fr);align-items:start;gap:22px}
.shot.pic{width:100%;border-radius:16px;overflow:hidden;box-shadow:0 14px 36px #0614332e}
.shot.pic .ph{border-radius:0;background:#eef2fa}.shot.pic picture{display:block}.shot.pic .ph.none{aspect-ratio:16/10}
.shot.app{width:280px;border-radius:34px;padding:10px;background:#0b1430;box-shadow:0 18px 40px #06143340,inset 0 0 0 2px #2a3a66}
.shot.web{border-radius:12px;overflow:hidden;border:1px solid #d5dcea;box-shadow:0 14px 36px #0614332e;background:#fff}
.shot .bb{display:flex;gap:6px;padding:9px 12px;background:#eef1f7;border-bottom:1px solid #dde3ee}
.shot .bb i{width:10px;height:10px;border-radius:50%;background:#cfd6e4}
.shot .bb i:first-child{background:#ff6b5e}.shot .bb i:nth-child(2){background:#ffc23a}.shot .bb i:nth-child(3){background:#3ddc84}
.ph{position:relative;width:100%;border-radius:20px;overflow:hidden;background:linear-gradient(160deg,#10307a,#061433)}
.shot.web .ph{border-radius:0}
.shot.web .ph.none{aspect-ratio:16/9.4}
.ph img{display:block;width:100%;height:auto}
.shot.app .ph.none{aspect-ratio:9/19.5}
.ph span{display:none}
.ph.none{display:flex;align-items:center;justify-content:center;text-align:center;padding:24px}
.ph.none::before{content:"";position:absolute;inset:0;background:url(/img/glider.png) center 38%/58% no-repeat;opacity:.35}
.ph.none span{display:block;position:relative;margin-top:55%;color:#c9d4ee;font-size:13px}
.shot.web .ph.none span{margin-top:22%}
.shot.web .ph:not(.none){aspect-ratio:auto}
.shot.web .ph:not(.none) img,.shot.app.land .ph img{height:auto}
.shot.app.land{width:min(640px,100%);aspect-ratio:auto;border-radius:30px;padding:10px}
.shot.app.land .ph{height:auto;border-radius:21px}
.pn.land{grid-template-columns:minmax(0,1fr);justify-items:center;align-items:start;gap:22px}
.pn.land .tx{width:100%}
.pn.land .tx ul{display:grid;grid-template-columns:1fr 1fr;gap:10px 24px}
@media (max-width:1000px){.shot.app.land{width:100%}.pn.land .tx ul{grid-template-columns:1fr}}
.tx .where{display:inline-block;font-size:12px;font-weight:700;letter-spacing:.07em;text-transform:uppercase;color:#c4520a;background:#fff1e4;padding:4px 10px;border-radius:99px}
.tx h3{font-size:clamp(22px,2.4vw,28px);margin:12px 0 6px;letter-spacing:-.01em}
.tx p{margin:0 0 14px;color:var(--sn-mut);font-size:16.5px}
.tx ul{list-style:none;margin:0;padding:0;display:flex;flex-direction:column;gap:10px}
.tx li{position:relative;padding-left:30px;line-height:1.5}
.tx li::before{content:"";position:absolute;left:0;top:2px;width:20px;height:20px;border-radius:50%;background:var(--sn-grad)}
.tx li::after{content:"";position:absolute;left:7px;top:6px;width:5px;height:9px;border:solid var(--sn-n9);border-width:0 2px 2px 0;transform:rotate(45deg)}
.pn.web .tx ul,.pn.pic .tx ul{display:grid;grid-template-columns:1fr 1fr;gap:10px 24px}
@media (max-width:1000px){
 .sc{grid-template-columns:minmax(0,1fr);gap:14px}
 .scn{position:relative;top:auto;flex-direction:row;overflow-x:auto;gap:8px;padding:2px 2px 6px;scrollbar-width:none;margin:0 -20px;padding-left:20px;padding-right:20px}
 .scn::-webkit-scrollbar{display:none}
 .scn button{flex:none;padding:8px 14px;border-radius:99px;border:1px solid var(--sn-line);background:#fff}
 .scn button small{display:none}
 .scn button b{font-size:14px;white-space:nowrap}
 .scn button.on{background:var(--sn-n8);border-color:var(--sn-n8);box-shadow:none}
 .scn button.on b{color:#fff}
 .scp{position:relative;display:flex;overflow-x:auto;scroll-snap-type:x mandatory;gap:14px;margin:0 -20px;padding:4px 20px 10px;scrollbar-width:none}
 .scp::-webkit-scrollbar{display:none}
 .pn,.pn.web,.pn.pic{display:flex!important;flex-direction:column;align-items:center;flex:0 0 min(88%,520px);scroll-snap-align:center;padding:20px;gap:18px;min-height:0}
 .shot.app{width:min(240px,70vw)}
 .shot.web,.shot.pic{width:100%}
 .pn.web .tx ul,.pn.pic .tx ul{grid-template-columns:1fr}
 .tx{width:100%}
}
/* features */
.feat{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:18px}
@media (max-width:1000px){.feat{grid-template-columns:repeat(2,minmax(0,1fr))}}
@media (max-width:560px){.feat{grid-template-columns:minmax(0,1fr)}}
.fe{background:var(--sn-card);border:1px solid var(--sn-line);border-radius:14px;padding:20px}
.fe .ib{width:44px;height:44px;border-radius:12px;display:flex;align-items:center;justify-content:center;background:linear-gradient(135deg,#fff1e4,#ffe2c4);color:#e2600a;margin-bottom:12px}
.fe .ib .ic{width:24px;height:24px}
.fe h3{font-size:17px;margin:0 0 6px}
.fe p{margin:0;color:var(--sn-mut);font-size:15px;line-height:1.55}
/* web tools */
.tools{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:18px}
@media (max-width:1000px){.tools{grid-template-columns:repeat(2,minmax(0,1fr))}}
@media (max-width:560px){.tools{grid-template-columns:minmax(0,1fr)}}
.to{display:flex;gap:16px;align-items:flex-start;background:var(--sn-card);border:1px solid var(--sn-line);border-radius:14px;padding:20px;text-decoration:none;color:inherit;transition:border-color .15s,transform .15s}
.to:hover{border-color:#ffb877;transform:translateY(-2px)}
.to .ib{flex:none;width:46px;height:46px;border-radius:12px;display:flex;align-items:center;justify-content:center;background:var(--sn-n8);color:var(--sn-am)}
.to .ib .ic{width:24px;height:24px}
.to h3{margin:0 0 4px;font-size:17px;display:flex;align-items:center;gap:6px}
.to h3 .ic{width:16px;height:16px;color:var(--sn-or);transition:transform .15s}
.to:hover h3 .ic{transform:translateX(3px)}
.to p{margin:0;color:var(--sn-mut);font-size:15px;line-height:1.5}
.band{margin-top:64px}
.band .in{border-radius:22px;padding:40px;display:flex;align-items:center;justify-content:space-between;gap:24px;flex-wrap:wrap;color:#fff;
 background:radial-gradient(600px 300px at 90% 0%,#ff7a1a33,transparent 60%),linear-gradient(135deg,#10307a,#061433)}
.band h2{margin:0 0 6px;font-size:clamp(24px,2.6vw,30px)}
.band p{margin:0;color:#c9d4ee;max-width:620px}
@media (max-width:860px){.hero .w{grid-template-columns:1fr;padding-top:40px;padding-bottom:48px;gap:8px}.art{order:-1}.art img{width:min(70%,300px)}section.s{padding-top:48px}.band .in{padding:28px}}
`;

const JS = `
// a screenshot may be .webp, .png or .jpg (public/img/shots/<name>); none yet: the placeholder
// a landscape screenshot (phone held sideways): the frame turns too, and the text goes under it
function snLand(im){var sh0=im.closest('.shot');if(sh0&&!sh0.classList.contains('app'))return;if(im.naturalWidth>im.naturalHeight){var sh=im.closest('.shot');sh.classList.add('land');sh.closest('.pn').classList.add('land')}}
function snShot(im){var t=['png','jpg'],k=+(im.dataset.k||0);if(k<t.length){im.dataset.k=k+1;im.src=im.src.replace(/\.[a-z]+$/,'.'+t[k])}
  else{im.parentNode.classList.add('none');im.remove()}}
(function(){
var MON=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
var CLS={A:'EN A',B:'EN B',C:'EN C',D:'EN D',CCC:'CCC',Tandem:'Tandem',HG:'Hang glider'};
function esc(s){return String(s==null?'':s).replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
function hm(s){s=Math.round(s/60);return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')}
function when(f){var d=new Date(f.day+'T00:00:00Z'),t=new Date((f.t0+(f.tz||0)*60)*1000);
  return d.getUTCDate()+' '+MON[d.getUTCMonth()]+' '+d.getUTCFullYear()+' · '+String(t.getUTCHours()).padStart(2,'0')+':'+String(t.getUTCMinutes()).padStart(2,'0')}
// colour by climb (m/s), as the replay and the app: blue sink, green zero, yellow to red lift
var LIFT=[[-3,[30,80,255]],[-1.5,[46,180,255]],[0,[47,203,92]],[1,[255,225,53]],[2,[255,154,31]],[3.5,[232,35,26]]];
function vcol(v){if(v<=LIFT[0][0])return'rgb('+LIFT[0][1]+')';for(var i=1;i<LIFT.length;i++)if(v<=LIFT[i][0]){var a=LIFT[i-1],b=LIFT[i],k=(v-a[0])/(b[0]-a[0]);
  return'rgb('+a[1].map(function(x,j){return Math.round(x+(b[1][j]-x)*k)})+')'}return'rgb('+LIFT[LIFT.length-1][1]+')'}
// The previews are the Terrain map of the live map and replay pages (OpenFreeMap streets, hill shading and contour
// lines from the free elevation tiles), small and still: a tap on one opens the replay
var OFM='https://tiles.openfreemap.org',DEM='https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png',dem=null,maps=[];
function loadLib(cb){if(window.maplibregl)return cb();var l=document.createElement('link');l.rel='stylesheet';l.href='/lib/maplibre-gl-4.7.1/maplibre-gl.css';document.head.appendChild(l);
  var s=document.createElement('script');s.src='/lib/maplibre-gl-4.7.1/maplibre-gl.js';s.onload=function(){var c=document.createElement('script');c.src='/lib/maplibre-contour-0.1.1/index.min.js';
    c.onload=c.onerror=function(){try{if(window.mlcontour){dem=new mlcontour.DemSource({url:DEM,encoding:'terrarium',maxzoom:13,worker:true});dem.setupMaplibre(maplibregl)}}catch(e){dem=null}cb()};document.head.appendChild(c)};
  s.onerror=function(){};document.head.appendChild(s)}
function bounds(tr){var b=[[1e9,1e9],[-1e9,-1e9]];tr.forEach(function(p){b[0][0]=Math.min(b[0][0],p[1]);b[0][1]=Math.min(b[0][1],p[0]);b[1][0]=Math.max(b[1][0],p[1]);b[1][1]=Math.max(b[1][1],p[0])});return b}
var PAD={top:46,bottom:20,left:22,right:22};
// Height colours, as the app's SkyNav map (green valleys, yellow slopes, tan and brown ridges), stretched over the
// ground heights of each flight's area so every preview uses the whole range. MapLibre on the web has no height
// colouring of its own, so the page colours the free elevation tiles itself (the "hyp://" tiles).
var RAMP=[[0,'#f3f3f0'],[100,'#e2eed8'],[250,'#bcdda3'],[450,'#99cd7d'],[600,'#acd77f'],[750,'#d0e27a'],[900,'#ece873'],[1050,'#f5dd62'],
  [1200,'#ecc456'],[1350,'#d8a34b'],[1500,'#bb8644'],[1800,'#9f7856']];
var LUT=(function(){var o=new Uint8ClampedArray(256*3);function rgb(h){return[1,3,5].map(function(i){return parseInt(h.substr(i,2),16)})}
  for(var i=0;i<256;i++){var e=250+i/255*(1500-250),k=0;while(k<RAMP.length-2&&RAMP[k+1][0]<e)k++;
    var a=RAMP[k],b=RAMP[k+1],f=Math.max(0,Math.min(1,(e-a[0])/(b[0]-a[0]))),ca=rgb(a[1]),cb=rgb(b[1]);
    for(var j=0;j<3;j++)o[i*3+j]=ca[j]+(cb[j]-ca[j])*f}return o})();
function demUrl(z,x,y){return 'https://s3.amazonaws.com/elevation-tiles-prod/terrarium/'+z+'/'+x+'/'+y+'.png'}
function demPixels(z,x,y){return fetch(demUrl(z,x,y),{mode:'cors'}).then(function(r){if(!r.ok)throw 0;return r.blob()}).then(createImageBitmap).then(function(b){
  var c=document.createElement('canvas');c.width=c.height=256;var g=c.getContext('2d',{willReadFrequently:true});g.drawImage(b,0,0);return[c,g,g.getImageData(0,0,256,256)]})}
var hypOn=false;
function hypProtocol(){if(hypOn||!maplibregl.addProtocol)return;hypOn=true;
  maplibregl.addProtocol('hyp',function(params){var m=/hyp:\\/\\/(\\d+)\\/(\\d+)\\/(\\d+)\\?lo=(-?[\\d.]+)&hi=(-?[\\d.]+)/.exec(params.url);
    return demPixels(+m[1],+m[2],+m[3]).then(function(r){var d=r[2].data,lo=+m[4],sp=Math.max(50,+m[5]-lo);
      for(var i=0;i<d.length;i+=4){var e=d[i]*256+d[i+1]+d[i+2]/256-32768,t=Math.max(0,Math.min(255,Math.round((e-lo)/sp*255)));
        d[i]=LUT[t*3];d[i+1]=LUT[t*3+1];d[i+2]=LUT[t*3+2];d[i+3]=217}
      r[1].putImageData(r[2],0,0);return new Promise(function(ok){r[0].toBlob(ok,'image/png')})}).then(function(b){return b.arrayBuffer()}).then(function(buf){return{data:buf}})})}
// the ground heights around a flight (low and high, without the odd extreme pixel), from the same tiles
function groundRange(tr){var b=bounds(tr),z=11,n=1<<z;
  function tx(lon){return Math.floor((lon+180)/360*n)}function ty(lat){var r=lat*Math.PI/180;return Math.floor((1-Math.log(Math.tan(r)+1/Math.cos(r))/Math.PI)/2*n)}
  var x0=tx(b[0][0]-0.02),x1=tx(b[1][0]+0.02),y0=ty(b[1][1]+0.02),y1=ty(b[0][1]-0.02),jobs=[];
  for(var x=x0;x<=x1&&jobs.length<9;x++)for(var y=y0;y<=y1&&jobs.length<9;y++)jobs.push(demPixels(z,x,y).catch(function(){return null}));
  return Promise.all(jobs).then(function(rs){var v=[];rs.forEach(function(r){if(!r)return;var d=r[2].data;for(var i=0;i<d.length;i+=64)v.push(d[i]*256+d[i+1]+d[i+2]/256-32768)});
    if(v.length<50)return null;v.sort(function(a,b){return a-b});return[v[Math.floor(v.length*0.02)],v[Math.floor(v.length*0.98)]]})}
// Each preview is drawn once by MapLibre, hidden until everything is in (streets, height colours, shading, contours,
// track), then kept as a picture: no flash of other colours, no six live maps slowing the page, and the picture is
// remembered in this browser, so the next visit shows it at once.
function styleFor(rg){var s=JSON.parse(JSON.stringify(STYLE)),Ly=s.layers,i=0;while(i<Ly.length&&Ly[i].type==='background')i++;
  s.sources.dem={type:'raster-dem',tiles:[dem?dem.sharedDemProtocolUrl:DEM],encoding:'terrarium',tileSize:256,maxzoom:13};
  var add=[];
  if(rg){s.sources.hyp={type:'raster',tiles:['hyp://{z}/{x}/{y}?lo='+Math.round(rg[0])+'&hi='+Math.round(rg[1])],tileSize:256,maxzoom:13};
    add.push({id:'hyp',type:'raster',source:'hyp',paint:{'raster-opacity':1,'raster-fade-duration':0}})}
  add.push({id:'relief',type:'hillshade',source:'dem',paint:{'hillshade-exaggeration':0.6,'hillshade-shadow-color':'#3a3020'}});
  Ly.splice.apply(Ly,[i,0].concat(add));
  if(dem){s.sources.ct={type:'vector',maxzoom:15,tiles:[dem.contourProtocolUrl({multiplier:1,thresholds:{9:[200,1000],10:[100,500],11:[50,250],12:[50,250],13:[20,100],14:[10,50]},elevationKey:'ele',levelKey:'level',contourLayer:'contours'})]};
    var ct={id:'ct',type:'line',source:'ct','source-layer':'contours',paint:{'line-color':'#7a5c3a','line-opacity':['match',['get','level'],1,0.5,0.25],'line-width':['match',['get','level'],1,1,0.5]}};
    var f=Ly.findIndex(function(l){return l.type==='symbol'});if(f<0)Ly.push(ct);else Ly.splice(f,0,ct)}
  return s}
function snapKey(f,box){return 'snPrev2:'+f.id+':'+box.clientWidth+'x'+box.clientHeight+':'+(window.devicePixelRatio||1)}
function put(box,src){var t=box.querySelector('.tiles');t.innerHTML='<img alt="" src="'+src+'">';box.dataset.sz=box.clientWidth+'x'+box.clientHeight;box.classList.add('ok')}
// remembered pictures: only those of the flights shown now
function keep(k,v){try{var ids=L.map(function(f){return f.id}),old=[];
  for(var i=0;i<localStorage.length;i++){var x=localStorage.key(i);if(x.indexOf('snPrev')===0&&(x.indexOf('snPrev2:')!==0||ids.indexOf(x.split(':')[1])<0||x.split(':')[1]===k.split(':')[1]))old.push(x)}
  old.forEach(function(x){localStorage.removeItem(x)});localStorage.setItem(k,v)}catch(e){}}
function mk(box,f){var tr=f.track,k=snapKey(f,box),c=null;try{c=localStorage.getItem(k)}catch(e){}
  if(c)return put(box,c);
  (f.rgP||groundRange(tr)).then(function(rg){if(!STYLE)return;
    hypProtocol();var t=box.querySelector('.tiles'),m;t.innerHTML='';
    try{m=new maplibregl.Map({container:t,style:styleFor(rg),interactive:false,attributionControl:false,fadeDuration:0,preserveDrawingBuffer:true,
      bounds:bounds(tr),fitBoundsOptions:{padding:PAD,maxZoom:15}})}catch(e){return}
    m.on('load',function(){
      var seg=[];for(var i=1;i<tr.length;i++){
        seg.push({type:'Feature',properties:{c:vcol((tr[i][3]||0)/10)},geometry:{type:'LineString',coordinates:[[tr[i-1][1],tr[i-1][0]],[tr[i][1],tr[i][0]]]}})}
      var line={type:'Feature',properties:{},geometry:{type:'LineString',coordinates:tr.map(function(p){return[p[1],p[0]]})}},e=tr[tr.length-1];
      m.addSource('trk',{type:'geojson',data:{type:'FeatureCollection',features:[line]}});
      m.addSource('seg',{type:'geojson',data:{type:'FeatureCollection',features:seg}});
      m.addSource('ends',{type:'geojson',data:{type:'FeatureCollection',features:[
        {type:'Feature',properties:{c:'#0a1f4d'},geometry:{type:'Point',coordinates:[e[1],e[0]]}},{type:'Feature',properties:{c:'#22b35e'},geometry:{type:'Point',coordinates:[tr[0][1],tr[0][0]]}}]}});
      m.addLayer({id:'trk',type:'line',source:'trk',layout:{'line-join':'round','line-cap':'round'},paint:{'line-color':'#fff','line-width':5.5,'line-opacity':.9}});
      m.addLayer({id:'seg',type:'line',source:'seg',layout:{'line-cap':'round'},paint:{'line-color':['get','c'],'line-width':3}});
      m.addLayer({id:'ends',type:'circle',source:'ends',paint:{'circle-radius':6,'circle-color':['get','c'],'circle-stroke-color':'#fff','circle-stroke-width':2.5}});
      var done=false,fin=function(){if(done)return;done=true;var u=null;
        try{u=m.getCanvas().toDataURL('image/jpeg',0.86)}catch(x){}
        if(u&&u.length>2000){keep(k,u);put(box,u);try{m.remove()}catch(x){}}else box.classList.add('ok')};
      m.once('idle',fin);setTimeout(fin,12000);   // a tile that never comes: show what there is
    })})}
// the Terrain map's style, fetched once for all the previews, without land use, parks, buildings and points of
// interest (colours that showed first and were then painted over); if it can't be had, a plain background
var STYLE=null,styleWait=[];
function getStyle(cb){if(STYLE)return cb();styleWait.push(cb);if(styleWait.length>1)return;
  fetch(OFM+'/styles/liberty').then(function(r){if(!r.ok)throw 0;return r.json()}).then(function(j){
    j.layers=j.layers.filter(function(l){return !/building|poi|landcover|landuse|park|aeroway|housenumber|pitch|wood|grass|sand|glacier|ice|wetland/.test(l.id)});STYLE=j})
  .catch(function(){STYLE={version:8,sources:{},layers:[{id:'bg',type:'background',paint:{'background-color':'#e6ebdf'}}]}})
  .then(function(){styleWait.splice(0).forEach(function(f){f()})})}
// each map is made when its card comes near the screen
function drawAll(){if(!STYLE)return getStyle(drawAll);var io='IntersectionObserver' in window?new IntersectionObserver(function(es){es.forEach(function(x){if(x.isIntersecting){io.unobserve(x.target);var f=L[+x.target.dataset.i];if(f)mk(x.target,f)}})},{rootMargin:'300px'}):null;
  Array.prototype.forEach.call(el.querySelectorAll('.fm'),function(b){if(io)io.observe(b);else{var f=L[+b.dataset.i];if(f)mk(b,f)}})}
var L=[],el=document.getElementById('latest');
// the route the flight was scored on (open distance, flat or FAI triangle), as on All flights and XContest
function route(f){ if(f.tt&&f.tri>0&&f.tri*(f.tt==='fai'?1.4:1.2)>=(f.xc||0)) return f.tt; return 'free'; }
var RT={free:['Open distance','#f07a1a','<polyline points="4,15 8,8 12,13 16,6 19,10" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round"/>'],
  flat:['Flat triangle','#22a05a','<polygon points="4,17 18,15 9,5" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round"/>'],
  fai:['FAI triangle','#2f6fd6','<polygon points="11.5,4.5 19,17 4,17" fill="none" stroke="#fff" stroke-width="2.2" stroke-linejoin="round"/><circle cx="11.5" cy="4.5" r="1.8" fill="#fff"/><circle cx="19" cy="17" r="1.8" fill="#fff"/><circle cx="4" cy="17" r="1.8" fill="#fff"/>']};
function rtIcon(f){var r=RT[route(f)],d=route(f)==='free'?(f.xc||0):f.tri;return '<span class="rti" title="'+r[0]+' · '+(d||0).toFixed(1)+' km"><svg viewBox="0 0 23 22" width="22" height="21" aria-label="'+r[0]+'"><rect x=".5" y=".5" width="22" height="21" rx="5" fill="'+r[1]+'"/>'+r[2]+'</svg></span>'}
function card(f,i){var cl=CLS[f.cls]||'';
  return '<a class="fc" href="/replay?f='+encodeURIComponent(f.id)+'" aria-label="Replay the flight of '+esc(f.name||'a pilot')+'">'+
  '<div class="fm" data-i="'+i+'"><div class="tiles"></div><span class="pl">${icon("replay").replace(/"/g, '\\"')} Replay</span><span class="att">© OpenFreeMap © OpenStreetMap</span></div>'+
  '<div class="fb"><div class="fp"><b>'+esc(f.name||'Pilot')+'</b>'+(cl?'<span class="tag">'+cl+'</span>':'')+'</div>'+
  '<div class="fs">'+esc(f.site||'')+(f.site?' · ':'')+when(f)+'</div>'+
  '<div class="fn"><div><b>'+hm(f.dur)+'</b><small>Airtime</small></div><div><b>'+(f.xc||0).toFixed(1)+'</b><small>XC km</small></div><div><b class="pts">'+rtIcon(f)+(f.pts||0).toFixed(1)+'</b><small>XC points</small></div></div>'+
  '</div></a>'}
fetch('/api/arc/latest?n=6').then(function(r){return r.json()}).then(function(d){
  L=(d.flights||[]).filter(function(f){return f.track&&f.track.length>1});
  if(!L.length){el.innerHTML='<div class="empty"><b>No public flights yet.</b><br>Pilots who choose <b>Public</b> in SkyNav → Settings → Flight archive show up here after landing.</div>';return}
  el.innerHTML=L.map(card).join('');
  // remembered pictures at once; for the others the style and ground heights start now, alongside the map library
  var need=false;Array.prototype.forEach.call(el.querySelectorAll('.fm'),function(b){var f=L[+b.dataset.i],c=null;try{c=localStorage.getItem(snapKey(f,b))}catch(e){}
    if(c)put(b,c);else{need=true;f.rgP=groundRange(f.track).catch(function(){return null})}});
  if(need){getStyle(function(){});loadLib(drawAll)}
}).catch(function(){el.innerHTML='<div class="empty">The latest flights could not be loaded just now.</div>'});
// a resized window: previews whose size changed are drawn again (or taken from those remembered)
var rt;addEventListener('resize',function(){clearTimeout(rt);rt=setTimeout(function(){Array.prototype.forEach.call(el.querySelectorAll('.fm.ok'),function(b){
  var sz=b.clientWidth+'x'+b.clientHeight,f=L[+b.dataset.i];if(f&&b.dataset.sz&&b.dataset.sz!==sz&&b.querySelector('img')){b.classList.remove('ok');
    if(!window.maplibregl)loadLib(function(){getStyle(function(){mk(b,f)})});else getStyle(function(){mk(b,f)})}})},300)});
})();
// showcase: tabs on computers; on phones the panels swipe and the chips follow
(function(){var n=document.querySelector('.scn'),p=document.querySelector('.scp');if(!n||!p)return;
var bs=[].slice.call(n.children),ps=[].slice.call(p.children),mob=function(){return matchMedia('(max-width:1000px)').matches};
function on(i,scroll){bs.forEach(function(b,j){b.classList.toggle('on',j===i);b.setAttribute('aria-selected',j===i)});ps.forEach(function(x,j){x.classList.toggle('on',j===i)});
  if(mob()){var b=bs[i];n.scrollTo({left:b.offsetLeft-n.clientWidth/2+b.offsetWidth/2,behavior:'smooth'});
    if(scroll)p.scrollTo({left:ps[i].offsetLeft-(p.clientWidth-ps[i].offsetWidth)/2,behavior:'smooth'})}}
bs.forEach(function(b,i){b.addEventListener('click',function(){on(i,true)})});
n.addEventListener('keydown',function(e){var i=bs.findIndex(function(b){return b.classList.contains('on')});
  if(e.key==='ArrowDown'||e.key==='ArrowRight'){e.preventDefault();on(Math.min(bs.length-1,i+1),true);bs[Math.min(bs.length-1,i+1)].focus()}
  if(e.key==='ArrowUp'||e.key==='ArrowLeft'){e.preventDefault();on(Math.max(0,i-1),true);bs[Math.max(0,i-1)].focus()}});
var st;p.addEventListener('scroll',function(){if(!mob())return;clearTimeout(st);st=setTimeout(function(){var c=p.scrollLeft+p.clientWidth/2,k=0,d=1e9;
  ps.forEach(function(x,j){var m=Math.abs(x.offsetLeft+x.offsetWidth/2-c);if(m<d){d=m;k=j}});on(k,false)},90)},{passive:true});
})();`;

function showcase() {
  // pic: a ready-made picture, with a taller version for phones (<key>-m.webp) where the wide one would be too small
  const ph = (k, w) => `<div class="ph">${w === "pic" ? `<picture><source media="(max-width:1000px)" srcset="/img/shots/${k}-m.webp">` : ""}<img src="/img/shots/${k}.webp" alt="${w === "web" ? "SkyNav website screenshot" : w === "pic" ? "SkyNav voice commands with a headset, a Bluetooth remote and Zello" : "SkyNav app screenshot"}" loading="lazy" onerror="snShot(this)" onload="snLand(this)">${w === "pic" ? "</picture>" : ""}<span>${w === "web" ? "Web" : "App"} screenshot coming soon</span></div>`;
  return `<section class="s" id="features"><div class="w">
 <div class="sh"><div><h2>True companion of the paragliding pilots – <span class="hl">Plan, Fly and Analyze!</span></h2><p>The main features of the SkyNav app and website.</p></div><a class="more" href="/guide">Read the pilot guide ${icon("arrow")}</a></div>
 <div class="sc">
  <div class="scn" role="tablist" aria-label="Features">${SHOW.map(([k, w, t, d], i) => `<button role="tab" data-i="${i}"${i ? "" : ' class="on" aria-selected="true"'}><b>${t}</b><small>${WHERE[w]}</small></button>`).join("")}</div>
  <div class="scp">${SHOW.map(([k, w, t, d, b], i) => `<div class="pn ${w}${i ? "" : " on"}" role="tabpanel" data-i="${i}">
   <div class="shot ${w}">${w === "web" ? '<div class="bb"><i></i><i></i><i></i></div>' : ""}${ph(k, w)}</div>
   <div class="tx"><span class="where">${WHERE[w]}</span><h3>${t}</h3><p>${d}</p><ul>${b.map((x) => `<li>${x}</li>`).join("")}</ul></div></div>`).join("")}</div>
 </div></div></section>`;
}

export function homePage(env) {
  const mail = env.CONTACT_EMAIL && !env.CONTACT_EMAIL.startsWith("YOUR-") ? env.CONTACT_EMAIL : "";
  const sk = '<div class="fc sk"><div class="fm"></div><div class="fb"><i style="width:60%"></i><i style="width:85%"></i><i style="width:100%;height:38px;margin-top:8px"></i></div></div>';
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SkyNav – Free flight computer for paragliding</title>
<link rel="preconnect" href="https://tiles.openfreemap.org" crossorigin><link rel="preconnect" href="https://s3.amazonaws.com" crossorigin>
<meta name="description" content="SkyNav is a free flight computer app for Android and iPhone, for paraglider and hang glider pilots: vario, offline maps, competition tasks, thermal assistant, live tracking and air-traffic alerts.">
<meta property="og:title" content="SkyNav – Free flight computer for paragliding"><meta property="og:image" content="https://skynav.co.in/img/logo-512.png">
<style>${CSS}</style></head><body>
<header class="hero"><div class="w">
 <div>
  <span class="kick"><i></i>Free · No ads · No accounts</span>
  <h1>The flight computer for <span>paragliding</span> pilots</h1>
  <p class="lead">SkyNav turns your Android phone or iPhone into a vario, moving map and competition instrument: thermals, tasks, live tracking and air-traffic alerts, in one app built for flying in India and beyond.</p>
  <div class="cta"><a class="btn or" href="${APP_LINK}">Get the app ${icon("arrow")}</a><a class="btn gh" href="/map">${icon("live")} Open live tracking</a></div>
  <div class="chips"><span>Offline maps for every Indian state</span><span>Live tracking & buddies</span><span>Signed IGC files</span></div>
 </div>
 <div class="art"><img src="/img/glider.png" alt="SkyNav paraglider logo" width="480" height="386"></div>
</div></header>

<section class="s"><div class="w">
 <div class="sh"><div><h2>Latest flights</h2><p>Flights pilots chose to share, straight from SkyNav after landing. Tap one to replay it with the pilots who flew alongside, or see every public flight in All flights.</p></div>
 <div class="mores"><a class="more" href="/all-flights">All flights ${icon("arrow")}</a><a class="more" href="/flights">My flights ${icon("arrow")}</a></div></div>
 <div class="flights" id="latest">${sk.repeat(3)}</div>
</div></section>

${showcase()}

<section class="s"><div class="w">
 <div class="sh"><div><h2>On the web</h2><p>Plan, follow and look back on flights from any computer, tablet or phone.</p></div></div>
 <div class="tools">${TOOLS.map(([k, h, t, d]) => `<a class="to" href="${h}"><div class="ib">${icon(k)}</div><div><h3>${t} ${icon("arrow")}</h3><p>${d}</p></div></a>`).join("")}</div>
</div></section>

<section class="band"><div class="w"><div class="in">
 <div><h2>Fly with SkyNav</h2><p>SkyNav is free on Google Play (open testing: anyone can install it). Install it and set it up in a few minutes at home before your next flight.</p></div>
 <a class="btn or" href="${APP_LINK}">How to install ${icon("arrow")}</a>
</div></div></section>
<script>${JS}</script>
</body></html>`;
  return site(html, "home", { mail });
}

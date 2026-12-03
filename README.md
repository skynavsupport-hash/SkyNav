# SkyNav – lightweight flight instrument for paragliding

A native Android app (Kotlin and Jetpack Compose) modelled on SeeYou Navigator and Flyskyhy:
a full-screen map, big readable instruments, a quiet low-latency audio vario, automatic flight
recording and a thermal assistant that appears only while you circle.

## What works in Phase 1

| Feature | Details |
|---|---|
| **Vario** | 50 Hz phone barometer → 2-state Kalman filter. Falls back to GPS altitude on phones without a barometer. |
| **Audio vario** | Generated in code (no sound files). Climb beeps get higher and faster as lift increases; a continuous low tone plays in strong sink; no clicks. Thresholds and volume are in Settings. |
| **Altitude** | Altitude above sea level, corrected for the geoid on Android 14+ (that correction is about −90 m in India). Barometric altitude is calibrated from GPS before takeoff, or from a launch elevation you enter. |
| **Auto takeoff / landing** | Uses ground speed *or* climb/sink, so it also catches ridge launches in strong wind. The 60 s before takeoff is kept so your launch run is in the file. |
| **IGC recording** | Standard IGC (B records with pressure and GNSS altitude, CRLF line endings), in `files/igc/`. |
| **Map** | MapLibre vector map: sharp at any zoom and small to store. Track-up or north-up, follows the glider, and stops following when you pan. |
| **Terrain maps** | With a MapTiler key (Settings → Maps): MapTiler Topo (height colours and contour lines, closest to SeeYou) and MapTiler Outdoor. Always available: Terrain (shaded relief drawn on the phone from free elevation data), Topo (OpenTopoMap with contour lines) and Streets. |
| **Height colours** | Terrain and MapTiler maps colour the ground by height (green valleys → yellow → tan ridges) with soft shading, drawn on the phone from free elevation data. |
| **Climb-coloured track** | Blue for sink, grey, then green → yellow → red as climb gets stronger, like SeeYou. |
| **Offline maps** | A button downloads the visible area (zoom 6–14) for flying without signal. |
| **Thermal assistant** | Detects circling, plots lift around you (track-up), corrects for wind drift and marks the estimated core, plus shows the thermal's average climb and height gained. |
| **Wind** | Estimated from your ground speed while circling; shown as an arrow and km/h. |
| **Flight log** | Date, duration, max altitude, distance and best climb for each flight. You can share the IGC, save it for XContest, or delete it. |
| **Light weight** | No Google Play Services, no navigation or database libraries, no image assets. Release builds are shrunk with R8, and only ARM phone code is shipped. |

## Phase 2: competition and airspace

| Feature | Details |
|---|---|
| **Waypoints** | Import SeeYou .cup, CompeGPS / OziExplorer / FormatGEO .wpt, GPX and .xctsk. Files are merged into one list (a waypoint with the same name is replaced). |
| **Tasks** | Import an XCTrack .xctsk file or build one: takeoff, SSS, turnpoints, ESS and goal (cylinder or line), with radius, start direction, start gate and deadline. Share the task as .xctsk. |
| **Opening files** | Use "Open with" or "Share" on a task, waypoint or airspace file in WhatsApp or a file manager to send it straight into SkyNav. |
| **Optimised route** | Shortest path touching each cylinder, shown as a dashed amber line. The next cylinder is highlighted. |
| **Task navigation** | Start countdown, start detection (exit/enter after the gate, restart allowed), automatic cylinder tagging by crossing the edge, ESS and goal, distance to goal along the optimised route, and the glide ratio needed to reach goal (green when your current glide is better). A beep sounds on each tag. |
| **Airspace** | Import OpenAIR files (openaip.net, XContest, national files). Airspace is drawn on the map; restricted, danger and prohibited areas are red, controlled airspace is blue. A banner and beeps warn when you are within 500 m sideways or 100 m vertically, or inside. |

Open **☰ → Task, waypoints & airspace** to import files and edit the task.

**Task library:** *Save* stores the current task under a name; *Saved tasks* lists them (tap to load, ✕ to delete). Imported files, scanned QR codes and XContest task codes are added to the library automatically (a downloaded task is named "XContest <code>"). Tasks are stored as .xctsk files.

## Phase 2b

| Feature | Details |
|---|---|
| **Task QR codes** | Scan XCTrack task QR codes (`XCTSK:` and compressed `XCTSKZ:`) with the scan icon on the Task screen. **⋮ → Show task QR code** displays your task so other pilots (SkyNav or XCTrack) can scan it. |
| **XContest task code** | **⋮ → Enter XContest task code** downloads the task the organiser published on tools.xcontest.org. |
| **Terrain** | Ground height from free elevation tiles (zoom 12, about 30 m). Gives **AGL**, ground elevation, accurate above-ground airspace limits, and **arrival height at goal** (using the glide ratio from Settings). Tiles are cached; the map download button also saves terrain for that area. |
| **Instrument pages** | Swipe the instruments sideways (three pages by default). Long-press any tile to pick from 26 instruments: vario, altitude, AGL, speed, L/D, wind, thermal average, gain and time, flight time, distances, next TP, goal, required L/D, arrival height, speed section, start countdown, clock and more. |
| **Units** | m/ft, km/h/mph/kt, m/s, ft/min or kt, and km/mi/nm. |
| **Airspace settings** | Choose which classes warn you and how far ahead (sideways and vertically). |

## Choosing the task and the start countdown

☰ → *Select task to fly* lists your saved tasks, plus *No task (free flight)*, and ticks the active one. The start banner appears a set time before the gate (Settings → Competition, 2 min by default). It is driven by the phone clock, so it keeps counting even when GPS fixes pause. It turns orange in the last minute and green ("START OPEN") at the gate. After your start is detected it flashes **TASK STARTED** for 1 minute, then disappears. The countdown beeps are also clock-driven.

## Live tracking and nearby pilots

- **SkyNav live server** (`server/` folder, Cloudflare Worker, free): see all SkyNav pilots within 60 km on the map (orange dot with name, height and climb; the Pilots layer switch hides them), and share a live link (☰ → *Share live tracking link*) so others can follow you on a web map with "Directions to pilot". Sharing is opt-in (Settings → Live tracking) and only happens while you are flying. Deploy once with `server/README.md`, then paste the address in Settings.
- **Offline maps** (☰ → *Offline maps*): saved areas with size, outline on the map, and whether your position is covered; one-tap downloads around you, around the task, or of the visible area. **Region packs** (`maps/` folder): build whole flying areas once on your PC (`maps/README.md`), host them free on your server (R2) or GitHub, and pilots download each area as one fast file that works fully offline.
- **SkyLines → FlyXC.app**: SkyNav sends a 48-byte SkyLines UDP fix every 5 s while flying (open protocol, the same as XCSoar). Enter your SkyLines live tracking key (skylines.aero → Settings → Tracking) in Settings, then add your SkyLines account in FlyXC.app → Settings. You then appear on FlyXC with clubmates using InReach, XCTrack via XContest, Flymaster and others.
- **LiveTrack24**: implemented with their 2026 API v2 (`t2.livetrack24.com`). SkyNav's app key and secret are built in from `local.properties` (`LT24_APP_KEY`, `LT24_APP_SECRET`; never commit them). Each pilot signs in with their own LiveTrack24 account in Settings and picks the track privacy (0 public, 1 private, 2 friends).

## Automatic recording

GPS and vario start when the app opens; there is no Fly button. Takeoff is detected automatically and the IGC includes the launch run. Driving or walking isn't a flight: with terrain heights loaded, an automatic takeoff must within 3 minutes get 25 m above the ground or glide down at a glider's angle (25 m lost, steeper than 1 in 12: top-to-bottom flights count), or it's discarded. When a landing is detected the app asks **"Has your flight ended?"**: *Yes* saves the flight, *No* carries on recording the same flight. With no answer the flight is saved after 2 minutes. ☰ has *Start flight manually*, *End flight now*, *Download map for this area* and *Turn off GPS and vario*. Closing the app on the ground switches GPS off; while flying, recording continues in the background.

## Testing on the ground

- **Vario sound:** Settings → Vario sound → *Play demo sound* plays a sweep from −4 to +5 m/s. *Vario sound on the ground (test)* makes the live vario audible before takeoff, so you can raise or lower the phone by about a metre to hear it. Switch it off before flying.
- **A short track:** ☰ → *Start flight manually*, walk for at least a minute, then ☰ → *End flight now* and answer *Yes*. Open ☰ → Flights and tap the flight to see the track on the map, coloured by climb (red = lift, blue = sink), with takeoff (green) and landing (red) points.

## Altitude ceiling

Settings → Altitude ceiling: enter the ceiling (in your altitude unit) and how early to warn. An orange banner shows "CEILING in 85 m" with one beep as you get close; above it a red "ABOVE CEILING by 40 m" banner and an alarm every 5 s.

## Build

1. Install the latest **Android Studio** and open this folder.
2. Let it sync. If Android Studio suggests upgrading the Android Gradle plugin or other libraries, accept.
3. Plug in your phone (with USB debugging on) → **Run**.
4. Smaller release APK: **Build → Generate Signed App Bundle / APK**.

Core logic tests (vario, IGC format, wind, thermal core, takeoff/landing, a full simulated
flight) run without a phone: `./gradlew :shared:jvmTest`.

## iPhone

The flight logic lives in `shared/`, a Kotlin Multiplatform module that both the Android app (`app/`) and the
iPhone app (`ios/`) use. To build the iPhone app on a Mac, see **ios/README.md**.

## First test flight checklist

- In **Settings**, set your pilot name and glider. They go into every IGC header.
- On launch, press **Fly**. Wait for a green GPS chip and for "Baro (cal…)" to change to "Baro". For the best altitude, enter the launch elevation in Settings.
- Download the map for your site at home over Wi-Fi.
- Android battery savers can kill apps that record in the background. On Xiaomi, Oppo, Vivo, Samsung and OnePlus, set SkyNav's battery mode to **Unrestricted**.
- After landing, check the flight in **Flights** and compare the IGC with your current app on a site like igc-viewer before you rely on it.

## Code layout

```
shared/    The flight logic ("core"), Kotlin Multiplatform: used by Android and iOS (package com.skynav.core)
  Portable.kt          JVM-free replacements (formatting, dates, random, MD5…) + expect/actual platform parts
  KalmanVario.kt       vario filter + rolling averages
  Barometer.kt         pressure→altitude, auto-QNH calibration
  IgcWriter.kt         IGC file format
  FlightDetector.kt    takeoff/landing
  WindEstimator (Wind.kt), ThermalAssistant.kt
  FlightComputer.kt    combines everything into FlightData
sensors/   GPS from Android's LocationManager, barometer at 50 Hz
audio/     VarioAudio: real-time tone generation
service/   FlightService (foreground recording) + FlightRepository (live state for the UI)
data/      SQLite flight log + settings
ui/        Compose screens: fly (map + instruments), flights, settings
```

## Known limitations

- **XContest upload:** XContest has no public upload API for other apps. For now the button saves the IGC to Downloads and opens xcontest.org, where you log in and add the flight. Email XContest to ask for API access, then replace `uploadToXContest()` in `FlightsScreen.kt` with a direct upload.
- **IGC signature:** files have no G-record signature. Servers accept them but mark them as unsigned.
- **Map style:** `MAP_STYLE_URL` in `FlightMap.kt` points to OpenFreeMap (free, OSM data, no API key). Keep the attribution visible.
- **Offline terrain:** the download button saves the street map only. Hillshade and Topo tiles are cached as you view them, but not downloaded in bulk yet (Phase 2).
- **OpenTopoMap** is run on donations. It's fine for testing, but before publishing to many users, ask them first or host your own tiles.
- The Android-side code was written against the MapLibre 11.11 and AndroidX APIs but has not been compiled on a real SDK yet. Expect a few small fixes on the first Android Studio build.

## Roadmap

## Phase 3: map, sunlight and Bluetooth

| Feature | Details |
|---|---|
| **SkyNav flying map** (default) | Own style built for flying: ground coloured by height, soft relief shading, rivers and lakes, only the main roads, towns, named peaks with heights, runways and cable cars. With a MapTiler key it adds contour lines (index line and label every 100 m). |
| **Offline** | The download button now saves the SkyNav map **including relief** (zoom 6–14, relief to zoom 12) plus the terrain used for AGL. Progress is shown for both, and errors are explained ("No internet – …"). Contours stay online-only. |
| **Sunlight mode** | ☀ button on the flying screen (or Settings → Display): white panels, black extra-bold numbers and darker signal colours, for direct sun through sunglasses. |
| **Bluetooth varios** | ☰ → Bluetooth vario. BLE varios appear in the scan; classic ones (BlueFly, SkyDrop) after pairing in Android settings. Reads LK8EX1, BlueFly PRS, OpenVario POV, LXWP0, PTAS1 and XCTracer XCTRC. If the vario sends pressure, SkyNav uses it instead of the phone barometer. The device is remembered and reconnects when you press Fly; a status chip shows connection and battery. |

## SeeYou-style flying screen

| Feature | Details |
|---|---|
| **Instrument tiles** | Free-floating tiles over the map in a condensed font (Barlow Semi Condensed, OFL) with outlined text: white with a black edge, or black with a white edge in sunlight mode. Units are stacked (km over h) and the label sits underneath. Use ◀ ▶ to change pages. **Long-press a tile** (or ☰ → Edit instrument layout) to drag it (it snaps to neighbouring tiles and screen edges), resize it by dragging near its right or bottom edge, change or delete it, add or delete tiles and pages (a page with no tiles deletes itself), and set the background opacity per tile or for all. |
| **Compass ring** | A rose around the glider with a red N, black E/S/W, ticks every 30° and a heading line. It rotates with the map. |
| **North-up / heading-up** | Tap the red/white compass needle under the layers button. The choice is remembered. |
| **Map layers panel** | The layers button opens a bottom panel with the base maps (SkyNav, Satellite – MapTiler Satellite Hybrid, needs the key –, OpenTopoMap, Streets) and switches for Airspace, Waypoints, Task, Track and Compass. |
| **Thermal assistant** | Settings → Thermal assistant: *Disabled*, *Zoom only* (the map zooms in while you circle) or *Bubbles* (zoom plus lift bubbles drifting downwind, bigger and redder for stronger lift). Optional action sound: a short ding when the lift becomes clearly stronger than the thermal average, the moment to adjust your turn. |
| **FAI triangle assistant** | Once you're 2 km from takeoff, the map shows the FAI areas (orange): where your third turnpoint must be so that every leg is at least 28 % of the triangle, using takeoff and your farthest point so far. Tiles: FAI TRIANGLE (size if you turn back now, green when valid), FAI CLOSING (distance back to takeoff) and TO FAI AREA. There is a layer switch for FAI area and a 4th default page. |
| **Best-triangle FAI** | The whole track is searched (every 10 s) for the largest FAI triangle, starting anywhere, not only at takeoff. On the map: the best closed triangle (solid orange), the triangle if you turn back now (dashed, ending at you) and the orange closing point. Tiles: FAI BEST, FAI TRIANGLE, FAI CLOSING (✓ once you're within 20 % of the triangle size from the start), TO FAI AREA. |
| **Track colours** | Red for the strongest lift, then orange, yellow, green and light blue, down to blue for the strongest sink. |
| **Task style** | Waypoints are blue dots with a white ring and bold labels, cylinders are black circles, and the optimised task line is blue. The leg from you to the next cylinder, and that cylinder, are purple. |

**Next**
- FLARM traffic (PFLAA/PFLAU) from FLARM-capable Bluetooth devices
- Live tracking

**Phase 3: social and data**
- Thermal heatmap layer (needs the data owner's permission, or your own data from users' tracks)
- Live tracking, direct upload to XContest / WeGlide / Leonardo
- Flight replay with 3D, statistics
- Bluetooth varios and FLARM over BLE (XCTracer, SkyDrop, FlyBeeper), sending LK8EX1 and similar NMEA sentences

- **Thermal hotspots & skyways** (Layers panel → *Thermals* / *Skyways*): from [thermal.kk7.ch](https://thermal.kk7.ch)
  by Michael von Känel, used with his permission. Every tile request carries `?src=skynav` as he asked. Season and
  time of day are picked automatically (today's season, hours since sunrise) or chosen by hand. Needs internet;
  tiles you've viewed stay in the map cache.


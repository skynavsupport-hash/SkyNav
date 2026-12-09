# SkyNav – Getting started

## What you need

SkyNav is a free paragliding flight computer for Android: vario, moving map, competition tasks, thermal assistant, thermal hotspots, live tracking and flight logging. Setup takes about 10 minutes, best done at home on Wi-Fi.

- An Android phone with Android 8 or newer and GPS.
- About 200 MB to 1.5 GB free space for offline maps of your area.
- Optional: a Bluetooth vario (for example an Ultrabip) for an instant vario if your phone has no barometer.
- Optional: a SkyLines account if you want to appear on FlyXC.app.

<a href="/iphone" style="display:flex;align-items:center;gap:14px;margin:18px 0 8px;padding:14px 18px;border-radius:14px;text-decoration:none;color:#fff;background:linear-gradient(120deg,#1f4fd1,#3a7bf0);box-shadow:0 4px 14px rgba(31,79,209,.25)"><span style="flex:none;width:44px;height:44px;border-radius:11px;background:rgba(255,255,255,.16);display:flex;align-items:center;justify-content:center" aria-hidden="true"><svg viewBox="0 0 24 24" width="26" height="26"><rect x="6" y="1.5" width="12" height="21" rx="2.6" fill="none" stroke="#fff" stroke-width="1.8"/><rect x="10" y="3.6" width="4" height="1.1" rx=".55" fill="#fff"/><circle cx="12" cy="19.4" r="1" fill="#fff"/></svg></span><span style="flex:1;line-height:1.4"><b style="font-size:17px;display:block">On an iPhone? Install SkyNav for iPhone</b><span style="font-size:14px;opacity:.92">Test version with the same features, installed from a Windows PC or a Mac: steps and download on the iPhone page.</span></span><span style="flex:none;background:#fff;color:#1f4fd1;font-weight:700;font-size:14px;padding:8px 14px;border-radius:9px;white-space:nowrap">iPhone app →</span></a>

## 1. Install

<p style="font-size:1.1em;line-height:1.5;margin:10px 0"><strong>SkyNav is free on Google Play</strong> (Android 8 or newer). It's in open testing for now: anyone can install it, and the newest test versions come with it.</p>
<p><a href="https://play.google.com/store/apps/details?id=com.skynav4all.skynav" style="display:inline-block;background:#01875f;color:#fff;font-weight:700;text-decoration:none;padding:11px 22px;border-radius:10px">▶ Get it on Google Play</a></p>
<p>Join the SkyNav pilots' WhatsApp group for news and help: <a href="https://chat.whatsapp.com/C497Ew0p8Rx8HSlXpDA1zn" style="display:inline-block;background:#25d366;color:#fff;font-weight:700;text-decoration:none;padding:6px 14px;border-radius:9px;margin-left:4px">Join on WhatsApp</a></p>
<p><strong>Updates</strong> come through the Play Store, usually overnight and without a notification. To update at once: Play Store → profile picture → <strong>Manage apps &amp; device → Updates available</strong>. Your settings, flights and maps are kept.</p>

**Permissions to allow on first start**

| Permission | Choose | Why |
| --- | --- | --- |
| Location | **While using the app**, Precise on | GPS for the map, vario, task and flight log. Without **Precise** SkyNav has no GPS and can't keep running in the background: it shows a message with an **Allow** button |
| Microphone | Allow (asked once, at the first start) | Voice commands, only after you tap the mic |
| Notifications | Allow | Shows that a flight is being recorded |
| Nearby devices | Allow (only if you use a Bluetooth vario) | Connect to the vario |

Also set **Battery** for SkyNav to **Unrestricted** (Android Settings → Apps → SkyNav → Battery). Otherwise some phones stop recording when the screen is off.

## 2. First-time setup

The **☰ menu** (top left) has: Select task to fly · Go to waypoint · Start flight manually (End flight now in the air) · Share live tracking link · Send my location · View tracklogs · Settings · Help · Exit SkyNav (switches GPS, vario and live tracking off and closes the app; it stays off until you open it again). Minimising SkyNav, the back button or swiping it away from recent apps does **not** switch it off: it keeps running in the background, and its notification has an **Exit SkyNav** button too. If your phone still closes it when minimised (some Motorola, Xiaomi, Samsung and OnePlus phones do), open **Settings → Battery & background** and set its battery use to **Unrestricted**.

Open **☰ → Settings** once. At the top is what you set up first, in this order: **Pilot & wing**, **Bluetooth vario**, **Task, waypoints & airspace** and **Offline maps & region packs**. Under **All settings A–Z** every other section follows in alphabetical order, and inside each section its items are A–Z too (an item's own options sit right under it). Sections are folded: tap one to open it; the line under each name shows its current values. The **search box** at the top of Settings finds a setting by name or word ("ceiling", "satellite", "calls") and opens its section; Help has one too. **☰ → Help**, or the **?** at the top of Settings, explains every option. **SkyNav Buddies** is in **Pilots nearby & live tracking**, the **RealTime Flight Simulator** in **Simulator**, and **Calibrate altitude** and **Turn off GPS & vario** in **GPS & altitude** (they were in the ☰ menu before).

**Setup**

1. **Pilot & wing**: your glider and name; they go into every IGC file. **Wing model** sets the glide figures (below). **Your code on live maps** (up to 3 letters, e.g. ALT; empty = the first 3 letters of your name): what other pilots and the live map show next to your glider.
2. **Bluetooth vario**: connect an external vario or GPS: **Scan** and pick it. **About** at the bottom of Settings shows whether your phone has a barometer; without one, a Bluetooth vario is strongly advised.

   **Varios with air sensors (Vector Vario and others with the standard Bluetooth environmental service).** SkyNav finds out what the vario sends when it connects; the Bluetooth vario page shows it (for example *Sends: Pressure · Wind · Temperature · Humidity · Airspeed*). Wind measured by the vario replaces the wind from your circles while it keeps coming; the WIND tiles then show **VV**. Its readings are averaged over 10 s (a steady arrow); if they stop for a minute, SkyNav goes back to its own measured wind, then the forecast. New tiles under **Air sensors**: air temperature, temperature trend (°C per minute), humidity and airspeed, and **Cloudbase measured** and **To base**: where cumulus form, worked out in each climb from the vario's temperature and humidity (rising air cools about 1 °C per 100 m and its dew point about 0.2 °C, so cloud forms about 125 m higher for each °C between them; the median over the upper half of the climb). On Vector Vario flights at Kamshet it matched the base pilots saw. A sensor warmed by the sun or your body reads it a little high; dim once it's an hour old. With a **Vector Vario** there's also a **Vector Vario** tile group: **Netto** (how fast the air itself rises or sinks: your climb with the wing's own sink taken out; useful on glide), **IAS** (indicated airspeed: the speed the wing feels, so trim and bar speeds stay the same at any height), **L/D VV** (the vario's compensated glide ratio, averaged over the same time as L/D), **Heading** (where the wing points, from the vario's compass) and **G** (load factor: 1.0 straight, more in turns and spirals). Its GPS and battery level are used too. **Netto with any vario (estimated):** the **NETTO EST** tile (under Climb) estimates netto without an airspeed sensor: airspeed from your speed over the ground minus the wind found in your circles, and your wing's sink at that speed (more when turning). Set your wing in **Settings → Pilot & wing → Wing model**: tap it and pick your wing by name from the wings most flown at Kamshet and Panchgani, or choose **Other wing** and its class (EN-A, EN-B, EN-B+ for high-B XC wings, EN-C, EN-C 2-liner, EN-D, CCC). The four boxes below then show the figures SkyNav uses: **trim speed and sink, full-bar speed and sink**. Most makers don't publish them, so most wings use the typical figures of their class (Flybubble's class table). Where the maker publishes trim and top speed (BGD), those speeds are used, with the class sinks scaled to keep the class glide. If you know better figures (the manual, a test report, or your own calm-air glides out and back), type them over the boxes; choosing another wing fills them again with that wing's figures. Choosing the wing also sets its class for **XContest claims** (EN-B+ is claimed as B, EN-C 2-liner as C, CCC as open; a tandem choice is kept) and fills in **Glider** if it was empty. It shows once a wind is known (after your first circles). With a Vector Vario connected, SkyNav records its own estimates next to the Vector's measurements in the IGC: netto, airspeed, heading (where the wing points) and wind (SkyNav's from circling vs the Vector's measured). These lines are written every second. **Detailed vario log** (on the Bluetooth vario page, off by default) also writes every value the vario sends, as it arrives, with the time to the millisecond (LSKYVV lines: wind, IAS, TAS, netto, vario, heading, G, glide, temperature, humidity), to see exactly what and how often it sends, and SkyNav's own side at every pressure reading, as fast as the barometer delivers them, up to 100 a second (LSKY10 lines: pressure, height, vario, SkyNav's netto estimate and estimated airspeed); it makes the IGC several times bigger. Open that IGC on the replay page: **Insights** compares them (average difference and typical spread; netto also on glides and circling). A steady netto offset means the wing figures need adjusting; a steady airspeed offset points at the wind.

   **Varios with their own GPS (XC Tracer, Skytraxx, Flytec, BlueFly with GPS …).** When the vario sends positions (standard $GPRMC/$GPGGA, or XC Tracer's $XCTRC), SkyNav uses them instead of the phone's GPS: the Bluetooth vario page shows *📍 Position from the vario's own GPS*. If they stop for 3 s (no fix, out of range), the phone's GPS takes over again by itself. Location permission is still needed: Android requires it for any app that records a track.

   **Takeoff thermal cue:** on launch, a thermal leaving the slope usually arrives as a quick warming of the air. When the temperature rises faster than the set rate (default 0.3 °C/min) a green **Warm air arriving** banner shows, with a soft sound; *wind picking up* is added when the vario's wind gets stronger at the same time. Set the rate or turn it off on the Bluetooth vario page. Sun or shade on the sensor also changes the temperature, so keep the vario out of direct sun if you can.

3. **Task, waypoints & airspace**: load a task (QR code, .xctsk), waypoint files and airspace files.
4. **Offline maps & region packs**: maps, relief and contours that work without signal. Download your region before you fly.

- **Instrument tiles**: to choose the tiles on each page, hold any tile for 1.5 s on the ground. The edit bar can be dragged up or down by its top strip or title row; **▾ Minimise** (top-left corner) folds it to a small pill (**▴ Expand** opens it again), and it turns see-through while you drag a tile under it. With **Screen rotation: Automatic**, landscape uses the same tiles at the same size on the screen, on the same side (a row along the bottom stays at the bottom, centred). Arrange them in landscape and landscape keeps its own layout; if you never arranged portrait yourself, portrait follows landscape the same way. **Reset** in landscape goes back to following portrait.

**All settings A–Z**

- **About**: version, your phone, and whether it has a barometer and motion sensors (without a barometer a Bluetooth vario is strongly advised); Help and the privacy policy.
- **Air traffic** (see Air traffic below):
    - **Flight alert** (on) and its **Flight Alert Radius**: 5 (default), 10, 20, 30 or 50 km over the ground, at any height.
    - **Red alert** (on) and its **Pilot Red Zone**: 500 m (default) or 200 m, the sphere around you an aircraft's path must enter.
    - **Amber alert** (on) and its **Pilot Amber Zone**: 1 km (default) or 500 m.
- **Airspace warnings**: one toggle for the warnings (banner and sound; they also stay off while Layers → Airspace is off), the classes to warn of, and how far sideways and vertically.
- **Battery & background**: set battery use to Unrestricted, so the phone doesn't close SkyNav when minimised.
- **Calls & notifications**: **Quiet in flight**: no calls or notifications while flying (see below).
- **Competition**: **Altitude ceiling** (and how far before it to warn: a large, half see-through banner, orange as you get close, red above it), **Comp code** from the organiser (and sending your track after landing), **Start countdown** and **Voice** announcements.
- **Display & units**: **Keep screen on**, **Full screen while flying** (off by default: no status or navigation bar, and the map and tiles to the very edges of the screen), **Landscape split screen** (off by default; for tablets and phones on a landscape mount, with Screen rotation: Automatic): in landscape the left half is the map with all its controls (🔊 moves up into the top row; the page arrows, which also skip turnpoints, are on the map's edges; the aircraft **flight alert** at the bottom of the map) and the right half has your **tiles**, as cards with an edge, with the **side view** below them; it has its own tile pages (hold a tile to arrange them there), **Reset** of the instrument pages, **Screen rotation**: Portrait (default, so the screen doesn't flip when you tilt the phone) or Automatic, **Text size** (Small, Medium, Large, Extra large) for the tile names and map labels such as the distance rings, **Banners**: every banner and alert on the flight screen (aircraft warnings, airspace, ceiling, task, Go to) can be moved: **hold it about ½ s and drag** it to where it hides the least, e.g. off an aircraft on the map; they move together and stay there (one place for portrait, one for landscape), always whole on the screen; **Put banners and side view back** returns them, **Averaging of the numbers**: **Vario number smoothed over** (½, 1 (default), 2, 3 or 5 s; the vario sound always follows the climb at once), **Netto averaged over** (1, 2, 3, 5 (default) or 10 s; the Vector Vario's netto and SkyNav's estimate alike; the netto tiles' names show it, e.g. **Netto 5s**) and **Average vario and Average netto over** (10, 20, 30 (default) or 60 s: the **Avg vario**, **Avg netto** (Vector Vario) and **Avg netto est** tiles; Best climb stays the best 30 s), and the **Units**: altitude (metres or feet), distance, speed (km/h…) and vario (m/s…).
- **Flight archive** (see My flights and Air buddies in section 5), from top to bottom:
    - **Keep my flights**: **Public** (in My flights, in the Air buddies list of pilots who took off within 1 km that day, among the Latest flights on the home page and in All flights), **Only me** (only in your My flights) or **Off** (the default: nothing is kept).
    - **Upload my tracklogs to server**: sends the flights in your Tracklogs from the last 2 years that aren't there yet (each new flight goes by itself after landing); it then says how many flights the server has.
    - **Delete all my flights from the server**: everything the server kept for you, after asking; all computers are signed out; the IGC files on the phone stay.
    - **Sign in on the computer**: on the computer open **skynav.co.in/flights**; it shows a QR code. Tap **Scan QR code** and point the phone at it, or type its **6 digits**. That browser is signed in to My flights for 180 days, with no password.
    - **Sign out all linked devices** (shown when a computer is signed in): signs out every browser signed in with this phone.
- **Glide & landing**, every glide ratio in one place: **Glide ratio averaged over** (the L/D tile and the touchdown dot), **Glide ratio for arrival** (default 7, a bit below your glider's book value: the line to takeoff, arrival at goal, the side view), the **Landing zone** (shown below **100 m** above the ground, with your wing's glide, **7** by default, and **Satellite map when low**: the map turns to satellite there, needs your MapTiler key) and the **Side view** (only near hills, by default).
- **GPS & altitude**:
    - **Calibrate altitude** (optional): on launch, type the known elevation and tap **Set**; otherwise the altitude is set from GPS.
    - **Turn off GPS & vario**: saves battery when you're not flying (only on the ground, with the simulator off); opening the app starts them again.
- **Map**: **Auto zoom by height** (on), **Convergence calm shading** (relative to the wind around, by default, or every light wind, as Windy), **Height colours** of the SkyNav map (Fixed by default, or relative to the area on screen), **Lee side: wind at** (**Auto** by default), the **MapTiler key** (a free key for the satellite map: sign up at maptiler.com and paste your API key), the **Wind arrow** around the compass ring (default) or as a fixed badge you can drag, and **Layer opacity**, all on the same 10–100% scale: Convergence 75%, kk7 hotspots 40%, Landing zone 75%, Lee side 40%, Thermal triggers 75%.
- **Pilots nearby & live tracking**: **SkyNav Buddies** at the top lists the SkyNav pilots around you and which of them show on your map (see SkyNav Buddies below). Turn on **Share my position while flying** if you want clubmates to see you on their map, and to share a live link with your retrieve. **Show nearby SkyNav pilots** is on by default. **Show me on the Public SkyNav live tracking** is off: turn it on only if anyone should be able to follow you on the [live tracking](/map).
    - **LiveTrack24 (optional)**: turn on **LiveTrack24: also send my track there**, sign in with your own livetrack24.com account (the password stays on the phone: only a one-time token is sent) and choose **Who sees my LiveTrack24 track**: Everyone, Friends only or Only me (the default). Positions go every 10 s while flying.
    - **SkyLines → FlyXC (optional)**: register at skylines.aero, open its Settings → Tracking and copy your **tracking key**. In SkyNav turn on **SkyLines: send my position** and paste the key. Then on flyxc.app → Settings, add your SkyLines pilot id. FlyXC shows you about 1–2 minutes behind real time.
- **Simulator**: **RealTime Flight Simulator** starts a simulated flight (see below); while it runs the same button says **Stop the flight simulator**. **Hide the simulator buttons (for screenshots)**: the ■ stop dot, ⏩ and ✈ test are hidden, so the screen looks just like a real flight; stop the simulator from **☰ → Stop the flight simulator** or here. **Other pilots in the simulator**: 0, 5 or 10 SkyNav pilots flying around you.
- **Sound & voice**:
    - **Spoken readout (🔊)**: choose, from the same list as the tiles, the values the **🔊 button** (top right of the map, above the compass needle) reads aloud, in the order you pick them (nothing is chosen at first: you pick what you want to hear; **Choose what to hear…** opens the same list as Add tiles: tick what you want, in the order to hear it; in flight **hold 🔊** to change it, and a tap with nothing chosen opens the list too), for example: "Altitude 1450 metres. Above ground 620 metres. Average climb up 1.2. Wind 15 kilometres per hour. From north-west." Values not available yet are skipped. **Also read out in flight every** 1, 2, 5 or 10 minutes (off by default).
    - **Vario sound**: **Audio vario** on/off, **Climb beep** from, **Play test sound** (a sweep from sink to climb with your settings), **Response** (Normal, the default, suits most pilots; Fast reacts to every bump, Smooth filters turbulence more; the number on screen is averaged over about 1 s so it stays readable, the beeps always react instantly), **Sink tone** below, and **Volume**.
    - **Voice commands**: the **Bluetooth button**, **Headphone buttons as remote** (Shokz OpenRun and the like), **Hold the mic to talk on Zello**, the **Microphone** permission, **Offline speech** (the English pack) and the phone's voice input settings.
- **Thermalling**: **Assistant** (**Bubbles** by default), **Assistant zoom** (2× by default; compare sizes in the RealTime Flight Simulator) and the **Thermal ding** when it's time to adjust your turn.

**RealTime Flight Simulator**

To try everything on the ground, use **Settings → Simulator → RealTime Flight Simulator**: it simulates a flight with thermals in real time, so you can see the thermal screen, wind arrow and sounds. Nothing is recorded. While it runs an **orange ■ dot** (top left) stops it (so do **☰ → Stop the flight simulator** and the button in Settings → Simulator), and **⏩** fast-forwards (tap: 4×, 16×, back to 1×) to get to the part you want to check. Thermals always run in real time, so the thermal assistant looks as in flight; only the parts between them go fast. For screenshots, **Settings → Simulator → Hide the simulator buttons** hides the dot, ⏩ and ✈ test (stop it then with ☰ → Stop the flight simulator).

- **No task selected:** a small **FAI triangle** (2.5 km a side) from where you are, 3–5 turns in each thermal, so the **FAI areas** appear and the triangle closes; then it spirals down and lands, showing the **landing zone** for the last 100 m. About 20–25 minutes.
- **A task selected:** it **flies the task** from its takeoff: the start (with a start gate, the simulator clock begins 30 s before it: the countdown, then the start cylinder turning green with OPEN), each turnpoint, ESS and goal, with climbs, turnpoints and the landing in real time and the long glides 4× faster (a 20 km task takes about 25 minutes; stop it whenever you like), then lands the same way.
- The simulator shows the map layers just as a real flight does: the FAI areas, landing zone and side view only when they are on in **Layers** (turn them on to try them). After touchdown it stays on the ground until you stop it. When you stop it, the map comes straight back to where you really are, with nothing from the simulation left over (its wind included).
- **✈ test** (next to ⏩) puts a **test aircraft** in the sky to try the air traffic warning (Layers → Air traffic on): each tap the next case, **1** head-on at your height 4 km ahead (red, TURN RIGHT), **2** passing 800 m to your right (amber), **3** from your left, 600 m above and coming down to cross your path (red). It's gone after 4 minutes (simulator time) or when the simulator stops; only you see it.

**Other pilots in the simulator** (0, 5 or 10; 5 by default) adds simulated pilots flying around you: they show as flying buddies with their codes, each in its own colour, and the thermals they climb in appear as golden **T** circles after 45 s, so you can see how the screen looks with a group in the air.

## 3. Before you fly (at home, on Wi-Fi)

Download your area's map and load the turnpoints the evening before; then nothing depends on mobile signal on launch.

1. **Offline map**: **Settings → Offline maps & region packs → Region packs**. Download your flying area (for example *Maharashtra West* or *Himachal*) or your whole state. It takes seconds to a few minutes on Wi-Fi and includes the map, relief, contour lines and terrain height for AGL. The card at the top shows **✓ Your current position is covered offline**. **Satellite map offline** (with your free MapTiler key): in the same screen, **Download → Around me** (5, 10, 25, 50 or 100 km all round you; 5 or 10 km saves a site's satellite map in moments) **/ Active task / Area shown on the map**, tick **Satellite map too**. It saves the satellite photos with place names for that area (zoom to about 5 m a pixel; closer in they're enlarged), about 30 MB for 50 × 50 km. Its tiles come from your own MapTiler key (free: 100,000 a month; a 50 km area uses about 1,200). An area saved before can get it with **＋ Satellite**; **Update** and **Delete** include it. A **region pack** on your phone can get it too: its card says whether its satellite map is saved (🛰), and **＋ Satellite** saves it for the pack's area (a big pack, a whole state, is many tiles: for a state, save an area around your site instead); deleting the pack deletes it. Without a MapTiler key the cards say so, and the satellite map can't be saved or shown. When MapTiler gets too many requests at once it briefly refuses ("429"); SkyNav then pauses its satellite requests for a few seconds and carries on by itself, asking for at most 6 images at a time, and only says something if MapTiler keeps refusing for minutes (busy, or the key's free monthly allowance used up: see maptiler.com → Analytics). Then choose **Satellite** in Layers as usual: it works without signal inside that area.
2. **Turnpoints**: **Settings → Task, waypoints & airspace → Import turnpoints file**. SeeYou `.cup`, `.wpt` (CompeGPS, OziExplorer, GpsDump GEO or UTM) and `.gpx` all work. You can also open the file from WhatsApp and choose SkyNav.
3. **Task** (competitions), in the same screen, one of:
    - **Scan QR** of the organiser's task (organisers make it on the map with the [Task Builder](/task)), or type the **XContest task code**;
    - **Import** the `.xctsk` file;
    - build it yourself from your turnpoints (each turnpoint a cylinder or 90° sector, goal a cylinder or line): mark the start as **SSS**, set **Exit/Enter**, the **start gate** time and the **deadline**.
4. **Select task to fly**: **☰ → Select task to fly** if you have several saved. At the briefing, **☰ → Select task to fly → Scan task QR code** loads the organiser's task and selects it in one step. Got the QR as a picture (a WhatsApp screenshot, a photo of the briefing board)? **Upload QR image** just below does the same from the picture. In **Settings → Task, waypoints & airspace**, the QR button offers both: **Scan QR code** and **Upload QR image**.
5. **Airspace (optional)**: import an OpenAIR file in the same screen; SkyNav warns you before you get close.


## 4. In flight

Just open SkyNav before launch: recording starts by itself after about 10 s of real flying (GPS jumps on the ground don't count) and stops after landing, once you confirm. Driving or walking with the app open isn't saved as a flight: if the height never changes, or you stay at road level, the recording is dropped (within 3 minutes, or as soon as you stop). Recordings that never got more than 100 m from where they started (under 10 minutes) are dropped too.

**Top line**: time, **GPS** dot, **BT/Baro** dot and flight time. Green GPS dot = good fix; wait for it before launch. With a Bluetooth vario, **BT 90%** shows its battery.

### What's on the map: lines, colours and symbols

Everything SkyNav draws, by what it's for. **Dashed** lines are guides (where to go, what you could reach); **solid** lines are things that are there (your track, a cylinder, an airspace edge). Where a colour changes, the table says when. Most of these can be switched on and off in **Layers** (top right).

**You and your flight**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:you]] | You, pointing where you're flying | – |
| [[sym:track]] | Where you've flown, coloured by your climb at each point | dark blue (sinking 3 m/s or more) → light blue → green (level) → yellow (+1 m/s) → orange (+2) → red (+3.5 m/s or more) |
| [[sym:ring]] | The compass ring; the thin dark line through you points where you're heading | – |
| [[sym:wind]] | The wind: where it blows to, and its speed | **bright blue** = measured from your circles, or from the turns of your landing pattern (see below); **dark navy, "fcst"** = the forecast (before you circle, or when the measurement is old or from another height) |
| [[sym:rings]] | Distance rings (200 m to 100 km, the ones that fit the zoom) | – |
| [[sym:home]] | Back to takeoff (shown in flight once you're 150 m away) | **green** = you'd arrive above takeoff at your arrival glide (Settings → Glide & landing); **red** = you wouldn't |
| [[sym:goto]] | **Go to**: the point you chose | – |

**Thermalling**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:bubbles]] | Thermal bubbles: your climb at each point of the circle (Settings → Thermalling → Assistant: Bubbles) | the same colours as the track; bigger = stronger |
| [[sym:core]] | The estimated thermal core and how far it is | – |

**Task**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:cyl]] | Turnpoint cylinders (or 90° sectors; the goal can be a line) | **thick purple**, lightly filled = the one to fly to now; **thin grey** = skipped by hand |
| [[sym:start]] | The start window, until you've started | **red CLOSED** before the start time and after the deadline; **green OPEN** in between |
| [[sym:leg]] | The leg to fly now: from you to the best point of the next cylinder | – |
| [[sym:route]] | The rest of the task along the shortest route, worked out again from where you are at every fix | – |
| [[sym:wpt]] | Waypoints (Layers → Waypoints) | – |

**XC and FAI triangles**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:fai]] | **FAI areas**: where your third turnpoint must be for an FAI triangle; the thin orange lines inside give the triangle size in km | they move on only when you get 300 m farther from where you started |
| [[sym:tribest]] | Your best closed triangle so far | – |
| [[sym:triclose]] | The triangle if you turn back now, and where you'd close it | – |

**Landing (low down)**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:lz]] | **Landing zone** (below 100 m above the ground): where you can still land in a straight glide; inside the dashed ring (darker) is the safer part | **green** = the half towards the wind (you land into wind or across it); **amber** = downwind of you. **All green** when the wind is under 3 km/h, or when no wind is known |
| [[sym:touch]] | Where you'd touch down if you keep going as you are (only while gliding straight) | **green** = into wind or across it; **amber** = downwind |

**Other pilots and aircraft**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:buddy]] | **SkyNav Buddies**: SkyNav pilots near you, each in their own colour | faded when their position is over a minute old |
| [[sym:ogn]] | **Other pilots (OGN)**: paragliders and hang gliders on other apps and trackers (OGN) | faded when the position is over a minute old |
| [[sym:plane]] | **Air traffic** (ADS-B), drawn where it should be now | label turns **red** when it's within 5 km and 500 m of your height; faded once the position is over 30 s old |
| [[sym:alert]] | **Flight alert**: the nearest aircraft within your alert distance (the line shows the direction) | – |
| [[sym:thermalT]] | **Live thermal** climbed by SkyNav pilots in the last 2 hours; bigger = stronger | fades over the 2 hours |
| [[sym:thermalL]] | **Lift** that isn't a thermal: weak or broken climbs, lift bands | fades over the 2 hours |
| [[sym:trigger]] | **Thermal trigger**: where that thermal probably left the ground | fades with the thermal |
| [[sym:triggerH]] | **Trigger by height**: the same, worked out with the wind at each height | fades with the thermal |

**Weather, terrain and airspace**

| On the map | What it means | Colour changes |
| --- | --- | --- |
| [[sym:lee]] | **Lee side**: slopes facing away from the wind (the lee); the steeper and more downwind, the redder | shown at zoom 10 or closer, with wind of 8 km/h or more |
| [[sym:kk7]] | **kk7 hotspots** and **kk7 skyways**: where thermals are usually found (kk7's own colours) | hidden while the landing zone shows |
| [[sym:conv]] | **Convergence**, forecast wind; a little bigger = stronger | a small purple **ring** instead of an arrow where it's under ~5 km/h |
| [[sym:wash]] | Where the forecast wind is much calmer than around: where convergence is found | darker = calmer |
| [[sym:convline]] | Where neighbouring forecast winds blow towards each other | – |
| [[sym:convmeas]] | Convergence from **measured** winds: where two pilots' winds blow together | thicker = closing faster |
| [[sym:airspace]] | **Airspace** | **red** = restricted, prohibited and danger areas (R, P, Q); **blue** = classes A–D, CTR, TMA; **grey** = TMZ, RMZ; **violet** = the others |
| [[sym:offline]] | An area saved for offline use (Layers → Offline areas) | – |
| [[sym:relief]] | **SkyNav map** height shading | Fixed, or relative to the area on screen (Settings → Map) |

**Side view panel** (floating over the bottom of the screen, half see-through): the terrain ahead seen from the side, with your arrival glide as a **dashed line**. A **green badge** shows by how much you clear the terrain shown; a **red badge and dot** where you'd hit the ground and how far short you are. Airspace on the way shows as a **red band** from its floor to its ceiling.

**Task and thermal alerts**

- **Purple banner, three beeps and a vibration**: a turnpoint is tagged; the banner names the next point and its distance.
- **Task done** tile: the task distance you have flown, counted from the start (until then "--"); for a task without a start (SSS) it counts from takeoff. At goal it shows the whole task distance in green.
- **STARTED, ESS and GOAL banners**: with the voice saying "Task started", "End of speed section" or "Goal. Task completed" (switch in Settings → Competition).
- **While circling in lift** the map zooms in and shows the thermal bubbles and core; for average climb, height gained and time in the thermal, add the **Thermal average**, **Thermal gain** and **Time in thermal** tiles. Circling in sink (losing height, spiralling, the landing pattern) doesn't zoom.

**Useful actions**

- **Layers** (top right): base map (OpenTopo, Satellite, SkyNav, SkyNav Dark, Streets) and the layers in groups, A–Z inside each: **Flight** (Compass ring, Distance rings: 200 m to 100 km, the ones that fit the zoom, My track, Side view), **Navigation** (Airspace, Offline areas, Task, Waypoints), **Pilots & aircraft** (**Air traffic**, **Other pilots (OGN)**, **SkyNav Buddies**), **Thermals** (**kk7 hotspots** and **kk7 skyways** from thermal.kk7.ch, Live thermals, **Thermal triggers**: Simple, By height, or Both to compare), **Weather & terrain** (**Convergence**, **Lee side**) and **XC & landing** (FAI areas, **Landing zone**). What each one looks like: **What's on the map** above. On at first: My track, Compass ring, Distance rings, Lee side, Landing zone and kk7 hotspots; turn on the others (airspace, waypoints, task, SkyNav Buddies, Other pilots, live thermals…) when you need them. The map zooms by itself: close in while thermalling (how close: Settings → Thermalling → Assistant zoom), the next turnpoint kept in view on a task, and by height above ground on XC. After you pinch or drag it, it goes back to following you 10 s later. The map is north-up; tap the compass needle for heading-up. In heading-up, while you stand or walk (under 11 km/h) the map turns with the phone's compass; once you move faster it follows your GPS direction. If the compass is uncalibrated (SkyNav says so; move the phone in a figure 8, away from the vario, harness magnets and metal) or the device has none (many tablets), the map keeps your last GPS direction instead.
- **FAI areas** (Layers → FAI areas): once you're 2 km from where you started, two orange areas show where your third turnpoint must be for an **FAI triangle**, from where you started and the farthest point you've reached (it moves on only when you get 300 m farther out). Thin lines inside give the triangle size (km), as in the Task Builder. Turn back from inside an area and the triangle is FAI; the dashed triangle shows it, with the dot where to close it. The triangles flown so far are drawn only **lightly** (the areas stay clear: they guide you to a bigger triangle); for the numbers add the tiles **Triangle if closed now** (green once it's FAI), **Distance to close**, **To FAI area**, **Best FAI triangle** and **Best flat triangle** (Add tiles → XC and FAI triangle).
- **Go to**: tap a waypoint, long-press any spot on the map, or **☰ → Go to waypoint**. A green banner shows distance and arrival height; tap **Stop** to return to the task.
- **Instrument tiles**: two pages, Task and XC (arrows at the sides); SkyNav opens on Task when a task is selected. Distances under 1 km show in metres. To change a page, hold a tile for 1.5 s on the ground.
- **Live link for your retrieve**: **☰ → Share live tracking link**.
- **Send my location**: **☰ → Send my location** sends a one-off message with your coordinates, height, time and a Google Maps link, by WhatsApp, SMS or any app. It works without live tracking or internet on the server side: handy for a retrieve, or if you land out.

Pilots who switch on the public map can be followed by anyone on the [live tracking](/map), with directions for the retrieve. Both the live link and the live map show each pilot's flight so far as XContest scores it (apps from 0.9.51): the best of **Free** distance (up to 3 turnpoints), **▲ FAI** triangle or **△ flat** triangle (closed within 20 %, perimeter minus the closing gap), the points (free ×1, flat ×1.2, FAI ×1.4) and the flight time, plus the **▲ open** FAI triangle and how far is left to close it if they head back now. For pilots on older apps the server works it out from the live track, shown with **≈** (a little less exact). The live map's overview keeps up to 1,500 points per pilot, so thermals and ridge runs keep their shape; tap a pilot and their track loads in full detail, every point as recorded. In **3D**, clouds as on the replay page: from today's forecast around the pilots, only on a cumulus day (the forecast's thermals reach its cloud base), scattered where the model has them, and one over each thermal pilots climbed in the last 30 minutes, carried downwind to where its column reaches the base; the base is the forecast's, never below the highest pilot. Apart from those over thermals they show the sky's look, not real clouds. A **wind arrow** at the left of the map shows the wind measured by the pilot you tapped (or else the newest one measured by a pilot on the map): it points where the wind blows, turns with the map, and says where it comes from, how strong and how old ("NE · 8 km/h, measured by ROH, 2 min ago"; apps from 0.9.49). The live link shows the pilot's own.

**Skipping a turnpoint (or going back one)**

Missed a turnpoint, or decided to leave one out? Tell SkyNav to aim for the next one. It changes only what SkyNav navigates to: your IGC is scored as you flew it (it gets a note saying what you skipped and when).

| To | Do this |
| --- | --- |
| Skip the turnpoint you're heading to | Hold the **▶** arrow (right edge of the screen) for half a second, or say **"Skip turnpoint"** |
| Skip a particular turnpoint | Say **"Skip TP 2"** (numbered as in "Go to TP 2", takeoff not counted) or **"Skip B02"** (its name or code). Any turnpoints before it are skipped too |
| Go back one turnpoint | Hold the **◀** arrow for half a second, or say **"Previous turnpoint"**. Also fixes a wrong tag (a GPS jump) |
| Undo a skip | Tap **Undo** on the **⏭ name · Undo** bar (shown for 8 s); a skip over several turnpoints comes back in one go |

- A quick **tap** on the arrows still changes the instrument page. A small **dot** under an arrow shows that holding it will skip or go back.
- The phone vibrates, the next turnpoint is highlighted straight away, and skipped cylinders turn **grey** on the map.
- Skipping the **start** counts you as started at that moment, quietly: no start banner, and crossing that cylinder later doesn't restart you (useful when the start was set wrong). **◀** (go back) undoes it. **Goal** can't be skipped.
- It works while a flight is being recorded with a task selected (on the ground: ☰ → Start flight manually, or the RealTime Flight Simulator, to try it).

**Voice commands**

Tap the **microphone** at the top of the flying screen and say one of these. SkyNav answers out loud and on screen:
- **"Find Mangesh"** / **"Where is Mangesh"**: opens that pilot's card (height, climb, distance, Go to). Also finds waypoints.
- **"Go to Mangesh"**: Go to follows that pilot. **"Go to Kamshet"**: a waypoint or turnpoint by name.
- **"Go to TP 1"** (or "turnpoint one"): the task's first turnpoint after takeoff. **"Go to takeoff"**, **"Go to goal"**. **"Skip TP 2"** / **"Skip B02"**: skips that turnpoint (and any before it); **"Skip turnpoint"**, **"Previous turnpoint"**.
- **"Show page 2"**, **"Next page"**, **"Previous page"**: instrument pages.
- **"North up"**, **"Track up"**, and **"Cancel"** / **"Stop go to"**.

When a name fits several (Mangesh D and Mangesh C), a numbered list appears and SkyNav listens again: say **"1"** or **"2"** (or tap). Saying more of the name ("Mangesh D") picks one straight away. SkyNav asks for the microphone when you first open it (Android never grants it at install). In the air there's often no internet: **Settings → Sound & voice → Offline speech (English)** shows whether the offline pack is on the phone and downloads it (about 50 MB, use Wi-Fi; on Android 12 and older it opens the phone's voice settings to do it there). SkyNav listens only after you tap the mic.

**Zello (talk to your group)**

With the free **Zello** app installed, **hold the mic button** on the flying screen to talk on your current Zello channel, like a radio's talk button: after a moment there's a short buzz and the button turns red; speak, then let go to stop. A **quick tap** stays voice commands. You stay on SkyNav's screen and hear the channel through Zello as usual. Set up and join your channel in Zello first (it remembers it). SkyNav only presses Zello's talk button, the way a Bluetooth talk button does, so there's no account, fee or extra battery use from SkyNav. **Settings → Sound & voice → Hold the mic to talk on Zello** turns it off.

**Bluetooth button (hands-free)**

A cheap Bluetooth **camera shutter remote** (the selfie-stick kind, e.g. Amazon Basics Bluetooth Remote, about ₹300–600) on your riser works as the mic button, so you needn't touch the phone in the air. Any Android phone and any such remote will do; each pilot sets it up once on their own phone.

*Setting it up (on the ground, about a minute):*
1. **Pair the remote with your phone**: Android **Settings → Bluetooth → Pair new device**, switch the remote on and pick it (often called *AB Shutter3* or similar). It can stay connected together with a Bluetooth vario and a headset.
2. In SkyNav: **☰ → Settings → Sound & voice → Bluetooth button**.
3. **Press** the remote's button once: SkyNav learns which key it sends (usually *Volume up*).
4. **Hold** the button for about **2 seconds** (not much longer), then let go: SkyNav finds out whether it can be held.
5. Tap **Save**. The screen shows what it learned.

*Using it, with the flying screen open:*

| The remote can be held (most) | It can't be held (it sends quick presses) | Does |
| --- | --- | --- |
| **Tap** | **Tap** | Voice command: SkyNav listens, as when you tap the mic |
| **Double-tap** | **Double-tap** | 🔊 Spoken readout of the values you chose (Settings → Sound & voice → Spoken readout) |
| **Hold**, talk, let go | **Triple-tap**, talk, **tap** to stop | Talk on Zello; the mic button turns red while you talk |

**Headphone buttons (Shokz OpenRun and other Bluetooth headphones)**

The play/pause button of your Bluetooth headphones can be the remote too, with nothing to pair beyond the headphones themselves. Turn on **☰ → Settings → Sound & voice → Headphone buttons as remote**. While the flying screen is open (also with the screen off):

| On the headphones | Does |
| --- | --- |
| **Press** play/pause once | Voice command |
| **Double-press** | Talk on Zello; double-press again to stop |
| **Triple-press** | 🔊 Spoken readout |

Holding the button still calls the phone's assistant, and the volume buttons stay volume. If you start music in another app, that app gets the buttons until you open SkyNav's flying screen again.

A single tap waits about half a second for a second tap before the voice command starts.

With voice commands you can then skip turnpoints, go to a waypoint or a buddy, change pages and more, without touching the phone (see *Voice commands* above).

*Good to know:*
- **Before it's set up**, Android treats the remote as a volume button: holding it raises the volume. Once set, SkyNav takes its presses on every SkyNav screen, so the volume no longer changes. The phone's own volume buttons keep working.
- **SkyNav must be on screen.** With the screen off or another app in front, the remote changes the volume again (Android lets no app catch it then). The flying screen keeps the phone awake while you fly.
- **Don't pair the remote with Zello**: SkyNav tells Zello when to talk; paired with both, both would react.
- **Tap-only mode chosen, but you'd rather hold?** Hold for about 2 s during step 4 (over 4 s counts as *can't be held*): **Remove button**, then learn it again.
- After a few minutes without a press the remote may doze: the first press wakes it, so it can take a second.
- A new phone, or reinstalling SkyNav, means learning it again. **Remove button** on the same screen stops it.
- Most remotes aren't waterproof: tape it to the riser or keep it in a small clear pouch, and carry a spare CR2032 battery.

**SkyNav Buddies**

SkyNav pilots within 60 km who share their position show on your map as a dot in their own colour with their 3-letter code, height and climb. **Settings → Pilots nearby & live tracking → SkyNav Buddies** lists them, nearest first (a pilot's dot on the map → the list opens the same window). Set it up **on the ground, at launch**: in the air the window is only a short list with big **Where?** buttons, so there's nothing to search or tick while flying.
- **Show all** or **Only ticked**: tick the pilots you fly with to keep the map clear. **Find a pilot** searches by name.
- **Height** and/or **Climb**: added after the code, which is always shown, e.g. ROH 1450 +1.2. By default all pilots are shown, with their height.
- **Where?** draws the Go to line to that pilot and keeps following them as they fly (their position updates every few seconds). Close the Go to banner to stop.
- **Tap a pilot's dot** for their full name, glider, height (and how much higher or lower than you), climb, distance and how old the position is, with **Go to** (follows them) and a tick to keep them on your map.
- **Layers → SkyNav Buddies** shows or hides them.

**Other pilots (OGN: other apps and trackers)**

**Layers → Other pilots (OGN)** (off at first) adds paragliders and hang gliders within 60 km who fly with other apps or trackers and are received by the [Open Glider Network](http://wiki.glidernet.org) (OGN): FLARM, FANET and OGN trackers, including varios with FANET. They show as a white dot with a dark grey ring, so you can tell them from SkyNav buddies, labelled **PG** or **HG** with height and climb as you chose for buddies. Like buddies they fade after a minute without a new position and go after 3 minutes. No names are shown, and a tracker set to not be tracked never appears, as OGN asks. **Tap a dot** for paraglider or hang glider, the source, height (and how much higher or lower than you), climb, distance and how old the position is, with **Go to** (follows them while their position keeps coming). OGN positions are usually 10–60 s old, so use them to know who's around, not to avoid collisions. Coverage depends on OGN ground stations near you: where there are none, the layer stays empty. The server fetches them for the area (your phone makes no extra requests and uses no extra battery). Your own position reaches PureTrack (puretrack.io) if you turn on **SkyLines: send my position**; PureTrack picks up SkyLines. XContest Live is planned. **For testing:** Settings → Pilots nearby & live tracking → **Other pilots (OGN): show everywhere** shows every paraglider and hang glider OGN hears worldwide (up to 300, nearest first, refreshed every minute): pan the map to Europe or the Alps on a flying day to see them. Turn it off after testing.

**Quiet in flight (no calls, no pop-ups)**

**Settings → Calls & notifications → No calls or notifications while flying** (off at first). From takeoff to landing, **incoming calls are rejected** (they show as missed calls after landing) and **no notifications pop up** over SkyNav; the vario, SkyNav's voice and Zello still sound. Your own Do Not Disturb setting comes back on landing (also if the app was stopped in the air).

Switching it on asks for these in Android, once: **Do Not Disturb access** for SkyNav (for the notifications), **SkyNav as the call screening app** (for the calls; Android 10 or newer) and the **Contacts** permission. Android only passes calls from numbers *not* in your contacts to a call screening app unless it may see contacts; SkyNav never reads, stores or sends them. Without it, calls from friends and family are only silenced: no ring, but the call stays on until it goes to voicemail. The screen shows ✓ for each once given, or an **Allow** button. Only one app can screen calls: if Truecaller had this role, it stops screening spam while SkyNav has it (switch back in Android Settings → Apps → Default apps → Caller ID & spam app). Quiet stays on until the flight is over (you answer the landing question, or it's saved by itself 2 minutes later). **Let a second call from the same number within 3 minutes through** (on by default): someone who really needs you can call twice.

**Air traffic (airliners, helicopters)**

**Layers → Air traffic** (off at first) shows aircraft with **ADS-B** transponders within **50 km**: airliners into Pune and Mumbai, many helicopters and some light aircraft, from free community ADS-B networks (adsb.lol, airplanes.live) via the SkyNav server. Each is a navy plane or helicopter pointing along its track, drawn where it should be **now** (its last reported position moved on along its track at its speed, every second, so it keeps moving between updates), labelled with its height **relative to you** (+450 m, −1,200 m; ↑ climbing, ↓ descending) and its callsign; red when it's within 5 km and 500 m of your height; faded once its position is over 30 s old. Tap one for type, height, speed and how old the position is.

**Flight alert** (Settings → Air traffic → **Flight alert**, on by default): when any aircraft is within the **Flight Alert Radius** (Settings → Air traffic: 5 km by default, or 10, 20, 30 or 50 km over the ground), whatever its height, a navy **✈** bar at the top shows, in large type, the nearest one (callsign, distance, height relative to you), with a **black dashed line** on the map from you to where it is now: the line shows the direction. With more aircraft within that distance the bar shows **+2** (how many more); **tap** the bar for its details, or with more of them a list of all, nearest first (distance, height relative to you, callsign, type, speed; red ones are within 2 km and 300 m of your height). The red warning bar opens the same list; **✕** closes it (it comes back if that aircraft goes out of range and returns). It closes by itself once the aircraft is farther than that distance.

**Conflict warnings** (Settings → Air traffic → **Red alert** and **Amber alert**, each on by default and switched separately; only while flying with the layer on). Each has its zone: **Pilot Red Zone** 500 m (default) or 200 m, **Pilot Amber Zone** 1 km (default) or 500 m (never smaller than the red one). A smaller zone warns less often but later: 200 m is for busy airspace where 500 m alarms too much. With red off, an aircraft whose path enters your red zone shows as amber (no alarm); with amber off, only red ones show. SkyNav follows every aircraft within **10 km** along its heading, speed and climb or sink, and you along your track, ground speed and climb, for the next **3 minutes**, and checks how close the two paths come, height included:

- **Red**: its path enters the **Pilot Red Zone**, the sphere around you (500 m, or 200 m). A red bar (a little see-through) shows the aircraft symbol, then in large type how far, the height and when it gets there ("✈ 3.2 km · +120 m · in 70 s"); an alarm sounds every 4 s with a buzz; a voice says it ("Aircraft, 2 o'clock, 3.2 kilometres, 120 metres above. Turn right.") at first, when the advice changes and every 20 s.
- **Amber**: it comes within the **Pilot Amber Zone** (1 km, or 500 m) of you. An amber bar, one beep and the voice, once a minute.
- **The way out**: under the numbers, **➜ TURN RIGHT**, **⬅ TURN LEFT** or **⬇ GO DOWN**: whichever keeps it furthest away (a 90° turn, or sinking 3 m/s more with big ears or speed bar). When both turns are about as good, turn right, as the rules of the air say for head-on. No advice when nothing you can do helps clearly.
- **On the map**: your red zone round you (the Pilot Red Zone, 500 m or 200 m), a large red or orange **ring** round the aircraft, the aircraft's path **relative to you** (dashed: how it moves past you, both of you moving), **thick dark red** where it crosses the zone, a **bold line** from you to the aircraft and a **ring** round it; red or amber.
- **The map zooms out** (from the thermal zoom too) just enough to keep the aircraft on screen, and comes back once it's over.
- It's checked at every GPS fix, so it **goes as soon as either of you turns, climbs or sinks** out of it; after a red one the voice says "Clear of traffic".

Paths are predicted in straight lines: an aircraft that is turning (helicopters often are) can come into or out of the warning suddenly.

In the **RealTime Flight Simulator**, with the layer on and internet, the real aircraft around the simulated glider show too (only the position is sent, to look them up; nothing is stored or shared), so you can see the flight alert and warnings when a real aircraft is near.

It's an **awareness aid, not collision avoidance**: many helicopters and light aircraft in India carry no ADS-B and won't show, coverage low down behind the hills depends on volunteer receivers, and positions can be up to a minute old. Keep looking out.

**Live thermals: T for thermals, L for lift**

Not every climb is a thermal, so SkyNav marks two kinds, the same way on your map and the replay:
- **T, a thermal** (golden): 5 or more full turns at an average of +0.6 m/s or better, with a clean core (most turns climbing, a steady centre, weak climbs turning mostly one way). Short but strong climbs count too: 3+ turns at +1.5 m/s, or 150 m+ gained at +0.6 m/s (pilots often leave strong thermals early, at cloudbase or on a glide).
- **L, lift** (golden with an L, a little smaller): circling at +0.25 to +0.6 m/s, or a climb with too few or too messy turns to call a thermal; and **lift bands**: a minute or more holding height or climbing without circling, at least 300 m above the ground (ridge lift is obvious to every pilot, so it isn't marked). Lift can be the difference low down or late in the day, and lift bands often show convergence.
- A climb that starts as L becomes T once it builds; one pilot's T makes it a thermal for everyone. Ground triggers are worked out only for T: lift is too weak or broken to trace back. Reports from older apps (before 0.9.51) are classed from their climb and how long it took.


When a SkyNav pilot who shares their position circles in lift for 45 s at +0.25 m/s or better (as T or L, above), the climb appears (your own thermals show on your map too, even without sharing) as a golden circle with a **T** on the map of every SkyNav pilot within 60 km, and on the [live tracking](/map) if that pilot is on it. Its size shows the climb; there is no text on the map: tap it for the average climb, the top of the climb and how long ago it was. Reports from several pilots in the same thermal (within 300 m) are merged into one symbol ("2 pilots"), showing the latest climb. Symbols fade slowly and disappear 2 hours after the thermal was last climbed. Layers → **Live thermals** switches them off. **Placed for your height:** the reporting pilot's phone sends the **core**: the centre of the turn that climbed best, and its height (apps from 0.9.50; older ones send the middle of the climb). In the app each golden dot is drawn where that core is at your height and moves as you climb or sink. A thermal starts at a trigger on the ground and its column leans with the wind: SkyNav goes back down the column with the wind the reporting pilot measured, then up to your height with the wind now, so the dot stays right when the wind changes (if it has turned right round since, the popup says the thermal may have moved or stopped). **Layers → Thermal triggers** shows where each thermal starts on the ground, as a brown dot joined to its golden dot by a dashed line, to compare with where you'd expect thermals to trigger (thermals reported by SkyNav 0.9.47 or newer). **Layers → Thermal triggers → By height** (teal) works it out in 100 m slices with the forecast wind at each height, nudged towards the wind measured in the climb: it differs from the brown one only where the wind changes with height (where it doesn't, the two dots sit together). **Settings → Map → Layer opacity → Thermal triggers** fades both (10–100%).

- **Tap a dot** for the details and **Go to**. In wind of 8 km/h or more SkyNav also says where the core is at *your* height: a thermal stays over its trigger but leans with the wind, so lower down the core is upwind of the dot and higher up downwind (for example 400 m lower, climbing 2 m/s in 15 km/h wind: about 800 m upwind). Go to aims at that spot.
- Your own thermals are sent only while **Share my position** is on, with no name attached, and nothing extra is sent: they travel with the normal 10-second update.

**Convergence (where winds meet)**

**Layers → Convergence** shows where winds blow together. The air there has to go up: lift lines, sea-breeze fronts, valley winds meeting.

- **Orange lines** come from **measured winds**: yours, those of SkyNav pilots nearby (0.9.50 or newer), and those of thermals reported in the last 20 minutes. When two winds up to 15 km apart, and within 800 m of height, both blow towards each other, they meet in between, nearer the weaker one. The line is drawn across the gap, and a faint dashed line joins the two winds. Thicker means the winds close faster over a shorter distance. If both have the same wind direction, no line is drawn: the winds don't meet there, so there's nothing to place.
- **Purple** comes from the **forecast**: the 10 m wind from ECMWF at 9 km (the model Windy shows), on a grid of 11 × 11 points reaching past the edges of the screen (5 km apart close in, up to 20 km apart zoomed out): around you in flight, and around the middle of the screen on the ground. The purple is carried a few steps past the grid's edge and fades out there, so it fills the screen with no hard square on the map.
  - Each point has an **arrow**, the same size at any zoom; a little bigger means a stronger wind.
  - A **dark purple wash** covers places much calmer than the wind around them (under half the area's typical wind, and under about 8 km/h), darkest where it's still, as on Windy's wind map. The calm strip where two winds meet is where convergence is found.
  - A **purple line** shows where neighbouring forecast winds blow towards each other: one from each side, so it sits where they cancel out, in the middle of that calm strip. Wind that just dies out into a calm area, with nothing blowing back, gets the wash but no line. It's only drawn when it's at least about 10 km long; shorter bits are wiggles in an even wind.
  - In an even light wind or on a calm evening nothing stands out: no wash and no line, only the arrows, and small **rings** at points under about 5 km/h.
  - It shows the **current hour**. For planning ahead, Windy or XCSkies do it better. This part works **on the ground too**: move the map to a site to check it before going. It's downloaded while the layer is on, and again when you or the map have moved 4 km, at most once a minute. The orange lines need pilots in the air. Forecast models are smooth (cells of several km), so this shows broad zones such as a sea-breeze front, not exact lines. It's downloaded while the layer is on, about once an hour.

**Settings → Map → Layer opacity → Convergence** fades all of it (10–100%), so the map underneath stays readable. **Convergence calm shading** chooses between shading only where it's calmer than the wind around (the default) and shading all wind under 8 km/h, like Windy. The winds are measured from circling, so a pilot only counts after a few turns. Treat the lines as hints to check, not certain lift.

**Landing zone (when you're low)**

**Layers → Landing zone** switches it on and off (on by default). Once you're below **100 m above the ground**, two rings around you show where you can still land in a straight glide. **Settings → Glide & landing** sets the height, the glide and the **opacity** (10–100%). The area is in two colours. **Green** is the half towards the wind (into wind or across it): you arrive flying into wind, so it's safe to land. **Amber** is downwind of you: you can reach it, but you'd arrive with the wind behind you. To land into wind there you'd have to turn round first, and the rings don't include the height that costs. Only in near calm (under **3 km/h**) is it all green: above that, even a light tailwind adds to the ground speed you'd have to run out on landing. You can change the height or switch it off in **Settings → Glide & landing**. The **outer, solid ring** is your full glide: in each direction the better of your wing's glide at trim speed (from Settings → Pilot, or a glide ratio you pick) and the glide you're actually getting now, so the touchdown dot is never outside it. The **inner, dashed ring** is a glide 30% worse, to allow for sinking air and the turns of your approach. Green fields inside the inner ring (the darker part) are the safe bets. Between the rings (lighter) you may make it, but don't count on it. Every second, SkyNav works each direction out over the terrain with the measured wind, so the rings are short upwind and towards rising ground, and long downwind and over a valley. They use the wind the wind badge shows: measured from your circles if it's recent, otherwise the forecast. While you glide straight, a **filled dot** with a line from you shows where you'd touch down if you keep going as you are: along your track over the terrain, at the glide you're actually getting over the ground (the glide tile's figure, so wind, sink and speed bar are already in it). It's green if you'd land into wind or across it, amber if downwind, and it disappears while you circle or climb. Terrain differences under 8 m from the ground under you count as flat (the terrain data is only that good in flat country), so over flat ground the area is a clean circle, or an ellipse stretched downwind in wind; real slopes still cut it. They assume straight glides with no lift and no flare margin, so still keep your usual height for the approach. While it shows, the **kk7 thermal and skyway colours are hidden** (they'd cover the fields and the rings); they come back once you're higher again or have landed. While it shows, the map **zooms to fit the rings** (about 2 km across at 100 m, closer as you get lower), instead of keeping the next turnpoint on screen; with the map following you. **Satellite map when low** (Settings → Glide & landing, off by default): once you're below that height the map turns to **satellite**, so you see the real fields, trees, wires and roads and can pick your landing spot and plan the approach in time; it goes back to your map once you're 50 m higher or have landed. It needs your MapTiler key, and signal, or (without signal) an area saved with **Satellite map too** in Offline maps; otherwise the map stays as it is.

**Side view (terrain ahead)**

Layers → **Side view** adds a panel floating over the bottom of the screen, half see-through, so the map and the tiles stay where they are and show through it (**hold it ½ s and drag** it up or down to where it's least in the way; it stays there) (in the landscape split screen it's in the right half, under the tiles): the terrain ahead of you seen from the side, with your glide line. By default it only **appears when it matters**: while you glide (not circling) towards a hill you'd pass less than 200 m above, or couldn't clear at all. It goes away 15 s after the hill is behind you or you start circling, so the rest of the flight the screen is free. Flat ground where you'd simply land at the end of your glide doesn't bring it up. To see it all the time (also on the ground), choose **Settings → Glide & landing → Side view → Always**. In the **RealTime Flight Simulator** it follows the same rule (even with the layer off): it shows only when a hill is in your glide path.

- **Which line:** towards your Go-to point, else the next turnpoint, else straight ahead along your track. The title says which.
- **Glide line:** dashed, at your arrival glide (Settings → Glide & landing, default L/D 7) corrected for the wind along the line, so a headwind makes it steeper. The ratio used is shown as "L/D … over ground".
- **Badge:** green "Clears by 120 m" when the line stays above all the terrain shown; red "Short by 40 m at 3.2 km" when it doesn't, with a red dot where the line meets the ground.
- **Airspace** crossing the line shows as a red band from its floor to its ceiling.
- **Range:** from 2 km low down to 20 km high up, longer when the target is further away. Terrain comes from the same elevation tiles as AGL; parts still loading are left blank for a moment.
- The instrument tiles move up to make room while the panel is on.

**Wind and lee-side shading (red)**

Slopes facing away from the wind turn red on the map: the steeper and more downwind the face, the redder. Windward faces, flat ground and slopes side-on to the wind stay clear. It's a guide to where the lee is, not a turbulence or rotor forecast.

- **When it shows:** Layers → Lee side on, SkyNav map, zoom 10 or closer (full strength from 11), and wind of at least 8 km/h. Zoomed out or in light wind there's no red, on purpose.
- **Which wind:** your measured wind (from your circles in the last 20 min, within 500 m of your height); otherwise the forecast at your altitude. **Measured on the landing pattern too:** downwind, base and final, S-turns or any change of direction that covers at least half a circle within 2 minutes also give the wind (your ground speed changes with direction; each direction counts once, however long you flew it). It's then the newest wind, low down where you land, and replaces the last climb's wind from higher up. It assumes a steady airspeed: braking into wind or speed bar downwind makes it read a little strong. Pan the map to another site and it uses that site's forecast, about 300 m above its ground; Re-center goes back to yours.
- **Wind arrow:** bright blue = measured, dark navy with "fcst" = forecast. The WIND and WIND FROM tiles show the same wind, dimmed when it's the forecast or an old measurement.
- **Settings → Map → Lee side: wind at:** Auto (default), Ground, or a fixed height (1200–3000 m) to check ridge-top or cloudbase wind.
- **Forecast:** Open-Meteo, needs internet once; your own area is saved on the phone and works in the air without signal. Panned-to sites need signal.

**Forecast tiles (Open-Meteo)**

Three tiles in the Forecast group show the day's forecast for where you are, at the current time. They are blended between the forecast hours, and kept on the phone, so they work in the air without signal. SkyNav asks for the forecast at a point on a fixed grid of about 5 km, so phones at the same site show the same numbers, and asks again every hour (the models are re-run during the day) or once you're 5 km from that point. **Tap any forecast tile** to see when and for where the forecast was downloaded, and **Refresh now** to get the latest one.

| Tile | Shows | Possible values |
| --- | --- | --- |
| CLOUDBASE | Forecast cumulus base above sea level: ground + 125 m for every 1 °C between temperature and dew point (e.g. ground 600 m, 30 °C, dew point 14 °C → 2600 m) | A height · BLUE (thermals stop at least 50 m below that base: no cumulus) · -- (no forecast) |
| LIFT TOP | Highest lift you can expect above sea level: the cloudbase on a cumulus day, the thermal top (ground + boundary-layer height) on a blue day | A height · -- |
| TO TOP | LIFT TOP minus your altitude | +800 m (still to climb) · orange under 100 m (near the top) · negative (above the forecast top) · -- |

The spread rule is usually within about ±200–300 m: best on well-mixed thermal afternoons, weaker in the morning or when moist air arrives. Use it for the day's trend, not as an exact number.

**Glide ratio (L/D tile)**

The L/D tile shows your glide ratio over the ground (ground speed ÷ sink), averaged over a time you choose in **Settings → Glide & landing → Glide ratio averaged over**: 5, 10, 20 (default), 30 or 60 s. The tile's name shows it, e.g. **L/D 20s**. Short reacts at once to the speed bar or a change of heading but jumps around; long is steady for judging a glide. No value while you climb, circle or fly slower than about 11 km/h.

**Editing instrument tiles**

- **Open edit mode:** hold a tile for 1.5 s on the ground (the phone vibrates).
- **Grid:** in edit mode a faint grid shows: 12 columns across and 40 rows down (stronger lines every 3 columns and 4 rows). Tiles sit on whole grid cells with an even gap between neighbours, so equal sizes and straight lines come by themselves. The phone ticks at each step. The map doesn't move while you edit.
- **Select first:** tap a tile to select it (blue outline, a ✥ handle top-left and a ⇲ handle bottom-right); only the selected tile moves or resizes, so nothing changes by accident. Tap it again to deselect.
- **Several at once:** tap more tiles to add them to the selection (each gets a blue outline); drag any of them and they all move together, keeping their places relative to each other. **Delete** and the background slider apply to all of them; resizing and Change work on one tile at a time. Tap a selected tile to take it out of the selection.
- **Move:** drag the selected tile starting nearer its top-left corner (the ✥ side); its top-left corner jumps to the nearest grid point.
- **Resize:** drag it starting nearer its bottom-right corner (the ⇲ side): that corner follows your finger in grid steps and the top-left corner stays put. Its size shows in its corner, e.g. **3×4** (columns × rows); other tiles of exactly the same size get a green outline. Smallest size: 2 columns × 2 rows.
- **Match size** (with a tile selected): every tile on the page gets the selected tile's size, each keeping its top-left corner.
- **Move the edit box**: drag the handle bar at its top anywhere up or down, so tiles under it can be reached. It stays where you left it next time.
- **Tap** a selected tile's options to change what it shows, delete it or set its transparency (or all tiles at once). + Tile, + Page, Reset and Done are in the edit bar; Done saves. A page with no tiles removes itself.
- **↶ Undo** steps back through your changes in this edit session (moves, resizes, added or deleted tiles, pages and Reset), up to 50 steps.
- Positions are saved as fractions of the screen, so a layout fits any phone. Tiles can overlap, so line them up with the snapping.

## 5. After landing

After landing SkyNav asks **Has your flight ended?** – tap **Yes, save flight** (it also ends by itself after 2 minutes), **No, still flying**, or **Discard: not a flight** for ground handling or a false start (it asks once more before throwing it away). Stopping the recording while a flight is open (switching GPS off) offers **Stop and save** or **Stop and discard** the same way. SkyNav notices the landing once you've stood still for about 30 s. The flight is saved as an IGC file and its track is cleared from the map.

### Tracklogs (☰ → View tracklogs)

Your logbook: every saved flight, newest first, as a signed IGC file (XContest and comp scorers can check it wasn't edited).

**Each flight's card** shows the date and takeoff time, **Time** (flight duration), **Max alt**, **Dist** (farthest from takeoff) and **Climb** (best), then the **track's shape** (north up, coloured by climb, green dot = takeoff, red = landing; tap it, or the card, to open the replay). Under it, symbols; **hold one** to see its name:

| Symbol | What it does |
|---|---|
| 🏆 Comp | Only with a comp code in **Settings → Competition**: sends (or re-sends) this flight to the scorer; green once sent |
| 👥 Air buddies | Opens this flight's web replay with the pilots who took off within 1 km that day, signed in, in the phone's browser; sends the flight to your archive first if needed (needs **Settings → Flight archive** on Public or Only me) |
| XC | XContest: the first time it asks your XContest login (kept on the phone only, encrypted, sent only to XContest) and whether the flight is public; then **Claim flight** sends it. If XContest asks something (a glider, a takeoff), answer and **Send**. When it's done, **Open flight** shows it on XContest, and the tag turns **green with ✓**. Tapping a claimed flight again: **Open flight**, or **Claim again** if you deleted it on XContest |
| Share | Sends the IGC file to any app: WhatsApp, email, Drive, XCTrack, a browser |
| Download | Saves the IGC file in the phone's **Downloads** folder (Files app) |
| 🗑 Delete | Deletes the flight from the phone after asking; also from My flights on the server, if it was sent there. Can't be undone |

**Forecast check** (top of the list) compares, for each flight, the lift top three forecast models gave with how high you really got (see **Forecast check** below).

**Replay a flight:** tap its card.
1. The map shows the whole track coloured by climb (blue = sink, green = zero, yellow to red = stronger lift), green dot at takeoff, red at landing. The numbers above: time, max height, farthest from takeoff, track length, best climb, and the forecast lift top where you were highest.
2. Press **▶ Play**. The track is drawn as it was flown behind the **wing seen from above**, turned to your heading (the same symbol as the web replay). **10×, 30×, 60×, 120×** set the speed; **⏸** pauses.
3. Under the time: **Height**, **AGL** (height above the ground, once the terrain has loaded), **Vario** (green in lift, blue in strong sink) and **Gnd speed** at that moment.
4. The **height graph** is your height through the flight, coloured by climb, with the **ground below you shaded brown**: you see where you scraped along the slope and where you were high above it. **Tap or drag** anywhere on it to go to that moment, also while it plays (it carries on from there).
5. The **wind arrow** on the map shows the wind at that moment, worked out from your circles and turns as the app does in flight: it points where the wind blows, turns with the map, and says where it comes from and how strong ("E · 12 km/h"). To move it, **tap it first**: an orange outline shows it's selected, then **drag** and **pinch** anywhere on the map to move it and make arrow and text bigger or smaller (the map stays still meanwhile); **tap** the arrow or the map (or leave it 8 s) when done, so panning and zooming the map never moves it by accident. **Double-tap** puts it back; its place and size are remembered. Its background is 60% see-through.
6. Below the graph, **Flight insights** (as on the web replay): time circling and number of thermals, average climb and best core, gliding time, distance and glide ratio, time per circle, turn direction, distance; then **✓ What went well** and **→ What to try next** (centring, slow starts, leaving weak lift, speed in sink, hard glides, circle size). Tap an item with **▶** to jump to that moment on the map and the graph.

- **On a computer:** open [Flight replay](/replay) and drop the IGC file on the page for the same replay on a big screen, with the thermals marked. The file is read in your browser and isn't uploaded.
- **My flights and Air buddies (flight archive):** the server keeps your flights for 2 years. After each landing SkyNav sends the flight's own IGC file. If there's no signal then, it tries again a minute later and next time SkyNav starts. Only flights SkyNav judged real are sent; live tracking is never kept as a flight. Choose under **Settings → Flight archive**:
  - **Public**: in My flights, in the **Air buddies** list of every pilot who took off within 1 km on the same day, among the **Latest flights** on the [home page](/) (name, takeoff and a small map of the track; tap it for the replay) and in [All flights](/all-flights).
  - **Only me**: only in My flights.
  - **Off** (the default): nothing is kept, until you choose one of the two above.
  - **Earlier flights:** **Settings → Flight archive → Upload my tracklogs to server** sends the flights in your Tracklogs from the last 2 years.
  - **Air buddies** on a flight in **☰ → View tracklogs** opens that flight's replay with the pilots who took off from the same place that day, in the phone's browser and already signed in. It sends the flight first if it hasn't gone yet.
  - **Deleting a flight in Tracklogs** also deletes it from My flights.
  - **On a computer**, open [My flights](/flights) (skynav.co.in/flights). It shows a QR code: in the app tap **Settings → Flight archive → Sign in on the computer → Scan QR code**, or type its 6 digits. The browser is then signed in for 180 days, with no password; **Sign out all linked devices** in the same place signs them all out.
  - **My flights** lists your flights with date, takeoff, airtime, XC distance, points, highest point and glider, with totals at the top. Switch a flight between **🌐 Public** and **🔒 Only me**, download its **IGC**, change its details (✎: **takeoff name**, **glider**, **class** EN A–D, CCC, tandem or hang glider; the IGC file itself stays as recorded, signature intact), or delete it (🗑). Takeoff names come from a list of known takeoffs (a flight starting within 1 km of one), else the nearest village or town; a name you give changes only your flight.
  - **▶ Replay** opens the flight with its **Air buddies** (pilots who took off within 1 km that day) above the map, earliest takeoff first; drag the list by its ⠿ to move it. Tick pilots to add their tracks (each in its own colour, on the map, in 3D and on the height graph); untick to take them off. Then Play, and Insights compares you. **Copy link** shares the page with the pilots you ticked.
  - **Signed-in browsers** are listed in the app, each with **Sign out**. **Delete all my flights from the server** removes everything the server kept.

  The IGC file kept is exactly the one on your phone, signature included, so the **IGC** download on My flights still passes XContest's check. Very large files with the detailed vario log are sent without those extra lines (the track stays complete).
- **Heights in 3D:** some loggers (Flyskyhy and others) write the GPS height above sea level instead of the IGC standard (above the ellipsoid, about 66 m lower around Pune) without saying which. When the file doesn't say, the page checks both against the ground at takeoff and landing and uses the one that fits, so the track sits on the hills.
- **On the ground at both ends:** GPS heights are often 20–50 m off and the terrain model is smoothed on ridges, so where a flight is standing on the ground (at launch before takeoff, after landing) the page moves the track to the terrain height there, evenly from the takeoff shift to the landing shift over the flight.
- **Clear** removes all flights from the page, to look at a new one.
- **Compare pilots who flew together:** drop several IGC files at once, or press **+ Add pilot**. Everyone plays on one clock, from the first takeoff to the last landing. Each pilot appears at their own takeoff, in their own colour on the map, in 3D and on the height graph. The list under the controls shows each pilot's height and climb at that moment. Tap a name to make that flight the main one, with lift colours, thermals and stats. Ground time before launch and after landing is cut off.
- **In 3D** the track is a solid tube in the air (coloured by climb) and each pilot is a small paraglider that faces the direction of flight and banks in turns. On the flat map each pilot is a wing icon pointing where they fly.
- **Height, climb and ground speed** of the main pilot show in the panel (on a phone, next to the glider instead); other pilots' labels show their height and ground speed.
- **⚙ Settings:** the button in the panel opens all the display options in one place: **Follow**, **Pilot view**, **Thermals**, **Tail**, **Low triggers**, **High triggers** and **See-through** (how much of the map shows through the panel). Ticking boxes keeps it open; tap the map to close it. The page remembers each setting.
- **Thermals:** untick **Thermals** to hide the average-climb labels of the thermals (e.g. +1.8 m/s) on the map and in pilot view; tick it to show them again. The page remembers it.
- **Tail:** tick **Tail** to draw only the last 90 seconds of track behind each glider, fading out, while the flight replays (as on the live pages). Before you press Play or move the slider, the whole flight still shows. The page remembers it.
- **Low triggers / High triggers:** tick **Low triggers** to see where each thermal you caught low probably left the ground, for studying triggers after the flight. It works for any IGC file, not just SkyNav's. While you circle up, the centre of your circles drifts with the air, so the climb itself shows how the column leaned. Below your lowest circle the column is followed down to the ground two ways: **brown** uses one wind, the drift over the whole climb, all the way down; **teal** works in 100 m slices with the forecast wind for that height and hour (Open-Meteo, also for past days), adjusted towards the drift you measured low in the climb. In 3D both are drawn as lines from the ground up to the thermal's label. Tap a dot for the details: the climb, the ground height, the drift, and how far each trigger is from where you started circling. If they land on a sunny slope, a spur, bare ground or a village, that supports the rule of thumb. The page remembers the setting. Only real thermalling gets a trigger, not exploring circles: at least 5 full turns, 100 m gained and +0.5 m/s on average, a gain in most turns, and circle centres that drift steadily (within about 120 m of a straight line). Weak lift (under +1 m/s) where the turning keeps switching direction counts as searching and is left out. Exploring turns only show where your circles wandered, not the wind. Each thermal is shown as in the app, a **golden circle with a T**, at its **core**: the centre of your strongest full circle, at that circle's height in 3D, with the average climb ("+1.3 m/s") just above it. Each trigger is joined by a line to that label, so you can see which thermal it belongs to. It's worked out from the centre of your first proper circle, the bottom of the spiral; the first and last few seconds of a climb, when you're still flying in or already leaving, are left out. The drift is a best-fit line through all your circle centres, so one big re-centre doesn't skew it. **Low triggers** are for thermals you caught within 500 m of the ground. Thermals you joined higher up are under **High triggers**, drawn lighter: the column is then followed a long way down, so they're rough guesses, to compare with what you know of the area. Tick either box, or both. The result is also less accurate if you re-centred a lot.
- **Pilot view:** tick **Pilot view** to ride along in 3D. It opens in its own small window over the map, so the normal map (2D or 3D) stays usable next to it: **drag the window's title bar** to move it, **its bottom-right corner** to resize it, **×** to close it; the page remembers where you left it. On a phone the main map switches to 2D while the window is open, to save memory. Its map style starts as **Same as map** (it follows the main map, Terrain with hill shading and contour lines included); pick another style from its own list in the title bar to keep it different. The camera sits just behind the main pilot, faces the direction of flight and looks a little down at the ground ahead. It turns with the pilot, going round in thermals, and switches the replay to 3× so the terrain can load; 1× is real time. Press Play, or drag on the height graph to jump.
- **Insights:** press **Insights** for an analysis of the main flight: time circling and gliding, average climb in thermals against the best cores, glide ratio, time per circle, left vs right turns, then **what went well** and up to four things **to try next** (centring, weak lift, leaving thermals too late, speed in sink, hard glides …). Tap a line with ▶ to replay that moment. It's worked out from the GPS track alone, so treat it as hints to look at. With **several pilots** loaded it also compares them side by side (time, height, distance, thermals, average climb, best core, glide, time per circle) and finds the **thermals you shared** (same place, same time): who climbed better there is the fairest comparison, same air at the same moment. Tap a pilot's name under the chart to see their own insights. Insights opens on **half the screen**: on a phone held upright it's on top with the map below it and the play panel at the bottom; sideways and on a computer it's on the left with the map on the right. Drag the **divider** (the grey bar on its edge) to give Insights or the map more room; it snaps back to half and half near the middle, and stays where you leave it. **⧉** in its title turns it into a floating window instead (drag its title to move it, its ⇲ corner to resize it), **◫** brings back the half screen; the browser remembers which you chose.
- **The panel at the bottom:** drag it by **⠿** to move it, by its bottom-right corner to resize it, **⚙ Settings → See-through** makes it see-through, and **▁** minimises it (the height and climb then show next to the glider); both are at the right of the top row. Pick the replay **Speed** (1× to 120×) from its list. On a phone the panel keeps to two lines (height and climb show next to the glider instead). **⤢** under the compass brings back the whole flight, north up, in 2D or 3D. In **Pilot view** (replay and live map), also while it plays: **drag** inside the pilot view (one finger or the mouse) to look around the glider, sideways to circle it and up or down to see it from higher or lower; **pinch**, the mouse wheel or **+ / −** to zoom; **⟲** goes back to the view from behind. This browser remembers how you left it.
- **XContest** claims the flight on XContest straight from the phone. The first time, enter your XContest login (kept on the phone only, encrypted), your glider's EN category (already set from your wing in Settings → Pilot), and whether flights are public. If XContest needs more (a takeoff not in its list, which part of a long track), SkyNav asks. Then the button turns to **XContest ✓** and opens the flight's page. Sign out under **Settings → Pilot & wing**.
- **Share** a flight's IGC file to send it to your club or another site.
- IGC files are **signed** by SkyNav (a G record at the end), so XContest and comp scorers can check that a track wasn't edited after the flight. Editing the file in any way breaks the signature.

**Forecast check (which forecast to trust)**

**Tracklogs → Forecast check** shows, for each flight, the **Lift top** (the boundary layer's top, or the cloudbase if that's lower, as on the Lift top tile) three independent models gave at the place and hour you were highest, next to how high you got: **ECMWF** (Windy's default, and what SkyNav's own forecast uses over India), **GFS** (NOAA, USA) and **ICON** (DWD, Germany; it gives no boundary layer, so its cloudbase). At the top are the averages over your flights of 20 minutes or more. **+** means the forecast was higher than you got. You may not have reached the top (you left early, airspace, a low day), so a small + is normal; what matters is which model is closer, and steadier, over many flights. Old flights count too, because Open-Meteo keeps past forecasts. It needs the internet once per flight, and each flight's page also shows its line.

## 6. Live tracking and tasks on the web

The website [skynav.co.in](/) has a menu at the top of every page (on phones: ☰ at the top right) for these free pages; open them on any phone, tablet or computer, no account needed (My flights signs in with the app, no password). The [home page](/) shows the latest public flights (tap one for its replay) and the main features of the app.

| Page | For | How |
| --- | --- | --- |
| [Task Builder](/task) | Organisers and task setters | Add points three ways: **Load a task** (scan its QR with the camera, a QR picture or screenshot, an .xctsk file, pasted XCTSK text or an XContest task code; its points join your waypoints and you can change anything), **On the map** (with **＋ Add** on the map: tap where each point should be: new points are named TP01, TP02… and get their ground height automatically; or tap a waypoint from your file. With **✥ Move**: drag a task point to a new place, tap one to select it; taps never add points then. A tap within **2 km** of a task point selects that point instead of adding a new one, so a slightly-off tap never adds a stray point; pick a point that close in the Waypoints list) or **By coordinates**. New points get the **Default radius** (400 m to start). **↶ Undo** (or Ctrl+Z) takes back the last change to the task or the waypoints, up to 100 steps. Your turnpoints file goes in **Waypoints** under the map (a task file there only adds its points); its list is folded away there. In that list **✎** renames a waypoint (in the task too) and **✕** deletes it (asked first when the task uses it); a point's name can also be typed over in the turnpoint list. Drag the border between the two sides, or the map's bottom edge, to make either bigger. **FAI areas** on the map: for each corner of a triangle, a green area shows where that corner can go with the other two where they are and the triangle stays FAI, with rings for the total distance. The triangle (light orange dots) is the three task points making the biggest FAI triangle as they stand (or the three closest to one), worked out again on every change, also while you drag, so the corners can switch; the list shows its points and size; drag a corner into its area to make the triangle FAI, or further out along the rings to make it bigger. The list turns them off. Each leg's length along the optimised route shows at its middle on the map, and in the **Leg km** column of the list. Next to the optimised distance it shows the **max triangle** and **max FAI triangle** a pilot would score flying the task's optimised route (XContest rules: closed within 20 % of the perimeter, score = perimeter − closing gap; FAI: every side at least 28 %). Pick **Streets, Terrain, Topo or Satellite** for the map. Then set each point's role, shape (cylinder, 90° sector; goal cylinder or line) and radius, the start gates and deadline. Pilots scan the QR code with **☰ → Select task to fly → Scan task QR code** (XCTrack reads it too), or open a screenshot of it with **Upload QR image**, or you share the saved .xctsk file. |
| [Live tracking](/map) | Retrieve, friends, organisers | **Smooth play-back:** the map shows each pilot in the air a few seconds behind live, gliding along their track points (recorded every second; the app sends them in batches every 10 s, or every 5 s while someone is watching, so the delay is about 6 s then; older app versions record every 2 s), so circles look like circles; the main map, the tail, Follow and pilot view all move together. The pilot list and a pilot's card show height, climb and ground speed as last received. **Track / Tail** (next to **3D**, here and on a pilot's own live link): the whole track of the day, or only the last 90 seconds fading out behind each glider, in 2D, 3D and pilot view; the page remembers it. **Follow** keeps the map on the pilot (on the live map: the pilot you tapped last, in the list or on the map, else everyone in the air); dragging or zooming the map by hand turns it off. In **3D** each flying pilot is a small paraglider facing the way they fly and banking in turns. The pilot list (and the pilot card on a pilot's own live link) can be dragged anywhere by its **⠿**, and **◐** makes it see-through; the page remembers both. Shows every pilot flying with **Share my position** and **Also show me on the public SkyNav live map** on. Pilots show by their full name (the app uses the 2-letter codes on the small screen); a pilot with no signal is faded. Tap a pilot for height, climb and directions. **🎥 Pilot view** (next to each pilot in the list, or in the pilot's popup) rides along with that pilot in 3D, from just behind, facing the way they fly; It opens in its own half of the screen (right half on a computer or a phone held sideways, bottom half on an upright phone), so the normal map stays next to it in 2D or 3D. **Drag the dark divider** to give either side more room (double-click it for half and half; the page remembers your split). The style list at its top left starts as **Same as map**; choose another style to give pilot view its own. Switch pilot from the bar at the bottom of the pilot view, **✕ Close** to go back to the full map. Pilot view plays the pilot's track points at an even pace a few seconds behind live (about 6 s while someone is watching, when the app sends every 5 s; the delay adjusts to how they arrive), so the flight moves smoothly and circles look like circles; the rest of the map stays live. The pilot is drawn as a 3D paraglider at true size, banking in turns, and the track right next to the camera is left out so it doesn't block the view. On a phone the main map switches to 2D while pilot view is open (two 3D maps need more memory than a phone gives a web page); its **3D** button turns it back on. A pilot's own live link has **Pilot view** too, the same way. |
| [Flight replay](/replay) | You, your club, debriefs | Drop any IGC file (SkyNav, XCTrack, Flyskyhy …): replay on the map with a height graph and the thermals marked. Drop several to compare pilots who flew together. In 3D, **Clouds** (Settings: **Forecast**, the default, or **Few**, **Scattered**, **Broken** if you know how cloudy it was, or **Off**) draws clouds. The forecast's low cloud often misses fair-weather cumulus, so when its thermals reach its cloud base (a cumulus day, as the app's forecast says when it isn't "blue") scattered cumulus are drawn anyway. Only on a **cumulus day**: the forecast has one there, or you chose Few, Scattered or Broken; on a blue day (thermals stop below the base) there are none. **Over each thermal you climbed** (T), from 10 min before to 30 min after, a cloud where its column reaches the base: carried downwind from the top of your climb at the climb's rate (the clouds most likely to have been really there). **Elsewhere**, scattered where the forecast had low cloud that hour, more for more cover: the forecast knows how much cloud there was around, not where each cloud was, so those show the sky's look, not real clouds. **The base**: measured in your climbs when the IGC has air temperature and humidity (Vector Vario, or SkyNav with one; shown under the wind arrow, e.g. "☁ Cloudbase 2218 m, measured in the climbs"), otherwise the forecast's (from its temperature and dew point near the ground), never below the highest anyone in the replay climbed that hour. A wind arrow at the map's bottom right shows the wind at each moment: from the file when it has it (SkyNav, Vector Vario), else worked out from the track as the app does it (circles, and turns such as the landing pattern). Drag it anywhere on the map (double-click puts it back); it never covers Insights. The play panel moves by its **⠿**. Files you drop here are read in your browser, not uploaded; flights from [My flights](/flights) open here with their **Air buddies**. |
| [All flights](/all-flights) | Everyone | Every **Public** flight, newest first: date, pilot, takeoff, route (open distance, flat triangle or FAI triangle, as on XContest), airtime, distance of that route, points, glider and class, with totals at the top. **Search** by pilot, takeoff or glider, pick a **season** (1 September – 31 August: season 2027 is Sep 2026 – Aug 2027) or **class**, tap a column to sort. **▶ Replay** opens the flight with its Air buddies; **IGC** downloads it. The home page shows six: the latest day first, and on a day with more, the longest XC flights; each on a small terrain map with its airtime, XC km and XC points (with the route symbol). |
| [My flights](/flights) | You, and the pilots you flew with | Your flights from live tracking, kept for 2 years; replay each one with its **Air buddies**, the pilots who took off from the same place that day. Sign in by scanning the page's QR code with **Settings → Flight archive → Sign in on the computer**. See section 5. |
| [Competition scoring](/comp) | Scorers of small comps, and their pilots | The scorer creates the comp and gets a comp code and an organiser PIN. Pilots put the code in **Settings → Competition**, and SkyNav sends each flight after landing; pilots on other instruments upload their IGC on the comp page. The scorer adds each task and scores it with CIVL GAP 2026 (see below). |
| Your own live link | Your retrieve or family | **☰ → Share live tracking link** while flying: only people you send it to see your full track. |

**Maps and 3D on the web pages**: pick the map from the dropdown (Streets, Light, Terrain with hill shading and contour lines, Topo, Satellite with sharp imagery); **3D** is the button next to it. **3D** tilts the map over the real terrain and draws the flights in the air at their real height; rotate and tilt with right-drag or Ctrl+drag on a computer, two fingers on a phone. The compass button resets north and tilt.

**Start gates** (Task Builder, Race start): the first time opens the start; each later time is another chance to start, and a pilot is timed from the last gate before they crossed. One time is enough for a single start. With Elapsed time, each pilot's clock starts when they cross.

**Goal line**: 2 × radius long, through the goal at right angles to the line from the optimised route's touch point on the last turnpoint before goal (CIVL 2026). When ESS and goal are the same turnpoint, it faces the leg from the turnpoint before them.

**Save** (next to the task name) keeps the task in **My tasks** in this browser, to open again later (saving under the same name updates it). The Task Builder runs in your browser and keeps the task there: several organisers can use it at the same time without affecting each other. To hand a task over, share its QR code or .xctsk file.

### Competition scoring

For a club or open comp with SkyNav as the scorer. Everything is on [/comp](/comp); the scoring follows the FAI Sporting Code Section 7F, 2026 (CIVL GAP for paragliding).

1. **Create the comp** with its name, place and an organiser PIN of at least 6 characters. Note the **comp code** (6 letters/digits) and keep the PIN: it can't be recovered.
2. **Settings** (organiser page): nominal distance, minimum distance, nominal time, nominal goal and FTV, as in your local regulations. The 2026 defaults are set: nominal launch 96 %, leading time ratio 26 %, cylinder tolerance 5 m, stopped-task score-back 5 minutes.
3. **Pilots** (optional): add the entry list, or paste it as CSV. Pilots who send a track with a new name are added automatically.
4. **Tasks**: build each day's task in the [Task Builder](/task), then load its .xctsk file or paste its task code and set the date flown.
5. **Tracks**: pilots enter the comp code in **Settings → Competition** in SkyNav, and their flight is sent after landing. They can also send or re-send it from **Tracklogs → Comp**. Pilots on other instruments open the comp page, choose **Send my track** and upload their IGC. On the scoring page the scorer can also upload a track for any pilot. Tracks are matched to the task by their date.
6. **Score**: on **Score Task n**, mark pilots who didn't fly **DNF**, absent pilots **ABS**, and pilots seen launching with no valid track **MD** (they get minimum distance). Add penalties in points or %. If the task was stopped, enter the stop announcement time. **Score this task** checks every track in your browser. Review the results, then **Publish**. The public page shows the task and overall results.

What is scored: the start (last gate before the start crossing; re-starts are scored for the best attempt), turnpoints (crossings in any direction, timed at the track point), ESS and goal (goal lines can be reached from any direction), the distance flown, and distance, time and leading points. Pilots who reach ESS but not goal get no time points, and early starters are scored to the start cylinder only. Stopped tasks get the stopped-task validity, the altitude bonus (glide 2.5) and the time-points reduction, and are left out of the overall results if their validity is below 0.05. Overall results are the sum of the tasks, or FTV.

Not covered: elevated goal, altitude limits on turnpoints, and team and nation rankings. Check provisional results against the tracks before publishing, and keep the IGC files: the scorer can download them from the scoring page.

Pilots who send to SkyLines also appear on [FlyXC](https://flyxc.app) alongside other trackers.

## Quick fixes

| Problem | Fix |
| --- | --- |
| No position or purple line | Wait for the **GPS** dot to turn green; go outside or near a window |
| No vario sound | No barometer in the phone: connect a Bluetooth vario; check the phone isn't on silent |
| Recording stopped with the screen off | Set SkyNav's battery use to **Unrestricted** |
| Map blank in flight mode | Download a region pack for that area while online |
| Turnpoint file not accepted | Check the format (.cup, .wpt, .gpx, .xctsk); send the file to the developer |
| Not on FlyXC | Check the SkyLines key in Settings; FlyXC needs 1–5 minutes to show you |
| Satellite map greyed out | Add a free MapTiler key in Settings → Map |
| Screen turns upside down when you tilt the phone | Settings → Display & units → Screen rotation → Portrait |
| Vario number jumps between lift and sink | Settings → Sound & voice → Response → Normal or Smooth |
| Red lee shading although the arrow shows light wind | The map centre is over 10 km from you, so it uses that area's forecast; tap Re-center |
| Bluetooth remote turns the volume up | It isn't set up yet: Settings → Sound & voice → Bluetooth button (press, hold 2 s, Save), and keep SkyNav on screen |
| Skipped a turnpoint by mistake | Tap **Undo** on the bar at the top, or hold the **◀** arrow / say "Previous turnpoint" |
| New version not showing | Play Store → Manage apps & device → Updates available, or open the tester link and tap Update; clearing the Play Store cache helps |

Privacy: SkyNav has no accounts, ads or analytics. See the [privacy policy](/privacy). Questions or bugs: skynav.support@gmail.com

package com.skynav.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.ui.Sky

/** One help topic: a title and its paragraphs (a line starting with "• " is shown as a bullet). */
private class Topic(val title: String, val summary: String, vararg val lines: String)

private val TOPICS = listOf(
    Topic("Getting started", "Permissions, battery, flight simulator",
        "SkyNav starts GPS and the vario as soon as it opens. Allow precise location (\"While using the app\" is enough) and notifications.",
        "Set Battery for SkyNav to Unrestricted in Android settings, or the phone may stop recording in flight.",
        "In Settings, enter your pilot name and glider first: they're written into every IGC file.",
        "Settings starts with what you set up first, in this order: Pilot & wing, Bluetooth vario, Task, waypoints & airspace, Offline maps. Under All settings A–Z: About, Air traffic, Airspace warnings, Battery & background, Calls & notifications, Competition, Display & units, Flight archive, Glide & landing, GPS & altitude, Map, Pilots nearby & live tracking, Simulator, Sound & voice, Thermalling; the items inside each are A–Z too. The search box at the top finds any setting.",
        "SkyNav Buddies is in Settings → Pilots nearby & live tracking; the RealTime Flight Simulator in Settings → Simulator (with Other pilots in the simulator: 0, 5 or 10); Calibrate altitude and Turn off GPS & vario in Settings → GPS & altitude.",
        "Calibrate altitude (optional): on launch, type the known elevation and tap Set; otherwise the altitude is set from GPS.",
        "Layers come in groups (Flight, Navigation, Pilots & aircraft, Thermals, Weather & terrain, XC & landing), A–Z inside each. On at first: Compass ring, Distance rings, kk7 hotspots, Landing zone, Lee side and My track. Turn the others on in Layers when you need them. What every line, colour and symbol means: Help → Map symbols & colours.",
        "To try everything on the ground: Settings → Simulator → RealTime Flight Simulator flies a simulated flight with thermals in real time: without a task a small FAI triangle (FAI areas), with a task selected it flies the task (start, turnpoints, ESS, goal), long glides 4× faster; both end with a landing (landing zone).",
        "• ✈ test (next to ⏩): a test aircraft for the air traffic warning (Layers → Air traffic on); each tap the next case: head-on (red), passing 800 m to your right (amber), from your left coming down (red). Only you see it.",
        "• The simulator shows the map layers just as a real flight does: FAI areas, landing zone and side view only when they're on in Layers.",
        "• For screenshots: Settings → Simulator → Hide the simulator buttons hides the ■ dot, ⏩ and ✈ test, so the screen looks like a real flight. Stop it then with ☰ → Stop the flight simulator (or the button in Settings → Simulator).",
        "• Stopping the simulator brings the map straight back to where you really are, with nothing of the simulation left (its wind included)."),
    Topic("Flying screen & instrument pages", "Swipe pages, edit tiles",
        "Takeoff and landing are detected automatically; ☰ → Start flight manually / End flight now does it by hand. Driving and walking aren't recorded as flights: within 3 minutes a flight must get 50 m higher above the ground than at takeoff or glide down like a glider (a top-to-bottom flight off a small hill counts), when terrain heights are loaded. For a tiny training-hill hop, start the flight manually.",
        "☰ → View tracklogs lists your flights (IGC files to share or upload). IGC files are signed by SkyNav, so XContest and comp scorers can check a track wasn't edited.",
        "XContest: the XContest button on a flight claims it on XContest directly. The first time it asks for your XContest login (kept on this phone only, encrypted) and your glider's category (already set from your wing in Settings → Pilot & wing). Sign out in Settings → Pilot & wing.",
        "Settings → GPS & altitude → Turn off GPS & vario saves battery when you're not flying (on the ground, simulator off); opening the app starts them again.",
        "☰ → Exit SkyNav stops GPS, vario and live tracking and closes the app (a flight in progress is saved first). It stays off until you open it again. Minimising SkyNav, the back button or swiping it away from recent apps does not switch it off: it keeps running in the background (also \"Exit SkyNav\" in its notification). If your phone still closes it (some Motorola, Xiaomi, Samsung, OnePlus phones), set SkyNav's battery use to Unrestricted: Settings → Battery & background → Battery → Unrestricted.",
        "Swipe the instrument tiles sideways for more pages: Page 1 is for tasks, Page 2 for XC. SkyNav opens on the page that fits.",
        "To change tiles, hold any tile for 1.5 s on the ground (the phone vibrates). Tap tiles to select them; with several selected, dragging one moves them all together. Tiles are grouped by type; tap + to add one. Drag the edit bar by its top strip to move it, or tap ▾ Minimise (top-left corner) to fold it to a small pill (▴ Expand opens it again); it turns see-through while you drag a tile.",
        "Settings → Display & units → Reset restores the standard Task and XC pages. Screen rotation: Portrait (default) or Automatic. Landscape split screen (for tablets or a landscape mount): the map on the left half, the side view and tiles on the right half, with their own tile pages. Text size (Small, Medium, Large, Extra large) makes the tile names and the map labels (distance rings, waypoints, pilots, thermals) bigger; Extra large is twice the normal size.",
        "Banners and alerts (aircraft warnings, airspace, ceiling, task, Go to) can be moved: hold one about ½ s and drag it where it hides the least, for example off an aircraft on the map. They move together and stay there (one place for portrait, one for landscape), always whole on the screen. Settings → Display & units → Put banners and side view back returns them."),
    Topic("Map symbols & colours", "What every line, colour and shape means",
        "Dashed lines are guides (where to go, what you could reach); solid lines are things that are there (your track, a cylinder, an airspace edge). Most can be switched on and off in Layers.",
        "YOU AND YOUR FLIGHT",
        "• Blue arrow, white edge: you, pointing where you fly.",
        "• Your track: coloured by climb: dark blue (sinking 3 m/s+) → light blue → green (level) → yellow (+1) → orange (+2) → red (+3.5 m/s+).",
        "• Grey see-through ring with a red N: the compass; the thin dark line through you is your heading.",
        "• Wind arrow on the ring (or fixed badge): bright blue = measured from your circles, or from the turns of your landing pattern (downwind, base, final: half a circle of directions within 2 minutes); dark navy \"fcst\" = forecast.",
        "• Thin dark-grey dashed circles with a distance: distance rings.",
        "• Dashed line to a white dot: back to takeoff. Green = you'd arrive above takeoff at your arrival glide; red = you wouldn't.",
        "• Thick green dashed line to a green ring with a name: Go to.",
        "THERMALLING",
        "• Coloured dots around your circles: thermal bubbles, coloured like the track, bigger = stronger.",
        "• Magenta ring, dashed magenta line and a distance: the estimated core.",
        "TASK",
        "• Thin black circles: turnpoints. Thick purple, lightly filled = the one to fly to now; thin grey = skipped.",
        "• Wide band on the start cylinder: red CLOSED before the start time and after the deadline, green OPEN in between.",
        "• Thick solid purple line: the leg to fly now. Thin dashed blue line: the rest of the task, shortest route from where you are.",
        "• Blue dots with a white ring: waypoints.",
        "XC AND FAI",
        "• Light orange areas, dashed orange edge: where your third turnpoint must be for an FAI triangle; thin orange lines inside give its size in km.",
        "• Faint solid dark-orange triangle: best closed so far. Faint dashed orange triangle and dot: if you turn back now, and where you'd close it.",
        "LANDING",
        "• Shaded area, solid outer ring, dashed inner ring: the landing zone. Green = towards the wind, amber = downwind; darker inside the dashed ring. All green below 3 km/h of wind, or with no wind known.",
        "• Dark line to a filled dot: where you'd touch down going straight on; green into wind or across, amber downwind.",
        "PILOTS AND AIRCRAFT",
        "• Coloured dot with a white ring and a code: SkyNav buddies, each in their own colour; faded once the position is over a minute old.",
        "• White dot with a dark grey ring, PG or HG: Other pilots (OGN); faded over a minute old.",
        "• Navy plane or helicopter with +/− height and callsign: air traffic, where it should be now. Label red within 5 km and 500 m of your height; faded once the position is over 30 s old.",
        "• Black dashed line to an aircraft: the flight alert, nearest aircraft within your alert distance.",
        "• Golden circle with a T: a live thermal (bigger = stronger); smaller with an L: lift that isn't a thermal. Both fade over 2 hours.",
        "• Brown dot with a dashed brown line: where a thermal left the ground; teal dot with a dotted teal line: the same, worked out height by height.",
        "WEATHER, TERRAIN, AIRSPACE",
        "• Red tint on slopes: the lee (zoom 10 or closer, wind 8 km/h or more); redder = steeper and more downwind.",
        "• kk7 colours: where thermals and skyways are usually found; hidden while the landing zone shows.",
        "• Purple arrows: forecast wind (a small purple ring = under ~5 km/h). Purple wash: calmer than around, darker = calmer. Purple line: forecast winds meeting. Orange line: measured winds meeting, thicker = closing faster.",
        "• Airspace: red = restricted, prohibited, danger (R, P, Q); blue = A–D, CTR, TMA; grey = TMZ, RMZ; violet = others.",
        "• Green dashed outline with a name: an area saved for offline use.",
        "• SkyNav map colours: pale green lowlands through yellow and brown to grey and white peaks.",
        "SIDE VIEW PANEL",
        "• Dashed line: your arrival glide. Green badge: you clear the terrain by that much. Red badge and dot: where you'd hit the ground. Red band: airspace on the way."),
    Topic("Vario & sound", "Sensors, thresholds, response, spoken readout",
        "Spoken readout: tap 🔊 (top right of the map, above the compass needle) to hear the values you chose in Settings → Sound & voice → Spoken readout (any of the tiles, in the order you pick them; nothing is chosen at first: tick them in the list, like Add tiles; holding 🔊 opens it in flight). Values not available yet are skipped. It can also read them out every 1–10 minutes in flight.",
        "The vario combines the barometer with the phone's motion sensors, so lift is heard within about 0.1 s.",
        "• Climb beep: beeps start at this climb rate.",
        "• Sink tone: a low tone below this sink rate.",
        "• Response: Normal suits most pilots. Fast reacts quickest but also to every bump and gust; Smooth filters turbulence more. The number on screen is averaged over about 1 s so it stays readable; the sound always reacts instantly.",
        "The vario stays quiet on the ground until takeoff. \"Play test sound\" plays a sweep from −4 to +5 m/s with your settings.",
        "Settings → About shows whether your phone has a barometer. Without one, the vario uses motion sensors and GPS altitude: slower and less accurate. For serious flying connect a Bluetooth vario (Settings → Bluetooth vario).",
        "With a Bluetooth vario connected, the top line shows BT and its battery (e.g. BT 90%), as the vario reports it."),
    Topic("Your wing & estimated netto", "Wing model, class, trim and full-bar figures",
        "The NETTO EST tile (under Climb) shows how fast the air itself rises or sinks, with any vario: your climb plus your wing's own sink at its airspeed (more in turns). Airspeed is your speed over the ground with the wind from your circles taken out, so it shows after your first circles.",
        "Settings → Pilot & wing → Wing model: tap it and pick your wing from the wings most flown at Kamshet and Panchgani, or Other wing and its class (EN-A, EN-B, EN-B+ for high-B XC wings, EN-C, EN-C 2-liner, EN-D, CCC).",
        "The four boxes below fill in with the figures used: trim speed and sink, full-bar speed and sink.",
        "• Most makers don't publish these, so most wings use the typical figures of their class (Flybubble's table).",
        "• Where the maker publishes trim and top speed (BGD), those speeds are used; the sinks still come from the class, scaled to keep its glide.",
        "Choosing the wing also sets its EN class for XContest claims (EN-B+ is claimed as B, EN-C 2-liner as C, CCC as open), and fills in Glider if it was empty (when the list names one model).",
        "• If you know better figures for your wing (its manual, a test report, or your own calm-air glides out and back), type them over: they're used instead. Choosing another wing fills the boxes again with that wing's figures.",
        "Checking it: fly with a Vector Vario (or next to a friend with one) and open the IGC on the replay page; Insights compares SkyNav's netto and airspeed with the Vector's. A steady netto offset means the sink figures need adjusting.",
        "Averaging (Settings → Display & units → Averaging of the numbers): vario number ½–5 s (the sound always follows at once), netto 1–10 s (the Vector Vario's and the estimate alike; the tile names show it, e.g. Netto 3s), and Average vario / Average netto 10–60 s (tiles Avg vario, Avg netto for the Vector Vario, Avg netto est for any vario).",
        "Cloudbase measured and To base (tiles under Air sensors, with a vario that measures temperature and humidity): where cumulus form, worked out in each climb from the dew point (about 125 m higher for each °C between air temperature and dew point). Matched what pilots saw at Kamshet; a sensor warmed by the sun reads a little high.",
        "Detailed vario log (Bluetooth vario page, off by default): every value the vario sends, and SkyNav's own vario, netto and airspeed at every pressure reading, go into the IGC, to see exactly what it sends and compare in fine detail. Makes the IGC several times bigger."),
    Topic("Calibrate launch altitude", "When and why",
        "Altitude is calibrated automatically from GPS before takeoff. For best accuracy, enter the known launch elevation while standing on launch and tap Set."),
    Topic("Voice commands", "Mic button: find, go to, page",
        "Tap the microphone at the top of the flying screen and say: \"Find Mangesh\", \"Go to Mangesh\", \"Go to TP 1\", \"Go to takeoff\", \"Go to goal\", \"Show page 2\", \"Next page\", \"North up\", \"Track up\" or \"Cancel\".",
        "If a name fits several pilots or waypoints, a numbered list appears and SkyNav listens again: say the number, or tap it. Answers are spoken.",
        "Without internet (usual in the air) install the offline English speech pack in Android's language/voice settings, or voice commands can't understand you.",
        "Zello: with the free Zello app installed, hold the mic button to talk on your current Zello channel, like a radio's talk button (a short buzz, the button turns red); let go to stop. A quick tap stays voice commands. Set up the channel in Zello first. Settings → Sound & voice → Hold the mic to talk on Zello turns it off.",
        "Bluetooth button: a camera shutter remote on your riser as the mic button. Pair it in Android (Settings → Bluetooth), then Settings → Sound & voice → Bluetooth button: press it once, hold it about 2 s, Save. Tap = voice command; double-tap = 🔊 spoken readout; hold = talk on Zello (or, if it can't be held: triple-tap to talk, tap again to stop). Until it's set, Android treats it as volume up; once set, it never changes the volume while SkyNav is on screen. Got tap-only but want hold? Remove button and learn it again, holding about 2 s. Don't pair it with Zello.",
        "Headphone buttons as remote (Settings → Sound & voice, off by default): the play/pause button of Bluetooth headphones such as Shokz OpenRun works the same way while the flying screen is open, also with the screen off: press = voice command, double-press = talk on Zello (again to stop), triple-press = 🔊 readout. Holding it still calls the phone's assistant, and the volume buttons stay volume. If you play music in another app, that app gets the buttons until you open SkyNav again."),
    Topic("Thermal assistant", "Modes, zoom, ding",
        "When you start circling in lift the map zooms in to show your circles. Circling in sink (losing height, spiralling, landing pattern) is not treated as a thermal: no zoom or thermal banner.",
        "• Off: the map doesn't change.",
        "• Zoom only: zooms in to show the path of your circles.",
        "• Bubbles: zooms in and also shows thermal bubbles drifting downwind.",
        "With Zoom or Bubbles, the estimated core is marked with a filled purple disc, a dashed line and its distance.",
        "Settings → Thermalling → Assistant zoom (2× by default): 1× ≈ 600 m across a phone screen, 1.5× ≈ 400 m, 2× ≈ 300 m. The best value depends on your screen; try it in ☰ → RealTime Flight Simulator. Bubbles is the default mode.",
        "The \"ding\" sounds when the lift gets stronger in the circle: the moment to tighten or flatten your turn."),
    Topic("Auto zoom", "Task, XC by height, after touching the map",
        "With a task, the map keeps the next turnpoint in view (its distance fills about 40% of the map height).",
        "Without a task (\"Auto zoom by height\"): high up it zooms out to show where you can glide; low down it zooms in to pick a landing field (zoom 14 at 200 m above ground, 11 at 1500 m).",
        "If you move the map by hand in flight, it returns to following you 10 s later. Tap Re-center to return at once."),
    Topic("Live thermals", "Golden T thermals and L lift from pilots nearby",
        "T (golden) is a thermal: 5+ full turns at +0.6 m/s or better with a clean core, or short but strong (3+ turns at +1.5 m/s, or 150 m+ at +0.6 m/s). L (golden with an L, smaller) is lift that isn't a thermal: circling at +0.25 to +0.6 m/s, messy or too few turns, or a lift band (a minute holding height without circling, 300 m+ above the ground; ridge lift isn't marked). L becomes T as it builds; ground triggers only for T. The same in the replay and on the live map.",
        "Thermals that SkyNav pilots within 60 km climbed in the last 2 hours (45 s or more at +0.25 m/s or better) show as a golden circle with a T (or an L), larger for stronger climbs; tap one for climb, top and age. Reports within 300 m are one symbol. They fade slowly and disappear 2 hours after the last climb. Layers → Live thermals switches them off.",
        "The reporting pilot's phone sends the core: the centre of the turn that climbed best, and its height (0.9.50 or newer). Each dot is drawn where that core is at your height, and moves as you climb or sink: a thermal starts at a trigger on the ground and its column leans with the wind. SkyNav goes back down the column with the wind the reporting pilot had, then up to your height with the wind now, so it stays right when the wind changes. Tap a dot for details and Go to; if the wind has turned since, it says so (the thermal may have moved or stopped).",
        "Layers → Thermal triggers shows where each thermal starts on the ground (a brown dot, joined to its golden dot by a dashed line): handy to compare with the usual trigger spots. Only for thermals reported by SkyNav 0.9.47 or newer.",
        "Settings → Map → Layer opacity → Thermal triggers fades both trigger layers (10–100%).",
        "Layers → Thermal triggers → By height (teal) works the trigger out in 100 m slices, using the forecast wind at each height (nudged towards the wind the pilot measured in the climb): it differs from the brown one where the wind changes with height. Where the wind is the same at every height, the two dots sit together.",
        "Yours are sent only while Share my position is on, without your name, with the normal live update."),
    Topic("Side view", "Terrain ahead and your glide line",
        "Layers → Side view shows a panel floating over the bottom of the screen, half see-through (the tiles stay where they are; hold it ½ s and drag it up or down to move it, it stays there): the terrain ahead seen from the side, and your glide line. In the landscape split screen it's in the right half, under the tiles.",
        "It looks towards your Go-to point, else the next turnpoint, else straight ahead along your track.",
        "The dashed line is your arrival glide (Settings → Glide & landing) corrected for the wind along the line. Green badge: you clear all the terrain shown, by how much. Red badge and dot: where the line meets the ground and how far short you are.",
        "Airspace crossing the line shows as a red band from floor to ceiling. Range grows with your height above ground, 2–20 km."),
    Topic("Convergence", "Where winds meet",
        "Layers → Convergence shows where winds blow together. The air there has to go up: lift lines, sea-breeze fronts, valley winds meeting.",
        "Orange lines: from measured winds (yours, SkyNav pilots nearby on 0.9.50 or newer, and thermals reported in the last 20 min). When two winds up to 15 km apart, and within 800 m of height, both blow towards each other, they meet in between, nearer the weaker one. A faint dashed line joins the two winds. Thicker = closing faster over a shorter distance.",
        "Purple: the forecast's 10 m wind (ECMWF 9 km, the model Windy shows) on a grid of 11 × 11 points reaching past the edges of the screen (5 km apart close in, up to 20 km apart zoomed out): around you in flight, around the middle of the screen on the ground. The purple is carried a few steps past the grid's edge and fades out there, so it fills the screen. An arrow at each point, the same size at any zoom (a little bigger = stronger). A dark purple wash where the wind is much calmer than around it (under half the area's typical wind, and under ~8 km/h), darkest where it's still, as on Windy's wind map: the calm strip where two winds meet is where convergence is found. A purple line where neighbouring forecast winds blow towards each other from both sides, where they cancel out (wind just dying out into calm, with nothing coming back, gets no line), at least ~10 km long (shorter bits are wiggles in an even wind).",
        "In an even light wind or a calm evening nothing stands out: no wash and no line, only the arrows, and small rings at points under ~5 km/h.",
        "It shows the current hour (for planning ahead, Windy or XCSkies do it better). Downloaded while the layer is on, again when you or the map have moved 4 km, at most once a minute.",
        "The forecast part works on the ground too: it's drawn around you, or around where you move the map, for the current hour. The orange lines need pilots in the air.",
        "Settings → Map → Layer opacity → Convergence fades all of it (10–100%), to keep the map underneath readable. Convergence calm shading: only where calmer than around (default), or all wind under 8 km/h, like Windy.",
        "Measured winds come from circling, so a pilot shows up only after a few turns. The lines are hints to check, not certain lift."),
    Topic("Landing zone", "Two rings when you're low",
        "Once you're below 100 m above the ground (Settings → Glide & landing), two rings around you show where you can still land in a straight glide.",
        "Green: the half towards the wind (into wind or across it). You arrive flying into wind: safe to land. Amber: downwind of you. You can reach it, but you'd arrive with the wind behind you; to land into wind there you'd have to turn round first, which costs height the rings don't include. Only in near calm (under 3 km/h) is it all green: above that even a light tailwind adds to the speed you'd have to run out.",
        "Outer (solid) ring: your full glide: the better, in each direction, of your wing's at trim speed (or the number you set) and the glide you're getting now, so the touchdown dot is never outside it. Inner (dashed) ring: a glide 30% worse, for sinking air and the turns of your approach. Pick your field in the green, inside the inner ring (the darker part) if you can; between the rings (lighter) it's possible but not certain.",
        "Both rings are worked out every second with the wind and the terrain: short upwind and towards rising ground, long downwind and over a valley. The wind is the one the wind badge shows: measured from your circles if recent, else the forecast.",
        "While you glide straight, a filled dot with a line from you shows where you'd touch down if you keep going as you are: along your track over the terrain, at the glide you're actually getting over the ground (the glide tile's figure, so wind, sink and speed bar are in it). Green if you'd land into wind or across it, amber if downwind. Gone while you circle or climb.",
        "Layers → Landing zone switches it on and off (on by default). Settings → Glide & landing sets the height it appears below, the glide, and its opacity.",
        "Terrain differences under 8 m from the ground under you count as flat (the terrain data is only that good in flat country), so over flat ground the area is a clean circle, or an ellipse stretched downwind in wind; real slopes still cut it.",
        "Straight glides only, with no flare margin and no lift: keep your usual height for the approach."),
    Topic("Forecast check", "Which forecast to trust for Lift top",
        "Tracklogs → Forecast check: for each flight, the Lift top (capped at the cloudbase, as the tile) three independent models gave at the place and hour you were highest, next to how high you got: ECMWF (Windy's default, and SkyNav's forecast over India), GFS (NOAA) and ICON (DWD; no boundary layer, so its cloudbase).",
        "+ means the forecast was higher than you got. You may not have reached the top (left early, airspace, a low day), so a small + is normal. What matters is which model is closer, and steadier, over many flights. Flights under 20 min are listed but left out of the averages.",
        "Old flights count too: Open-Meteo keeps past forecasts. It needs the internet once per flight; each flight's page also shows its line."),
    Topic("Flight replay", "Play a saved flight",
        "☰ → View tracklogs: each flight shows its track's shape under the numbers (tap it to replay), and symbols — hold one for its name: 🏆 Comp (with a comp code), 👥 Air buddies (web replay with the pilots from the same takeoff that day), XC (claim on XContest; green ✓ once claimed: tap again to open it or claim again), Share (the IGC to any app), Download (to the Downloads folder) and 🗑 Delete (also from My flights on the server). Forecast check at the top compares the forecast lift top with how high you got.",
        "Open a flight → Play. The track is drawn as it was flown behind the wing seen from above, turned to your heading, as on the web replay (before you play, the whole flight shows). Under the time: height, AGL, vario and ground speed. On the map, the wind arrow (worked out from your circles and turns, as in flight): tap it to select it (orange outline), then drag and pinch anywhere on the map to move and resize it (the map stays still); tap again when done; double-tap puts it back. The height graph shades the ground below you in brown, so you see how close to the terrain you flew; tap or drag it to jump to any moment, also while it plays. Speed 10× to 120×. Below it, Flight insights: circling, climbs, glides, circle size and turn direction, what went well and what to try next — tap a ▶ item to see that moment.",
        "On a computer: open the SkyNav server's /replay page and drop the IGC file on it. The file stays in your browser. There, 3D shows the flight in the air over the real terrain, and Google Earth file downloads it for Google Earth. Low triggers and High triggers show where each thermal you circled probably left the ground (one wind in brown, by height in teal), for thermals caught low and joined high, to study after the flight."),
    Topic("My flights & Air buddies", "Flight archive, compare with pilots who flew with you",
        "Settings → Flight archive: the server keeps your flights for 2 years. After each landing SkyNav sends the flight's IGC file (no signal: a minute later, or when SkyNav next starts) Only flights SkyNav judged real are sent: live tracking is never kept as a flight. Public: in My flights, in the Air buddies list of pilots who took off within 1 km that day, among the Latest flights on the skynav.co.in home page and in All flights (skynav.co.in/all-flights). Only me: only in My flights. Off (the default): nothing is kept.",
        "Settings → Flight archive, from top to bottom: Keep my flights (Public, Only me, Off). Upload my tracklogs to server: sends your Tracklogs flights from the last 2 years that aren't there yet, then says how many the server has. Delete all my flights from the server: removes everything kept there and signs out all computers (asks first; the phone's IGC files stay). Sign in on the computer: Scan QR code or type the 6 digits shown on skynav.co.in/flights. Sign out all linked devices: signs out every computer and laptop signed in with this phone.",
        "On a computer: open skynav.co.in/flights. It shows a QR code: Settings → Flight archive → Sign in on the computer → Scan QR code (or type its 6 digits). That browser stays signed in for 180 days, with no password.",
        "Earlier flights: Settings → Flight archive → Upload my tracklogs to server (up to 2 years old). In Tracklogs, Air buddies on a flight opens its replay with the pilots who took off from the same place that day, signed in on the phone's browser. Deleting a flight in Tracklogs deletes it on the server too. Until you choose Public or Only me, nothing is sent.",
        "My flights lists every flight (date, takeoff, airtime, XC, points, highest point, glider). Change it between Public and Only me, change its details (✎: takeoff name, glider, class; the IGC file stays as recorded), download the IGC, or delete it. ▶ Replay shows the flight with its Air buddies: tick pilots to add their tracks and compare (Insights too); Copy link shares it.",
        "Settings → Flight archive → Sign out all linked devices signs out every browser signed in with this phone. Delete all my flights from the server removes everything kept there; the IGC files on the phone stay. The phone's IGC is the full record: the archive is what reached the server live."),
    Topic("Wind & lee-side shading", "Measured vs forecast, red slopes",
        "The arrow around the glider shows the wind: bright blue = measured from your circles, dark navy marked \"fcst\" = forecast. The WIND and WIND FROM tiles show the same wind, dimmed when it's the forecast or an old measurement.",
        "Settings → Map → Wind arrow: \"Around the compass\" (on the upwind side of the ring) or \"Fixed\": a wind badge that stays in one place and only turns. Move it: hold it for half a second and drag, or drag it while editing the instrument layout.",
        "Measured wind is used while it's recent (last 20 min) and from within 500 m of your height; otherwise the forecast at your altitude (Open-Meteo, interpolated between model levels).",
        "Red slopes face away from the wind (the lee): the steeper and more downwind, the redder. It shows at zoom 10 or closer, with wind of 8 km/h or more. It's a guide, not a turbulence or rotor forecast.",
        "Pan the map to another site and the shading uses that site's forecast, about 300 m above its ground (needs internet).",
        "Settings → Map → Lee side: wind at: Auto, Ground, or a fixed height to check ridge-top or cloudbase wind. Turn the layer on or off in Layers → Lee side."),
    Topic("Forecast tiles", "Cloudbase, lift top, to top",
        "CLOUDBASE: forecast cumulus base here this hour (BLUE = thermals stop below it, no clouds).",
        "LIFT TOP: highest usable lift. TO TOP: lift top minus your altitude.",
        "Tap any forecast tile to see when and for where the forecast was downloaded, and Refresh now to get the latest. It also updates by itself every hour and when you're 5 km away; phones at the same site use the same point, so they show the same numbers.",
        "Forecast from Open-Meteo, loaded when online and kept on the phone, so it works in the air without signal."),
    Topic("Tasks & competition", "Turnpoints, start, goal, ceiling",
        "At the briefing: ☰ → Select task to fly → Scan task QR code loads and selects the task in one step; Upload QR image does the same from a screenshot or photo of the QR (e.g. one sent on WhatsApp). Files (.xctsk) and building your own: Settings → Task, waypoints & airspace.",
        "Skip a turnpoint in flight: hold the ▶ page arrow for half a second (◀ goes back one; a dot under an arrow means it can), or say \"skip turnpoint\" / \"previous turnpoint\", or name it: \"skip TP 2\", \"skip B02\" (that one and any before it). A skip shows ⏭ name · Undo for 8 s. Skipping the start counts you as started then, quietly: no start banner, and crossing that cylinder later doesn't restart you (◀ undoes it); goal can't be skipped. Navigation only: the IGC is scored as flown (it gets a note), and skipped cylinders turn grey.",
        "Turnpoints can be cylinders, 90° sectors, or a goal line. Tagging a turnpoint beeps, vibrates and shows a banner.",
        "Goal line: 2 × radius long, at right angles to the last leg. When ESS and goal are the same turnpoint, it faces the leg from the turnpoint before them.",
        "Comp scoring: enter the organiser's comp code in Settings → Competition and your flight is sent to the scorer after landing (your pilot name and glider go with it). Tracklogs → Comp sends or re-sends a flight. Results: skynav.co.in/comp/<code>.",
        "Start gates (Race): the first opens the start; each later gate is another chance to start, timed from the last gate before you crossed.",
        "• Voice: says \"Task started\", \"End of speed section\" and \"Goal, task completed\".",
        "• Start countdown: shown this many minutes before the start gate.",
        "• Glide ratio for arrival (now in Settings → Glide & landing): use a realistic glide in moving air, a bit below your glider's book value.",
        "• Altitude ceiling: warns before you reach the competition or airspace ceiling, with a large half see-through banner (orange within the warning band, red above). Leave empty to switch off."),
    Topic("Live tracking & privacy", "Sharing, public map, nearby pilots",
        "Share my position: while flying, other SkyNav pilots within 60 km see you (name, height, climb), and anyone with your link can follow you. Share the link with ☰ → Share live tracking link. Your track is recorded every second and sent every 10 s, or every 5 s while someone has your live link or the live map open (points saved while there's no signal are sent later, up to an hour).",
        "Public live tracking: also shows you, while sharing, on skynav.co.in/map (name, glider, height, last 30 min of track, and your live thermals). Off by default. The web pages can show the flights in 3D.",
        "Show nearby pilots: your position is sent every 10 s to find pilots within 60 km; it isn't stored or shown unless sharing is on.",
        "Settings → Pilots nearby & live tracking → SkyNav Buddies lists the SkyNav pilots around you, nearest first: Show all or Only ticked, Height and/or Climb on their labels, Where? to follow one. Set it up on the ground. Layers → SkyNav Buddies shows SkyNav pilots near you. Layers → Other pilots (OGN) (off at first) adds paragliders and hang gliders within 60 km on other apps or trackers, received by the Open Glider Network (FLARM, FANET, OGN trackers): white dot with a grey ring, PG or HG with height and climb as chosen for buddies, no names. Tap one for height, climb, distance, age and Go to. Positions are 10–60 s old: for knowing who's around, not for avoiding collisions. Empty where there are no OGN ground stations.",
        "Quiet in flight (Settings → Calls & notifications): from takeoff to landing, incoming calls are rejected (missed calls afterwards) and no notifications pop up; the vario, voice and Zello still sound. Needs Do Not Disturb access, SkyNav as the call screening app (Android 10+) and the Contacts permission (without it Android doesn't pass calls from your contacts to SkyNav, so those are only silenced; contacts are never read), asked once. A second call from the same number within 3 minutes can ring through.",
        "Layers → Air traffic (off at first): aircraft with ADS-B within 50 km (airliners, many helicopters; data from the free community networks adsb.lol, airplanes.live and adsb.fi – https://adsb.fi), pointing along their track, labelled with their height relative to you and callsign; red when near your height. Tap one for details. Flight alert (on by default): any aircraft within the Flight Alert Radius (5 km by default, or 10, 20, 30 or 50 km over the ground, any height) shows as a navy ✈ bar at the top in large type (distance and height; the black dashed line on the map shows where it is); with more aircraft in range the bar shows +2 (how many more) and a tap lists them all, nearest first; ✕ closes it; it closes by itself beyond that. While flying, SkyNav follows each aircraft within 10 km along its heading, speed and climb or sink for 3 minutes, and you along yours (Settings → Air traffic → Red alert and Amber alert, each on or off): red when its path enters the Pilot Red Zone, the sphere around you (500 m by default, or 200 m; alarm, buzz, voice), amber when it comes within the Pilot Amber Zone (1 km by default, or 500 m; beep, voice). A smaller zone warns less often but later: 200 m is for busy airspace. With red off, those show as amber; with amber off, only red ones show. The map zooms out (thermalling too) to keep the aircraft on screen. The bar (a little see-through) shows the aircraft symbol, then in large type the distance, height and when, and the way out: TURN RIGHT, TURN LEFT or GO DOWN. Try it with ✈ test in the RealTime Flight Simulator. On the map: the zone round you, the aircraft's path relative to you (dashed; thick where it crosses the zone), a bold line to it and a large ring round it. It goes as soon as either of you turns, climbs or sinks out of it. An aid only: many helicopters and light aircraft have no ADS-B, and positions can be up to a minute old.",
        "SkyLines: shows you on FlyXC.app. Get the key at skylines.aero → Settings → Tracking, then add your SkyLines account in FlyXC.app → Settings.",
        "LiveTrack24: sign in with your own LiveTrack24 account in Settings → Pilots nearby & live tracking and choose who sees your track (everyone, friends only, or only you). Your password stays on the phone; only a one-time token is sent."),
    Topic("Map colours", "Fixed or relative to screen",
        "Settings → Map → Height colours (SkyNav map) (SkyNav and SkyNav Dark maps):",
        "• Fixed: each colour is a height (green valleys, yellow around 1000–1300 m, brown above). Good for reading heights.",
        "• Relative to screen: the green → yellow → brown scale is stretched over the heights you can see, so plateaus, benches and small ridges stand out. Colours change as you move the map, so a colour no longer means a fixed height. Only from zoom 10 in; zoomed out it uses the fixed colours.",
        "Contour lines: every 10 m (20 m above 1500 m, 50 m above 2500 m), with stronger index lines and height labels."),
    Topic("Satellite map", "Free MapTiler key",
        "The satellite map comes from MapTiler, which needs a free personal key.",
        "• Sign up at maptiler.com (free plan, no card needed).",
        "• Copy your API key from Account → API keys.",
        "• Paste it in Settings → Map → MapTiler key. Satellite then appears under the Layers button.",
        "Offline: save it with the map (Settings → Offline maps & region packs: Satellite map too when saving an area, or ＋ Satellite on an area or a region pack you have). Sharp to about 5 m a pixel, enlarged closer in. Without a key the cards say so."),
    Topic("Offline maps", "Region packs, around me",
        "Settings → Offline maps & region packs: download a region pack (map, relief and contour lines) to fly without signal.",
        "Outside the packs, use Around me in the same screen to save the map around your position: 5, 10, 25, 50 or 100 km all round (5 or 10 km is quick, e.g. a site's satellite map). If MapTiler briefly refuses satellite images (too many at once), SkyNav waits a few seconds and carries on by itself; it only says so if that lasts minutes.",
        "Satellite map offline (with your MapTiler key): tick Satellite map too when saving an area, or tap ＋ Satellite on a saved area or a region pack; its card shows 🛰 saved or how far along. A whole-state pack is many tiles: for satellite, an area around your site is quicker."),
    Topic("Airspace warnings", "Classes and distances",
        "Airspace warnings (banner and sound) switch on and off with one toggle at the top, and they also stay off while Layers → Airspace is off (loading airspace turns that layer on). Choose which airspace classes warn you and how close (sideways and vertically). Changes apply at once, also in flight."),
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Help", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        // search: the topics that mention every word, opened, showing only the matching paragraphs
        var query by rememberSaveable { mutableStateOf("") }
        SearchBox(query, "Search help") { query = it }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val searching = query.isNotBlank()
            val shown = if (!searching) TOPICS else TOPICS.filter { t -> matches(query, t.title, t.summary, *t.lines) }
            if (searching && shown.isEmpty()) Text("Nothing found for \"$query\". Try one word, or the online guide below.", color = Sky.dim, fontSize = 14.sp)
            shown.forEach { t ->
                val lines = if (!searching || matches(query, t.title, t.summary)) t.lines.toList()
                    else t.lines.filter { matches(query, it) }.ifEmpty { t.lines.toList() }
                Fold(t.title, t.summary, searching || open == t.title, { open = if (open == t.title) "" else t.title }, scrollIntoView = !searching) {
                    lines.forEach { line ->
                        // a line in capitals is a small heading inside the topic
                        val head = line.length < 40 && line.none { it.isLowerCase() }
                        if (head) Text(line, color = Sky.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            modifier = Modifier.padding(top = 6.dp))
                        else Text(line, color = Sky.text, fontSize = 14.sp, lineHeight = 20.sp,
                            modifier = if (line.startsWith("• ")) Modifier.padding(start = 8.dp) else Modifier)
                    }
                }
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.material3.TextButton(onClick = {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.skynav.AppConfig.LIVE_SERVER + "/guide")))
                }
            }) { Text("Full Getting started guide (online)") }
            Text("Questions or bugs: skynav.support@gmail.com", color = Sky.dim, fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }
    }
}

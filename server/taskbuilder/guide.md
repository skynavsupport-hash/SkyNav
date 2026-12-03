# SkyNav Task Builder – User Guide

Nov 24, 2026 · @Altaf

## Overview

The Task Builder turns a set of turnpoints into a competition or XC task that pilots scan as a QR code into SkyNav, XCTrack or any other app supporting task flying. It runs in any web browser at [skynav.co.in/task](https://skynav.co.in/task), on a computer, tablet or phone; nothing is installed.

It is made for organizers, task setters and pilots planning their own XC. Without signing in you can:

- build a task from a waypoint file, by tapping the map, or by typing coordinates;
- open an existing task from a QR code, an .xctsk file or an XContest task code, and change it;
- see the optimized distance, each leg, and the biggest triangle and FAI triangle the task allows;
- save tasks in your browser and share them as a QR code, an .xctsk file or text.

The page works in three numbered steps: **1 · Build the task**, **2 · Start, deadline and times**, **3 · Share the task**, with the map (the chart) beside them and your **Waypoints** below it.

## The screen

The left side holds the three steps; the right side holds the chart (the map) with your **Waypoints** under it. On a phone or a narrow window everything sits in one column: Build, the chart, Start and times, Share, then Waypoints.

| Part | What it does |
| --- | --- |
| 1 · Build the task | Three tabs for adding points (Load a task, On the map, By coordinates), the task name and Save, My tasks, and the turnpoint list with distances |
| 2 · Start, deadline and times | Time zone, start type and direction, start gates, deadline, goal shape, takeoff window |
| Chart | The map: task cylinders, the optimised route, leg distances, waypoints, FAI areas |
| 3 · Share the task | The QR code, saving and copying the task |
| Waypoints | Drop your turnpoint file here; its list is folded away |

**Resize the layout.** Drag the border between the two sides to make either one wider. Drag the map's bottom edge to make the map taller or shorter.

**Map controls.** At the top of the chart:

- **Map style:** Streets, Terrain (hill shading and contour lines), Topo or Satellite.
- **＋ Add / ✥ Move:** whether a tap adds a point or selects one to move (see *Moving turnpoints*).
- **FAI areas:** a list to show or hide the FAI areas (see *Distance and triangles*).
- **+ / − / ⤢:** zoom in, zoom out, and fit the whole task.

Drag to pan; use the mouse wheel or pinch to zoom.

## Adding points

Points go into the task in flying order (takeoff, start, turnpoints, goal); the last point is always the goal. Choose one of the three tabs in **1 · Build the task**.

**Load a task** opens an existing task to reuse or change:

- **📷 Scan QR:** point the camera at a SkyNav or XCTrack task QR code (compressed codes too). **Stop** ends the camera.
- **🖼 QR picture:** pick a photo or screenshot of a QR code.
- **📄 Task file:** pick an .xctsk file.
- **Text box + Load:** paste XCTSK text, or type an XContest task code.

Points of the loaded task that aren't in your waypoints yet are added to them, so you can change anything and share it again.

**On the map** builds the task by tapping the chart (with **＋ Add** selected):

- Tap a waypoint from your file to add it.
- Tap any other spot for a new turnpoint. It is named TP01, TP02…, its ground height is looked up, and it joins your waypoint list for reuse.
- A tap within 2 km of a point already in the task selects that point instead of adding a new one, so a slightly-off second tap doesn't make a duplicate. To add a point that close, pick it in the **Waypoints** list or type it in **By coordinates**. Tapping the takeoff again as the second point still adds it as the start.
- **↶ Undo** (top of the map, or Ctrl+Z) takes back the last change: an added, moved, renamed or deleted point, a radius, a time, a cleared task.

**By coordinates** adds a point you type: **Name**, **Lat**, **Lon** and **Alt m**, then **Add**.

**Waypoint files.** Drop your turnpoint file on **Waypoints** below the map: SeeYou .cup, .wpt (CompeGPS, OziExplorer, GpsDump GEO/UTM) or .gpx. Its points show on the map, ready to tap. In the list, **✎** renames a waypoint and **✕** deletes it (if it's in the task, you're asked first, and it leaves the task too; **↶ Undo** brings it back). A task file dropped there only adds its points; to open a task use **Load a task**.

**Other buttons.** **Default radius m** is the radius new points get (400 m to start). **Clear task** empties the task; **Load example** fills in a sample task to try things on.

## The turnpoint list

Every point of the task has a row in the list under **1 · Build the task**, numbered in flying order to match the numbers on the map.

| Column | Choices and meaning |
| --- | --- |
| # | Order in the task |
| Point | Waypoint name (type a new one to rename it, in the task and the waypoint list), its description and height |
| Role | Takeoff, Start (SSS), Turnpoint or ESS; the last point is always **Goal** |
| Shape | Cylinder, or Sector 90° for a turnpoint or ESS; the goal is a Cylinder or a Line |
| Radius m | Cylinder radius (also the sector's radius, and half the goal line's length) |
| Leg km | This leg's length along the optimised route |
| ↑ ↓ ✕ | Move the point earlier or later, or remove it |

**How the shapes are drawn on the map:** turnpoints as filled circles, the start as a dashed circle, a sector as a 90° wedge facing the legs, the goal line as a thick bar at right angles to the last leg.

**Distances.** Under the list, **Optimised distance** is the shortest route that touches every cylinder in order, the distance pilots fly and are scored on; **Turnpoints** counts the points. The same leg lengths show at the middle of each leg on the map.

## Moving turnpoints

The two buttons on the chart decide what a tap does, so you never add a point by accident while adjusting one. The page remembers your choice.

| Mode | A tap on the map | Dragging |
| --- | --- | --- |
| ＋ Add | Adds a point (a waypoint, or a new TP at that spot) | Pans the map |
| ✥ Move | Selects a task point (its row is highlighted) | On a task point: moves it; elsewhere: pans the map |

To move a point:

1. Tap **✥ Move**. Every task point gets a round white handle.
2. Drag a handle to the new place. Distances, legs, triangles and FAI areas update while you drag.
3. Let go. The point's ground height is looked up again.

Moving a point placed on the map also moves it in your waypoint list. Points from your waypoint file are moved in the task only; the file stays as it was.

Tap **＋ Add** to go back to adding points.

## Start, times and goal

Set these in **2 · Start, deadline and times**. All times are local times in the chosen **Time zone**.

| Setting | Choices | What it means |
| --- | --- | --- |
| Start type | Race (start gates) or Elapsed time | Race: everyone is timed from a start gate. Elapsed time: each pilot's clock starts when they cross the start |
| Start direction | Exit cylinder or Enter cylinder | Whether pilots start by leaving or entering the start cylinder |
| Start gates | One or more times, e.g. `12:00, 12:15` | The first opens the start; each later gate is another chance to start, timed from the last gate before the pilot crossed. One time is enough for a single start |
| Task deadline | A time | Goal (and the task) closes |
| Goal | Cylinder or Line | The line is 2 × radius long, at right angles to the last leg |
| Takeoff opens / closes | Times | The takeoff window |

The goal shape can also be changed in the goal's row of the turnpoint list.

## Distance and triangles

Beside the optimised distance the page shows what a pilot would score on XContest by flying the task's optimised route, and helps you shape the task into an FAI triangle.

**Max triangle and Max FAI triangle.** These are the biggest triangle scores that route allows, under XContest rules:

- a triangle counts when the route closes within 20 % of its perimeter;
- its score is the perimeter minus the closing gap;
- it is FAI when every side is at least 28 % of the perimeter.

The small line under each figure gives the perimeter and the closing gap (or *closed*). *Route doesn't come back* means the task doesn't return near its start; *no side long enough* means there is a triangle but not an FAI one.

**FAI areas on the map.** Choose **FAI areas** in the list on the chart; it reads, for example, *FAI areas: triangle 2–3–4, FAI 31.6 km*, or *not FAI yet*.

- The triangle in use is drawn as **light orange dots**: the three task points that make the biggest FAI triangle as they stand (or the three closest to one).
- For each of its corners a **green area** shows where that corner can go, with the other two where they are, and the triangle still be FAI.
- **Dashed rings** in each area mark the total distance in km.

Everything is worked out again on every change, also while you drag a point, so the corners can switch to other task points. To make a triangle FAI, drag a corner into its green area; to make it bigger, drag it further out along the rings.

Choose **FAI areas: off** to hide them.

## Layers: FAI areas, forecast and kk7 thermals

Tap **🗂 Layers** on the map to plan with the air you'll fly in. The ticks in the panel turn layers on and off (**FAI areas** too, the same switch as the FAI menu on the map), and they stay on when you fold the panel away (tap 🗂 Layers again). While **Wind** is on, a **time bar** at the bottom of the map, as on Windy, picks the day (‹ › a day back or forward, or tap the day for any date) and the hour (slide it; the wind loads when you let go).

- **Forecast**: arrows for the wind, and colours for what you pick under **Colours**:
  - **Wind speed** (as Windy).
  - **Lift top** above the ground: the same "LIFT TOP" as the SkyNav app, the lower of cloud base (from the dew-point spread) and the top of the thermals (the boundary layer). The conservative number to plan glides with.
  - **Updraft (estimate)**: how strong thermals should be (w\*, m/s), from the depth of the thermal layer and the sun's heating. Expect to climb about 1 m/s less than this. Open-Meteo gives no surface heating directly, so it's an estimate: use it to compare places and hours, not as a promise.
  The number by each arrow follows the colours: km/h, metres or m/s. The whole day (05:00–20:00) loads at once, so the hour slider moves instantly. The wind is for the **day** and **hour** on the time bar (in the task's time zone), shaded like Windy (blue calm → green → yellow → red → purple strong) with an arrow and km/h at each grid point. Pick the **height**: 10 m, 500 / 1000 / 1500 m above the ground, or 1000–3000 m above sea level. **ECMWF** is the default model (it's usually closest around Kamshet: the 9 km model, else the 25 km one); **Best match** is Open-Meteo's blend, used automatically where ECMWF has no data for an hour or no lift data. Forecasts reach about 10 days ahead; past days come from the forecast archive.
- **Purple lines**: where neighbouring winds blow towards each other (convergence), worked out the same way as in the SkyNav app. The bluest areas are the calmest.
- **kk7 thermals** and **kk7 skyways**: thermal hotspots and the lines pilots have flown, from thermal.kk7.ch, from all years' flights at every time of day.
- Two sliders set how strongly they show over the map: **Forecast** for the forecast colours, **kk7** for the thermals and skyways.

The wind is fetched for the area on screen, so pan or zoom and it follows. Change the hour to see how it turns during the day, and place turnpoints where you'll arrive on the windward side and in lighter wind or convergence.

## Saving tasks

Type a **Task name** and press **Save** to keep the task in **My tasks**; saving again under the same name updates it.

- **My tasks** (folded under the name) lists your saved tasks with their distance. Tap one to open it; the ✕ deletes it after asking.
- Tasks are kept **in this browser only**, up to 200. They are not on other devices or browsers. To move a task, share it (next section) or keep its .xctsk file.
- The task you are working on is also kept automatically, with your waypoints and time zone, so reloading the page brings it back.

## Sharing the task

**3 · Share the task** shows the task as a QR code that both SkyNav and XCTrack read. Show it on screen at the briefing, or print or send the image.

| Button | Gives you |
| --- | --- |
| Save QR image | A picture of the QR code with the task name, distance, number of points, start gates and deadline under it |
| Save task file | The task as an .xctsk file, for apps that open task files |
| Copy QR text | The text inside the QR code (XCTSK:…), to paste into a message |
| Copy .xctsk | The task file's contents as text |

When the browser blocks copying, the text lands in the **Task as text** box instead, to copy by hand.

**How pilots load it:**

- **SkyNav:** ☰ → **Select task to fly** → **Scan task QR code** loads and selects the task in one step. (Settings → Task, waypoints & airspace → Scan QR also works, and opens .xctsk files.)
- **XCTrack:** Task → Import → QR code.

Sectors scan into SkyNav as sectors; XCTrack treats them as cylinders.

## Tips and troubleshooting

**Quick recipe for a briefing task:** drop the comp's waypoint file on **Waypoints**, tap the points in order on the map, set roles, radii, start gates and deadline, check the optimised distance, then show the QR code.

| What you see | What to do |
| --- | --- |
| *No camera here* or *Camera not available (permission refused)* | Allow the camera for this site in the browser settings, or use **🖼 QR picture** with a photo or screenshot of the code |
| A plain grid instead of the map, with a red note | The browser has map graphics (WebGL) switched off. On iPhone, Lockdown Mode or a content blocker does this. The task still works on the simple chart |
| *The phone paused the map graphics (short of memory)* | Wait a moment for it to redraw; close other tabs, or use a lighter map style than Satellite |
| Can't pick a .cup or .xctsk file on iPhone | The file must be fully downloaded in Files (not a cloud placeholder); then pick it again |
| *Couldn't save the image here* | Take a screenshot of the QR code instead |
| *Couldn't save the file here* | Use **Copy .xctsk** and paste it into a file or message |
| My tasks are missing | They are kept per browser: open the page in the browser and device you saved them on |

**Good to know:**

- New points tapped on the map get their ground height looked up; it needs an internet connection.
- The last point is always the goal; put ESS before it when the speed section ends earlier.
- Check the optimised distance after every change: it is what pilots fly and what scoring uses.

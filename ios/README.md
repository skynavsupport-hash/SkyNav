# SkyNav for iPhone

The iPhone app shares SkyNav's flight logic with the Android app. Everything in `shared/` (vario filter, IGC,
takeoff/landing, wind, thermal assistant, tasks, airspace, FAI, terrain, live tracking formats, the vario tone…) is
one Kotlin codebase, built as `SkyNavCore.framework` for iOS. The Swift code in `ios/SkyNav` is only the iPhone
layer: sensors, sound, files and screens.

```
shared/                     Kotlin Multiplatform: the flight logic (was app/src/main/java/com/skynav/core)
  src/commonMain            all the logic, platform-independent
  src/jvmMain               Android/JVM parts (zip, files, IGC signing with java.security)
  src/iosMain               iOS parts (zlib, POSIX files, clock, locks, IGC file output)
  src/jvmTest, commonTest   the core tests (+ checks that iOS formats/dates/randomises exactly like Android)
app/                        Android app (uses :shared)
ios/                        iPhone app (uses SkyNavCore.framework)
```

## Build and run on your iPhone

You need a Mac with Xcode 16 or later. Your own iPhone works with a free Apple ID; the $99 Developer Program
is only needed for TestFlight / App Store.

1. Install the tools: Xcode (App Store), then in Terminal
   `brew install xcodegen` and a JDK 17+ (`brew install openjdk@17`) for Gradle.
2. Check the shared code: `./gradlew :shared:jvmTest :shared:iosSimulatorArm64Test` (from the project root).
3. Generate the Xcode project: `ios/make-secrets.sh && cd ios && xcodegen`. This writes `SkyNav.xcodeproj`;
   Xcode then fetches MapLibre (Swift package) on first open.
4. Open `ios/SkyNav.xcodeproj`. Under *Signing & Capabilities* pick your team (a personal team is fine).
   If Xcode says the bundle id is taken, change `com.skynav4all.skynav` to something of your own.
5. Plug in the iPhone, choose it as the run destination, then press **Run**. The first build takes a few minutes,
   because the *Build SkyNavCore* step compiles the Kotlin code through Gradle.
   On the phone, allow Developer Mode (Settings → Privacy & Security), and trust your certificate
   (Settings → General → VPN & Device Management).

Builds from a free personal team expire after 7 days. Run again from Xcode to renew.

## Install without a Mac (free Apple ID)

GitHub's cloud Macs build the app; your Windows PC (or a Mac) installs it on your iPhone with a free Apple ID.

1. **Build the app file.** On GitHub: *Actions → "iPhone app (.ipa)" → Run workflow* (about 10 minutes). The file
   then appears under *Releases → SkyNav for iPhone … → SkyNav.ipa*. Download it.
2. **Install Sideloadly** on your PC from sideloadly.io. On Windows also install **iTunes and iCloud from Apple's
   website** (not the Microsoft Store versions), so the PC can talk to the iPhone.
3. **Connect the iPhone by USB**, unlock it and tap *Trust this computer*.
4. In Sideloadly, drag **SkyNav.ipa** in, type your **Apple ID** and click **Start**. The first time it asks for
   your Apple ID password and a code sent to your devices. A separate free Apple ID just for sideloading is a good idea.
5. On the iPhone: **Settings → Privacy & Security → Developer Mode → On** (it restarts), then
   **Settings → General → VPN & Device Management → your Apple ID → Trust**.
6. Open SkyNav and allow location ("While using"), motion, Bluetooth and notifications as asked.

Things to know:
- **Every 7 days** the app has to be refreshed: connect to the PC and sideload again (Sideloadly's automatic
  refresh can do it over Wi-Fi). Your settings, tasks and flights stay, as long as you use the same Apple ID.
- A free Apple ID can have **3 sideloaded apps** at a time.
- Sideloadly gives the app a bundle ID of its own (free accounts can't use the original), which is fine for SkyNav.
- Keys for IGC signing and LiveTrack24: add `IGC_SIGN_KEY`, `LT24_APP_KEY`, `LT24_APP_SECRET` as repository secrets
  (*Settings → Secrets and variables → Actions*); without them flights are unsigned and LiveTrack24 is off.
- For pilots other than you, the proper route is TestFlight / the App Store (Apple Developer Program, $99 a year).

## What's in the iPhone version

| Feature | iPhone | How |
|---|---|---|
| Vario (barometer + accelerometer fusion) | ✅ | CMAltimeter + CoreMotion into the shared `FlightComputer` |
| Vario sound | ✅ | Shared `VarioTone`, so it sounds exactly like Android; mixes with Zello and music |
| Background recording (screen off) | ✅ | Background modes: location + audio + Bluetooth |
| Auto takeoff/landing, IGC recording | ✅ | `Documents/igc`, in the Files app; share from ☰ |
| **Signed IGC (G record)** | ✅ | Shared `IgcEcdsaSigner`: same key and format as Android, accepted by vali-xsn |
| **Map** | ✅ | MapLibre Native iOS (≥ 6.24) with the shared SkyNav style (light / dark), OpenTopoMap, satellite (MapTiler key) |
| **Map overlays** | ✅ | Shared `MapOverlays`: climb-coloured track, glider, task cylinders, start, route, next leg, airspace, waypoints, FAI areas, go to, way home, pilots |
| **Offline map** | ✅ | ☰ → Download this area (MapLibre offline packs, zoom 6–14) |
| **Bluetooth varios** | ✅ | CoreBluetooth; choosing and decoding is the shared `BleVario` (HM-10 / Nordic UART NMEA, environmental sensing, Vector Vario). Remembered and reconnected |
| **Live tracking** | ✅ | Shared `LiveSession`: SkyNav server (track batching, no-signal backlog, pilots nearby on the map), SkyLines → FlyXC (UDP), LiveTrack24 |
| **Task QR codes** | ✅ | Scan with the camera, show your task as a QR code (shared `XctskQr`) |
| **Voice** | ✅ | On-device speech recognition + shared `VoiceParser` / `NameMatch`: "go to …", "find …", "go to turnpoint 3", "skip turnpoint", "north up"…; spoken task announcements |
| Tasks, waypoints, airspace | ✅ | "Open in SkyNav" or ☰ → Open a file; kept between sessions |
| **Instrument pages** | ✅ | The shared instruments (all 54, same values and colours) and layouts (same saved format as Android); ◀ ▶ pages, hold a tile on the ground to edit |
| **Live thermals** | ✅ | From the live server, drawn where the core is at your height (shared `LiveThermals`, terrain) |
| **Air traffic (ADS-B)** | ✅ | Aircraft on the map, nearest-aircraft line, red/amber conflict with alarm, beep and spoken warning (shared `TrafficWatch`) |
| **Region packs** | ✅ | Pack list, resumable downloads, map + relief from the pack (pmtiles://), terrain for AGL (shared `RegionPacks`, `TerrainCache`) |
| **Terrain / AGL** | ✅ | From region packs, cached tiles or the free elevation tiles online |
| Other pilots (OGN), convergence, forecast tiles | ⏳ | Not on the iPhone yet (the forecast instruments show "--") |
| Remaining Android settings (units, vario response, polar…) | ⏳ | Defaults are used for now |
| Classic-Bluetooth varios | ❌ | iPhones only talk Bluetooth LE to accessories |
| Quiet in flight (block calls) | ❌ | iOS doesn't let apps reject calls or switch Do Not Disturb; pilots use a Focus mode |
| Zello push-to-talk from SkyNav | ❌ | iOS apps can't control another app's talk button |

## Secrets (IGC key, LiveTrack24)

The iPhone build reads the same `local.properties` as the Android build: `IGC_SIGN_KEY`, `LT24_APP_KEY`,
`LT24_APP_SECRET`. `ios/make-secrets.sh` turns them into `ios/SkyNav/Generated/Secrets.swift` (git-ignored) at every
build. Run it once by hand before the first `xcodegen` so the file exists. Without the keys, flights are unsigned and
LiveTrack24 is off, exactly as on Android.

## Things to check on the first test

- **Barometer rate.** iPhones report pressure about once a second, against up to 50 Hz on many Android phones.
  The accelerometer fusion (`onAccel`, 100 Hz) carries the vario between readings, as on Android. Compare the
  vario feel with your Android phone on a lift ride or a ridge before relying on it, and tune
  `FlightComputer.setResponse` if needed.
- **Altitude.** iOS gives MSL altitude directly (`CLLocation.altitude`), so the geoid correction Android needs
  (`Geoid.kt`) isn't needed for display. The IGC file records the ellipsoid height (HFALGALTGPS:ELL), as before.
- **Battery.** GPS at full accuracy, 100 Hz motion and continuous audio use more battery than idling. Measure
  a 3-hour flight on the ground (a walk or a drive with the app open) first.

## Not compiled yet

`shared/` was built and tested on Linux. All core tests pass on the JVM (plus new tests: the signer against
java.security and the RFC 6979 vectors, the map GeoJSON byte-for-byte against the old Android code, Bluetooth
decoding, live tracking with a fake network), and the Kotlin compiles for iosArm64, iosSimulatorArm64 and iosX64.
The Swift files in `ios/SkyNav` have not been through Xcode yet. Every call from Swift into SkyNavCore was checked
against the Kotlin declarations (names, argument labels, order), but expect a few small fixes on the first build,
especially around MapLibre and SwiftUI details.

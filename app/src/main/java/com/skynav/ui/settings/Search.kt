package com.skynav.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.skynav.ui.Sky

/** A search box for Settings and Help. */
@Composable
internal fun SearchBox(query: String, hint: String, onChange: (String) -> Unit) {
    OutlinedTextField(query, onChange, singleLine = true,
        placeholder = { Text(hint, color = Sky.dim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Sky.dim) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Clear", tint = Sky.dim) } },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
}

/** Does [text] contain every word of [query] (case and accents ignored; "ceiling" also finds "ceilings")? */
internal fun matches(query: String, vararg text: String): Boolean {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val hay = text.joinToString(" ").lowercase()
    return words.all { hay.contains(it) }
}

/** One setting for the Settings search: its name, where it is, extra words to find it by, and which section to
 *  open ([fold]) or which screen to go to ([nav]: devices, task, offline, demo, calib, gps). */
internal class SettingHit(val name: String, val where: String, val words: String = "", val fold: String? = null, val nav: String? = null)

internal val SETTING_HITS = listOf(
    SettingHit("Pilot name, glider", "Pilot & wing", "igc name wing", fold = "pilot"),
    SettingHit("Wing model (glide figures, netto)", "Pilot & wing", "polar trim sink speed class en-b en-c", fold = "pilot"),
    SettingHit("Your code on live maps", "Pilot & wing", "short name initials 3 letters label", fold = "pilot"),
    SettingHit("Bluetooth vario", "Setup", "external vario gps xc tracer vector skytraxx bluefly connect", nav = "devices"),
    SettingHit("Detailed vario log", "Bluetooth vario", "log logging record igc vector vario raw data detailed compare netto wind 10 hz 100 hz", nav = "devices"),
    SettingHit("Task, waypoints & airspace", "Setup", "qr xctsk turnpoints cup wpt openair import", nav = "task"),
    SettingHit("Offline maps & region packs", "Setup", "download map offline satellite region pack terrain", nav = "offline"),
    SettingHit("About (version, barometer)", "About", "version barometer phone sensors privacy", fold = "about"),
    SettingHit("Flight alert and Flight Alert Radius", "Air traffic", "aircraft airliner helicopter adsb traffic flight alert distance radius warning", fold = "traffic"),
    SettingHit("Red alert and Pilot Red Zone (200 or 500 m)", "Air traffic", "red alert conflict collision aircraft helicopter 200 500 m sphere zone pilot red zone turn right left go down", fold = "traffic"),
    SettingHit("Amber alert and Pilot Amber Zone (500 m or 1 km)", "Air traffic", "amber orange alert aircraft 500 1000 m 1 km pilot amber zone", fold = "traffic"),
    SettingHit("Airspace warnings", "Airspace warnings", "airspace class ctr tma distance vertical", fold = "air"),
    SettingHit("Battery & background (keep SkyNav running)", "Battery & background", "battery unrestricted background minimised closes keep running", fold = null),
    SettingHit("Quiet in flight (no calls, no notifications)", "Calls & notifications", "calls reject notifications do not disturb dnd phone contacts truecaller", fold = "quiet"),
    SettingHit("Altitude ceiling and its warning", "Competition", "ceiling max height altitude limit warn", fold = "comp"),
    SettingHit("Comp code, start countdown, voice announcements", "Competition", "comp code organiser start gate countdown window announcements task voice", fold = "comp"),
    SettingHit("Keep screen on, screen rotation, text size", "Display & units", "portrait landscape automatic rotation font size reset pages", fold = "display"),
    SettingHit("Landscape split screen (map left, tiles right)", "Display & units", "landscape tablet split half side view right", fold = "display"),
    SettingHit("Units", "Display & units", "metres feet km/h mph knots m/s", fold = "display"),
    SettingHit("Averaging: vario, netto, average vario and netto", "Display & units", "smoothing smooth average averaging vario netto damping filter seconds", fold = "display"),
    SettingHit("Arrival glide ratio", "Glide & landing", "arrival glide ratio goal takeoff line reach", fold = "glide"),
    SettingHit("Glide ratio averaging", "Glide & landing", "l/d glide average touchdown", fold = "glide"),
    SettingHit("Landing zone (height, glide, satellite when low)", "Glide & landing", "landing rings low agl satellite", fold = "glide"),
    SettingHit("Side view", "Glide & landing", "terrain ahead side view hills", fold = "glide"),
    SettingHit("Auto zoom, wind arrow, height colours", "Map", "wind fixed badge zoom height colours shading", fold = "map"),
    SettingHit("MapTiler key (satellite map)", "Map", "satellite maptiler key api", fold = "map"),
    SettingHit("Lee side wind height", "Map", "lee red wind height shading", fold = "map"),
    SettingHit("Convergence shading", "Map", "convergence calm windy", fold = "map"),
    SettingHit("Layer opacity", "Map", "opacity transparency see through kk7 lee triggers landing convergence", fold = "map"),
    SettingHit("Live tracking, public map", "Pilots nearby & live tracking", "share position live link nearby public map retrieve", fold = "live"),
    SettingHit("SkyNav Buddies", "Pilots nearby & live tracking", "buddies pilots friends nearby list show map who", nav = "buddies"),
    SettingHit("SkyLines / FlyXC, LiveTrack24", "Pilots nearby & live tracking", "skylines flyxc livetrack24 lt24 tracking key puretrack", fold = "live"),
    SettingHit("Put banners and side view back (they can be moved)", "Display & units", "banner alert move drag position reset side view warning", fold = "display"),
    SettingHit("Flight archive: public, only me or off", "Flight archive", "archive keep flights history my flights air buddies compare replay server 2 years delete", fold = "arc"),
    SettingHit("Sign in on the computer (My flights)", "Flight archive", "laptop computer pc browser web sign in login qr code my flights link", fold = "arc"),
    SettingHit("Upload my tracklogs to server", "Flight archive", "upload send earlier flights igc archive server", fold = "arc"),
    SettingHit("Other pilots (OGN) everywhere (testing)", "Pilots nearby & live tracking", "ogn other pilots worldwide", fold = "live"),
    SettingHit("Other pilots in the simulator", "Simulator", "simulator demo pilots", fold = "sim"),
    SettingHit("Hide the simulator buttons (for screenshots)", "Simulator", "screenshot screen shot hide simulator buttons stop fast forward test clean", fold = "sim"),
    SettingHit("Spoken readout (🔊 button)", "Sound & voice", "speaker read out aloud audio alerts announce altitude values tiles speak choose parameters", fold = "sound"),
    SettingHit("Vario sound, volume, response", "Sound & voice", "beep sink tone audio smooth fast normal test sound", fold = "sound"),
    SettingHit("Voice commands, microphone, Zello", "Sound & voice", "mic speech zello ptt push to talk", fold = "sound"),
    SettingHit("Bluetooth button (selfie remote)", "Sound & voice", "remote shutter button bluetooth ptt hands-free", fold = "sound"),
    SettingHit("Offline speech (English)", "Sound & voice", "offline voice recognition", fold = "sound"),
    SettingHit("Thermal assistant, zoom, ding", "Thermalling", "bubble core thermalling zoom circling ding assistant", fold = "thermal"),
    SettingHit("RealTime Flight Simulator", "Simulator", "simulator simulate demo test fast forward try", fold = "sim"),
    SettingHit("Calibrate altitude", "GPS & altitude", "altitude elevation qnh launch calibrate", fold = "gps"),
    SettingHit("Turn off GPS & vario", "GPS & altitude", "battery gps off stop", fold = "gps"),
)

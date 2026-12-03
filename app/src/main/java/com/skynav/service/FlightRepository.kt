package com.skynav.service

import com.skynav.core.FlightData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A task moment worth a banner: a turnpoint tagged, the start, ESS or goal. */
data class TaskEvent(
    val kind: Kind, val name: String, val index: Int,
    val nextName: String?, val nextDistance: Double?, val speedSectionSec: Long?, val atMs: Long,
) { enum class Kind { TAGGED, STARTED, ESS, GOAL } }

/** One recorded track point, used to draw the climb-coloured track on the map. */
data class TrackPoint(val lat: Double, val lon: Double, val vario: Double)

/**
 * Process-wide live state shared between [FlightService] (writer) and the UI (reader).
 * A plain singleton keeps things simple and light – no DI framework needed.
 */
object FlightRepository {
    private val _data = MutableStateFlow(FlightData())
    val data: StateFlow<FlightData> = _data.asStateFlow()

    private val _track = MutableStateFlow<List<TrackPoint>>(emptyList())
    val track: StateFlow<List<TrackPoint>> = _track.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** Latest task event (for the banner); the UI shows it for a few seconds after [TaskEvent.atMs]. */
    private val _taskEvent = MutableStateFlow<TaskEvent?>(null)
    val taskEvent: StateFlow<TaskEvent?> = _taskEvent.asStateFlow()
    internal fun taskEvent(e: TaskEvent?) { _taskEvent.value = e }

    /** SkyNav pilots flying nearby (from the live server). */
    private val _buddies = MutableStateFlow<List<Buddy>>(emptyList())
    val buddies: StateFlow<List<Buddy>> = _buddies.asStateFlow()
    internal fun setBuddies(v: List<Buddy>) { _buddies.value = v }
    /** Other Pilots: paragliders and hang gliders on other apps or trackers (OGN) near you; short = PG / HG, glider = source. */
    private val _others = MutableStateFlow<List<Buddy>>(emptyList())
    val others: StateFlow<List<Buddy>> = _others.asStateFlow()
    internal fun setOthers(v: List<Buddy>) { _others.value = v }

    /** Air traffic (ADS-B) within 50 km, when its layer is on; and the current warning, if any. */
    private val _traffic = MutableStateFlow<List<com.skynav.core.Traffic>>(emptyList())
    val traffic: StateFlow<List<com.skynav.core.Traffic>> = _traffic.asStateFlow()
    internal fun setTraffic(v: List<com.skynav.core.Traffic>) { _traffic.value = v }
    /** Aircraft conflict (amber / red), with the advice and its predicted path. */
    private val _trafficAlert = MutableStateFlow<com.skynav.core.TrafficAlert.Conflict?>(null)
    val trafficAlert: StateFlow<com.skynav.core.TrafficAlert.Conflict?> = _trafficAlert.asStateFlow()
    internal fun setTrafficAlert(v: com.skynav.core.TrafficAlert.Conflict?) { _trafficAlert.value = v }
    /** Flight alert: the nearest aircraft within the chosen distance (5 km by default, any height), unless the pilot closed it; it closes by itself
     *  once that aircraft is farther. */
    private val _flightNear = MutableStateFlow<com.skynav.core.TrafficAlert.Alert?>(null)
    val flightNear: StateFlow<com.skynav.core.TrafficAlert.Alert?> = _flightNear.asStateFlow()
    internal fun setFlightNear(v: com.skynav.core.TrafficAlert.Alert?) { _flightNear.value = v }
    /** Aircraft whose flight alert the pilot closed (forgotten once they are farther than that). */
    val flightDismissed: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    fun dismissFlight(id: String) { flightDismissed += id; if (_flightNear.value?.t?.id == id) _flightNear.value = null }
    /** Live thermals from SkyNav pilots nearby (golden dots on the map). */
    private val _liveThermals = MutableStateFlow<List<com.skynav.core.LiveThermals.Dot>>(emptyList())
    val liveThermals: StateFlow<List<com.skynav.core.LiveThermals.Dot>> = _liveThermals.asStateFlow()
    // other pilots' thermals (from the server or the demo) and your own, shown together
    private var otherThermals = emptyList<com.skynav.core.LiveThermals.Dot>()
    private var ownThermals = emptyList<com.skynav.core.LiveThermals.Dot>()
    internal fun setLiveThermals(v: List<com.skynav.core.LiveThermals.Dot>) { otherThermals = v; _liveThermals.value = v + ownThermals }
    /** Your own thermals of the last 2 hours: the server doesn't send them back to you. */
    internal fun setOwnThermals(v: List<com.skynav.core.LiveThermals.Dot>) { ownThermals = v; _liveThermals.value = otherThermals + v }

    /** Which pilots nearby to show, and whose live position "Go to" follows (Where is …). */
    data class BuddyFilter(val onlyChosen: Boolean = false, val chosen: Set<String> = emptySet(), val follow: String? = null,
                           /** what the label next to each pilot shows */
                           val showAlt: Boolean = true, val showVario: Boolean = false)
    private val _buddyFilter = MutableStateFlow(BuddyFilter())
    val buddyFilter: StateFlow<BuddyFilter> = _buddyFilter.asStateFlow()
    fun setBuddyFilter(f: BuddyFilter) { _buddyFilter.value = f }

    /** Landing detected: ask the pilot "Has your flight ended?" */
    private val _landingPrompt = MutableStateFlow(false)
    val landingPrompt: StateFlow<Boolean> = _landingPrompt.asStateFlow()
    internal fun setLandingPrompt(v: Boolean) { _landingPrompt.value = v }

    private val _hasBarometer = MutableStateFlow<Boolean?>(null)
    val hasBarometer: StateFlow<Boolean?> = _hasBarometer.asStateFlow()

    internal fun publish(d: FlightData) { _data.value = d }
    internal fun setRunning(r: Boolean) { _running.value = r }
    internal fun setBarometer(b: Boolean) { _hasBarometer.value = b }

    internal fun addTrackPoint(p: TrackPoint) {
        val cur = _track.value
        // Thin out very long flights to keep map rendering cheap (keep every point of the last hour).
        _track.value = if (cur.size > 12_000) cur.filterIndexed { i, _ -> i % 2 == 0 || i > cur.size - 3600 } + p
        else cur + p
    }

    /** A simulated demo flight is running (nothing is recorded). */
    private val _demo = MutableStateFlow(false)
    val demo: StateFlow<Boolean> = _demo.asStateFlow()
    internal fun setDemo(v: Boolean) { _demo.value = v }

    internal fun clearTrack() { _track.value = emptyList() }
}

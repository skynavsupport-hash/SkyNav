package com.skynav.core

/**
 * Air traffic warnings, as the Android app's FlightService.trafficCheck does them, in shared code:
 *  - flight alert: the nearest aircraft within [Settings.flightAlertKm] (any height), for the dashed line and banner;
 *  - conflict: red (inside the red zone soon) or amber, with an avoidance advice, only while flying;
 *  - what to say and when to sound: red → alarm every 4 s and the words again after 20 s or when it changes;
 *    amber → one beep and "Traffic. …" once a minute per aircraft; "Clear of traffic." after a red one.
 * Call [check] with every fix; the app plays the sounds and speaks the words in the [Result].
 */
class TrafficWatch {
    data class Settings(
        val flightAlert: Boolean = true,
        val flightAlertKm: Int = 5,
        val red: Boolean = true,
        val amber: Boolean = true,
        val redM: Double = 500.0,
        val amberM: Double = 1000.0,
    )

    data class Result(
        /** Nearest aircraft of the flight alert, or null. */
        val near: TrafficAlert.Alert?,
        /** The conflict to show, or null. */
        val conflict: TrafficAlert.Conflict?,
        /** Words to speak now (always, even with voice announcements off), or null. */
        val say: String?,
        /** Red: sound the alarm (and vibrate) now. */
        val alarm: Boolean,
        /** Amber: one short beep now. */
        val beep: Boolean,
    )

    private val dismissed = HashSet<String>()
    private var conflictId: String? = null
    private var conflictLevel = 0
    private var conflictAdvice: TrafficAlert.Advice? = null
    private var conflictToneMs = 0L
    private val said = HashMap<String, Long>()

    /** The pilot closed the flight alert for this aircraft: it comes back once it has been further than the alert distance. */
    fun dismiss(id: String) { dismissed += id }

    fun check(list: List<Traffic>, d: FlightData, s: Settings, nowMs: Long = currentTimeMillis()): Result {
        val nearM = s.flightAlertKm * 1000.0
        val near = if (list.isEmpty() || !s.flightAlert || !d.hasFix) null else {
            dismissed.retainAll { id -> list.any { t -> t.id == id &&
                TrafficAlert.movedOn(t).let { (la, lo) -> Geo.distance(d.lat, d.lon, la, lo) } <= nearM } }
            TrafficAlert.nearest(list, d.lat, d.lon, d.altitude, d.track, dismissed.toSet(), nearM)
        }
        if (list.isEmpty() || d.phase != FlightPhase.FLYING || (!s.red && !s.amber)) return over(near)
        // red off: a red one is shown as amber (no alarm); amber off: only red ones
        val c = TrafficAlert.conflict(list, d.lat, d.lon, d.altitude, d.track, d.groundSpeed, d.varioShown, s.redM, s.amberM)
            ?.let { if (it.level == 2 && !s.red) it.copy(level = 1, cross = emptyList()) else it }
            ?.takeIf { it.level == 2 || s.amber }
            ?: return over(near)
        val a = c.alert
        val isNew = a.t.id != conflictId || c.level > conflictLevel
        val newAdvice = c.advice != conflictAdvice
        conflictId = a.t.id; conflictLevel = c.level; conflictAdvice = c.advice
        val words = words(c)
        var say: String? = null; var alarm = false; var beep = false
        if (c.level == 2) {
            if (nowMs - conflictToneMs >= 4000) { conflictToneMs = nowMs; alarm = true }
            if (isNew || newAdvice || nowMs - (said[a.t.id] ?: 0L) >= 20_000) { said[a.t.id] = nowMs; say = words }
        } else if (isNew && nowMs - (said[a.t.id] ?: 0L) >= 60_000) {
            said[a.t.id] = nowMs; beep = true; say = "Traffic. $words"
        }
        return Result(near, c, say, alarm, beep)
    }

    /** No conflict (any more): "Clear of traffic." after a red one. */
    private fun over(near: TrafficAlert.Alert?): Result {
        val wasRed = conflictLevel == 2
        conflictId = null; conflictLevel = 0; conflictAdvice = null
        return Result(near, null, if (wasRed) "Clear of traffic." else null, alarm = false, beep = false)
    }

    companion object {
        /** "Aircraft, 2 o'clock, 800 metres, 150 metres above. Turn right." in the chosen height unit. */
        fun words(c: TrafficAlert.Conflict): String {
            val a = c.alert
            val what = if (a.t.kind == 'H') "Helicopter" else "Aircraft"
            val word = if (Units.alt == AltUnit.M) "metres" else "feet"
            val h = { m: Double -> (KMath.round(m * Units.alt.factor / 10.0) * 10).toString() }
            val height = when { a.dz > 50 -> "${h(a.dz.toDouble())} $word above"; a.dz < -50 -> "${h(-a.dz.toDouble())} $word below"; else -> "same height" }
            val dist = if (a.distM < 1000) "${KMath.round(a.distM / 100.0) * 100} metres" else fmt("%.1f kilometres", a.distM / 1000)
            return "$what, ${a.clock} o'clock, $dist, $height." + (c.advice?.let { " ${it.say}." } ?: "")
        }
    }
}

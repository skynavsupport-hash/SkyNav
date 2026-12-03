package com.skynav.core

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The RealTime Flight Simulator's set-up and its simulated pilots, as Android's FlightService does it, in shared code
 * for the iPhone app: with a task selected it flies the task (from its takeoff, through the start, turnpoints, ESS and
 * goal), else a small FAI triangle from here; both end with a landing. Simulated pilots fly around you as SkyNav
 * Buddies and report the thermals they find as live thermals.
 */
class DemoFlight(task: Task?, hereLat: Double?, hereLon: Double?, hereAlt: Double?, private val ground: GroundElevation?, pilots: Int) {
    val lat: Double; val lon: Double; val startAlt: Double; val ground0: Double
    val sim: ThermalSim
    init {
        val t = task?.takeIf { it.points.size >= 2 }
        val from = t?.points?.first()?.waypoint
        lat = from?.lat ?: hereLat ?: 32.0527    // Bir-Billing launch if there's no position yet
        lon = from?.lon ?: hereLon ?: 76.7166
        ground0 = ground?.at(lat, lon) ?: from?.elevation?.takeIf { it > 0 } ?: if (hereAlt != null && from == null) hereAlt else 2400.0
        startAlt = ground0 + 600.0
        val route = t?.let { tk ->
            tk.points.mapIndexedNotNull { i, p ->
                when {
                    i == 0 && p.type == TpType.TAKEOFF -> null
                    // a start you leave: just head on (leaving it is the start); one you enter: into it
                    i == tk.sssIndex && tk.sssDirection == SssDirection.EXIT && Geo.distance(lat, lon, p.waypoint.lat, p.waypoint.lon) < p.radius -> null
                    else -> Triple(p.waypoint.lat, p.waypoint.lon, (p.radius * 0.7).coerceAtLeast(150.0))
                }
            }
        }
        sim = ThermalSim(lat, lon, startAlt, tour = true, ground0 = ground0, groundAt = { la, lo -> ground?.at(la, lo) }, route = route)
    }

    /** The demo clock's start: 30 s before the task's start gate if it has one (so you see the countdown), else now. */
    fun baseMs(task: Task?, nowMs: Long): Long {
        val g = task?.startGates?.firstOrNull() ?: return nowMs
        val today = nowMs - nowMs % 86_400_000L + g * 1000L
        return (if (today - 30_000 >= nowMs) today else today + 86_400_000L) - 30_000
    }

    /** A fix of the simulated glider. */
    fun fix(st: ThermalSim.State, timeMs: Long): Fix = Fix(timeMs, st.lat, st.lon, st.altitude, st.altitude, null, st.groundSpeed, st.track, 3f)
    /** The air pressure at the simulated height (the vario follows it). */
    fun pressure(altitude: Double): Double = Barometer.ISA_HPA * (1 - altitude / 44330.0).pow(5.255)

    // ---- simulated pilots around you
    private class Mate(val id: String, val name: String, val glider: String, val sim: ThermalSim) {
        var st: ThermalSim.State? = null; var circleFrom = 0L; var circleAlt = 0.0
    }
    private class Th(var lat: Double, var lon: Double, var avg: Double, var alt: Int, var top: Int, var last: Long, val who: MutableSet<String>)
    private val mates: List<Mate>
    private val thermals = ArrayList<Th>()
    init {
        val names = listOf("Rohit Kawalay", "Mangesh Rao", "Priya Shah", "Arjun Mehta", "Sameer Joshi", "Neha Kulkarni",
            "Vikram Patil", "Anita Desai", "Karan Singh", "Tenzin Dorje")
        val gliders = listOf("Ozone Alpina 5", "Advance Sigma 11", "Gin Bonanza 3", "Niviuk Artik R", "Ozone Rush 6")
        val r = JRandom(11)
        mates = (0 until pilots.coerceIn(0, 10)).map { i ->
            val dE = (r.nextDouble() - 0.5) * 4000; val dN = (r.nextDouble() - 0.5) * 4000
            val la = lat + dN / 111320.0; val lo = lon + dE / (111320.0 * cos(KMath.toRadians(lat)))
            Mate("demo$i", names[i % names.size], gliders[i % gliders.size], ThermalSim(la, lo, startAlt + (r.nextDouble() - 0.5) * 500, seed = 100L + i))
        }
    }

    /** Once a simulated second: move the pilots, note their thermals (45 s or more climbing). */
    fun stepPilots(nowMs: Long) {
        for (m in mates) {
            var st = m.st
            repeat(10) { st = m.sim.step(0.1) }
            val s = st ?: continue
            m.st = s
            if (s.circling) {
                if (m.circleFrom == 0L) { m.circleFrom = nowMs; m.circleAlt = s.altitude }
                val secs = (nowMs - m.circleFrom) / 1000.0
                val avg = (s.altitude - m.circleAlt) / secs.coerceAtLeast(1.0)
                if (secs >= 45 && avg >= 0.5) {
                    val near = thermals.firstOrNull { Geo.distance(it.lat, it.lon, s.lat, s.lon) < 300 }
                    if (near == null) thermals.add(Th(s.lat, s.lon, avg, s.altitude.toInt(), s.altitude.toInt(), nowMs, mutableSetOf(m.id)))
                    else { near.avg = avg; near.top = maxOf(near.top, s.altitude.toInt()); near.last = nowMs; near.who.add(m.id) }
                }
            } else m.circleFrom = 0L
        }
    }
    fun pilots(): List<LivePilot> = mates.mapNotNull { m -> m.st?.let { s ->
        LivePilot(m.id, m.name, m.glider, s.lat, s.lon, s.altitude.toInt(), KMath.round(s.vario * 10) / 10.0, s.track.toInt(), 0) } }
    fun liveThermals(nowMs: Long): List<LiveThermals.Dot> = thermals.map { t ->
        LiveThermals.Dot(t.lat, t.lon, KMath.round(t.avg * 10) / 10.0, t.alt, t.top, (nowMs - t.last) / 1000, t.who.size) }

    // ---- test aircraft (✈ test): 1 head-on, 2 passing 800 m to your right, 3 from your left coming down
    private class Plane(val lat: Double, val lon: Double, val alt: Double, val trk: Double, val ms: Double, val vr: Double, val t0: Long)
    private var plane: Plane? = null
    private var case = 0
    /** The next test case; its name for the pilot. */
    fun spawnTestPlane(d: FlightData): String {
        val tr = KMath.toRadians(d.track); val cosLat = cos(KMath.toRadians(d.lat))
        fun at(fwd: Double, right: Double): Pair<Double, Double> {
            val n = fwd * cos(tr) - right * sin(tr); val e = fwd * sin(tr) + right * cos(tr)
            return (d.lat + n / 111_320.0) to (d.lon + e / (111_320.0 * cosLat))
        }
        val back = (d.track + 180) % 360
        case = case % 3 + 1
        plane = when (case) {
            1 -> at(4000.0, 0.0).let { (la, lo) -> Plane(la, lo, d.altitude, back, 50.0, 0.0, d.timeMs) }
            2 -> at(4000.0, 800.0).let { (la, lo) -> Plane(la, lo, d.altitude, back, 50.0, 0.0, d.timeMs) }
            else -> at(d.groundSpeed * 80, -5000.0).let { (la, lo) -> Plane(la, lo, d.altitude + 600, (d.track + 90) % 360, 5000.0 / 80, -600.0 / 80, d.timeMs) }
        }
        return when (case) { 1 -> "Test aircraft: head-on"; 2 -> "Test aircraft: passing 800 m to your right"; else -> "Test aircraft: from the left, coming down" }
    }
    /** The aircraft list with the test one where it is now (simulator time); it's gone after 4 minutes. */
    fun withTestPlane(list: List<Traffic>, d: FlightData): List<Traffic> {
        val p = plane ?: return list
        val s = (d.timeMs - p.t0) / 1000.0
        if (s > 240 || s < 0) { plane = null; return list.filter { it.id != "test" } }
        val r = KMath.toRadians(p.trk); val dist = p.ms * s
        val t = Traffic("test", "TEST", "C172", 'A', p.lat + dist * cos(r) / 111_320.0,
            p.lon + dist * sin(r) / (111_320.0 * cos(KMath.toRadians(p.lat))), (p.alt + p.vr * s).toInt(), p.vr, (p.ms * 3.6).toInt(), p.trk.toInt(), 0)
        return list.filter { it.id != "test" } + t
    }
    val hasTestPlane: Boolean get() = plane != null
}

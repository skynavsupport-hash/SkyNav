package com.skynav.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The Convergence and Thermal triggers layers' data, shared so the iPhone draws them as Android does (Android's
 * ConvergenceStore.Grid and NavLayers' JSON): the forecast 10 m wind on an 11 × 11 grid (Open-Meteo, ECMWF IFS) with
 * its calm wash, meeting lines and wind arrows; lines where pilots' measured winds meet; and where live thermals start.
 */
object ConvergenceMap {
    const val N = 11
    const val STEP_M = 5000.0
    private const val PAD = 3
    private val STEPS = doubleArrayOf(5000.0, 7500.0, 10_000.0, 15_000.0, 20_000.0)

    /** The grid spacing for a screen reaching [halfViewM] from its middle to its corners. */
    fun stepFor(halfViewM: Double): Double = STEPS.firstOrNull { 5 * it >= halfViewM } ?: STEPS.last()

    /** The grid's middle: a lattice of half a step, so nearby places share a grid. */
    fun centreLat(lat: Double, stepM: Double): Double { val s = stepM / 2 / 111_195.0; return KMath.round(lat / s) * s }
    fun centreLon(lat: Double, lon: Double, stepM: Double): Double { val s = stepM / 2 / (111_195.0 * cos(KMath.toRadians(lat))); return KMath.round(lon / s) * s }

    private fun lats(lat: Double, stepM: Double) = DoubleArray(N) { lat + (it - N / 2) * stepM / 111_195.0 }
    private fun lons(lat: Double, lon: Double, stepM: Double) = DoubleArray(N) { lon + (it - N / 2) * stepM / (111_195.0 * cos(KMath.toRadians(lat))) }

    /** Open-Meteo for all 121 points (the hour before now and the next 12); [ecmwf]: ECMWF IFS 9 km as on Windy. */
    fun url(lat: Double, lon: Double, stepM: Double, ecmwf: Boolean): String {
        val la = lats(lat, stepM); val lo = lons(lat, lon, stepM)
        val qLat = ArrayList<String>(); val qLon = ArrayList<String>()
        for (r in 0 until N) for (c in 0 until N) { qLat += fmt("%.4f", la[r]); qLon += fmt("%.4f", lo[c]) }
        return "https://api.open-meteo.com/v1/forecast?latitude=${qLat.joinToString(",")}&longitude=${qLon.joinToString(",")}" +
            "&hourly=wind_speed_10m,wind_direction_10m&wind_speed_unit=ms&past_hours=1&forecast_hours=12&timeformat=unixtime&timezone=GMT" +
            if (ecmwf) "&models=ecmwf_ifs" else ""
    }

    /** The answer as a grid, or null. */
    fun parse(text: String, lat: Double, lon: Double, stepM: Double, nowMs: Long): Grid? = runCatching {
        val locs = Json.parse(text).arr()
        if (locs.size != N * N) return null
        val times = locs[0].obj()["hourly"].obj()["time"].arr().map { ((it.dbl() ?: 0.0) * 1000).toLong() }.toLongArray()
        val east = Array(times.size) { Array(N) { DoubleArray(N) { Double.NaN } } }
        val north = Array(times.size) { Array(N) { DoubleArray(N) { Double.NaN } } }
        locs.forEachIndexed { k, o ->
            val h = o.obj()["hourly"].obj()
            val sp = h["wind_speed_10m"].arr(); val dr = h["wind_direction_10m"].arr()
            for (t in times.indices) {
                val s = sp.getOrNull(t)?.dbl() ?: continue; val d = dr.getOrNull(t)?.dbl() ?: continue
                val a = KMath.toRadians(d)
                east[t][k / N][k % N] = -s * sin(a); north[t][k / N][k % N] = -s * cos(a)
            }
        }
        Grid(lats(lat, stepM), lons(lat, lon, stepM), times, east, north, nowMs, stepM)
    }.getOrNull()

    class Grid(val lats: DoubleArray, val lons: DoubleArray, val times: LongArray,
               val east: Array<Array<DoubleArray>>, val north: Array<Array<DoubleArray>>, val fetchedMs: Long, val stepM: Double) {
        val cLat get() = lats[lats.size / 2]; val cLon get() = lons[lons.size / 2]
        private fun mixAt(nowMs: Long): Pair<Array<DoubleArray>, Array<DoubleArray>>? {
            if (times.isEmpty()) return null
            var i = 0; while (i + 1 < times.size && times[i + 1] <= nowMs) i++
            val j = minOf(i + 1, times.size - 1)
            val u = if (times[j] > times[i]) ((nowMs - times[i]).toDouble() / (times[j] - times[i])).coerceIn(0.0, 1.0) else 0.0
            val mix = { a: Array<Array<DoubleArray>> -> Array(lats.size) { r -> DoubleArray(lons.size) { c -> a[i][r][c] * (1 - u) + a[j][r][c] * u } } }
            return mix(east) to mix(north)
        }
        fun windsAt(nowMs: Long): List<DoubleArray> {
            val (e, n) = mixAt(nowMs) ?: return emptyList()
            val out = ArrayList<DoubleArray>()
            for (r in lats.indices) for (c in lons.indices) if (!e[r][c].isNaN() && !n[r][c].isNaN()) out += doubleArrayOf(lats[r], lons[c], e[r][c], n[r][c])
            return out
        }
        fun calmAt(nowMs: Long, relative: Boolean): List<DoubleArray> {
            val k = (4 * stepM / STEP_M).toInt().coerceIn(4, 5)
            val (e, n) = mixAt(nowMs) ?: return emptyList()
            val P = PAD; val R = lats.size; val C = lons.size
            val dLat = lats[1] - lats[0]; val dLon = lons[1] - lons[0]
            val la = DoubleArray(R + 2 * P) { lats[0] + (it - P) * dLat }
            val lo = DoubleArray(C + 2 * P) { lons[0] + (it - P) * dLon }
            fun pad(m: Array<DoubleArray>) = Array(R + 2 * P) { r -> DoubleArray(C + 2 * P) { c -> m[(r - P).coerceIn(0, R - 1)][(c - P).coerceIn(0, C - 1)] } }
            return Convergence.calmWash(la, lo, pad(e), pad(n), k = k, relative = relative, feather = P.toDouble() / (R - 1 + 2 * P))
        }
        fun linesAt(nowMs: Long): List<Convergence.Seg> { val (e, n) = mixAt(nowMs) ?: return emptyList(); return Convergence.gridFronts(lats, lons, e, n) }

        /** The forecast part as GeoJSON for the map (Android's convergenceCellsJson). */
        fun json(nowMs: Long, calmAll: Boolean): String {
            val calm = calmAt(nowMs, !calmAll)
            return cellsJson(calm, windsAt(nowMs), linesAt(nowMs), calm.isEmpty())
        }
        /** Usable for (lat, lon) and [stepM]: under 3 h old, as wide as wanted (up to twice), its middle within a step. */
        fun suits(lat: Double, lon: Double, stepM: Double, nowMs: Long): Boolean =
            nowMs - fetchedMs < 3 * 3600_000L && this.stepM >= stepM && this.stepM <= stepM * 2 && Geo.distance(cLat, cLon, lat, lon) < minOf(this.stepM, stepM)
    }

    private fun coord(sb: StringBuilder, lat: Double, lon: Double) = MapOverlays.coord(sb, lat, lon)

    fun cellsJson(calm: List<DoubleArray>, winds: List<DoubleArray>, lines: List<Convergence.Seg>, rings: Boolean): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        lines.forEach { l ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"fline","c":${l.strength}},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, l.aLat, l.aLon); sb.append(','); coord(sb, l.bLat, l.bLon); sb.append("]}}")
        }
        winds.forEach { w ->
            val sp = hypot(w[2], w[3])
            if (sp < Convergence.CALM) {
                if (!rings) return@forEach
                if (!first) sb.append(','); first = false
                sb.append("""{"type":"Feature","properties":{"k":"calm"},"geometry":{"type":"Point","coordinates":""")
                coord(sb, w[0], w[1]); sb.append("}}"); return@forEach
            }
            if (!first) sb.append(','); first = false
            val towards = (KMath.toDegrees(atan2(w[2], w[3])) + 360) % 360
            sb.append("""{"type":"Feature","properties":{"k":"arrow","r":${fmt("%.0f", towards)},"s":${fmt("%.1f", sp)}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, w[0], w[1]); sb.append("}}")
        }
        calm.forEach { c ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"calm-cell","c":${fmt("%.2f", c[4])},"f":${fmt("%.2f", c.getOrElse(5) { 1.0 })}},"geometry":{"type":"Polygon","coordinates":[[""")
            coord(sb, c[0] - c[2], c[1] - c[3]); sb.append(','); coord(sb, c[0] - c[2], c[1] + c[3]); sb.append(',')
            coord(sb, c[0] + c[2], c[1] + c[3]); sb.append(','); coord(sb, c[0] + c[2], c[1] - c[3]); sb.append(',')
            coord(sb, c[0] - c[2], c[1] - c[3]); sb.append("]]}}")
        }
        return sb.append("]}").toString()
    }

    /** Where measured winds meet: yours and the reporting pilots' of live thermals (head-on lines, as Android). */
    fun pilotLinesJson(d: FlightData, thermals: List<LiveThermals.Dot>, ground: GroundElevation?): String {
        val obs = ArrayList<Convergence.Obs>()
        fun agl(la: Double, lo: Double, alt: Double) = ground?.at(la, lo)?.let { alt - it }
        d.wind?.takeIf { d.hasFix }?.let { w ->
            val age = if (w.atMs > 0) ((d.timeMs - w.atMs) / 1000).coerceAtLeast(0) else 0
            val alt = if (w.altitude > 0) w.altitude else d.altitude
            obs += Convergence.Obs(d.lat, d.lon, alt, w.east, w.north, age, agl(d.lat, d.lon, alt))
        }
        thermals.forEach { t -> val we = t.windE; val wn = t.windN
            if (we != null && wn != null) obs += Convergence.Obs(t.lat, t.lon, t.alt.toDouble(), we, wn, t.ageS, agl(t.lat, t.lon, t.alt.toDouble())) }
        val lines = Convergence.fromWinds(obs)
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        lines.forEach { l ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"line","c":${l.strength}},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, l.aLat, l.aLon); sb.append(','); coord(sb, l.bLat, l.bLon); sb.append("]}}")
            sb.append(""",{"type":"Feature","properties":{"k":"pair"},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, l.from.lat, l.from.lon); sb.append(','); coord(sb, l.to.lat, l.to.lon); sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /**
     * Thermal triggers: where each live thermal starts on the ground and a line up to its dot as drawn ([d]'s height).
     * [byHeight]: worked out height by height with the forecast wind profile ([forecast]) at the time it was reported.
     */
    fun triggersJson(list: List<LiveThermals.Dot>, d: FlightData, ground: GroundElevation?, byHeight: Boolean, forecast: Forecast?, nowMs: Long): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        list.forEachIndexed { i, t ->
            val g = ground?.at(t.lat, t.lon)
            val trig = if (!byHeight) LiveThermals.trigger(t, g) else {
                val when0 = nowMs - t.ageS * 1000
                LiveThermals.triggerByHeight(t, g, { h ->
                    forecast?.takeIf { it.covers(t.lat, t.lon) }?.at(when0, h)?.let { f ->
                        val kmh = f.windKmh; val from = f.windFrom
                        if (kmh == null || from == null) null
                        else Wind(-kmh / 3.6 * sin(KMath.toRadians(from)), -kmh / 3.6 * cos(KMath.toRadians(from)), 2)
                    } })
            } ?: return@forEachIndexed
            val at = if (d.hasFix) LiveThermals.coreAt(t, g, d.wind, d.altitude)?.takeIf { it.shift > 0 }?.let { it.lat to it.lon } else null
            val dot = at ?: (t.lat to t.lon)
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"i":$i,"age":${t.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, trig.first, trig.second); sb.append("}},")
            sb.append("""{"type":"Feature","properties":{"i":$i},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, trig.first, trig.second); sb.append(','); coord(sb, dot.first, dot.second); sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /** Outlines of areas saved for flying without signal: south, west, north, east and a name for each. */
    fun offlineJson(south: List<Double>, west: List<Double>, north: List<Double>, east: List<Double>, names: List<String>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        for (i in names.indices) {
            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","properties":{"name":""").append(MapOverlays.q(names[i])).append("""},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, south[i], west[i]); sb.append(','); coord(sb, north[i], west[i]); sb.append(',')
            coord(sb, north[i], east[i]); sb.append(','); coord(sb, south[i], east[i]); sb.append(','); coord(sb, south[i], west[i])
            sb.append("]}}")
        }
        return sb.append("]}").toString()
    }
}

package com.skynav.core

import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** The GeoJSON builders exactly as they were in the Android app's ui/fly/NavLayers.kt, before they moved to MapOverlays. */
object OrigNavLayers {
    fun airspaceJson(list: List<Airspace>, lat: Double, lon: Double, radiusM: Double = 150_000.0): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        for (a in list) {
            if (!a.isNear(lat, lon, radiusM)) continue
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"c":""").append(q(a.cls))
                .append(""","name":""").append(q(a.name)).append("""},"geometry":{"type":"Polygon","coordinates":[[""")
            a.polygon.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
            coord(sb.append(','), a.polygon[0].first, a.polygon[0].second)
            sb.append("]]}}")
        }
        return sb.append("]}").toString()
    }

    fun cylindersJson(task: Task?, state: TaskState): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        task?.points?.forEachIndexed { i, tp ->
            if (i > 0) sb.append(',')
            val isNext = state.active && i == state.nextIndex && !state.goalReached
            val c = tp.waypoint
            val isGoalLine = i == task!!.goalIndex && task.goalType == com.skynav.core.GoalType.LINE && i > 0
            // The goal line is a real line (a flat polygon gets dropped by the map's tiler); the
            // cylinders' line layer draws it, the fill layer ignores it.
            val n = if (isNext) 1 else if (i in state.skipped) 2 else 0
            sb.append("""{"type":"Feature","properties":{"n":$n},"geometry":{"type":""")
                .append(if (isGoalLine) "\"LineString\",\"coordinates\":[" else "\"Polygon\",\"coordinates\":[[")
            val r = tp.radius.coerceAtLeast(50.0)
            // point at distance d (m) and bearing b (deg) from the turnpoint
            fun at(d: Double, b: Double) {
                val br = Math.toRadians(b)
                val la = c.lat + Math.toDegrees(d * cos(br) / Geo.EARTH_RADIUS_M)
                val lo = c.lon + Math.toDegrees(d * sin(br) / (Geo.EARTH_RADIUS_M * cos(Math.toRadians(c.lat))))
                coord(sb, la, lo)
            }
            val axis = if (tp.shape == com.skynav.core.TpShape.SECTOR) task!!.sectorAxis(i) else null
            when {
                isGoalLine -> {
                    // Goal line: exactly the finish line, through the goal point at right angles to the
                    // last leg, 2 × radius long (a flat ring, so its outline draws as one single line)
                    val prev = task!!.goalLineFrom()   // skips an ESS at the goal itself
                    val leg = Geo.bearing(prev.lat, prev.lon, c.lat, c.lon)
                    at(r, leg - 90); sb.append(','); at(0.0, 0.0); sb.append(','); at(r, leg + 90)
                }
                axis != null -> {
                    // FAI 90° sector: from the turnpoint out to the radius, ±45° about its axis
                    at(0.0, 0.0)
                    for (k in 0..45) { sb.append(','); at(r, axis - 45 + 2.0 * k) }
                    sb.append(','); at(0.0, 0.0)
                }
                else -> for (k in 0..180) { if (k > 0) sb.append(','); at(r, 360.0 * k / 180) }
            }
            sb.append(if (isGoalLine) "]}}" else "]]}}")
        }
        return sb.append("]}").toString()
    }

    fun routeJson(task: Task?, ahead: List<com.skynav.core.TaskGeometry.P>? = null): String {
        val pts = ArrayList<Pair<Double, Double>>()
        if (!ahead.isNullOrEmpty()) ahead.forEach { pts += it.lat to it.lon }
        else if (task != null && task.points.size >= 2) {
            com.skynav.core.TaskGeometry.optimize(task, null, null, 0).forEach { pts += it.lat to it.lon }
        }
        if (pts.size < 2) return """{"type":"FeatureCollection","features":[]}"""
        val sb = StringBuilder("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        pts.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
        return sb.append("]}}").toString()
    }

    fun faiJson(f: com.skynav.core.FaiState): String {
        if (!f.active) return """{"type":"FeatureCollection","features":[]}"""
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        val parts = ArrayList<String>()
        for (poly in f.sectors) {
            val p = StringBuilder("""{"type":"Feature","properties":{"k":"sector"},"geometry":{"type":"Polygon","coordinates":[[""")
            poly.forEachIndexed { k, (la, lo) -> if (k > 0) p.append(','); coord(p, la, lo) }
            p.append(','); coord(p, poly[0].first, poly[0].second)
            parts += p.append("]]}}").toString()
        }
        fun ring(kind: String, pts: List<Pair<Double, Double>>, closed: Boolean) {
            if (pts.size < 2) return
            val p = StringBuilder("""{"type":"Feature","properties":{"k":"$kind"},"geometry":{"type":"LineString","coordinates":[""")
            pts.forEachIndexed { k, (la, lo) -> if (k > 0) p.append(','); coord(p, la, lo) }
            if (closed) { p.append(','); coord(p, pts[0].first, pts[0].second) }
            parts += p.append("]}}").toString()
        }
        for ((km, pts) in f.rings) if (pts.size >= 2) {
            val p = StringBuilder("""{"type":"Feature","properties":{"k":"ring","label":"$km km"},"geometry":{"type":"LineString","coordinates":[""")
            pts.forEachIndexed { k, (la, lo) -> if (k > 0) p.append(','); coord(p, la, lo) }
            parts += p.append("]}}").toString()
        }
        ring("best", f.best, closed = true)
        ring("cand", f.candidate, closed = true)
        if (f.candidate.isNotEmpty()) {
            val p = StringBuilder("""{"type":"Feature","properties":{"k":"close"},"geometry":{"type":"Point","coordinates":""")
            coord(p, f.closeLat, f.closeLon)
            parts += p.append("}}").toString()
        }
        return sb.append(parts.joinToString(",")).append("]}").toString()
    }

    fun nextLegJson(state: TaskState, lat: Double?, lon: Double?): String {
        val first = state.route.firstOrNull()
        if (!state.active || state.goalReached || first == null || lat == null || lon == null)
            return """{"type":"FeatureCollection","features":[]}"""
        val sb = StringBuilder("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        coord(sb, lat, lon).append(','); coord(sb, first.lat, first.lon)
        return sb.append("]}}").toString()
    }

    fun startJson(task: Task?, open: Boolean?): String {
        val sss = task?.sssIndex ?: -1
        if (task == null || sss < 0 || open == null) return """{"type":"FeatureCollection","features":[]}"""
        val tp = task.points[sss]
        val sb = StringBuilder("""{"type":"Feature","properties":{"open":${if (open) 1 else 0},"label":"${if (open) "OPEN" else "CLOSED"}"},""")
            .append(""""geometry":{"type":"LineString","coordinates":[""")
        val c = tp.waypoint
        val r = tp.radius.coerceAtLeast(50.0)
        for (k in 0..180) {
            val a = 2 * Math.PI * k / 180
            val la = c.lat + Math.toDegrees(r * cos(a) / Geo.EARTH_RADIUS_M)
            val lo = c.lon + Math.toDegrees(r * sin(a) / (Geo.EARTH_RADIUS_M * cos(Math.toRadians(c.lat))))
            if (k > 0) sb.append(','); coord(sb, la, lo)
        }
        return sb.append("]}}").toString()
    }

    fun homeJson(toLat: Double, toLon: Double, lat: Double, lon: Double, reachable: Boolean): String {
        val ok = if (reachable) 1 else 0
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"k":"pt","ok":$ok},"geometry":{"type":"Point","coordinates":""")
        coord(sb, toLat, toLon)
        sb.append("""}},{"type":"Feature","properties":{"k":"ln","ok":$ok},"geometry":{"type":"LineString","coordinates":[""")
        coord(sb, lat, lon); sb.append(','); coord(sb, toLat, toLon)
        return sb.append("]}}]}").toString()
    }

    fun gotoJson(name: String, lat: Double, lon: Double, fromLat: Double, fromLon: Double, hasFix: Boolean): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"k":"pt","name":""")
            .append(q(name)).append("""},"geometry":{"type":"Point","coordinates":""")
        coord(sb, lat, lon)
        sb.append("}}")
        if (hasFix) {
            sb.append(""",{"type":"Feature","properties":{"k":"ln"},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, fromLat, fromLon); sb.append(','); coord(sb, lat, lon)
            sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    fun waypointsJson(list: List<Waypoint>, lat: Double, lon: Double, radiusM: Double = 100_000.0): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        for (w in list) {
            if (lat != 0.0 && Geo.distance(lat, lon, w.lat, w.lon) > radiusM) continue
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"name":""").append(q(w.name))
                .append(""","land":${w.isLanding}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, w.lat, w.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    fun coord(sb: StringBuilder, lat: Double, lon: Double): StringBuilder =
        sb.append('[').append(String.format(Locale.US, "%.6f,%.6f", lon, lat)).append(']')
    fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
    private val BUDDY_COLORS = listOf("#e6194b", "#4363d8", "#2e9e4f", "#911eb4", "#0097a7", "#f032e6", "#800000", "#000075", "#469990", "#c2185b")
    fun buddyColor(id: String): String = BUDDY_COLORS[Math.floorMod(id.hashCode(), BUDDY_COLORS.size)]

    fun liveThermalsJson(list: List<LiveThermals.Dot>, at: List<Pair<Double, Double>?>? = null): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, t ->
            if (i > 0) sb.append(',')
            val mins = (t.ageS / 60).coerceAtLeast(0)
            val label = "+${"%.1f".format(java.util.Locale.US, t.avg)} · ${Units.alt(t.top.toDouble())} ${Units.alt.label}\n" +
                (if (mins < 1) "now" else if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min") + (if (t.pilots > 1) " · ${t.pilots} pilots" else "")
            sb.append("""{"type":"Feature","properties":{"i":$i,"avg":${t.avg},"age":${t.ageS},"kd":"${t.kind}","label":""").append(q(label))
                .append("""},"geometry":{"type":"Point","coordinates":""")
            val p = at?.getOrNull(i)
            coord(sb, p?.first ?: t.lat, p?.second ?: t.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    fun trafficJson(list: List<Traffic>, lat: Double, lon: Double, alt: Double): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, t ->
            if (i > 0) sb.append(',')
            // drawn where it is now (its last position moved on along its track), as the flight alert line
            val age = t.age()
            val (tLat, tLon) = TrafficAlert.movedOn(t)
            val dz = t.alt + (t.vr ?: 0.0) * age.coerceAtMost(60) - alt
            val arrow = when { (t.vr ?: 0.0) > 2.5 -> " ↑"; (t.vr ?: 0.0) < -2.5 -> " ↓"; else -> "" }
            val rel = (if (dz >= 0) "+" else "−") + Units.alt(kotlin.math.abs(dz)) + arrow
            val label = listOf(rel, t.callsign.ifBlank { t.type }).filter { it.isNotBlank() }.joinToString("\n")
            val near = Geo.distance(lat, lon, tLat, tLon) <= 5000 && kotlin.math.abs(dz) <= 500
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(label))
                .append(""","id":${q("t:" + t.id)},"k":"${t.kind}","r":${t.trk},"age":$age,"near":${if (near) 1 else 0}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, tLat, tLon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    fun conflictJson(c: TrafficAlert.Conflict?, lat: Double, lon: Double, tLat: Double, tLon: Double): String {
        if (c == null) return """{"type":"FeatureCollection","features":[]}"""
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        fun line(k: String, pts: List<Pair<Double, Double>>) {
            if (pts.size < 2) return
            if (sb.last() == '}') sb.append(',')
            sb.append("""{"type":"Feature","properties":{"k":"$k","lvl":${c.level}},"geometry":{"type":"LineString","coordinates":[""")
            pts.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
            sb.append("]}}")
        }
        // the zone: the red-zone circle round you (Settings → Air traffic → Pilot Red Zone: 200 or 500 m)
        val r = c.zoneM; val cosLat = kotlin.math.cos(Math.toRadians(lat))
        val zone = (0..48).map { i -> val a = 2 * Math.PI * i / 48
            (lat + r * kotlin.math.cos(a) / 111_320.0) to (lon + r * kotlin.math.sin(a) / (111_320.0 * cosLat)) }
        sb.append("""{"type":"Feature","properties":{"k":"zone","lvl":${c.level}},"geometry":{"type":"Polygon","coordinates":[[""")
        zone.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
        sb.append("]]}}")
        line("path", c.path)
        line("cross", c.cross)
        line("line", listOf(lat to lon, tLat to tLon))
        sb.append(""",{"type":"Feature","properties":{"k":"ring","lvl":${c.level}},"geometry":{"type":"Point","coordinates":""")
        coord(sb, tLat, tLon); sb.append("}}")
        return sb.append("]}").toString()
    }
}

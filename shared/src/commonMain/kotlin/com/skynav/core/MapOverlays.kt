package com.skynav.core

import kotlin.math.cos
import kotlin.math.sin

/**
 * What SkyNav draws over the map (task, airspace, waypoints, FAI areas, pilots, track, glider), as GeoJSON for the
 * map's sources, plus the layer definitions as style JSON. Shared by both apps:
 *  - Android adds the layers through MapLibre's Android API (ui/fly/NavLayers.kt) and fills the sources with these
 *    GeoJSON builders;
 *  - iOS merges [withOverlays] into the base style and fills the same sources.
 * The colours and widths match NavLayers / FlightMap on Android.
 */
object MapOverlays {
    const val SRC_AIR = "airspace"
    const val SRC_CYL = "task-cyl"
    const val SRC_ROUTE = "task-route"
    const val SRC_WPT = "waypoints"
    const val SRC_NEXT = "task-next"
    const val SRC_FAI = "fai"
    const val SRC_PILOTS = "buddies"
    const val SRC_GOTO = "goto"
    const val SRC_START = "task-start"
    const val SRC_HOME = "to-takeoff"
    const val SRC_TRACK = "track"
    const val SRC_GLIDER = "glider"
    const val SRC_LIVE_TH = "live-thermals"
    const val SRC_TRAFFIC = "traffic"
    const val SRC_TRAFFIC_LINE = "traffic-line"
    const val SRC_CONFLICT = "traffic-conflict"
    /** Landing zone when low (LandingReach): see [reachJson]. */
    const val SRC_REACH = "reach"
    const val SRC_CONV = "convergence-pilots"
    const val SRC_CONV_FC = "convergence-forecast"
    const val SRC_TRIG = "live-triggers"
    const val SRC_TRIG2 = "live-triggers2"
    const val SRC_OFFLINE = "offline-areas"
    const val IMG_CONV_ARROW = "conv-arrow-icon"
    /** Other pilots (OGN): paragliders and hang gliders on other apps and trackers. */
    const val SRC_OTHERS = "others"

    /** Image the app must add to the style under this name (the blue glider arrow). */
    const val IMG_GLIDER = "glider"
    /** Golden circle with a T (thermal) / an L (lift that isn't a thermal). */
    const val IMG_THERMAL = "lth-icon"
    const val IMG_LIFT = "lth-icon-l"
    /** Aircraft symbols, pointing up (north) before they're turned. */
    const val IMG_PLANE = "traffic-plane"
    const val IMG_HELI = "traffic-heli"

    const val BLUE = "#1f4fd1"
    const val PURPLE = "#b4119b"
    /** Track / thermal colours from strong sink to strong climb (−3, −1.5, 0, 1, 2, 3.5 m/s). */
    val LIFT_COLORS = listOf("#1E50FF", "#2EB4FF", "#2FCB5C", "#FFE135", "#FF9A1F", "#E8231A")
    private val BUDDY_COLORS = listOf("#e6194b", "#4363d8", "#2e9e4f", "#911eb4", "#0097a7", "#f032e6", "#800000", "#000075", "#469990", "#c2185b")

    const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    // ---------------- layers (style JSON) ----------------

    private const val AIR_COLOR = """["match",["get","c"],["R","P","Q"],"#ff4d4f",["A","B","C","D","CTR","TMA"],"#4d7cff",["TMZ","RMZ"],"#9aa4b2","#b07cff"]"""
    private const val FONT = """["Noto Sans Regular"]"""
    private const val FONT_BOLD = """["Noto Sans Bold"]"""
    private fun kind(k: String) = """["==",["get","k"],"$k"]"""

    /** Sources (empty to begin with); task geometry is drawn exactly (tolerance 0) so lines meet the cylinder edges. */
    fun sourcesJson(): String {
        val exact = setOf(SRC_CYL, SRC_ROUTE, SRC_NEXT, SRC_START, SRC_HOME)
        return listOf(SRC_OFFLINE, SRC_CONV_FC, SRC_CONV, SRC_FAI, SRC_AIR, SRC_CYL, SRC_START, SRC_ROUTE, SRC_NEXT, SRC_REACH, SRC_TRIG, SRC_TRIG2, SRC_LIVE_TH, SRC_OTHERS, SRC_PILOTS, SRC_TRAFFIC_LINE, SRC_CONFLICT,
            SRC_TRAFFIC, SRC_HOME, SRC_GOTO, SRC_WPT, SRC_TRACK, SRC_GLIDER)
            .joinToString(",", "{", "}") { id ->
                """"$id":{"type":"geojson","data":$EMPTY${if (id in exact) ""","tolerance":0""" else ""}}"""
            }
    }

    /** The overlay layers, bottom to top, as a JSON array. */
    fun layersJson(): String {
        val liftColor = """["interpolate",["linear"],["get","v"],-3,"${LIFT_COLORS[0]}",-1.5,"${LIFT_COLORS[1]}",0,"${LIFT_COLORS[2]}",1,"${LIFT_COLORS[3]}",2,"${LIFT_COLORS[4]}",3.5,"${LIFT_COLORS[5]}"]"""
        val old60 = """["case",[">",["get","age"],60],0.45,1.0]"""
        return """[
{"id":"offline-line","type":"line","source":"$SRC_OFFLINE","paint":{"line-color":"#2a7d4f","line-width":2,"line-opacity":0.8,"line-dasharray":[4,3]}},
{"id":"offline-label","type":"symbol","source":"$SRC_OFFLINE","layout":{"text-field":["get","name"],"text-font":$FONT,"text-size":12,"symbol-placement":"line"},
 "paint":{"text-color":"#1d5c39","text-halo-color":"#ffffff","text-halo-width":1.5}},
{"id":"conv-fc","type":"fill","source":"$SRC_CONV_FC","filter":["==",["get","k"],"calm-cell"],"paint":{"fill-color":"#6a1b9a","fill-antialias":false,
 "fill-opacity":["*",["interpolate",["linear"],["get","c"],0,0.08,1,0.55],["coalesce",["get","f"],1]]}},
{"id":"conv-fline","type":"line","source":"$SRC_CONV_FC","filter":["==",["get","k"],"fline"],"layout":{"line-cap":"round"},
 "paint":{"line-color":"#6a1b9a","line-opacity":0.85,"line-width":["interpolate",["linear"],["get","c"],0.0002,2.5,0.001,7]}},
{"id":"conv-calm","type":"circle","source":"$SRC_CONV_FC","filter":["==",["get","k"],"calm"],"paint":{"circle-radius":5,"circle-opacity":0,"circle-stroke-color":"#4a148c","circle-stroke-width":1.5,"circle-stroke-opacity":0.75}},
{"id":"conv-arrow","type":"symbol","source":"$SRC_CONV_FC","filter":["==",["get","k"],"arrow"],
 "layout":{"icon-image":"$IMG_CONV_ARROW","icon-rotate":["get","r"],"icon-rotation-alignment":"map","icon-size":["interpolate",["linear"],["get","s"],1.4,0.55,8,1.0],"icon-allow-overlap":true,"icon-ignore-placement":true},
 "paint":{"icon-opacity":0.8}},
{"id":"conv-pair","type":"line","source":"$SRC_CONV","filter":["==",["get","k"],"pair"],"paint":{"line-color":"#ff6d00","line-width":1.2,"line-opacity":0.5,"line-dasharray":[2,3]}},
{"id":"conv-line","type":"line","source":"$SRC_CONV","filter":["==",["get","k"],"line"],"layout":{"line-cap":"round"},
 "paint":{"line-color":"#ff6d00","line-opacity":0.9,"line-width":["interpolate",["linear"],["get","c"],0.0002,3,0.001,8]}},
{"id":"fai-fill","type":"fill","source":"$SRC_FAI","filter":${kind("sector")},"paint":{"fill-color":"#ff8a1f","fill-opacity":0.14}},
{"id":"fai-line","type":"line","source":"$SRC_FAI","filter":${kind("sector")},"paint":{"line-color":"#e06800","line-width":2,"line-dasharray":[3,2]}},
{"id":"fai-ring","type":"line","source":"$SRC_FAI","filter":${kind("ring")},"paint":{"line-color":"#e06800","line-width":1,"line-opacity":0.6}},
{"id":"fai-ring-label","type":"symbol","source":"$SRC_FAI","filter":${kind("ring")},
 "layout":{"text-field":["get","label"],"text-font":$FONT_BOLD,"text-size":11,"symbol-placement":"line-center","text-keep-upright":true,"text-optional":true},
 "paint":{"text-color":"#b34f00","text-halo-color":"#ffffff","text-halo-width":1.6}},
{"id":"fai-best","type":"line","source":"$SRC_FAI","filter":${kind("best")},"layout":{"line-join":"round"},"paint":{"line-color":"#c45500","line-width":1.5,"line-opacity":0.5}},
{"id":"fai-cand","type":"line","source":"$SRC_FAI","filter":${kind("cand")},"paint":{"line-color":"#ff8a1f","line-width":1.2,"line-opacity":0.45,"line-dasharray":[2,1.5]}},
{"id":"fai-close","type":"circle","source":"$SRC_FAI","filter":${kind("close")},"paint":{"circle-radius":5,"circle-color":"#ff8a1f","circle-opacity":0.5,"circle-stroke-color":"#ffffff","circle-stroke-width":1.5,"circle-stroke-opacity":0.5}},
{"id":"air-fill","type":"fill","source":"$SRC_AIR","paint":{"fill-color":$AIR_COLOR,"fill-opacity":0.10}},
{"id":"air-line","type":"line","source":"$SRC_AIR","paint":{"line-color":$AIR_COLOR,"line-width":2,"line-opacity":0.9}},
{"id":"cyl-fill","type":"fill","source":"$SRC_CYL","filter":["==",["geometry-type"],"Polygon"],
 "paint":{"fill-color":["case",["==",["get","n"],1],"$PURPLE","#000000"],"fill-opacity":["case",["==",["get","n"],1],0.08,0.0]}},
{"id":"cyl-line","type":"line","source":"$SRC_CYL","paint":{"line-color":["match",["get","n"],1,"$PURPLE",2,"#9E9E9E","#111111"],"line-width":["match",["get","n"],1,3.5,2,1.5,2]}},
{"id":"start-band","type":"line","source":"$SRC_START","layout":{"line-join":"round"},
 "paint":{"line-color":["case",["==",["get","open"],1],"#2e9d4a","#e53935"],"line-width":18,"line-opacity":0.6}},
{"id":"start-label","type":"symbol","source":"$SRC_START",
 "layout":{"text-field":["get","label"],"text-font":$FONT_BOLD,"text-size":13,"text-letter-spacing":0.08,"symbol-placement":"line","symbol-spacing":220,
           "text-keep-upright":true,"text-allow-overlap":true,"text-ignore-placement":true},
 "paint":{"text-color":"#ffffff"}},
{"id":"route-line","type":"line","source":"$SRC_ROUTE","layout":{"line-join":"round"},"paint":{"line-color":"$BLUE","line-width":2.2,"line-opacity":0.85,"line-dasharray":[3,2]}},
{"id":"next-line","type":"line","source":"$SRC_NEXT","layout":{"line-cap":"round"},"paint":{"line-color":"$PURPLE","line-width":4}},
{"id":"lth-trig-line","type":"line","source":"$SRC_TRIG","filter":["==",["geometry-type"],"LineString"],"paint":{"line-color":"#8a5a00","line-width":1.5,"line-dasharray":[2,2],"line-opacity":0.8}},
{"id":"lth-trig","type":"circle","source":"$SRC_TRIG","filter":["==",["geometry-type"],"Point"],
 "paint":{"circle-radius":6,"circle-color":"#8a5a00","circle-stroke-color":"#ffffff","circle-stroke-width":2,"circle-opacity":["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.35]}},
{"id":"lth-trig2-line","type":"line","source":"$SRC_TRIG2","filter":["==",["geometry-type"],"LineString"],"paint":{"line-color":"#00897b","line-width":1.5,"line-dasharray":[1,2],"line-opacity":0.8}},
{"id":"lth-trig2","type":"circle","source":"$SRC_TRIG2","filter":["==",["geometry-type"],"Point"],
 "paint":{"circle-radius":6,"circle-color":"#00897b","circle-stroke-color":"#ffffff","circle-stroke-width":2,"circle-opacity":["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.35]}},
{"id":"lth-dot","type":"symbol","source":"$SRC_LIVE_TH",
 "layout":{"icon-image":["case",["==",["get","kd"],"L"],"$IMG_LIFT","$IMG_THERMAL"],
           "icon-size":["case",["==",["get","kd"],"L"],0.45,["interpolate",["linear"],["get","avg"],0.5,0.5,3,0.8]],
           "symbol-sort-key":["case",["==",["get","kd"],"L"],0,1],"icon-allow-overlap":true,"icon-ignore-placement":true},
 "paint":{"icon-opacity":["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.3]}},
{"id":"other-dot","type":"circle","source":"$SRC_OTHERS","paint":{"circle-radius":7,"circle-color":"#ffffff","circle-stroke-color":"$OTHER_COLOR","circle-stroke-width":3.5,"circle-opacity":$old60,"circle-stroke-opacity":$old60}},
{"id":"other-label","type":"symbol","source":"$SRC_OTHERS",
 "layout":{"text-field":["get","label"],"text-font":$FONT_BOLD,"text-size":12,"text-offset":[0,1.1],"text-anchor":"top","text-optional":true},
 "paint":{"text-color":"$OTHER_COLOR","text-halo-color":"#ffffff","text-halo-width":2,"text-opacity":["case",[">",["get","age"],60],0.5,1.0]}},
{"id":"buddy-dot","type":"circle","source":"$SRC_PILOTS","paint":{"circle-radius":9,"circle-color":["get","c"],"circle-stroke-color":"#ffffff","circle-stroke-width":3,"circle-opacity":$old60}},
{"id":"buddy-label","type":"symbol","source":"$SRC_PILOTS",
 "layout":{"text-field":["get","label"],"text-font":$FONT_BOLD,"text-size":13,"text-offset":[0,1.2],"text-anchor":"top","text-optional":true},
 "paint":{"text-color":["get","c"],"text-halo-color":"#ffffff","text-halo-width":2}},
{"id":"traffic-line","type":"line","source":"$SRC_TRAFFIC_LINE","paint":{"line-color":"#000000","line-width":2,"line-opacity":0.85,"line-dasharray":[3,2.5]}},
{"id":"conflict-zone","type":"fill","source":"$SRC_CONFLICT","filter":${kind("zone")},"paint":{"fill-color":["case",["==",["get","lvl"],2],"#d50000","#ff8f00"],"fill-opacity":0.15}},
{"id":"conflict-zone-line","type":"line","source":"$SRC_CONFLICT","filter":${kind("zone")},"paint":{"line-color":["case",["==",["get","lvl"],2],"#d50000","#ff8f00"],"line-width":2}},
{"id":"conflict-path","type":"line","source":"$SRC_CONFLICT","filter":${kind("path")},"paint":{"line-color":["case",["==",["get","lvl"],2],"#d50000","#ff8f00"],"line-width":2.5,"line-dasharray":[2.5,2]}},
{"id":"conflict-cross","type":"line","source":"$SRC_CONFLICT","filter":${kind("cross")},"layout":{"line-cap":"round"},"paint":{"line-color":"#8e0000","line-width":8}},
{"id":"conflict-line","type":"line","source":"$SRC_CONFLICT","filter":${kind("line")},"layout":{"line-cap":"round"},"paint":{"line-color":["case",["==",["get","lvl"],2],"#d50000","#ff8f00"],"line-width":6}},
{"id":"conflict-ring","type":"circle","source":"$SRC_CONFLICT","filter":${kind("ring")},"paint":{"circle-radius":36,"circle-opacity":0,"circle-stroke-color":["case",["==",["get","lvl"],2],"#d50000","#ff8f00"],"circle-stroke-width":5}},
{"id":"traffic-icon","type":"symbol","source":"$SRC_TRAFFIC",
 "layout":{"icon-image":["case",["==",["get","k"],"H"],"$IMG_HELI","$IMG_PLANE"],"icon-rotate":["get","r"],"icon-rotation-alignment":"map",
           "icon-size":0.55,"icon-allow-overlap":true,"icon-ignore-placement":true},
 "paint":{"icon-opacity":["case",[">",["get","age"],30],0.45,1.0]}},
{"id":"traffic-label","type":"symbol","source":"$SRC_TRAFFIC",
 "layout":{"text-field":["get","label"],"text-font":$FONT_BOLD,"text-size":12,"text-offset":[0,2.5],"text-anchor":"top","text-optional":true},
 "paint":{"text-color":["case",["==",["get","near"],1],"#d50000","#1a237e"],"text-halo-color":"#ffffff","text-halo-width":2,
          "text-opacity":["case",[">",["get","age"],30],0.5,1.0]}},
{"id":"reach-fill","type":"fill","source":"$SRC_REACH","filter":["==",["geometry-type"],"Polygon"],"paint":{"fill-color":$REACH_COLOR,"fill-opacity":["case",["==",["get","p"],"core"],0.2,0.09]}},
{"id":"reach-max","type":"line","source":"$SRC_REACH","filter":["==",["get","k"],"max"],"layout":{"line-join":"round"},"paint":{"line-color":$REACH_COLOR,"line-width":2.5,"line-opacity":0.9}},
{"id":"reach-min","type":"line","source":"$SRC_REACH","filter":["==",["get","k"],"min"],"layout":{"line-join":"round"},"paint":{"line-color":$REACH_COLOR,"line-width":2,"line-opacity":0.9,"line-dasharray":[2,1.5]}},
{"id":"reach-spotline","type":"line","source":"$SRC_REACH","filter":["==",["get","k"],"spotline"],"layout":{"line-cap":"round"},"paint":{"line-color":"#263238","line-width":2,"line-opacity":0.85}},
{"id":"reach-spot","type":"circle","source":"$SRC_REACH","filter":["==",["get","k"],"spot"],"paint":{"circle-radius":6,"circle-color":$REACH_COLOR,"circle-stroke-color":"#ffffff","circle-stroke-width":2.5}},
{"id":"home-line","type":"line","source":"$SRC_HOME","filter":${kind("ln")},
 "paint":{"line-color":["case",["==",["get","ok"],1],"#19a64a","#e53935"],"line-width":3,"line-opacity":0.9,"line-dasharray":[3,2]}},
{"id":"home-dot","type":"circle","source":"$SRC_HOME","filter":${kind("pt")},
 "paint":{"circle-radius":6,"circle-color":"#ffffff","circle-stroke-color":["case",["==",["get","ok"],1],"#19a64a","#e53935"],"circle-stroke-width":3}},
{"id":"goto-line","type":"line","source":"$SRC_GOTO","filter":${kind("ln")},"paint":{"line-color":"#0a9d58","line-width":4,"line-dasharray":[2,1.2]}},
{"id":"goto-ring","type":"circle","source":"$SRC_GOTO","filter":${kind("pt")},
 "paint":{"circle-radius":13,"circle-color":"#0a9d58","circle-opacity":0.18,"circle-stroke-color":"#0a9d58","circle-stroke-width":4}},
{"id":"goto-label","type":"symbol","source":"$SRC_GOTO","filter":${kind("pt")},
 "layout":{"text-field":["get","name"],"text-font":$FONT_BOLD,"text-size":14,"text-offset":[0,-1.6],"text-anchor":"bottom","text-allow-overlap":true},
 "paint":{"text-color":"#075e35","text-halo-color":"#ffffff","text-halo-width":2.5}},
{"id":"wpt-dot","type":"circle","source":"$SRC_WPT","paint":{"circle-radius":6,"circle-color":"$BLUE","circle-stroke-color":"#ffffff","circle-stroke-width":2.5}},
{"id":"wpt-label","type":"symbol","source":"$SRC_WPT",
 "layout":{"text-field":["get","name"],"text-font":$FONT_BOLD,"text-size":13,"text-offset":[0,0.9],"text-anchor":"top","text-optional":true},
 "paint":{"text-color":"#0b2a6f","text-halo-color":"#ffffff","text-halo-width":2}},
{"id":"track","type":"line","source":"$SRC_TRACK","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-width":5,"line-color":$liftColor}},
{"id":"glider","type":"symbol","source":"$SRC_GLIDER",
 "layout":{"icon-image":"$IMG_GLIDER","icon-rotate":["get","b"],"icon-rotation-alignment":"map","icon-allow-overlap":true,"icon-ignore-placement":true}}
]"""
    }

    /** [baseStyle] (style JSON, e.g. [SkyNavMapStyle.build] or [rasterStyle]) with SkyNav's overlay sources and layers on top. */
    @Suppress("UNCHECKED_CAST")
    fun withOverlays(baseStyle: String): String {
        val style = (Json.parse(baseStyle) as Map<String, Any?>).toMutableMap()
        val sources = LinkedHashMap(style["sources"].obj())
        sources.putAll(Json.parse(sourcesJson()).obj())
        style["sources"] = sources
        style["layers"] = style["layers"].arr() + Json.parse(layersJson()).arr()
        if (style["glyphs"] == null) style["glyphs"] = "${SkyNavMapStyle.OFM}/fonts/{fontstack}/{range}.pbf"   // for the labels
        return Json.stringify(style)
    }

    /** A plain raster base map (OpenTopoMap, satellite…) as style JSON, so the overlays can go on top of it too. */
    fun rasterStyle(name: String, tiles: List<String>, attribution: String, maxZoom: Int = 17, tileSize: Int = 256): String =
        """{"version":8,"name":${q(name)},"sources":{"base":{"type":"raster","tiles":${tiles.joinToString(",", "[", "]") { q(it) }},
           "tileSize":$tileSize,"maxzoom":$maxZoom,"attribution":${q(attribution)}}},
           "layers":[{"id":"base","type":"raster","source":"base"}]}"""

    // ---------------- GeoJSON ----------------

    /** Climb-coloured track: one segment per feature, each with its climb [v] (m/s). Points: (lat, lon, climb). */
    fun trackJson(lats: DoubleArray, lons: DoubleArray, climbs: DoubleArray, count: Int = lats.size): String {
        val sb = StringBuilder(count * 90 + 64).append("""{"type":"FeatureCollection","features":[""")
        for (i in 1 until count) {
            if (i > 1) sb.append(',')
            sb.append("""{"type":"Feature","properties":{"v":""").append(fmt("%.1f", climbs[i]))
                .append("""},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, lats[i - 1], lons[i - 1]).append(','); coord(sb, lats[i], lons[i])
            sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /** The flown track, kept here so the iPhone app can add one fix at a time and ask for the GeoJSON. */
    class TrackLine {
        private var lats = DoubleArray(1024); private var lons = DoubleArray(1024); private var climbs = DoubleArray(1024)
        var size = 0
            private set
        fun add(lat: Double, lon: Double, climb: Double) {
            if (size == lats.size) { lats = lats.copyOf(size * 2); lons = lons.copyOf(size * 2); climbs = climbs.copyOf(size * 2) }
            lats[size] = lat; lons[size] = lon; climbs[size] = climb; size++
        }
        fun clear() { size = 0 }
        fun json(): String = trackJson(lats, lons, climbs, size)
    }

    /** The glider at (lat, lon), pointing along [bearing] (degrees, map-relative). */
    fun gliderJson(lat: Double, lon: Double, bearing: Double): String {
        val sb = StringBuilder("""{"type":"Feature","properties":{"b":""").append(fmt("%.1f", bearing))
            .append("""},"geometry":{"type":"Point","coordinates":""")
        return coord(sb, lat, lon).append("}}").toString()
    }

    /** The airspace within [radiusM] of (lat, lon); with [classes], only those (the ones chosen to warn of). */
    fun airspaceJson(list: List<Airspace>, lat: Double, lon: Double, radiusM: Double = 150_000.0, classes: Set<String>? = null): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        for (a in list) {
            if (classes != null && a.cls !in classes) continue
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
            val isGoalLine = i == task.goalIndex && task.goalType == GoalType.LINE && i > 0
            // The goal line is a real line (a flat polygon gets dropped by the map's tiler); the
            // cylinders' line layer draws it, the fill layer ignores it.
            val n = if (isNext) 1 else if (i in state.skipped) 2 else 0
            sb.append("""{"type":"Feature","properties":{"n":$n},"geometry":{"type":""")
                .append(if (isGoalLine) "\"LineString\",\"coordinates\":[" else "\"Polygon\",\"coordinates\":[[")
            val r = tp.radius.coerceAtLeast(50.0)
            // point at distance d (m) and bearing b (deg) from the turnpoint
            fun at(d: Double, b: Double) {
                val br = KMath.toRadians(b)
                val la = c.lat + KMath.toDegrees(d * cos(br) / Geo.EARTH_RADIUS_M)
                val lo = c.lon + KMath.toDegrees(d * sin(br) / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(c.lat))))
                coord(sb, la, lo)
            }
            val axis = if (tp.shape == TpShape.SECTOR) task.sectorAxis(i) else null
            when {
                isGoalLine -> {
                    // Goal line: exactly the finish line, through the goal point at right angles to the
                    // last leg, 2 × radius long (a flat ring, so its outline draws as one single line)
                    val prev = task.goalLineFrom()   // skips an ESS at the goal itself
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

    /** The optimised route: with [ahead] (in flight: from the next cylinder on, as optimised from where you are now,
     *  so it follows the turnpoints as you actually tagged them), else the whole task from its first point. */
    fun routeJson(task: Task?, ahead: List<TaskGeometry.P>? = null): String {
        val pts = ArrayList<Pair<Double, Double>>()
        if (!ahead.isNullOrEmpty()) ahead.forEach { pts += it.lat to it.lon }
        else if (task != null && task.points.size >= 2) {
            TaskGeometry.optimize(task, null, null, 0).forEach { pts += it.lat to it.lon }
        }
        if (pts.size < 2) return EMPTY
        val sb = StringBuilder("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        pts.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
        return sb.append("]}}").toString()
    }

    /** FAI areas plus the A–B leg as GeoJSON. */
    fun faiJson(f: FaiState): String {
        if (!f.active) return EMPTY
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

    /** Purple leg from the glider to the next cylinder's optimised touch point. */
    fun nextLegJson(state: TaskState, lat: Double?, lon: Double?): String {
        val first = state.route.firstOrNull()
        if (!state.active || state.goalReached || first == null || lat == null || lon == null) return EMPTY
        val sb = StringBuilder("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        coord(sb, lat, lon).append(','); coord(sb, first.lat, first.lon)
        return sb.append("]}}").toString()
    }

    /** Ring of the start cylinder with its gate state, or an empty collection when not needed. */
    fun startJson(task: Task?, open: Boolean?): String {
        val sss = task?.sssIndex ?: -1
        if (task == null || sss < 0 || open == null) return EMPTY
        val tp = task.points[sss]
        val sb = StringBuilder("""{"type":"Feature","properties":{"open":${if (open) 1 else 0},"label":"${if (open) "OPEN" else "CLOSED"}"},""")
            .append(""""geometry":{"type":"LineString","coordinates":[""")
        val c = tp.waypoint
        val r = tp.radius.coerceAtLeast(50.0)
        for (k in 0..180) {
            val a = 2 * KMath.PI * k / 180
            val la = c.lat + KMath.toDegrees(r * cos(a) / Geo.EARTH_RADIUS_M)
            val lo = c.lon + KMath.toDegrees(r * sin(a) / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(c.lat))))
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

    /** Live thermals; [at]: where to draw each dot (the core at your height), or null for where it was reported. */
    fun liveThermalsJson(list: List<LiveThermals.Dot>, at: List<Pair<Double, Double>?>? = null): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, t ->
            if (i > 0) sb.append(',')
            val mins = (t.ageS / 60).coerceAtLeast(0)
            val label = "+${fmt("%.1f", t.avg)} · ${Units.alt(t.top.toDouble())} ${Units.alt.label}\n" +
                (if (mins < 1) "now" else if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min") + (if (t.pilots > 1) " · ${t.pilots} pilots" else "")
            sb.append("""{"type":"Feature","properties":{"i":$i,"avg":${t.avg},"age":${t.ageS},"kd":"${t.kind}","label":""").append(q(label))
                .append("""},"geometry":{"type":"Point","coordinates":""")
            val p = at?.getOrNull(i)
            coord(sb, p?.first ?: t.lat, p?.second ?: t.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    /** Live thermals drawn where the core is at [myAlt] (the column leans with the wind), as the Android map does;
     *  where that can't be worked out (no terrain yet), where it was reported. */
    fun liveThermalsJsonAtHeight(list: List<LiveThermals.Dot>, ground: GroundElevation?, wind: Wind?, myAlt: Double): String =
        liveThermalsJson(list, list.map { t ->
            LiveThermals.coreAt(t, ground?.at(t.lat, t.lon), wind, myAlt)?.takeIf { it.shift > 0 }?.let { it.lat to it.lon }
        })

    /** The conflict drawn with the aircraft where it is now (its newest position from [latest], moved on along its track). */
    fun conflictJsonNow(c: TrafficAlert.Conflict?, latest: List<Traffic>, lat: Double, lon: Double, hasFix: Boolean): String {
        if (c == null || !hasFix) return EMPTY
        val t = latest.firstOrNull { it.id == c.alert.t.id } ?: c.alert.t
        val (la, lo) = TrafficAlert.movedOn(t)
        return conflictJson(c, lat, lon, la, lo)
    }

    /** Air traffic: rotation, kind, age, and a label with the height relative to you and the callsign;
     *  "near": within 5 km and 500 m of your height (red). */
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

    /** Dashed line from you to the nearest aircraft of a flight alert (empty without one). */
    fun trafficLineJson(near: TrafficAlert.Alert?, lat: Double, lon: Double, hasFix: Boolean): String {
        if (near == null || !hasFix) return EMPTY
        val (la, lo) = TrafficAlert.movedOn(near.t)
        val sb = StringBuilder("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        coord(sb, lat, lon).append(','); coord(sb, la, lo)
        return sb.append("]}}").toString()
    }

    /** The aircraft conflict: zone around you, its relative path, the part inside the zone, the line from you to it
     *  ([tLat], [tLon]: where it is now) and the ring round it. */
    fun conflictJson(c: TrafficAlert.Conflict?, lat: Double, lon: Double, tLat: Double, tLon: Double): String {
        if (c == null) return EMPTY
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        fun line(k: String, pts: List<Pair<Double, Double>>) {
            if (pts.size < 2) return
            if (sb.last() == '}') sb.append(',')
            sb.append("""{"type":"Feature","properties":{"k":"$k","lvl":${c.level}},"geometry":{"type":"LineString","coordinates":[""")
            pts.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
            sb.append("]}}")
        }
        val r = c.zoneM; val cosLat = cos(KMath.toRadians(lat))
        val zone = (0..48).map { i -> val a = 2 * KMath.PI * i / 48
            (lat + r * cos(a) / 111_320.0) to (lon + r * sin(a) / (111_320.0 * cosLat)) }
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

    /** A pilot on the map: dot in the pilot's own colour, with [label] ("ROH 1450 +1.2"); faded when [ageS] > 60. */
    data class PilotDot(val id: String, val label: String, val lat: Double, val lon: Double, val ageS: Int)

    /** Each pilot's own colour, the same on every phone. */
    fun pilotColor(id: String): String = BUDDY_COLORS[id.hashCode().mod(BUDDY_COLORS.size)]

    fun pilotsJson(list: List<PilotDot>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, b ->
            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(b.label))
                .append(""","id":${q(b.id)},"c":"${pilotColor(b.id)}","age":${b.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, b.lat, b.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    /** Green = the half towards the wind, amber = downwind of you (Android's NavLayers). */
    private const val REACH_COLOR = """["case",["==",["get","s"],1],"#2e7d32","#ef6c00"]"""
    const val OTHER_COLOR = "#37474F"

    /** Other pilots (OGN): "PG 1450" labels as Android's othersJson. */
    fun othersJson(list: List<PilotDot>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, b ->
            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(b.label))
                .append(""","id":${q(b.id)},"age":${b.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, b.lat, b.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    /**
     * Landing zone, as Android: worked out from LandingReach for [lat], [lon], [alt] with the wing's glide at trim
     * ([trimSpeed] m/s, [landingGlide]), the glide you're getting now, and the wind; terrain from [ground].
     * Outer = the farther of the two direction by direction, inner = 30 % worse; with the touchdown spot straight on.
     */
    fun landingJson(lat: Double, lon: Double, alt: Double, trimSpeed: Double, landingGlide: Double, wind: Wind?,
                    groundSpeed: Double, track: Double, glideNow: Double?, ground: GroundElevation, groundHere: Double): String {
        val va = trimSpeed; val ld = landingGlide
        val now = LandingReach.nowGlide(groundSpeed, track, glideNow, wind)
        val spotInto = wind == null || wind.speed < LandingReach.SPLIT_WIND || kotlin.math.abs(((track - wind.fromDeg + 540) % 360) - 180) <= 90.0
        val wingRing = LandingReach.area(lat, lon, alt, va, va / ld, wind, ground, groundHere)
        val nowRing = now?.let { (a, sk) -> LandingReach.area(lat, lon, alt, a, sk, wind, ground, groundHere) }.orEmpty()
        val outer = LandingReach.farther(wingRing, nowRing, lat, lon)
        val inner = LandingReach.area(lat, lon, alt, va, va / (ld * 0.7), wind, ground, groundHere)
        val spot = if (now != null) glideNow?.let { LandingReach.spot(lat, lon, alt, track, it, ground, groundHere) } else null
        return reachJson(outer, inner, LandingReach.intoWind(outer.size, wind), lat to lon, spot, spotInto)
    }

    fun reachJson(outer: List<Pair<Double, Double>>, inner: List<Pair<Double, Double>>, into: BooleanArray,
                  center: Pair<Double, Double>, spot: Pair<Double, Double>? = null, spotIntoWind: Boolean = true): String {
        val n = outer.size
        if (n < 3 || inner.size != n || into.size != n) return EMPTY
        fun mid(r: List<Pair<Double, Double>>, a: Int) = r[a % n].let { p -> r[(a + 1) % n].let { qq -> (p.first + qq.first) / 2 to (p.second + qq.second) / 2 } }
        fun line(pts: List<Pair<Double, Double>>): String { val sb = StringBuilder("[")
            pts.forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }; return sb.append(']').toString() }
        val f = ArrayList<String>()
        if (into.all { it } || into.none { it }) {
            val sv = if (into[0]) 1 else 0
            val o = line(outer + outer.first()); val i = line(inner + inner.first())
            f += """{"type":"Feature","properties":{"s":$sv,"p":"core"},"geometry":{"type":"Polygon","coordinates":[$i]}}"""
            f += """{"type":"Feature","properties":{"s":$sv,"p":"band"},"geometry":{"type":"Polygon","coordinates":[$o,$i]}}"""
            f += """{"type":"Feature","properties":{"s":$sv,"k":"max"},"geometry":{"type":"LineString","coordinates":$o}}"""
            f += """{"type":"Feature","properties":{"s":$sv,"k":"min"},"geometry":{"type":"LineString","coordinates":$i}}"""
        } else {
            var start = 0; while (into[start] == into[(start + n - 1) % n]) start++
            var k = 0
            while (k < n) {
                val s0 = start + k; val sv = into[s0 % n]
                var e = s0; while (e + 1 < start + n && into[(e + 1) % n] == sv) e++
                val o = listOf(mid(outer, s0 + n - 1)) + (s0..e).map { outer[it % n] } + mid(outer, e)
                val i = listOf(mid(inner, s0 + n - 1)) + (s0..e).map { inner[it % n] } + mid(inner, e)
                val v = if (sv) 1 else 0
                f += """{"type":"Feature","properties":{"s":$v,"p":"core"},"geometry":{"type":"Polygon","coordinates":[${line(listOf(center) + i + center)}]}}"""
                f += """{"type":"Feature","properties":{"s":$v,"p":"band"},"geometry":{"type":"Polygon","coordinates":[${line(o + i.reversed() + o.first())}]}}"""
                f += """{"type":"Feature","properties":{"s":$v,"k":"max"},"geometry":{"type":"LineString","coordinates":${line(o)}}}"""
                f += """{"type":"Feature","properties":{"s":$v,"k":"min"},"geometry":{"type":"LineString","coordinates":${line(i)}}}"""
                k += e - s0 + 1
            }
        }
        if (spot != null) {
            val sv = if (spotIntoWind) 1 else 0
            f += """{"type":"Feature","properties":{"k":"spotline"},"geometry":{"type":"LineString","coordinates":${line(listOf(center, spot))}}}"""
            f += """{"type":"Feature","properties":{"k":"spot","s":$sv},"geometry":{"type":"Point","coordinates":[${fmt("%.6f", spot.second)},${fmt("%.6f", spot.first)}]}}"""
        }
        return """{"type":"FeatureCollection","features":[${f.joinToString(",")}]}"""
    }

    internal fun coord(sb: StringBuilder, lat: Double, lon: Double): StringBuilder =
        sb.append('[').append(fmt("%.6f,%.6f", lon, lat)).append(']')

    internal fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}

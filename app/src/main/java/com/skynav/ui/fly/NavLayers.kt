package com.skynav.ui.fly

import com.skynav.core.Airspace
import com.skynav.core.Geo
import com.skynav.core.MapOverlays
import com.skynav.core.Task
import com.skynav.core.TaskState
import com.skynav.core.Waypoint
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.textKeepUpright
import org.maplibre.android.style.layers.PropertyFactory.symbolSpacing
import org.maplibre.android.style.layers.PropertyFactory.symbolPlacement
import org.maplibre.android.style.layers.PropertyFactory.textLetterSpacing
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Map layers for Phase 2: airspace, task cylinders + optimised route, waypoints.
 * Colours follow common comp-instrument conventions: red = restricted/danger,
 * blue = controlled, amber = task, white dots = waypoints, green dots = landing fields.
 */
object NavLayers {
    const val SRC_AIR = "airspace"
    const val SRC_CYL = "task-cyl"
    const val SRC_ROUTE = "task-route"
    const val SRC_WPT = "waypoints"
    const val SRC_NEXT = "task-next"
    const val SRC_FAI = "fai"
    const val SRC_BUDDIES = "buddies"
    const val SRC_OTHERS = "others"
    const val SRC_TRAFFIC = "traffic"
    const val SRC_TRAFFIC_LINE = "traffic-line"
    const val SRC_CONFLICT = "traffic-conflict"
    const val SRC_LIVE_TH = "live-thermals"
    const val SRC_LIVE_TRIG = "live-thermal-triggers"
    const val SRC_LIVE_TRIG2 = "live-thermal-triggers-by-height"
    const val SRC_OFFLINE = "offline-areas"
    const val SRC_GOTO = "goto"
    const val SRC_START = "task-start"
    const val SRC_HOME = "to-takeoff"
    const val SRC_REACH = "landing-area"
    const val SRC_CONV = "convergence-pilots"
    const val SRC_CONV_FC = "convergence-forecast"
    const val SRC_RINGS = "range-rings"

    /** Distance rings offered around the glider (km); the map shows the 3-4 that fit the zoom. */
    val RING_KM = doubleArrayOf(0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0)

    /** Map labels that follow Settings → Display & units → Text size, with their size at Medium (sp). */
    val SCALED_LABELS = mapOf("ring-label" to 12f, "wpt-label" to 13f, "buddy-label" to 13f, "lth-label" to 11f,
        "goto-label" to 14f, "start-label" to 13f, "core-label" to 15f)

    const val BLUE = "#1f4fd1"
    const val PURPLE = "#b4119b"

    /** Font available on both OpenFreeMap and MapTiler glyph servers. */
    private val FONT = arrayOf("Noto Sans Regular")
    private val FONT_BOLD = arrayOf("Noto Sans Bold")

    private const val AIR_COLOR = """["match",["get","c"],
        ["R","P","Q"],"#ff4d4f",
        ["A","B","C","D","CTR","TMA"],"#4d7cff",
        ["TMZ","RMZ"],"#9aa4b2",
        "#b07cff"]"""

    /** Task geometry must be drawn exactly: no simplification, so lines meet the cylinder edges. */
    private val exact get() = org.maplibre.android.style.sources.GeoJsonOptions().withTolerance(0f)

    fun add(s: Style) {
        // Areas saved for offline use: dashed outline with the name (bottom-most: it's only a reference)
        s.addSource(GeoJsonSource(SRC_OFFLINE))
        s.addLayer(LineLayer("offline-line", SRC_OFFLINE).withProperties(
            lineColor("#2a7d4f"), lineWidth(2f), lineOpacity(0.8f), lineDasharray(arrayOf(4f, 3f))))
        s.addLayer(SymbolLayer("offline-label", SRC_OFFLINE).withProperties(
            textField(Expression.get("name")), textFont(FONT), textSize(12f),
            textColor(0xFF1d5c39.toInt()), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(1.5f),
            org.maplibre.android.style.layers.PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            textOptional(true)))

        // Distance rings around the glider: thin dashed circles, labelled along the line (so the labels
        // stay readable when the map turns heading-up). Under the task and airspace.
        s.addSource(GeoJsonSource(SRC_RINGS))
        s.addLayer(LineLayer("ring-line", SRC_RINGS).withProperties(
            lineColor("#24303d"), lineWidth(1.3f), lineOpacity(0.55f), lineDasharray(arrayOf(4f, 3f))))
        s.addLayer(SymbolLayer("ring-label", SRC_RINGS).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(12f),
            textColor(0xFF24303D.toInt()), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(1.8f),
            org.maplibre.android.style.layers.PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            org.maplibre.android.style.layers.PropertyFactory.symbolSpacing(420f),
            org.maplibre.android.style.layers.PropertyFactory.textKeepUpright(true),
            textOptional(true)))

        s.addSource(GeoJsonSource(SRC_AIR))
        s.addSource(GeoJsonSource(SRC_CYL, exact))
        s.addSource(GeoJsonSource(SRC_ROUTE, exact))
        s.addSource(GeoJsonSource(SRC_WPT))
        s.addSource(GeoJsonSource(SRC_NEXT, exact))
        s.addSource(GeoJsonSource(SRC_FAI))
        // FAI triangle assistant: where the third turnpoint must be (orange: stands out from green terrain), drawn under everything else
        fun kind(k: String) = Expression.raw("""["==",["get","k"],"$k"]""")
        // the areas guide you towards a bigger FAI triangle: clearly shown; the triangles flown so far (below) only lightly
        s.addLayer(FillLayer("fai-fill", SRC_FAI).withFilter(kind("sector")).withProperties(fillColor("#ff8a1f"), fillOpacity(0.14f)))
        s.addLayer(LineLayer("fai-line", SRC_FAI).withFilter(kind("sector")).withProperties(lineColor("#e06800"), lineWidth(2f), lineDasharray(arrayOf(3f, 2f))))
        // inside them, lines of equal triangle size with their km (as in the Task Builder)
        s.addLayer(LineLayer("fai-ring", SRC_FAI).withFilter(kind("ring")).withProperties(lineColor("#e06800"), lineWidth(1f), lineOpacity(0.6f)))
        s.addLayer(SymbolLayer("fai-ring-label", SRC_FAI).withFilter(kind("ring")).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(11f),
            textColor(0xFFB34F00.toInt()), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(1.6f),
            org.maplibre.android.style.layers.PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE_CENTER),
            org.maplibre.android.style.layers.PropertyFactory.textKeepUpright(true), textOptional(true)))
        // best closed FAI triangle so far (solid) and the triangle if you turn back now (dashed, ends at you)
        s.addLayer(LineLayer("fai-best", SRC_FAI).withFilter(kind("best")).withProperties(lineColor("#c45500"), lineWidth(1.5f),
            lineOpacity(0.5f), lineJoin(Property.LINE_JOIN_ROUND)))
        s.addLayer(LineLayer("fai-cand", SRC_FAI).withFilter(kind("cand")).withProperties(lineColor("#ff8a1f"), lineWidth(1.2f),
            lineOpacity(0.45f), lineDasharray(arrayOf(2f, 1.5f))))
        s.addLayer(CircleLayer("fai-close", SRC_FAI).withFilter(kind("close")).withProperties(
            circleRadius(5f), circleColor("#ff8a1f"), circleOpacity(0.5f), circleStrokeColor(0xFFFFFFFF.toInt()), circleStrokeWidth(1.5f),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity(0.5f)))

        s.addLayer(FillLayer("air-fill", SRC_AIR).withProperties(
            fillColor(Expression.raw(AIR_COLOR)), fillOpacity(0.10f)))
        s.addLayer(LineLayer("air-line", SRC_AIR).withProperties(
            lineColor(Expression.raw(AIR_COLOR)), lineWidth(2f), lineOpacity(0.9f)))

        // Cylinders: thin black circles (SeeYou style); the next one purple and thicker
        s.addLayer(FillLayer("cyl-fill", SRC_CYL).withProperties(
            fillColor(Expression.raw("""["case",["==",["get","n"],1],"$PURPLE","#000000"]""")),
            fillOpacity(Expression.raw("""["case",["==",["get","n"],1],0.08,0.0]"""))))
        s.addLayer(LineLayer("cyl-line", SRC_CYL).withProperties(
            // n: 1 = the target, 2 = skipped by hand (grey, thin), 0 = the others
            lineColor(Expression.raw("""["match",["get","n"],1,"$PURPLE",2,"#9E9E9E","#111111"]""")),
            lineWidth(Expression.raw("""["match",["get","n"],1,3.5,2,1.5,2]"""))))
        // Start cylinder until you've started (SeeYou style): wide red band "CLOSED" before the start
        // gate and after the deadline, green "OPEN" in between
        s.addSource(GeoJsonSource(SRC_START, exact))
        s.addLayer(LineLayer("start-band", SRC_START).withProperties(
            lineColor(Expression.raw("""["case",["==",["get","open"],1],"#2e9d4a","#e53935"]""")),
            lineWidth(18f), lineOpacity(0.6f), lineJoin(Property.LINE_JOIN_ROUND)))
        s.addLayer(SymbolLayer("start-label", SRC_START).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(13f),
            textColor(0xFFFFFFFF.toInt()), textLetterSpacing(0.08f),
            symbolPlacement(Property.SYMBOL_PLACEMENT_LINE), symbolSpacing(220f),
            textKeepUpright(true), textAllowOverlap(true), textIgnorePlacement(true)))

        // Optimised task route in blue (thin and dashed: in flight it's the rest of the task after the purple leg),
        // and the leg from you to the next cylinder in purple (the one to fly now)
        s.addLayer(LineLayer("route-line", SRC_ROUTE).withProperties(
            lineColor(BLUE), lineWidth(2.2f), lineOpacity(0.85f), lineDasharray(arrayOf(3f, 2f)),
            lineJoin(Property.LINE_JOIN_ROUND)))
        s.addLayer(LineLayer("next-line", SRC_NEXT).withProperties(
            lineColor(PURPLE), lineWidth(4f), lineCap(Property.LINE_CAP_ROUND)))

        // Live thermals from SkyNav pilots nearby: a golden circle with a T, larger for stronger climbs,
        // fading over 2 hours. No text on the map: tap it for climb, top and age.
        // Thermal triggers (layer off by default): where each live thermal starts on the ground, found from the
        // reporting pilot's wind, with a thin line up to its golden dot. Under the dots.
        s.addSource(GeoJsonSource(SRC_LIVE_TRIG))
        s.addLayer(LineLayer("lth-trig-line", SRC_LIVE_TRIG).withFilter(Expression.raw("""["==",["geometry-type"],"LineString"]""")).withProperties(
            org.maplibre.android.style.layers.PropertyFactory.lineColor("#8a5a00"), org.maplibre.android.style.layers.PropertyFactory.lineWidth(1.5f),
            org.maplibre.android.style.layers.PropertyFactory.lineDasharray(arrayOf(2f, 2f)), org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.8f)))
        s.addLayer(CircleLayer("lth-trig", SRC_LIVE_TRIG).withFilter(Expression.raw("""["==",["geometry-type"],"Point"]""")).withProperties(
            circleRadius(6f), circleColor("#8a5a00"), circleStrokeColor("#ffffff"),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2f),
            circleOpacity(Expression.raw("""["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.35]"""))))
        // The same worked out height by height (the wind changes with height: forecast profile + measured wind), teal
        s.addSource(GeoJsonSource(SRC_LIVE_TRIG2))
        s.addLayer(LineLayer("lth-trig2-line", SRC_LIVE_TRIG2).withFilter(Expression.raw("""["==",["geometry-type"],"LineString"]""")).withProperties(
            org.maplibre.android.style.layers.PropertyFactory.lineColor("#00897b"), org.maplibre.android.style.layers.PropertyFactory.lineWidth(1.5f),
            org.maplibre.android.style.layers.PropertyFactory.lineDasharray(arrayOf(1f, 2f)), org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.8f)))
        s.addLayer(CircleLayer("lth-trig2", SRC_LIVE_TRIG2).withFilter(Expression.raw("""["==",["geometry-type"],"Point"]""")).withProperties(
            circleRadius(6f), circleColor("#00897b"), circleStrokeColor("#ffffff"),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2f),
            circleOpacity(Expression.raw("""["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.35]"""))))
        s.addImage("lth-icon", thermalIcon())
        s.addImage("lth-icon-l", thermalIcon('L'))   // L: lift that isn't a thermal (weak or broken climbs, lift bands)
        s.addSource(GeoJsonSource(SRC_LIVE_TH))
        s.addLayer(SymbolLayer("lth-dot", SRC_LIVE_TH).withProperties(
            org.maplibre.android.style.layers.PropertyFactory.iconImage(Expression.raw("""["case",["==",["get","kd"],"L"],"lth-icon-l","lth-icon"]""")),
            org.maplibre.android.style.layers.PropertyFactory.iconSize(Expression.raw("""["case",["==",["get","kd"],"L"],0.45,["interpolate",["linear"],["get","avg"],0.5,0.5,3,0.8]]""")),
            org.maplibre.android.style.layers.PropertyFactory.symbolSortKey(Expression.raw("""["case",["==",["get","kd"],"L"],0,1]""")),
            org.maplibre.android.style.layers.PropertyFactory.iconOpacity(Expression.raw("""["interpolate",["linear"],["get","age"],0,1.0,1800,0.85,7200,0.3]""")),
            org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true),
            org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true)))

        // Flying buddies: a dot in each pilot's own colour + short name, height and climb (faded when the position is getting old)
        s.addSource(GeoJsonSource(SRC_BUDDIES))
        s.addLayer(CircleLayer("buddy-dot", SRC_BUDDIES).withProperties(
            circleRadius(9f), circleColor(Expression.get("c")), circleStrokeColor(0xFFFFFFFF.toInt()), circleStrokeWidth(3f),
            org.maplibre.android.style.layers.PropertyFactory.circleOpacity(Expression.raw("""["case",[">",["get","age"],60],0.45,1.0]"""))))
        s.addLayer(SymbolLayer("buddy-label", SRC_BUDDIES).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(13f),
            textColor(Expression.get("c")), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(2f),
            textOffset(arrayOf(0f, 1.2f)), textAnchor(Property.TEXT_ANCHOR_TOP), textOptional(true)))

        // Other Pilots (other apps / trackers via OGN): a white dot with a dark slate ring, so they never look like
        // SkyNav buddies; label as chosen for buddies (type PG/HG, height, climb), faded when the position is old
        s.addSource(GeoJsonSource(SRC_OTHERS))
        s.addLayer(CircleLayer("other-dot", SRC_OTHERS).withProperties(
            circleRadius(7f), circleColor(0xFFFFFFFF.toInt()), circleStrokeColor(OTHER_COLOR_INT), circleStrokeWidth(3.5f),
            org.maplibre.android.style.layers.PropertyFactory.circleOpacity(Expression.raw("""["case",[">",["get","age"],60],0.45,1.0]""")),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity(Expression.raw("""["case",[">",["get","age"],60],0.45,1.0]"""))))
        s.addLayer(SymbolLayer("other-label", SRC_OTHERS).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(12f),
            textColor(OTHER_COLOR_INT), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(2f),
            org.maplibre.android.style.layers.PropertyFactory.textOpacity(Expression.raw("""["case",[">",["get","age"],60],0.5,1.0]""")),
            textOffset(arrayOf(0f, 1.1f)), textAnchor(Property.TEXT_ANCHOR_TOP), textOptional(true)))

        // Air traffic (ADS-B): a plane or helicopter pointing along its track, labelled with its height relative to you
        // (+450 ↓) and callsign; red when it's close to your height and near, faded when the position is old
        s.addImage("traffic-plane", trafficIcon('A'))
        s.addImage("traffic-heli", trafficIcon('H'))
        // flight alert: black dashed line from you to the nearest aircraft within 5 km
        s.addSource(GeoJsonSource(SRC_TRAFFIC_LINE))
        s.addLayer(LineLayer("traffic-line", SRC_TRAFFIC_LINE).withProperties(
            lineColor("#000000"), lineWidth(2f), lineOpacity(0.85f), lineDasharray(arrayOf(3f, 2.5f))))
        // aircraft conflict (red / amber): the zone around you (500 m), the aircraft's path relative to you (dashed),
        // the part of it inside the zone (thick), a bold line from you to it and a ring round it
        s.addSource(GeoJsonSource(SRC_CONFLICT))
        val cCol = Expression.raw("""["case",["==",["get","lvl"],2],"#d50000","#ff8f00"]""")
        s.addLayer(FillLayer("conflict-zone", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"zone"]"""))
            .withProperties(fillColor(cCol), fillOpacity(0.15f)))
        s.addLayer(LineLayer("conflict-zone-line", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"zone"]"""))
            .withProperties(lineColor(cCol), lineWidth(2f)))
        s.addLayer(LineLayer("conflict-path", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"path"]"""))
            .withProperties(lineColor(cCol), lineWidth(2.5f), lineDasharray(arrayOf(2.5f, 2f))))
        s.addLayer(LineLayer("conflict-cross", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"cross"]"""))
            .withProperties(lineColor("#8e0000"), lineWidth(8f), lineCap(Property.LINE_CAP_ROUND)))
        s.addLayer(LineLayer("conflict-line", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"line"]"""))
            .withProperties(lineColor(cCol), lineWidth(6f), lineCap(Property.LINE_CAP_ROUND)))
        s.addLayer(CircleLayer("conflict-ring", SRC_CONFLICT).withFilter(Expression.raw("""["==",["get","k"],"ring"]"""))
            .withProperties(circleRadius(36f), circleOpacity(0f), circleStrokeColor(cCol), circleStrokeWidth(5f)))
        s.addSource(GeoJsonSource(SRC_TRAFFIC))
        s.addLayer(SymbolLayer("traffic-icon", SRC_TRAFFIC).withProperties(
            org.maplibre.android.style.layers.PropertyFactory.iconImage(Expression.raw("""["case",["==",["get","k"],"H"],"traffic-heli","traffic-plane"]""")),
            org.maplibre.android.style.layers.PropertyFactory.iconRotate(Expression.get("r")),
            org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            org.maplibre.android.style.layers.PropertyFactory.iconSize(0.55f), org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true), org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true),
            org.maplibre.android.style.layers.PropertyFactory.iconOpacity(Expression.raw("""["case",[">",["get","age"],30],0.45,1.0]"""))))
        s.addLayer(SymbolLayer("traffic-label", SRC_TRAFFIC).withProperties(
            textField(Expression.get("label")), textFont(FONT_BOLD), textSize(12f),
            textColor(Expression.raw("""["case",["==",["get","near"],1],"#d50000","#1a237e"]""")),
            textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(2f),
            org.maplibre.android.style.layers.PropertyFactory.textOpacity(Expression.raw("""["case",[">",["get","age"],30],0.5,1.0]""")),
            textOffset(arrayOf(0f, 2.5f)), textAnchor(Property.TEXT_ANCHOR_TOP), textOptional(true)))

        // Convergence: forecast (purple squares, stronger = darker) under the lines from pilots' winds (orange; a faint
        // dashed line joins the two winds that make each one)
        s.addSource(GeoJsonSource(SRC_CONV_FC))
        // the calm wash (as on wind-speed maps like Windy): darker purple where the forecast wind is calmer, under ~8 km/h
        s.addLayer(FillLayer("conv-fc", SRC_CONV_FC).withFilter(Expression.raw("""["==",["get","k"],"calm-cell"]""")).withProperties(
            fillColor("#6a1b9a"), fillOpacity(Expression.raw("""["*",["interpolate",["linear"],["get","c"],0,0.08,1,0.55],["coalesce",["get","f"],1]]""")),
            org.maplibre.android.style.layers.PropertyFactory.fillAntialias(false)))   // no seams between the pieces
        // forecast meeting lines (where neighbouring forecast winds blow towards each other), purple
        s.addLayer(LineLayer("conv-fline", SRC_CONV_FC).withFilter(Expression.raw("""["==",["get","k"],"fline"]""")).withProperties(
            lineColor("#6a1b9a"), lineOpacity(0.85f), lineCap(Property.LINE_CAP_ROUND),
            lineWidth(Expression.raw("""["interpolate",["linear"],["get","c"],0.0002,2.5,0.001,7]"""))))
        // calm forecast points (under ~5 km/h): a small ring instead of an arrow
        s.addLayer(CircleLayer("conv-calm", SRC_CONV_FC).withFilter(Expression.raw("""["==",["get","k"],"calm"]""")).withProperties(
            circleRadius(5f), circleOpacity(0f), circleStrokeColor("#4a148c"),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(1.5f),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity(0.75f)))
        // the forecast wind at each grid point: an arrow the same size on screen at any zoom (a little bigger for a
        // stronger wind), turned to where the wind blows
        s.addImage("conv-arrow-icon", windArrowIcon())
        s.addLayer(SymbolLayer("conv-arrow", SRC_CONV_FC).withFilter(Expression.raw("""["==",["get","k"],"arrow"]""")).withProperties(
            org.maplibre.android.style.layers.PropertyFactory.iconImage("conv-arrow-icon"), org.maplibre.android.style.layers.PropertyFactory.iconRotate(Expression.get("r")),
            org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            org.maplibre.android.style.layers.PropertyFactory.iconSize(Expression.raw("""["interpolate",["linear"],["get","s"],1.4,0.55,8,1.0]""")),
            org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true), org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true), org.maplibre.android.style.layers.PropertyFactory.iconOpacity(0.8f)))
        s.addSource(GeoJsonSource(SRC_CONV))
        s.addLayer(FillLayer("conv-band", SRC_CONV).withFilter(Expression.raw("""["==",["get","k"],"band"]""")).withProperties(
            fillColor("#ffa726"), fillOpacity(Expression.raw("""["interpolate",["linear"],["get","c"],0.0001,0.12,0.0006,0.35]"""))))
        s.addLayer(LineLayer("conv-band-edge", SRC_CONV).withFilter(Expression.raw("""["==",["get","k"],"band"]""")).withProperties(
            lineColor("#fb8c00"), lineWidth(1.2f), lineOpacity(0.7f), lineDasharray(arrayOf(4f, 2f))))
        s.addLayer(LineLayer("conv-pair", SRC_CONV).withFilter(Expression.raw("""["==",["get","k"],"pair"]""")).withProperties(
            lineColor("#ff6d00"), lineWidth(1.2f), lineOpacity(0.5f), lineDasharray(arrayOf(2f, 3f))))
        s.addLayer(LineLayer("conv-line", SRC_CONV).withFilter(Expression.raw("""["==",["get","k"],"line"]""")).withProperties(
            lineColor("#ff6d00"), lineOpacity(0.9f), lineCap(Property.LINE_CAP_ROUND),
            lineWidth(Expression.raw("""["interpolate",["linear"],["get","c"],0.0002,3,0.001,8]"""))))

        // Low down: where you can still land. Green = the half towards the wind (you arrive into wind or across it),
        // amber = downwind of you (reachable, but you'd arrive with the wind behind you). Inside the dashed inner ring
        // (30% worse glide) the colour is stronger; out to the solid outer ring (full glide) lighter.
        s.addSource(GeoJsonSource(SRC_REACH))
        val reachCol = Expression.raw("""["case",["==",["get","s"],1],"#2e7d32","#ef6c00"]""")
        s.addLayer(FillLayer("reach-fill", SRC_REACH).withFilter(Expression.raw("""["==",["geometry-type"],"Polygon"]""")).withProperties(
            fillColor(reachCol), fillOpacity(Expression.raw("""["case",["==",["get","p"],"core"],0.2,0.09]"""))))
        s.addLayer(LineLayer("reach-max", SRC_REACH).withFilter(Expression.raw("""["==",["get","k"],"max"]""")).withProperties(
            lineColor(reachCol), lineWidth(2.5f), lineOpacity(0.9f), lineJoin(Property.LINE_JOIN_ROUND)))
        s.addLayer(LineLayer("reach-min", SRC_REACH).withFilter(Expression.raw("""["==",["get","k"],"min"]""")).withProperties(
            lineColor(reachCol), lineWidth(2f), lineOpacity(0.9f), lineJoin(Property.LINE_JOIN_ROUND), lineDasharray(arrayOf(2f, 1.5f))))
        // where you'd touch down at your measured glide, straight on: a line from you and a filled dot (same size at any zoom)
        s.addLayer(LineLayer("reach-spotline", SRC_REACH).withFilter(Expression.raw("""["==",["get","k"],"spotline"]""")).withProperties(
            lineColor("#263238"), lineWidth(2f), lineOpacity(0.85f), lineCap(Property.LINE_CAP_ROUND)))
        s.addLayer(CircleLayer("reach-spot", SRC_REACH).withFilter(Expression.raw("""["==",["get","k"],"spot"]""")).withProperties(
            circleRadius(6f), circleColor(reachCol), circleStrokeColor("#ffffff"),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2.5f)))

        // In flight: line back to the takeoff point, green = within glide, red = not
        s.addSource(GeoJsonSource(SRC_HOME, exact))
        s.addLayer(LineLayer("home-line", SRC_HOME).withFilter(Expression.raw("""["==",["get","k"],"ln"]""")).withProperties(
            lineColor(Expression.raw("""["case",["==",["get","ok"],1],"#19a64a","#e53935"]""")),
            lineWidth(3f), lineOpacity(0.9f), lineDasharray(arrayOf(3f, 2f))))
        s.addLayer(CircleLayer("home-dot", SRC_HOME).withFilter(Expression.raw("""["==",["get","k"],"pt"]""")).withProperties(
            circleRadius(6f), circleColor(0xFFFFFFFF.toInt()),
            circleStrokeColor(Expression.raw("""["case",["==",["get","ok"],1],"#19a64a","#e53935"]""")),
            circleStrokeWidth(3f)))

        // "Go to": dashed green line from the glider, green ring + name at the target
        s.addSource(GeoJsonSource(SRC_GOTO))
        s.addLayer(LineLayer("goto-line", SRC_GOTO).withFilter(Expression.raw("""["==",["get","k"],"ln"]""")).withProperties(
            lineColor(0xFF0A9D58.toInt()), lineWidth(4f), lineDasharray(arrayOf(2f, 1.2f))))
        s.addLayer(CircleLayer("goto-ring", SRC_GOTO).withFilter(Expression.raw("""["==",["get","k"],"pt"]""")).withProperties(
            circleRadius(13f), circleColor(0xFF0A9D58.toInt()), circleOpacity(0.18f),
            circleStrokeColor(0xFF0A9D58.toInt()), circleStrokeWidth(4f)))
        s.addLayer(SymbolLayer("goto-label", SRC_GOTO).withFilter(Expression.raw("""["==",["get","k"],"pt"]""")).withProperties(
            textField(Expression.get("name")), textFont(FONT_BOLD), textSize(14f),
            textColor(0xFF075E35.toInt()), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(2.5f),
            textOffset(arrayOf(0f, -1.6f)), textAnchor(Property.TEXT_ANCHOR_BOTTOM), textAllowOverlap(true)))

        // Waypoints: blue dot with a white ring, dark-blue label with white halo
        s.addLayer(CircleLayer("wpt-dot", SRC_WPT).withProperties(
            circleRadius(6f), circleColor(BLUE),
            circleStrokeColor(0xFFFFFFFF.toInt()), circleStrokeWidth(2.5f)))
        s.addLayer(SymbolLayer("wpt-label", SRC_WPT).withProperties(
            textField(Expression.get("name")), textFont(FONT_BOLD), textSize(13f),
            textColor(0xFF0B2A6F.toInt()), textHaloColor(0xFFFFFFFF.toInt()), textHaloWidth(2f),
            textOffset(arrayOf(0f, 0.9f)), textAnchor(Property.TEXT_ANCHOR_TOP), textOptional(true)))
    }

    // ---------------- GeoJSON builders ----------------

    fun airspaceJson(list: List<Airspace>, lat: Double, lon: Double, radiusM: Double = 150_000.0): String = MapOverlays.airspaceJson(list, lat, lon, radiusM)

    fun cylindersJson(task: Task?, state: TaskState): String = MapOverlays.cylindersJson(task, state)

    /** Whole optimised task route (blue). */
    /** The optimised route: with [ahead] (in flight: from the next cylinder on, as optimised from where you are now,
     *  so it follows the turnpoints as you actually tagged them), else the whole task from its first point. */
    fun routeJson(task: Task?, ahead: List<com.skynav.core.TaskGeometry.P>? = null): String = MapOverlays.routeJson(task, ahead)

    /** FAI areas plus the A–B leg as GeoJSON. */
    fun faiJson(f: com.skynav.core.FaiState): String = MapOverlays.faiJson(f)

    /** Purple leg from the glider to the next cylinder's optimised touch point. */
    fun nextLegJson(state: TaskState, lat: Double?, lon: Double?): String = MapOverlays.nextLegJson(state, lat, lon)

    /** Ring of the start cylinder with its gate state, or an empty collection when not needed. */
    fun startJson(task: Task?, open: Boolean?): String = MapOverlays.startJson(task, open)

    /**
     * Distance rings centred on (lat, lon): the [RING_KM] rings between 12 % of the half screen height and
     * the half screen diagonal ([halfH], [halfDiag] in metres), at most four.
     */
    fun ringsJson(lat: Double, lon: Double, halfH: Double, halfDiag: Double): String {
        val radii = RING_KM.map { it * 1000 }.filter { it >= halfH * 0.12 && it <= halfDiag }.takeLast(4)
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        radii.forEachIndexed { n, r ->
            if (n > 0) sb.append(',')
            sb.append("""{"type":"Feature","properties":{"label":"${com.skynav.ui.Fmt.distStr(r)}"},"geometry":{"type":"LineString","coordinates":[""")
            for (k in 0..120) {
                val a = 2 * Math.PI * k / 120
                val la = lat + Math.toDegrees(r * cos(a) / Geo.EARTH_RADIUS_M)
                val lo = lon + Math.toDegrees(r * sin(a) / (Geo.EARTH_RADIUS_M * cos(Math.toRadians(lat))))
                if (k > 0) sb.append(','); coord(sb, la, lo)
            }
            sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /** Line from the glider back to takeoff, coloured by whether takeoff is within glide. */
    /** Convergence lines from pilots' winds: the line where they meet, and a faint line between the two winds. */
    fun convergenceJson(lines: List<com.skynav.core.Convergence.Line>, bands: List<com.skynav.core.Convergence.Band>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        bands.forEach { b ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"band","c":${b.strength}},"geometry":{"type":"Polygon","coordinates":[[""")
            (b.corners + b.corners.first()).forEachIndexed { i, (la, lo) -> if (i > 0) sb.append(','); coord(sb, la, lo) }
            sb.append("]]}}")
        }
        val pairs = lines.map { (it.from.lat to it.from.lon) to (it.to.lat to it.to.lon) }
        lines.forEachIndexed { i, l ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"line","c":${l.strength}},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, l.aLat, l.aLon); sb.append(','); coord(sb, l.bLat, l.bLon); sb.append("]}}")
            pairs.getOrNull(i)?.let { (a, b) ->
                sb.append(""",{"type":"Feature","properties":{"k":"pair"},"geometry":{"type":"LineString","coordinates":[""")
                coord(sb, a.first, a.second); sb.append(','); coord(sb, b.first, b.second); sb.append("]}}") }
        }
        return sb.append("]}").toString()
    }

    /** Forecast convergence: the [calm] wash (pieces from ConvergenceStore.calmAt), the meeting [lines], and the wind
     *  ([winds]: lat, lon, east, north m/s) as arrow icons (direction "r" ° it blows to, speed "s" m/s) at their point;
     *  calm points (under ~5 km/h) get a ring instead when there's no wash ([rings]). */
    fun convergenceCellsJson(calm: List<DoubleArray>, winds: List<DoubleArray> = emptyList(),
                             lines: List<com.skynav.core.Convergence.Seg> = emptyList(), rings: Boolean = true): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        lines.forEach { l ->
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"k":"fline","c":${l.strength}},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, l.aLat, l.aLon); sb.append(','); coord(sb, l.bLat, l.bLon); sb.append("]}}")
        }
        winds.forEach { w ->
            val sp = Math.hypot(w[2], w[3])
            if (sp < com.skynav.core.Convergence.CALM) {
                if (!rings) return@forEach            // the wash shows it
                if (!first) sb.append(','); first = false
                sb.append("""{"type":"Feature","properties":{"k":"calm"},"geometry":{"type":"Point","coordinates":""")
                coord(sb, w[0], w[1]); sb.append("}}"); return@forEach
            }
            // a point with the direction the wind blows to (° from north) and its speed (m/s): drawn as an icon
            if (!first) sb.append(','); first = false
            val towards = (Math.toDegrees(Math.atan2(w[2], w[3])) + 360) % 360
            sb.append("""{"type":"Feature","properties":{"k":"arrow","r":${"%.0f".format(java.util.Locale.US, towards)},"s":${"%.1f".format(java.util.Locale.US, sp)}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, w[0], w[1]); sb.append("}}")
        }
        calm.forEach { c ->
            if (!first) sb.append(','); first = false
            // "f": faded towards the grid's edge (no hard square edge on the map)
            sb.append("""{"type":"Feature","properties":{"k":"calm-cell","c":${"%.2f".format(java.util.Locale.US, c[4])},"f":${"%.2f".format(java.util.Locale.US, c.getOrElse(5) { 1.0 })}},"geometry":{"type":"Polygon","coordinates":[[""")
            coord(sb, c[0] - c[2], c[1] - c[3]); sb.append(','); coord(sb, c[0] - c[2], c[1] + c[3]); sb.append(',')
            coord(sb, c[0] + c[2], c[1] + c[3]); sb.append(','); coord(sb, c[0] + c[2], c[1] - c[3]); sb.append(',')
            coord(sb, c[0] - c[2], c[1] - c[3]); sb.append("]]}}")
        }
        return sb.append("]}").toString()
    }

    /**
     * Landing area for [outer] and [inner] (one point per direction, as LandingReach.area) around [center]; [into]
     * from LandingReach.intoWind. Each half (into wind "s":1, downwind "s":0) gets its inner area ("p":"core"), the
     * band out to the outer ring ("p":"band") and its pieces of the two rings ("k":"max"/"min"). The halves meet
     * half-way between two directions.
     */
    fun reachJson(outer: List<Pair<Double, Double>>, inner: List<Pair<Double, Double>>, into: BooleanArray,
                  center: Pair<Double, Double>,
                  /** Predicted touchdown at the measured glide (LandingReach.spot), and whether that's into wind. */
                  spot: Pair<Double, Double>? = null, spotIntoWind: Boolean = true): String {
        val n = outer.size
        if (n < 3 || inner.size != n || into.size != n) return """{"type":"FeatureCollection","features":[]}"""
        fun mid(r: List<Pair<Double, Double>>, a: Int) = r[a % n].let { p -> r[(a + 1) % n].let { q -> (p.first + q.first) / 2 to (p.second + q.second) / 2 } }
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
            // runs of directions on the same side, going round from the start of one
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
            f += """{"type":"Feature","properties":{"k":"spot","s":$sv},"geometry":{"type":"Point","coordinates":[${"%.6f".format(java.util.Locale.US, spot.second)},${"%.6f".format(java.util.Locale.US, spot.first)}]}}"""
        }
        return """{"type":"FeatureCollection","features":[${f.joinToString(",")}]}"""
    }

    fun homeJson(toLat: Double, toLon: Double, lat: Double, lon: Double, reachable: Boolean): String = MapOverlays.homeJson(toLat, toLon, lat, lon, reachable)

    fun gotoJson(name: String, lat: Double, lon: Double, fromLat: Double, fromLon: Double, hasFix: Boolean): String = MapOverlays.gotoJson(name, lat, lon, fromLat, fromLon, hasFix)

    fun offlineJson(list: List<OfflineAreaInfo>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, a ->
            if (i > 0) sb.append(',')
            val b = a.box
            sb.append("""{"type":"Feature","properties":{"name":""").append(q(a.name + if (a.complete) "" else " (incomplete)"))
                .append("""},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, b.south, b.west); sb.append(','); coord(sb, b.north, b.west); sb.append(',')
            coord(sb, b.north, b.east); sb.append(','); coord(sb, b.south, b.east); sb.append(',')
            coord(sb, b.south, b.west)
            sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /** Thermal triggers: a point on the ground where each thermal starts and a line up to its dot as drawn. */
    fun triggersJson(list: List<com.skynav.core.LiveThermals.Dot>, trig: List<Pair<Double, Double>?>, at: List<Pair<Double, Double>?>?): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        var first = true
        list.forEachIndexed { i, t ->
            val g = trig.getOrNull(i) ?: return@forEachIndexed
            val d = at?.getOrNull(i) ?: (t.lat to t.lon)
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"i":$i,"age":${t.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, g.first, g.second); sb.append("}},")
            sb.append("""{"type":"Feature","properties":{"i":$i},"geometry":{"type":"LineString","coordinates":[""")
            coord(sb, g.first, g.second); sb.append(','); coord(sb, d.first, d.second); sb.append("]}}")
        }
        return sb.append("]}").toString()
    }

    /** [at]: where to draw each dot (the core at your height), or null for where it was reported. */
    fun liveThermalsJson(list: List<com.skynav.core.LiveThermals.Dot>, at: List<Pair<Double, Double>?>? = null): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, t ->
            if (i > 0) sb.append(',')
            val mins = (t.ageS / 60).coerceAtLeast(0)
            val label = "+${"%.1f".format(java.util.Locale.US, t.avg)} · ${com.skynav.ui.Fmt.alt(t.top.toDouble())} ${com.skynav.ui.Fmt.altU}\n" +
                (if (mins < 1) "now" else if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min") + (if (t.pilots > 1) " · ${t.pilots} pilots" else "")
            sb.append("""{"type":"Feature","properties":{"i":$i,"avg":${t.avg},"age":${t.ageS},"kd":"${t.kind}","label":""").append(q(label))
                .append("""},"geometry":{"type":"Point","coordinates":""")
            val p = at?.getOrNull(i)
            coord(sb, p?.first ?: t.lat, p?.second ?: t.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    /** Live-thermal symbol: a golden circle with a bold T and a dark outline, readable on any map. */
    /** Forecast wind arrow, pointing up (north) before it's turned: a shaft and a head, dark purple with a white edge. */
    fun windArrowIcon(): android.graphics.Bitmap {
        val w = 36; val h = 64
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val path = android.graphics.Path().apply {
            moveTo(w / 2f, 3f); lineTo(w - 4f, 26f); lineTo(w / 2f + 5f, 22f); lineTo(w / 2f + 5f, h - 4f)
            lineTo(w / 2f - 5f, h - 4f); lineTo(w / 2f - 5f, 22f); lineTo(4f, 26f); close()
        }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 5f; p.strokeJoin = android.graphics.Paint.Join.ROUND
        p.color = 0xFFFFFFFF.toInt(); c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xFF4a148c.toInt(); c.drawPath(path, p)
        return b
    }

    /** Air traffic symbol, nose up (rotated to the track on the map): a plane, or a helicopter ('H'). Dark navy with a
     *  white edge, readable on any map. */
    fun trafficIcon(kind: Char): android.graphics.Bitmap {
        // drawn on a 96 grid, at twice that so it stays sharp at its size on the map (2× the first version)
        val n = 192
        val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        c.scale(2f, 2f)
        val path = android.graphics.Path()
        if (kind == 'H') {
            // body, tail boom and the rotor disc
            path.addOval(android.graphics.RectF(34f, 30f, 62f, 66f), android.graphics.Path.Direction.CW)
            path.addRect(android.graphics.RectF(45f, 62f, 51f, 90f), android.graphics.Path.Direction.CW)
            path.addRect(android.graphics.RectF(38f, 84f, 58f, 90f), android.graphics.Path.Direction.CW)
        } else {
            // fuselage, wings, tailplane
            path.moveTo(48f, 6f); path.lineTo(53f, 16f); path.lineTo(53f, 38f); path.lineTo(90f, 56f); path.lineTo(90f, 63f)
            path.lineTo(53f, 54f); path.lineTo(53f, 76f); path.lineTo(66f, 86f); path.lineTo(66f, 91f); path.lineTo(48f, 86f)
            path.lineTo(30f, 91f); path.lineTo(30f, 86f); path.lineTo(43f, 76f); path.lineTo(43f, 54f); path.lineTo(6f, 63f)
            path.lineTo(6f, 56f); path.lineTo(43f, 38f); path.lineTo(43f, 16f); path.close()
        }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 7f; p.strokeJoin = android.graphics.Paint.Join.ROUND
        p.color = 0xFFFFFFFF.toInt(); c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xFF1A237E.toInt(); c.drawPath(path, p)
        if (kind == 'H') {
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 4f
            c.drawCircle(48f, 46f, 34f, p.apply { color = 0xFF1A237E.toInt() })
        }
        return b
    }

    /** Air traffic as GeoJSON: rotation, kind, age, and a label with the height relative to you (m) and the callsign;
     *  "near": within 5 km and 500 m of your height (red). */
    fun trafficJson(list: List<com.skynav.core.Traffic>, lat: Double, lon: Double, alt: Double): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, t ->
            if (i > 0) sb.append(',')
            // drawn where it is now (its last position moved on along its track), as the flight alert line
            val age = t.age()
            val (tLat, tLon) = com.skynav.core.TrafficAlert.movedOn(t)
            val dz = t.alt + (t.vr ?: 0.0) * age.coerceAtMost(60) - alt
            val arrow = when { (t.vr ?: 0.0) > 2.5 -> " ↑"; (t.vr ?: 0.0) < -2.5 -> " ↓"; else -> "" }
            val rel = (if (dz >= 0) "+" else "−") + com.skynav.ui.Fmt.alt(kotlin.math.abs(dz)) + arrow
            val label = listOf(rel, t.callsign.ifBlank { t.type }).filter { it.isNotBlank() }.joinToString("\n")
            val near = Geo.distance(lat, lon, tLat, tLon) <= 5000 && kotlin.math.abs(dz) <= 500
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(label))
                .append(""","id":${q("t:" + t.id)},"k":"${t.kind}","r":${t.trk},"age":$age,"near":${if (near) 1 else 0}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, tLat, tLon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    /** The aircraft conflict on the map (see the layers): zone around you, its relative path, the part inside the
     *  zone, the line from you to it ([tLat], [tLon]: where it is now) and the ring round it. */
    fun conflictJson(c: com.skynav.core.TrafficAlert.Conflict?, lat: Double, lon: Double, tLat: Double, tLon: Double): String {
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

    /** Golden circle with a T (thermal), or with an L (lift that isn't a thermal; drawn a little smaller). */
    fun thermalIcon(kind: Char = 'T'): android.graphics.Bitmap {
        val n = 96; val l = kind == 'L'
        val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFFFB300.toInt(); c.drawCircle(n / 2f, n / 2f, 40f, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 7f; p.color = 0xFF4a2f00.toInt(); c.drawCircle(n / 2f, n / 2f, 40f, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xFF3a2400.toInt()
        p.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        p.textSize = 58f; p.textAlign = android.graphics.Paint.Align.CENTER
        c.drawText(if (l) "L" else "T", n / 2f, n / 2f - (p.descent() + p.ascent()) / 2f, p)
        return b
    }

    /** One colour per pilot (same pilot, same colour), from a set that avoids the golden thermal colour. */
    private val BUDDY_COLORS = listOf("#e6194b", "#4363d8", "#2e9e4f", "#911eb4", "#0097a7", "#f032e6", "#800000", "#000075", "#469990", "#c2185b")
    fun buddyColor(id: String): String = MapOverlays.pilotColor(id)

    /** The code (3 letters), height (no unit) and climb, as chosen in SkyNav Buddies: "ROH 1450 +1.2". */
    fun buddyLabel(b: com.skynav.service.Buddy, f: com.skynav.service.FlightRepository.BuddyFilter): String =
        listOfNotNull(b.mapName, com.skynav.ui.Fmt.alt(b.alt.toDouble()).takeIf { f.showAlt },
            com.skynav.ui.Fmt.vario(b.vario).takeIf { f.showVario }).joinToString(" ")

    /** Only the pilots ticked in "SkyNav Buddies" when that is chosen; the one you're going to always shows. */
    fun visibleBuddies(all: List<com.skynav.service.Buddy>, f: com.skynav.service.FlightRepository.BuddyFilter) =
        if (!f.onlyChosen) all else all.filter { it.id in f.chosen || it.id == f.follow }

    fun buddiesJson(list: List<com.skynav.service.Buddy>, f: com.skynav.service.FlightRepository.BuddyFilter = com.skynav.service.FlightRepository.BuddyFilter()): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, b ->
            if (i > 0) sb.append(',')
            // the code (3 letters), height (no unit) and climb, as chosen in SkyNav Buddies: "ROH 1450 +1.2"
            val label = buddyLabel(b, f)
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(label))
                .append(""","id":${q(b.id)},"c":"${buddyColor(b.id)}","age":${b.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, b.lat, b.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    const val OTHER_COLOR_INT = 0xFF37474F.toInt()

    /** Other Pilots: PG / HG, then height and climb as chosen for SkyNav buddies ("PG 1450 +1.2"). */
    fun othersJson(list: List<com.skynav.service.Buddy>, f: com.skynav.service.FlightRepository.BuddyFilter): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, b ->
            if (i > 0) sb.append(',')
            val label = listOfNotNull(b.short.ifBlank { "PG" }, com.skynav.ui.Fmt.alt(b.alt.toDouble()).takeIf { f.showAlt },
                com.skynav.ui.Fmt.vario(b.vario).takeIf { f.showVario }).joinToString(" ")
            sb.append("""{"type":"Feature","properties":{"label":""").append(q(label))
                .append(""","id":${q(b.id)},"age":${b.ageS}},"geometry":{"type":"Point","coordinates":""")
            coord(sb, b.lat, b.lon)
            sb.append("}}")
        }
        return sb.append("]}").toString()
    }

    fun waypointsJson(list: List<Waypoint>, lat: Double, lon: Double, radiusM: Double = 100_000.0): String = MapOverlays.waypointsJson(list, lat, lon, radiusM)

    private fun coord(sb: StringBuilder, lat: Double, lon: Double): StringBuilder =
        sb.append('[').append(String.format(Locale.US, "%.6f,%.6f", lon, lat)).append(']')

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}

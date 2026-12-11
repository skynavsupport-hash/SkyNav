package com.skynav.ui.fly

import com.skynav.core.FlightData

/**
 * Spoken readout: the values the pilot chose (Settings → Sound & voice → Spoken readout, from the same list as the
 * tiles) read aloud when they tap 🔊 on the flying screen, or every few minutes in flight if they chose that.
 * "Altitude 1450 metres. Above ground 620 metres. Average climb up 1.2." Values a tile would show as "--" are left out.
 */
object Readout {
    /** Nothing at first: each pilot picks what they want to hear. */
    const val DEFAULT = ""

    fun parse(s: String): List<Inst> = s.split(',').mapNotNull { Inst.parse(it) }.distinct()

    /** The sentence for [list] now, or null if none of them has a value. */
    fun text(list: List<Inst>, d: FlightData): String? =
        list.mapNotNull { spoken(it, d) }.takeIf { it.isNotEmpty() }?.joinToString(". ", postfix = ".")

    /** One value as words: its name, the number, the unit said out ("metres", "kilometres per hour"). */
    fun spoken(i: Inst, d: FlightData): String? {
        val s = runCatching { i.show(d) }.getOrNull() ?: return null
        // arrows and ticks are for the eye; keep the number
        var v = s.value.filter { it.isLetterOrDigit() || it in ".:+-−" }.trim()
        if (v.isEmpty() || v == "--") return when (i) { Inst.FAI_CLOSE -> if ("✓" in s.value) "Triangle closed" else null; else -> null }
        // under the ground (a GPS or terrain error): "Below ground 80 metres", not "Above ground -80 metres"
        if (i == Inst.AGL && (v.startsWith("-") || v.startsWith("−")))
            return listOf("Below ground", v.drop(1), unitWords(s.unit)).filter { it.isNotBlank() }.joinToString(" ")
        val climb = i in CLIMBS
        v = when {
            climb && v.startsWith("-") || climb && v.startsWith("−") -> "down " + v.drop(1)
            climb && v.startsWith("+") -> "up " + v.drop(1)
            climb && v.trimStart('0', '.').isNotEmpty() && v.toDoubleOrNull()?.let { it > 0 } == true -> "up $v"
            i in RELATIVE && v.startsWith("+") -> "plus " + v.drop(1)
            i in RELATIVE && (v.startsWith("-") || v.startsWith("−")) -> "minus " + v.drop(1)
            v == "IN" -> "inside"
            v == "OPEN" -> "open"
            v == "BLUE" -> "blue, no clouds"
            v in COMPASS -> COMPASS.getValue(v)
            else -> v
        }
        val unit = unitWords(s.unit)
        return listOf(NAMES[i] ?: i.title, v, unit).filter { it.isNotBlank() }.joinToString(" ")
    }

    private val COMPASS = mapOf("N" to "north", "NE" to "north-east", "E" to "east", "SE" to "south-east",
        "S" to "south", "SW" to "south-west", "W" to "west", "NW" to "north-west")
    private val CLIMBS = setOf(Inst.VARIO, Inst.AVG, Inst.THERMAL_AVG, Inst.MAX_CLIMB, Inst.NETTO, Inst.NETTO_EST, Inst.AVG_NETTO, Inst.AVG_NETTO_EST)
    private val RELATIVE = setOf(Inst.ARR_TAKEOFF, Inst.GOTO_ARR, Inst.ARR_GOAL, Inst.FC_TO_TOP, Inst.TEMP_TREND)

    /** Shorter spoken names where the picker's title is long. */
    private val NAMES = mapOf(
        Inst.AGL to "Above ground", Inst.AVG to "Average climb", Inst.AVG_NETTO to "Average netto", Inst.AVG_NETTO_EST to "Average netto", Inst.GPS_ALT to "GPS altitude", Inst.GROUND to "Terrain",
        Inst.LD to "Glide", Inst.WIND to "Wind", Inst.WIND_DIR to "from", Inst.THERMAL_AVG to "Thermal average",
        Inst.CORE to "Core", Inst.DIST_TAKEOFF to "From takeoff", Inst.MAX_CLIMB to "Best climb", Inst.CLOCK to "Time",
        Inst.NEXT_DIST to "Next turnpoint", Inst.GOAL_DIST to "To goal", Inst.REQ_LD to "Required glide",
        Inst.ARR_GOAL to "Arrival at goal", Inst.START_IN to "Start in", Inst.GOTO_DIST to "Go to",
        Inst.GOTO_ARR to "Arrival at go to", Inst.ARR_TAKEOFF to "Arrival at takeoff", Inst.XC_DIST to "XC distance",
        Inst.FAI_TRI to "Triangle if closed now", Inst.FAI_CLOSE to "To close the triangle", Inst.FAI_TO_AREA to "FAI area",
        Inst.FAI_BEST to "Best FAI triangle", Inst.FLAT_BEST to "Best flat triangle", Inst.FC_BASE to "Cloudbase", Inst.CB_MEAS to "Cloudbase measured", Inst.CB_TO to "To cloudbase",
        Inst.FC_TOP to "Lift top", Inst.FC_TO_TOP to "To lift top", Inst.VV_HEADING to "Heading", Inst.HEADING_DEG to "Heading", Inst.G_LOAD to "G",
    )

    private fun unitWords(u: String): String = when (u.trim()) {
        "m" -> "metres"; "ft" -> "feet"; "km" -> "kilometres"; "mi" -> "miles"; "nm" -> "nautical miles"
        "km/h" -> "kilometres per hour"; "mph" -> "miles per hour"; "kt" -> "knots"
        "m/s", "ft/min" -> ""   // "up 1.2" says enough
        "°" -> "degrees"; "°C" -> "degrees"; "°C/min" -> "degrees a minute"; "%" -> "percent"; "G" -> ""
        else -> u.replace("VV", "").trim().let { if (it.startsWith("°")) "degrees" else it }
    }
}

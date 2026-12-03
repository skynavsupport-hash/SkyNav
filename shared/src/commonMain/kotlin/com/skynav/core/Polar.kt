package com.skynav.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A paraglider's speed polar: still-air sink (m/s, positive down) at each airspeed, as a parabola through
 * three points: best sink, trim and full bar. Speeds in km/h as pilots know them.
 */
data class Polar(
    val minSinkKmh: Double, val minSink: Double,
    val trimKmh: Double, val trimSink: Double,
    val fullKmh: Double, val fullSink: Double,
) {
    // sink(v): the parabola through the three points (Lagrange form), v in m/s
    private val x1 = minSinkKmh / 3.6; private val x2 = trimKmh / 3.6; private val x3 = fullKmh / 3.6
    private fun para(x: Double) =
        minSink * (x - x2) * (x - x3) / ((x1 - x2) * (x1 - x3)) +
        trimSink * (x - x1) * (x - x3) / ((x2 - x1) * (x2 - x3)) +
        fullSink * (x - x1) * (x - x2) / ((x3 - x1) * (x3 - x2))

    /** Still-air sink at airspeed [v] m/s, straight flight (kept inside the flyable range). */
    fun sink(v: Double): Double {
        val x = v.coerceIn(minSinkKmh / 3.6 * 0.8, fullKmh / 3.6 * 1.1)
        return para(x).coerceAtLeast(minSink * 0.9)
    }

    /** Sink while turning at [turnRate] rad/s: bank from the turn, load factor n = 1/cos(bank), sink × n^1.5. */
    fun sinkTurning(v: Double, turnRate: Double): Double {
        val bank = atan(abs(v * turnRate) / 9.81).coerceAtMost(KMath.toRadians(60.0))
        val n = 1.0 / cos(bank)
        return sink(v) * n.pow(1.5)
    }

    companion object {
        /**
         * Typical figures per wing class (km/h, m/s). Trim and top speed with their sinks: Flybubble, "Speed to fly
         * basics" (class table). Best sink isn't in that table: 4 km/h slower than trim, 0.05 m/s less (typical
         * shape). EN-A isn't in it either: estimated a little slower and sinkier than EN-B. A starting point:
         * the pilot's own wing figures (Settings → Pilot) replace them.
         */
        val CLASSES = linkedMapOf(
            "A" to Polar(31.0, 1.10, 35.0, 1.15, 45.0, 1.95),
            "B" to Polar(32.0, 1.06, 36.0, 1.11, 48.0, 1.90),
            "B+" to Polar(32.0, 1.00, 36.0, 1.05, 50.0, 1.85),
            "C" to Polar(33.0, 0.98, 37.0, 1.03, 53.0, 1.84),
            // EN-C two-liners: faster on bar than the 3-line C row (reviews: Artik R ≈ +18 km/h over trim). Top speed
            // and its sink are an estimate (glide at full bar ≈ 8.3, as the C row's).
            "C2" to Polar(33.0, 0.98, 37.0, 1.03, 55.0, 1.84),
            "D" to Polar(33.0, 0.93, 37.0, 0.98, 56.0, 1.83),
            "CCC" to Polar(33.0, 0.88, 37.0, 0.93, 62.0, 1.91),
        )
        /**
         * Wings most flown at Kamshet / Panchgani, each matched to its row of the class table (makers don't
         * publish trim, top-speed and sink figures for most of them). "B" = easy / mid EN-B, "B+" = high EN-B.
         */
        val WINGS: List<Pair<String, String>> = listOf(
            "Niviuk Koyot 5" to "A", "Niviuk Hook 6" to "B", "Niviuk Hiko" to "B", "Niviuk Ikuma 3" to "B+",
            "Niviuk Artik R" to "C2", "Niviuk Artik R 2" to "C2", "Niviuk Peak 6" to "D", "Niviuk Icepeak X-One" to "CCC",
            "Advance Epsilon DLS" to "B", "Advance Iota DLS" to "B+", "Advance Sigma DLS" to "C", "Advance Omega ULS" to "D",
            "Gin Explorer 3" to "B+", "Gin Bonanza 3" to "C2", "Gin Camino 2" to "C2", "Gin Boomerang 12" to "CCC",
            "777 Rook 3" to "B+", "777 Rook 4" to "B+",
            "AirDesign Rise 5" to "B+", "AirDesign Volt 5" to "C2",
            "Sky Kudos 2" to "B", "Sky Apollo 3" to "B+", "Sky Apollo 3 Light" to "B+",
            "Ozone Buzz Z7" to "B", "Ozone Rush 6" to "B+", "Ozone Swift 6" to "B+", "Ozone Delta 4" to "C", "Ozone Delta 5" to "C2",
            "Ozone Alpina 4" to "C", "Ozone Alpina 5" to "C2", "Ozone Photon" to "C2", "Ozone Zeolite 2" to "D", "Ozone Zeolite GT" to "D", "Ozone Zeno 2" to "D", "Ozone Enzo 3" to "CCC",
            "BGD Adam 2" to "A", "BGD Magic 2" to "A", "BGD Epic" to "B", "BGD Epic Freestyle" to "B", "BGD Epic 2" to "B", "BGD Echo 2" to "B",
            "BGD Base 2" to "B+", "BGD Base 3" to "B+", "BGD Breeze" to "B+", "BGD Lynx" to "C", "BGD Lynx 2" to "C",
            "BGD Cure 2" to "C2", "BGD Cure 3" to "C2", "BGD Tigra" to "C2", "BGD Diva 2" to "D",
        )
        /**
         * Trim and top speed (km/h) where the maker publishes them (BGD spec pages). Sinks still come from the class
         * row, scaled to keep its glide at those speeds. Cure 2: XC Mag measured 39 / 59. Base 3: no maker figure;
         * Flybubble's review ≈ +14–15 km/h on bar. Cure 3: no figure yet, taken as the Cure 2's.
         */
        val WING_SPEEDS: Map<String, Pair<Double, Double>> = mapOf(
            "BGD Adam 2" to (37.0 to 48.0), "BGD Magic 2" to (37.0 to 50.0), "BGD Epic" to (38.0 to 50.0), "BGD Epic Freestyle" to (38.0 to 50.0),
            "BGD Epic 2" to (39.0 to 53.0), "BGD Echo 2" to (39.0 to 53.0), "BGD Base 2" to (39.0 to 55.0), "BGD Base 3" to (39.0 to 54.0),
            "BGD Lynx" to (40.0 to 57.0), "BGD Lynx 2" to (39.0 to 58.0), "BGD Cure 2" to (39.0 to 60.0), "BGD Cure 3" to (39.0 to 60.0),
        )
        /** Earlier list entries that named two wings → the first of them (keeps a saved choice working). */
        val RENAMED = mapOf("Niviuk Artik R / Artik R 2" to "Niviuk Artik R", "777 Rook 3 / 4" to "777 Rook 3",
            "Sky Apollo 3 / 3 Light" to "Sky Apollo 3", "Ozone Zeolite 2 / GT" to "Ozone Zeolite 2", "BGD Epic / Epic Freestyle" to "BGD Epic")
        /** The wing list for the picker: by make (A–Z), then class (A … CCC), then model. */
        val WINGS_SORTED: List<Pair<String, String>> by lazy {
            val order = CLASSES.keys.toList()
            WINGS.sortedWith(compareBy<Pair<String, String>>({ it.first.substringBefore(' ').lowercase() },
                { order.indexOf(it.second) }, { it.first.lowercase() }))
        }
        /** XContest glider category for a class row (A, B, C, D; Z = CCC / open). */
        fun xcontestCategory(cls: String): String = when (cls) {
            "A" -> "A"; "C", "C2" -> "C"; "D" -> "D"; "CCC" -> "Z"; else -> "B"
        }
        /** A wing name XContest can match: brand + model, only when the list entry names one model. */
        fun xcontestGlider(wing: String): String = if (wing.isBlank() || wing.contains('/')) "" else wing
        val CLASS_NAMES = mapOf("A" to "EN-A", "B" to "EN-B", "B+" to "EN-B+", "C" to "EN-C", "C2" to "EN-C 2-liner", "D" to "EN-D", "CCC" to "CCC")
        /**
         * The class figures with the pilot's own trim and full-bar numbers where set (0 = not set); speeds not set
         * come from the wing's published ones, else the class. A sink not set keeps the class glide at that speed.
         */
        fun of(cls: String, trimKmh: Double = 0.0, trimSink: Double = 0.0, fullKmh: Double = 0.0, fullSink: Double = 0.0,
               wing: String = ""): Polar {
            val p = CLASSES[cls] ?: CLASSES.getValue("B")
            val ws = WING_SPEEDS[wing]
            val tk = if (trimKmh in 20.0..70.0) trimKmh else ws?.first ?: p.trimKmh
            val ts = if (trimSink in 0.5..3.0) trimSink else p.trimSink * tk / p.trimKmh
            val fk = if (fullKmh > tk + 4 && fullKmh < 100) fullKmh else (ws?.second ?: p.fullKmh).coerceAtLeast(tk + 8)
            val fs = if (fullSink in ts..5.0) fullSink else (p.fullSink * fk / p.fullKmh).coerceAtLeast(ts + 0.1)
            val mk = (tk - (p.trimKmh - p.minSinkKmh)).coerceAtLeast(18.0)
            return Polar(mk, (ts - (p.trimSink - p.minSink)).coerceAtLeast(0.6), tk, ts, fk, fs)
        }
    }
}

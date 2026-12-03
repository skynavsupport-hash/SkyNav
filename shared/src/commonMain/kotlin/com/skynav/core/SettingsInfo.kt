package com.skynav.core

/**
 * What the Settings screens list, in one place for both apps (the iPhone app reads it; Android has the same lists in
 * its own screen): wing models and classes, the polar in use, units by their saved names.
 */
object SettingsInfo {
    /** Wing models, A–Z, and each one's class (the picker's list). */
    fun wingNames(): List<String> = Polar.WINGS_SORTED.map { it.first }
    fun wingClasses(): List<String> = Polar.WINGS_SORTED.map { it.second }
    /** Classes for "Other wing: …". */
    fun classKeys(): List<String> = Polar.CLASSES.keys.toList()
    fun className(cls: String): String = Polar.CLASS_NAMES[cls] ?: cls
    /** The polar in use: the class and model, with the pilot's own figures where typed (0 = the wing's own). */
    fun polar(cls: String, wing: String, trimKmh: Double, trimSink: Double, fullKmh: Double, fullSink: Double): Polar =
        Polar.of(cls, trimKmh, trimSink, fullKmh, fullSink, Polar.RENAMED[wing] ?: wing)
    /** The glider name a picked model gives (IGC header), "" when it's a group of models. */
    fun gliderOf(wing: String): String = Polar.xcontestGlider(wing)

    /** Units from their saved names ("M", "FT", "KMH" …), as Android's Settings.applyUnits. */
    fun applyUnits(alt: String, speed: String, vario: String, dist: String) {
        Units.alt = AltUnit.entries.firstOrNull { it.name == alt } ?: AltUnit.M
        Units.speed = SpeedUnit.entries.firstOrNull { it.name == speed } ?: SpeedUnit.KMH
        Units.vario = VarioUnit.entries.firstOrNull { it.name == vario } ?: VarioUnit.MS
        Units.dist = DistUnit.entries.firstOrNull { it.name == dist } ?: DistUnit.KM
    }
    fun altNames(): List<String> = AltUnit.entries.map { it.name }
    fun altLabels(): List<String> = AltUnit.entries.map { it.label }
    fun speedNames(): List<String> = SpeedUnit.entries.map { it.name }
    fun speedLabels(): List<String> = SpeedUnit.entries.map { it.label }
    fun varioNames(): List<String> = VarioUnit.entries.map { it.name }
    fun varioLabels(): List<String> = VarioUnit.entries.map { it.label }
    fun distNames(): List<String> = DistUnit.entries.map { it.name }
    fun distLabels(): List<String> = DistUnit.entries.map { it.label }
    /** The altitude unit's factor (typed values → metres) and label. */
    fun altFactor(): Double = Units.alt.factor
    fun altLabel(): String = Units.alt.label
    /** An altitude in the chosen unit, e.g. "1 200" → "1200". */
    fun alt(m: Double): String = Units.alt(m)
    /** Airspace classes warned of by default. */
    fun defaultAirspaceClasses(): List<String> = AirspaceChecker.DEFAULT_WARN.toList()
    /** Text size setting → scale of tile names and labels (Android's textScale). */
    fun textScale(setting: Int): Double = when (setting) { 0 -> 0.85; 2 -> 1.4; 3 -> 2.0; else -> 1.0 }
}

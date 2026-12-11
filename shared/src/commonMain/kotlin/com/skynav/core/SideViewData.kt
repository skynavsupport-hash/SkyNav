package com.skynav.core

/**
 * The side view's profile for the flying screen, as Android's rememberSideProfile (ui/fly/SideView.kt): along the line
 * to the Go-to point, else the next turnpoint, else your track; with lists that are easy to read from Swift.
 */
class SideViewData(val result: SideProfile.Result, val mode: String) {
    val rangeM: Double get() = result.rangeM
    val startAlt: Double get() = result.startAlt
    val groundGlide: Double get() = result.groundGlide
    val impactM: Double get() = result.impactM ?: -1.0
    /** Null when the terrain isn't known yet. */
    val clearance: Double? get() = result.clearance
    val clearanceAtM: Double get() = result.clearanceAtM ?: 0.0
    /** Where you'd land on flat ground behind the hills (along your track), m; -1: not that case. */
    val landsAtM: Double get() = result.landsAtM ?: -1.0
    val targetM: Double get() = result.targetM ?: -1.0
    val targetName: String get() = result.targetName ?: ""
    fun dist(): List<Double> = result.dist.toList()
    /** Terrain heights, NaN where tiles are still loading. */
    fun ground(): List<Double> = result.ground.map { it ?: Double.NaN }
    fun bands(): List<SideProfile.Band> = result.bands
    fun glideAt(m: Double): Double = result.glideAt(m)
    /** Terrain you'd pass less than 200 m above, ahead (Settings → Side view → Only near hills). */
    fun hillAhead(): Boolean = SideProfile.hillAhead(result) != null
    fun anyGround(): Boolean = result.ground.any { it != null }
    fun lowest(): Double = result.ground.filterNotNull().minOrNull() ?: (result.startAlt - 600)
    fun highest(): Double = result.ground.filterNotNull().maxOrNull() ?: result.startAlt

    companion object {
        fun compute(d: FlightData, airspace: List<Airspace>, ground: GroundElevation?, airGlide: Double): SideViewData? {
            if (!d.hasFix) return null
            val goTo = d.goTo
            val task = d.task
            val brg: Double; val targetM: Double?; val name: String?
            when {
                goTo != null && !goTo.arrived -> { brg = goTo.bearing; targetM = goTo.distance; name = goTo.name }
                task.active && !task.goalReached && task.distanceToNext > 0 -> { brg = task.bearingToNext; targetM = task.distanceToNext; name = task.nextName }
                else -> { brg = d.track; targetM = null; name = null }
            }
            val gg = SideProfile.groundGlide(airGlide, brg, d.wind)
            val auto = SideProfile.autoRange(d.agl, gg)
            val range = if (targetM != null) minOf(maxOf(auto, minOf(targetM * 1.15, 20_000.0)), 20_000.0) else auto
            val r = SideProfile.compute(d.lat, d.lon, brg, range, d.altitude, gg, ground, airspace,
                samples = 90, targetM = targetM?.takeIf { it <= range }, targetName = name)
            return SideViewData(r, if (name != null) "to $name" else "along your track")
        }
    }
}

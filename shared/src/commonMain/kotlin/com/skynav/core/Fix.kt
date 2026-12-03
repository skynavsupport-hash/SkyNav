package com.skynav.core

/**
 * One GPS fix, already enriched with barometric data when available.
 *
 * @param timeMs        UTC epoch milliseconds
 * @param gpsAltitude   GNSS altitude above the WGS84 ellipsoid (what IGC expects)
 * @param mslAltitude   altitude above mean sea level if the device could compute it, else null
 * @param pressureAlt   ISA pressure altitude (1013.25 hPa datum) or null without barometer
 * @param groundSpeed   m/s
 * @param track         degrees true, 0..360
 */
data class Fix(
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val gpsAltitude: Double,
    val mslAltitude: Double?,
    val pressureAlt: Double?,
    val groundSpeed: Double,
    val track: Double,
    val accuracy: Float,
)

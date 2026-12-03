package com.skynav.core

/**
 * Reading task, waypoint and airspace files without exceptions: for the iPhone app, where a Kotlin exception that
 * reaches Swift ends the app. A file that can't be read gives null (the app then says so).
 */
object NavFiles {
    /** An XCTrack .xctsk task. */
    fun task(text: String): Task? = runCatching { Xctsk.parse(text) }.getOrNull()?.takeIf { it.points.isNotEmpty() }

    /** A task QR code (XCTSK: or XCTSKZ:). */
    fun qrTask(text: String): Task? = runCatching { XctskQr.parseAny(text.trim()) }.getOrNull()?.takeIf { it.points.isNotEmpty() }

    /** Waypoints in any format WaypointParser reads (chosen by the file name). */
    fun waypoints(fileName: String, text: String): List<Waypoint>? = runCatching { WaypointParser.parse(fileName, text) }.getOrNull()

    /** OpenAIR airspace. */
    fun airspace(text: String): List<Airspace>? = runCatching { OpenAir.parse(text) }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** The task as an XCTrack QR string, or null if it can't be written. */
    fun taskQr(task: Task): String? = runCatching { XctskQr.toQr(task) }.getOrNull()
}

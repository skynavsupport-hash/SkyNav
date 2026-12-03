package com.skynav.core

import kotlin.math.roundToInt

/**
 * XCTrack task QR codes ("XCTSK:" + compact JSON version 2, or "XCTSKZ:" + base64(zlib(JSON))).
 *
 * Version 2 keys: t = turnpoints [{z, n, d, t}], to/tc = takeoff open/close, s = start
 * {g gates, d direction 1 ENTER / 2 EXIT, t type 1 RACE / 2 ELAPSED}, g = goal {d deadline,
 * t type 1 LINE / 2 CYLINDER}, e = earth model 0 WGS84 / 1 FAI sphere.
 * Turnpoint t: 2 = SSS, 3 = ESS. z = Google polyline of (lon×1e5, lat×1e5, altitude m, radius m).
 */
object XctskQr {
    const val SCHEME = "XCTSK:"
    const val SCHEME_Z = "XCTSKZ:"

    /** Accepts a v1 .xctsk JSON, an XCTSK: QR string or an XCTSKZ: QR string. */
    fun parseAny(text: String): Task {
        val s = text.trim().removePrefix("﻿")
        return when {
            s.startsWith(SCHEME_Z) -> parseV2(inflate(b64Decode(s.removePrefix(SCHEME_Z).trim())))
            s.startsWith(SCHEME) -> parseV2(s.removePrefix(SCHEME))
            else -> {
                val root = Json.parse(s).obj()
                if ((root["version"].dbl() ?: 1.0) >= 2.0 && root.containsKey("t")) parseV2(s) else Xctsk.parse(s)
            }
        }
    }

    fun parseV2(json: String): Task {
        val root = Json.parse(json).obj()
        val raw = root["t"].arr().map { o ->
            val m = o.obj()
            val z = decodeZ(m["z"].str() ?: throw IllegalArgumentException("turnpoint without z"))
            val type = when (m["t"].dbl()?.toInt()) { 2 -> TpType.SSS; 3 -> TpType.ESS; else -> TpType.TURNPOINT }
            TaskPoint(
                Waypoint(name = m["n"].str().orEmpty(), lat = z[1] / 1e5, lon = z[0] / 1e5,
                    elevation = z[2].toDouble(), description = m["d"].str().orEmpty()),
                type = type,
                radius = z[3].toDouble(),
                // SkyNav extension: "sx":1 marks an FAI sector (XCTrack ignores the key → cylinder)
                shape = if (m["sx"].dbl()?.toInt() == 1) TpShape.SECTOR else TpShape.CYLINDER,
            )
        }
        // Version 2 has no TAKEOFF type. XCTrack tasks put takeoff first, before the SSS.
        val sssAt = raw.indexOfFirst { it.type == TpType.SSS }
        val points = if (sssAt > 0 && raw[0].type == TpType.TURNPOINT) raw.toMutableList().also { it[0] = it[0].copy(type = TpType.TAKEOFF) } else raw
        val s = root["s"].obj()
        val g = root["g"].obj()
        return Task(
            points = points,
            sssType = if (s["t"].dbl()?.toInt() == 2) SssType.ELAPSED_TIME else SssType.RACE,
            sssDirection = if (s["d"].dbl()?.toInt() == 1) SssDirection.ENTER else SssDirection.EXIT,
            startGates = s["g"].arr().mapNotNull { it.str()?.let(Xctsk::parseTime) },
            goalType = if (g["t"].dbl()?.toInt() == 1) GoalType.LINE else GoalType.CYLINDER,
            deadline = g["d"].str()?.let(Xctsk::parseTime),
            takeoffOpen = root["to"].str()?.let(Xctsk::parseTime),
            takeoffClose = root["tc"].str()?.let(Xctsk::parseTime),
        )
    }

    /** Compact QR text for showing the task to other pilots (readable by XCTrack and SkyNav). */
    fun toQr(task: Task): String {
        val root = LinkedHashMap<String, Any?>()
        root["taskType"] = "CLASSIC"
        root["version"] = 2
        root["t"] = task.points.mapIndexed { i, tp ->
            LinkedHashMap<String, Any?>().apply {
                put("z", encodeZ(tp.waypoint.lon, tp.waypoint.lat, tp.waypoint.elevation.roundToInt(), tp.radius.roundToInt()))
                put("n", tp.waypoint.name)
                if (tp.waypoint.description.isNotEmpty()) put("d", tp.waypoint.description)
                if (tp.shape == TpShape.SECTOR) put("sx", 1)
                when {
                    tp.type == TpType.SSS -> put("t", 2)
                    tp.type == TpType.ESS && i != task.goalIndex -> put("t", 3)
                }
            }
        }
        task.takeoffOpen?.let { root["to"] = Xctsk.formatTime(it) }
        task.takeoffClose?.let { root["tc"] = Xctsk.formatTime(it) }
        if (task.sssIndex >= 0) root["s"] = linkedMapOf(
            "g" to task.startGates.map(Xctsk::formatTime),
            "d" to if (task.sssDirection == SssDirection.ENTER) 1 else 2,
            "t" to if (task.sssType == SssType.ELAPSED_TIME) 2 else 1,
        )
        root["g"] = LinkedHashMap<String, Any?>().apply {
            task.deadline?.let { put("d", Xctsk.formatTime(it)) }
            put("t", if (task.goalType == GoalType.LINE) 1 else 2)
        }
        root["e"] = 0
        return SCHEME + Json.stringify(root)
    }

    // ---- Google polyline integer encoding ----

    fun decodeZ(z: String): IntArray {
        val out = IntArray(4)
        var i = 0
        for (k in 0 until 4) {
            var result = 0; var shift = 0
            while (true) {
                require(i < z.length) { "truncated z" }
                val b = z[i++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
                if (b < 0x20) break
            }
            out[k] = if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        return out
    }

    fun encodeZ(lon: Double, lat: Double, alt: Int, radius: Int): String {
        val sb = StringBuilder()
        for (v in intArrayOf((lon * 1e5).roundToInt(), (lat * 1e5).roundToInt(), alt, radius)) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) { sb.append(((0x20 or (x and 0x1f)) + 63).toChar()); x = x shr 5 }
            sb.append((x + 63).toChar())
        }
        return sb.toString()
    }

    private fun inflate(data: ByteArray): String = Compression.zlibInflate(data).decodeToString()

    /** XCTSKZ: form, used by tests and available if a QR gets too dense. */
    fun toQrZ(task: Task): String {
        val json = toQr(task).removePrefix(SCHEME).encodeToByteArray()
        return SCHEME_Z + b64Encode(Compression.zlibDeflate(json))
    }
}

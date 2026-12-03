package com.skynav.core


/**
 * LiveTrack24 LiveTracking API v2 (t2.livetrack24.com), per livetrack24.com/doc/api/livetracking/LiveTrackingAPIv2.html.
 * Requires an AppKey + AppSecret issued by LiveTrack24 (tech@livetrack24.com).
 * This object only builds URLs and tokens; the Android side does the HTTP calls.
 */
object LiveTrack24 {
    const val HOST = "https://t2.livetrack24.com"

    private fun md5(s: String): ByteArray = Md5.digest(s.encodeToByteArray())
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".fmt(it) }

    /** Per-session password token (see the published test vector in the tests). */
    fun token(password: String, sessionId: Long, appSecret: String): String {
        val h1 = hex(md5(password.lowercase()))
        val h2 = hex(md5(h1 + sessionId))
        val raw = md5(h2 + h1 + appSecret)
        return b64Encode(raw).replace('+', '-').replace('/', '_').trimEnd('=')
    }

    /** Random 32-bit unsigned session id with the top bit set (as XCSoar does). */
    fun newSessionId(rnd: JRandom = JRandom.unseeded()): Long = ((rnd.nextInt().toLong() and 0x7F000000L) or 0x80000000L) or (rnd.nextInt(0xFFFFFF).toLong())

    private fun enc(s: String) = urlEncode(s).replace("+", "%20")

    fun loginUrl(appKey: String, version: String, deviceId: String, username: String, password: String, appSecret: String): String =
        "$HOST/api/t/lt/getUserID/$appKey/${enc(version)}/${enc(deviceId)}/0/0/${token(password, 0, appSecret)}/${enc(username)}"

    /** Paraglider (LiveTrack24 track category 1). */
    const val CAT_PARAGLIDER = 1

    /**
     * Track info, sent with packet 1 only (profile 99 = app-defined): "category:equipment:device model",
     * e.g. "1:Niviuk%20Artik%20R:Xiaomi%2023090RA98I".
     */
    fun trackInfo(equipment: String, deviceModel: String, category: Int = CAT_PARAGLIDER) =
        "$category:${enc(equipment.ifBlank { "Paraglider" })}:${enc(deviceModel)}"

    /**
     * One fix: .../track/ak/vr/di/sid/uid/pt/{privacy}/99/{packet}/{time}/{lat}/{lon}/{alt}/{sog}/{cog}[/{tki}].
     * [privacy] 0 public, 1 private, 2 friends only, with profile 99 (set by the app); [info] only on packet 1.
     */
    fun trackUrl(appKey: String, version: String, deviceId: String, sessionId: Long, userId: Long, token: String,
                 packetId: Int, timeS: Long, lat: Double, lon: Double, altM: Int, kmh: Int, course: Int,
                 privacy: Int = 1, info: String? = null): String =
        "$HOST/api/t/lt/track/$appKey/${enc(version)}/${enc(deviceId)}/$sessionId/$userId/$token/${privacy.coerceIn(0, 2)}/99/$packetId/$timeS/" +
            fmt("%.5f/%.5f", lat, lon) + "/$altM/${kmh.coerceAtLeast(0)}/${((course % 360) + 360) % 360}" +
            (if (packetId == 1 && info != null) "/$info" else "")

    /** .../trackEnd/…/{privacy}/99/{packet}/{problem 0 = all OK}/{submit 1}. */
    fun trackEndUrl(appKey: String, version: String, deviceId: String, sessionId: Long, userId: Long, token: String, packetId: Int,
                    privacy: Int = 1): String =
        "$HOST/api/t/lt/trackEnd/$appKey/${enc(version)}/${enc(deviceId)}/$sessionId/$userId/$token/${privacy.coerceIn(0, 2)}/99/$packetId/0/1"

    /** Replies look like "0;OK\n<userId>" – returns the user id or null. */
    fun parseUserId(reply: String): Long? {
        val lines = reply.trim().lines()
        return if (lines.firstOrNull()?.startsWith("0;") == true) lines.getOrNull(1)?.trim()?.toLongOrNull() else null
    }
}

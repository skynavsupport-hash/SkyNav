package com.skynav.core

import kotlin.concurrent.Volatile
import kotlin.math.max

/** Network access for [LiveSession], provided by each app (URLSession / Network framework on iOS). */
interface LiveTransport {
    /** GET ([jsonBody] null) or POST of a JSON body. Returns the reply body for a 2xx answer, else null. Blocking. */
    fun request(url: String, jsonBody: String?): String?
    /** One UDP datagram (SkyLines). Fire and forget. */
    fun sendUdp(host: String, port: Int, data: ByteArray)
}

/** A SkyNav pilot flying nearby, from the live server. */
data class LivePilot(val id: String, val name: String, val glider: String, val lat: Double, val lon: Double,
                     val alt: Int, val vario: Double, val track: Int, val ageS: Long, val short: String = "") {
    /** Code on the map: their code (up to 3 letters), else the first three letters of their name. */
    val mapName: String get() = short.take(3).ifBlank { name.filter { it.isLetterOrDigit() }.take(3).uppercase() }
    /** [short] under a name Swift can use ("short" is a C type name there): an OGN pilot's PG / HG. */
    val typeCode: String get() = short
}

/** The live tracking settings (Settings → Live tracking on Android). */
data class LiveConfig(
    val server: String = "",
    val deviceId: String = "",
    val pilotName: String = "",
    /** Short code shown on other pilots' maps (up to 3 letters). */
    val mapName: String = "",
    val glider: String = "",
    val shareLive: Boolean = false,
    val showNearby: Boolean = true,
    val publicMap: Boolean = false,
    /** Flight archive: "pub", "me" or "off". */
    val archive: String = "off",
    val archiveKey: String = "",
    val polarClass: String = "",
    val skylinesEnabled: Boolean = false,
    val skylinesKey: String = "",
    val lt24Enabled: Boolean = false,
    val lt24AppKey: String = "",
    val lt24AppSecret: String = "",
    val lt24User: String = "",
    val lt24Pass: String = "",
    val lt24Privacy: Int = 1,
    val appVersion: String = "",
    val deviceModel: String = "",
    /** The phone's UTC offset in minutes (the server keeps your track until your local midnight). */
    val tzOffsetMin: Int = 0,
    /** Air traffic layer on: the server adds aircraft with ADS-B within 50 km to its reply. */
    val wantTraffic: Boolean = false,
    /** Other pilots (OGN) layer on: the server adds paragliders and hang gliders on other apps within 30 km. */
    val wantOthers: Boolean = false,
    /** Settings → Pilots nearby → Other pilots (OGN) everywhere (testing). */
    val othersAll: Boolean = false,
)

/**
 * Live tracking, as the Android app's service/LiveTracker.kt does it, in shared code:
 *  - SkyNav live server: every 10 s (5 s while someone watches you) your position, the 1-second track since the
 *    last send (kept up to 4 hours without signal), your measured wind and thermals; the reply lists SkyNav pilots
 *    within 60 km;
 *  - SkyLines (→ FlyXC): a 48-byte UDP fix every 5 s while flying;
 *  - LiveTrack24 (API v2): a point every 10 s while flying, one session per flight.
 *
 * Call [onFix] for every fix (cheap, any thread, one at a time); when it returns work, run [perform] on a background
 * thread (it blocks on the network). Failures are ignored: no signal in the air is normal.
 */
class LiveSession(private val transport: LiveTransport) {
    @Volatile var config = LiveConfig()
    /** Pilots nearby from the last reply (empty when "show nearby" is off). */
    var pilots: List<LivePilot> = emptyList()
        private set
    var onPilots: ((List<LivePilot>) -> Unit)? = null
    /** Live thermals from SkyNav pilots nearby (last 2 hours), after each reply. */
    var onThermals: ((List<LiveThermals.Dot>) -> Unit)? = null
    /** Aircraft with ADS-B nearby (only with [LiveConfig.wantTraffic]), after each reply. */
    var onTraffic: ((List<Traffic>) -> Unit)? = null
    /**
     * No aircraft from the server (or no answer) while the Air traffic layer is on, at (lat, lon): the app may ask the
     * ADS-B networks itself (DirectTraffic), as they sometimes refuse the server but accept a phone.
     */
    var onNoTraffic: ((Double, Double) -> Unit)? = null
    /** When the app last found aircraft itself ([directFound]): an empty server answer then doesn't wipe them. */
    private var directMs = 0L
    fun directFound(list: List<Traffic>) { directMs = currentTimeMillis(); lastTraffic = list; lastTrafficMs = directMs }
    /** Other pilots (OGN), ids "o:…", after each reply (only with [LiveConfig.wantOthers]). */
    var onOthers: ((List<LivePilot>) -> Unit)? = null
    private var lastOthers: List<LivePilot> = emptyList()
    private var lastOthersMs = 0L
    private var lastTraffic: List<Traffic> = emptyList()
    private var lastTrafficMs = 0L

    /** What [perform] has to do for one fix. */
    class Work internal constructor(internal val d: FlightData, internal val skylines: ByteArray?, internal val skynav: Boolean,
                                    internal val flying: Boolean, internal val landed: Boolean, internal val lt24: Boolean,
                                    internal val lt24End: Boolean)

    private class Sample(val t: Long, val lat: Double, val lon: Double, val alt: Int, val vario: Double)
    private val pending = ArrayDeque<Sample>()
    private val pendingLock = SimpleLock()
    private val pendingThermals = LinkedHashMap<Long, LiveThermals.Report>()
    private val thermalReporter = LiveThermals.Reporter()
    private var lastSampleMs = 0L
    @Volatile private var lastSendMs = 0L
    private var lastSkylinesMs = 0L
    private var lastLt24Ms = 0L
    private var wasFlying = false
    @Volatile private var busy = false
    @Volatile private var watched = false

    // LiveTrack24 session (one per flight)
    private var ltUserId: Long? = null
    private var ltSession: Long? = null
    private var ltToken = ""
    private var ltPacket = 1
    private var ltPrivacy = 1
    private var ltPauseUntil = 0L

    /** Records the fix; returns the network work due now, or null. */
    fun onFix(d: FlightData, nowMs: Long = currentTimeMillis()): Work? {
        if (!d.hasFix) return null
        val c = config
        val flying = d.phase == FlightPhase.FLYING
        val justLanded = wasFlying && !flying
        wasFlying = flying
        thermalReporter.onFix(d)?.let { r -> pendingLock.withLock {
            pendingThermals[r.key] = r
            while (pendingThermals.size > 5) pendingThermals.remove(pendingThermals.keys.first())
        } }
        if (flying && c.shareLive && d.timeMs - lastSampleMs >= 1_000) {
            lastSampleMs = d.timeMs
            pendingLock.withLock {
                pending.addLast(Sample(d.timeMs, d.lat, d.lon, d.altitude.toInt(), d.vario))
                while (pending.size > MAX_PENDING) pending.removeFirst()
            }
        }
        var skylines: ByteArray? = null
        if (flying && c.skylinesEnabled && nowMs - lastSkylinesMs >= 5_000) {
            SkyLines.parseKey(c.skylinesKey)?.let { key ->
                lastSkylinesMs = nowMs
                skylines = SkyLines.fixPacket(key, d.timeMs % 86_400_000L, d.lat, d.lon, d.track, d.groundSpeed, d.altitude, d.vario)
            }
        }
        // landed: one last update with the landing position and "landed", so your retrieve sees it
        if (justLanded) return Work(d, skylines, skynav = c.shareLive, flying = false, landed = true, lt24 = false, lt24End = true)
        val every = if (watched && flying && c.shareLive) 5_000 else 10_000
        if (nowMs - lastSendMs < every || busy) return skylines?.let { Work(d, it, false, flying, false, false, false) }
        lastSendMs = nowMs
        busy = true
        val lt24 = flying && nowMs - lastLt24Ms >= 10_000
        if (lt24) lastLt24Ms = nowMs
        return Work(d, skylines, skynav = true, flying = flying, landed = false, lt24 = lt24, lt24End = false)
    }

    /** Does the network part of [w] (blocking). */
    fun perform(w: Work) {
        try {
            w.skylines?.let { runCatching { transport.sendUdp(SkyLines.HOST, SkyLines.PORT, it) } }
            if (w.lt24End) lt24End()
            if (w.skynav) skynav(w.d, w.flying, w.landed)
            if (w.lt24) lt24Point(w.d)
        } finally {
            if (w.skynav && !w.landed) busy = false
        }
    }

    /** The request body for the SkyNav server (also used by tests). */
    internal fun body(d: FlightData, sharing: Boolean, batch: List<Any>, more: Boolean, ths: List<LiveThermals.Report>, landed: Boolean): String {
        val c = config
        val r5 = { x: Double -> KMath.round(x * 1e5) / 1e5 }
        val m = linkedMapOf<String, Any?>(
            "pts" to batch, "id" to c.deviceId, "name" to c.pilotName.ifBlank { "Pilot" }, "sn" to c.mapName, "glider" to c.glider,
            "lat" to d.lat, "lon" to d.lon, "alt" to d.altitude.toInt(), "vario" to d.vario,
            "spd" to (d.groundSpeed * 3.6).toInt(), "trk" to d.track.toInt(), "t" to d.timeMs / 1000.0,
            "share" to sharing, "more" to more,
        )
        m.putAll(xcStats(d))
        m["ft"] = d.flightSeconds
        m["w"] = d.wind?.let { w ->
            val age = if (w.atMs > 0) ((d.timeMs - w.atMs) / 1000).coerceAtLeast(0) else 0
            if (age > Convergence.MAX_AGE_S) null
            else listOf(KMath.round(w.east * 10) / 10.0, KMath.round(w.north * 10) / 10.0, age, (if (w.altitude > 0) w.altitude else d.altitude).toInt())
        }
        m["st"] = if (landed) "landed" else "flying"
        m["tz"] = c.tzOffsetMin
        m["pub"] = sharing && c.publicMap
        m["arc"] = c.archive; m["ak"] = c.archiveKey; m["cls"] = c.polarClass
        m["op"] = if (c.wantOthers && c.othersAll) "all" else c.wantOthers; m["at"] = c.wantTraffic
        m["th"] = ths.map { linkedMapOf("k" to it.key / 1000, "lat" to r5(it.lat), "lon" to r5(it.lon), "avg" to it.avg,
            "lo" to it.bottom, "hi" to it.top, "ca" to it.coreAlt, "age" to ((d.timeMs - it.endMs) / 1000).coerceAtLeast(0),
            "we" to it.windE, "wn" to it.windN, "kd" to it.kind.toString(), "tn" to it.turns) }
        return Json.stringify(m)
    }

    /** The flight so far, XContest style. */
    private fun xcStats(d: FlightData): Map<String, Any> {
        val km = { m: Double -> KMath.round(m / 100.0) / 10.0 }
        val free = d.xcDistance; val fai = d.fai.faiScored; val flat = d.fai.flatScored
        val faiPts = fai * 1.4; val flatPts = flat * 1.2
        val out = linkedMapOf<String, Any>("xc" to km(free))
        when {
            fai > 0 && faiPts >= flatPts -> { out["tri"] = km(fai); out["tt"] = "fai" }
            flat > 0 -> { out["tri"] = km(flat); out["tt"] = "flat" }
            else -> out["tri"] = 0.0
        }
        out["xp"] = KMath.round(max(free, max(faiPts, flatPts)) / 100.0) / 10.0
        if (d.fai.candidate.isNotEmpty() && !d.fai.closedNow && d.fai.triangleIfClosed > 0) {
            out["otr"] = km(d.fai.triangleIfClosed); out["oc"] = km(d.fai.closingDistance)
        }
        return out
    }

    private fun skynav(d: FlightData, flying: Boolean, landed: Boolean) {
        val c = config
        val base = c.server.trim().trimEnd('/')
        if (base.isEmpty()) return
        val sharing = c.shareLive && (flying || landed)
        if (!c.wantTraffic) onTraffic?.invoke(emptyList())
        if (!c.wantOthers) onOthers?.invoke(emptyList())
        if (!c.showNearby) { setPilots(emptyList()); onThermals?.invoke(emptyList()); if (!sharing && !c.wantTraffic && !c.wantOthers) return }   // nothing leaves the phone
        val backlog = if (sharing) pendingLock.withLock { pending.toList() } else emptyList()
        val batch = backlog.take(MAX_BATCH)
        val more = backlog.size > batch.size
        val ths = if (sharing) pendingLock.withLock { pendingThermals.values.toList() } else emptyList()
        val r5 = { x: Double -> KMath.round(x * 1e5) / 1e5 }
        val pts: List<Any> = batch.map { listOf((KMath.round((d.timeMs - it.t) / 100.0) / 10.0).coerceAtLeast(0.0), r5(it.lat), r5(it.lon), it.alt, KMath.round(it.vario * 10) / 10.0) }
        val reply = transport.request("$base/api/pos", body(d, sharing, pts, more, ths, landed))
        if (reply == null) { if (c.wantTraffic) onNoTraffic?.invoke(d.lat, d.lon); return }
        val o = runCatching { Json.parse(reply).obj() }.getOrNull() ?: return
        watched = sharing && o["fast"] == true
        if (batch.isNotEmpty()) pendingLock.withLock {
            val lastSent = batch.last().t
            while (pending.isNotEmpty() && pending.first().t <= lastSent) pending.removeFirst()
        }
        if (more) lastSendMs = 0L   // more of the backlog to send: the next request at once
        if (ths.isNotEmpty()) pendingLock.withLock { ths.forEach { t -> if (pendingThermals[t.key] === t) pendingThermals.remove(t.key) } }
        val nowS = currentTimeMillis() / 1000
        runCatching { parseThermals(o) }.getOrNull()?.let { onThermals?.invoke(if (c.showNearby) it else emptyList()) }
        if (c.wantTraffic) parseTraffic(o, nowS)?.let { list ->
            // an empty answer just after aircraft were seen (the server was fetching) keeps them for 20 s
            val nowMs = currentTimeMillis()
            if (list.isNotEmpty()) { lastTraffic = list; lastTrafficMs = nowMs; onTraffic?.invoke(list) }
            else {
                onNoTraffic?.invoke(d.lat, d.lon)
                if (lastTraffic.isNotEmpty() && nowMs - lastTrafficMs < 20_000L) Unit
                else if (nowMs - directMs > 30_000L) onTraffic?.invoke(list)
            }
        }
        if (c.wantOthers) runCatching { parseOthers(o, nowS) }.getOrNull()?.let { list ->
            // an empty answer right after pilots were seen doesn't wipe them: they stay, getting older, up to a minute
            val nowMs = currentTimeMillis()
            if (list.isNotEmpty()) { lastOthers = list; lastOthersMs = nowMs; onOthers?.invoke(list) }
            else if (lastOthers.isNotEmpty() && nowMs - lastOthersMs < 60_000L) {
                val gone = (nowMs - lastOthersMs) / 1000
                onOthers?.invoke(lastOthers.map { it.copy(ageS = it.ageS + gone) }.filter { it.ageS <= 180 })
            } else onOthers?.invoke(list)
        }
        val list = runCatching { parsePilots(o, nowS) }.getOrNull() ?: return
        setPilots(if (c.showNearby) list else emptyList())
    }

    private fun setPilots(list: List<LivePilot>) { pilots = list; onPilots?.invoke(list) }

    private fun lt24Point(d: FlightData) {
        val s = config
        if (!s.lt24Enabled || s.lt24AppKey.isBlank() || s.lt24AppSecret.isBlank() || s.lt24User.isBlank()) return
        if (currentTimeMillis() < ltPauseUntil) return
        if (ltUserId == null) {   // log in once per flight (getUserID with the token: the password itself is never sent)
            val r = transport.request(LiveTrack24.loginUrl(s.lt24AppKey, s.appVersion, s.deviceId, s.lt24User, s.lt24Pass, s.lt24AppSecret), null)
            if (r != null && lt24Blocked(r)) return
            ltUserId = r?.let { LiveTrack24.parseUserId(it) }
            if (ltUserId == null) { ltPauseUntil = currentTimeMillis() + 120_000; return }   // wrong login / no signal: again in 2 min
        }
        val sid = ltSession ?: LiveTrack24.newSessionId().also {
            ltSession = it
            ltToken = LiveTrack24.token(s.lt24Pass, it, s.lt24AppSecret)
            ltPacket = 1
            ltPrivacy = s.lt24Privacy   // fixed for the whole session, as LiveTrack24 asks
        }
        val url = LiveTrack24.trackUrl(s.lt24AppKey, s.appVersion, s.deviceId, sid, ltUserId!!, ltToken, ltPacket,
            d.timeMs / 1000, d.lat, d.lon, d.altitude.toInt(), (d.groundSpeed * 3.6).toInt(), d.track.toInt(),
            privacy = ltPrivacy, info = LiveTrack24.trackInfo(s.glider, s.deviceModel))
        val r = transport.request(url, null) ?: return
        if (lt24Blocked(r)) return
        if (r.startsWith("0;")) ltPacket++
    }

    /** "14;…": LiveTrack24's rate limit: stop for 20 minutes as asked. */
    private fun lt24Blocked(reply: String): Boolean {
        if (!reply.trimStart().startsWith("14;")) return false
        ltPauseUntil = currentTimeMillis() + 20 * 60_000L
        return true
    }

    private fun lt24End() {
        val s = config
        val sid = ltSession ?: return
        val uid = ltUserId ?: return
        if (currentTimeMillis() >= ltPauseUntil) transport.request(LiveTrack24.trackEndUrl(s.lt24AppKey, s.appVersion, s.deviceId, sid, uid, ltToken, ltPacket, ltPrivacy), null)
        ltSession = null
        ltUserId = null   // next flight logs in again
    }

    /** End of the app session: closes an open LiveTrack24 session (blocking). */
    fun stop() = lt24End()

    companion object {
        /** Points kept while there's no signal: 4 hours at one a second, sent oldest first once it's back. */
        const val MAX_PENDING = 4 * 3600
        /** At most this many points per request. */
        const val MAX_BATCH = 900

        /** The reply's live thermals (as the Android app reads them). */
        fun parseThermals(reply: Map<String, Any?>): List<LiveThermals.Dot> = reply["thermals"].arr().map { o ->
            val m = o.obj()
            LiveThermals.Dot(m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, m["avg"].dbl() ?: 0.0,
                (m["alt"].dbl() ?: 0.0).toInt(), (m["top"].dbl() ?: 0.0).toInt(), (m["age"].dbl() ?: 0.0).toLong(), (m["n"].dbl() ?: 1.0).toInt(),
                m["we"].dbl(), m["wn"].dbl(), if (m["kd"].str() == "L") 'L' else 'T')
        }.filter { it.ageS <= LiveThermals.MAX_AGE_S }

        /** The reply's "traffic" list (aircraft with ADS-B), or null if it couldn't be read. */
        /** The server's /api/traffic answer as text (the simulator asks it for aircraft near the simulated glider). */
        fun parseTrafficText(text: String, nowS: Long): List<Traffic>? = runCatching { parseTraffic(Json.parse(text).obj(), nowS) }.getOrNull()

        fun parseTraffic(reply: Map<String, Any?>, nowS: Long): List<Traffic>? = runCatching {
            reply["traffic"].arr().map { o ->
                val m = o.obj()
                Traffic(m["id"].str().orEmpty(), m["cs"].str().orEmpty(), m["type"].str().orEmpty(),
                    m["k"].str()?.firstOrNull() ?: 'A', m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(),
                    m["vr"].dbl(), m["gs"].dbl()?.toInt(), (m["trk"].dbl() ?: 0.0).toInt(),
                    (nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong())).coerceAtLeast(0))
            }
        }.getOrNull()

        /** The server's "others" (OGN): short = PG / HG type, as Android's Buddy for them. */
        fun parseOthers(reply: Map<String, Any?>, nowS: Long): List<LivePilot> = reply["others"].arr().map { o ->
            val m = o.obj()
            val src = m["src"].str().orEmpty()
            LivePilot("o:" + m["id"].str().orEmpty(), m["name"].str().orEmpty().ifBlank { src + " " + m["type"].str().orEmpty() }, src,
                m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(), m["vario"].dbl() ?: 0.0,
                (m["trk"].dbl() ?: 0.0).toInt(), (nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong())).coerceAtLeast(0), m["type"].str().orEmpty())
        }

        fun parsePilots(reply: Map<String, Any?>, nowS: Long): List<LivePilot> = reply["pilots"].arr().map { o ->
            val m = o.obj()
            LivePilot(m["id"].str().orEmpty(), m["name"].str().orEmpty(), m["glider"].str().orEmpty(),
                m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(), m["vario"].dbl() ?: 0.0,
                (m["trk"].dbl() ?: 0.0).toInt(), nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong()), m["sn"].str().orEmpty())
        }
    }
}

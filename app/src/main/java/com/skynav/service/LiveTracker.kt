package com.skynav.service

import com.skynav.ui.fly.layerVisibility
import com.skynav.core.FlightData
import com.skynav.core.FlightPhase
import com.skynav.core.Json
import com.skynav.core.LiveTrack24
import com.skynav.core.arr
import com.skynav.core.dbl
import com.skynav.core.obj
import com.skynav.core.str
import com.skynav.data.Settings
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** A SkyNav pilot flying nearby. */
data class Buddy(val id: String, val name: String, val glider: String, val lat: Double, val lon: Double,
                 val alt: Int, val vario: Double, val track: Int, val ageS: Long, val short: String = "",
                 /** Their measured wind (m/s it blows towards), how old (s) and at what height; null if none (apps before 0.9.49). */
                 val windE: Double? = null, val windN: Double? = null, val windAgeS: Long = 0, val windAlt: Double = 0.0) {
    /** Code on the map: their code (up to 3 letters), else the first three letters of their name. */
    val mapName get() = short.take(3).ifBlank { codeOf(name) }
    companion object {
        /** The default map code: the first three letters of a name ("Rohit Kawalay" → ROH; spaces and marks skipped). */
        fun codeOf(name: String): String = name.filter { it.isLetterOrDigit() }.take(3).uppercase()
    }
}

/**
 * Live tracking:
 *  - SkyNav live server: every 10 s sends your position and receives all SkyNav pilots within 60 km
 *    (also on the ground, so you can see who's up). Only when "Show nearby pilots" is on, or when
 *    sharing is on and you're flying. Without sharing the server uses the position for the lookup only.
 *  - LiveTrack24 (optional, needs an AppKey/Secret from LiveTrack24): sends your track while flying.
 * Network work runs on its own thread; failures are ignored (no signal in the air is normal).
 */
class LiveTracker(private val settings: Settings, private val appVersion: String) {
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var lastSendMs = 0L
    @Volatile private var busy = false

    // LiveTrack24 session
    private var ltUserId: Long? = null
    private var ltSession: Long? = null
    private var ltToken = ""
    private var ltPacket = 1
    private var wasFlying = false
    private var lastSkylinesMs = 0L
    private var udp: java.net.DatagramSocket? = null
    private var skylinesAddr: java.net.InetAddress? = null

    /**
     * Batched track for the live link: a point every second while sharing, all sent together with the
     * normal update (every 10 s; every 5 s while someone is watching). Kept for up to an hour without signal.
     */
    private class Sample(val t: Long, val lat: Double, val lon: Double, val alt: Int, val vario: Double)
    // Points not yet sent: kept for up to an hour without signal (one a second), sent together once
    // it's back so the track has no straight-line gaps. Older ones are dropped.
    /** Points kept while there's no signal: 4 hours at one a second, sent oldest first once it's back. */
    private val MAX_PENDING = 4 * 3600
    /** At most this many points per request: a long backlog goes in several quick requests, not one huge one
     *  that keeps failing on a weak connection. */
    private val MAX_BATCH = 900
    private val pending = ArrayDeque<Sample>()
    private var lastSampleMs = 0L
    // Someone is watching you right now (the server says so in its reply: your live link or the public map is open):
    // send every 5 s instead of 10 s, so they see you only a few seconds late. Otherwise 10 s, to save battery.
    @Volatile private var watched = false
    private var lastLt24Ms = 0L

    /** Live thermals: your thermals waiting to be sent (latest report per thermal). */
    private val thermalReporter = com.skynav.core.LiveThermals.Reporter()
    private var lastOthers: List<Buddy> = emptyList()
    private var lastTraffic: List<com.skynav.core.Traffic> = emptyList()
    private var lastTrafficMs = 0L
    private var lastOthersMs = 0L
    private val pendingThermals = LinkedHashMap<Long, com.skynav.core.LiveThermals.Report>()

    fun onFix(d: FlightData) {
        val flying = d.phase == FlightPhase.FLYING
        if (!d.hasFix) return
        if (wasFlying && !flying) {
            io.execute { lt24End() }
            // Landed: one last update with the landing position and "landed", so your retrieve sees it
            // (shown on your live link, and for an hour on the public map). Nothing is sent after that.
            if (settings.shareLive) { val fin = d; io.execute { skynav(fin, flying = false, landed = true) } }
        }
        wasFlying = flying
        thermalReporter.onFix(d)?.let { r -> synchronized(pendingThermals) {
            pendingThermals[r.key] = r
            while (pendingThermals.size > 5) pendingThermals.remove(pendingThermals.keys.first())
        } }
        val now = System.currentTimeMillis()
        if (flying && settings.shareLive && d.timeMs - lastSampleMs >= 1_000) {
            lastSampleMs = d.timeMs
            synchronized(pending) {
                pending.addLast(Sample(d.timeMs, d.lat, d.lon, d.altitude.toInt(), d.vario))
                while (pending.size > MAX_PENDING) pending.removeFirst()
            }
        }
        // SkyLines (→ FlyXC): tiny UDP packet every 5 s while flying
        if (flying && settings.skylinesEnabled && now - lastSkylinesMs >= 5_000) {
            lastSkylinesMs = now
            val key = com.skynav.core.SkyLines.parseKey(settings.skylinesKey)
            if (key != null) {
                val msOfDay = d.timeMs % 86_400_000L
                val pkt = com.skynav.core.SkyLines.fixPacket(key, msOfDay, d.lat, d.lon, d.track, d.groundSpeed, d.altitude, d.vario)
                io.execute { sendSkylines(pkt) }
            }
        }
        val every = if (watched && flying && settings.shareLive) 5_000 else 10_000
        if (now - lastSendMs < every || busy) return
        lastSendMs = now
        busy = true
        val lt24 = flying && now - lastLt24Ms >= 10_000   // LiveTrack24 stays at every 10 s
        if (lt24) lastLt24Ms = now
        io.execute {
            try {
                skynav(d, flying)
                if (lt24) lt24Point(d)
            } finally { busy = false }
        }
    }

    /** The flight so far, XContest style (see the "xc" fields above). */
    private fun xcStats(d: com.skynav.core.FlightData): Map<String, Any> {
        val km = { m: Double -> Math.round(m / 100.0) / 10.0 }
        val free = d.xcDistance; val fai = d.fai.faiScored; val flat = d.fai.flatScored
        val faiPts = fai * 1.4; val flatPts = flat * 1.2
        val out = linkedMapOf<String, Any>("xc" to km(free))
        when {
            fai > 0 && faiPts >= flatPts -> { out["tri"] = km(fai); out["tt"] = "fai" }
            flat > 0 -> { out["tri"] = km(flat); out["tt"] = "flat" }
            else -> out["tri"] = 0.0
        }
        // "xp", not "pts": that name is the batch of 1-second track points, and this number used to replace it in the
        // request (apps 0.9.51–0.9.53 sent no 1-second track, only a point every 10 s)
        out["xp"] = Math.round(maxOf(free, faiPts, flatPts) / 100.0) / 10.0
        if (d.fai.candidate.isNotEmpty() && !d.fai.closedNow && d.fai.triangleIfClosed > 0) {
            out["otr"] = km(d.fai.triangleIfClosed); out["oc"] = km(d.fai.closingDistance)
        }
        return out
    }

        private fun skynav(d: FlightData, flying: Boolean, landed: Boolean = false) {
        val base = settings.liveServer.trim().trimEnd('/')
        if (base.isEmpty()) return
        val sharing = settings.shareLive && (flying || landed)
        // Other Pilots layer on: the server adds paragliders and hang gliders from OGN near you to its reply
        val wantOthers = runCatching { settings.layerVisibility.others }.getOrDefault(false)
        if (!wantOthers) FlightRepository.setOthers(emptyList())
        // Air traffic layer on: the server adds aircraft with ADS-B within 50 km
        val wantTraffic = runCatching { settings.layerVisibility.traffic }.getOrDefault(false)
        if (!wantTraffic) { FlightRepository.setTraffic(emptyList()); FlightRepository.setTrafficAlert(null) }
        if (!settings.showNearby) {
            FlightRepository.setBuddies(emptyList())
            if (!sharing && !wantOthers && !wantTraffic) return // nothing leaves the phone
        }
        // Track points since the last successful send, as [seconds before this fix, lat, lon, alt, vario]
        // (relative times: the server doesn't need the phone's clock or GPS time)
        // after a gap in signal, the backlog goes oldest first, MAX_BATCH at a time; "more" tells the server this isn't
        // the newest point yet (it then doesn't add your current position after it, which would drop the rest)
        val backlog = if (sharing) synchronized(pending) { pending.toList() } else emptyList()
        val batch = backlog.take(MAX_BATCH)
        val more = backlog.size > batch.size
        // your thermals go only with your shared position, like your track
        val ths = if (sharing) synchronized(pendingThermals) { pendingThermals.values.toList() } else emptyList()
        val r5 = { x: Double -> Math.round(x * 1e5) / 1e5 }
        val body = Json.stringify(linkedMapOf(
            "pts" to batch.map { listOf((Math.round((d.timeMs - it.t) / 100.0) / 10.0).coerceAtLeast(0.0), r5(it.lat), r5(it.lon), it.alt, Math.round(it.vario * 10) / 10.0) },
            "id" to settings.deviceId, "name" to settings.pilotName.ifBlank { "Pilot" }, "sn" to settings.mapName, "glider" to settings.gliderType,
            "lat" to d.lat, "lon" to d.lon, "alt" to d.altitude.toInt(), "vario" to d.vario,
            "spd" to (d.groundSpeed * 3.6).toInt(), "trk" to d.track.toInt(), "t" to d.timeMs / 1000.0,   // the newest fix's time (0.1 s): the server times the batch's points from it
            "share" to sharing, "more" to more,
            // flight so far for the live pages, as XContest scores it (apps from 0.9.51): free distance "xc" (km), the
            // best closed triangle "tri" (km, perimeter − closing gap) and its kind "tt" (fai / flat, the one with more
            // points: FAI ×1.4, flat ×1.2, free ×1.0), points "xp", the open FAI triangle if you head back now "otr"
            // with the km still "oc" to close it, and flight time "ft" (s)
            *xcStats(d).toList().toTypedArray(),
            "ft" to d.flightSeconds,
            // your measured wind [east, north (m/s it blows towards), age (s), height (m)]: pilots nearby use it to find convergence
            "w" to d.wind?.let { w -> val age = if (w.atMs > 0) ((d.timeMs - w.atMs) / 1000).coerceAtLeast(0) else 0
                if (age > com.skynav.core.Convergence.MAX_AGE_S) null
                else listOf(Math.round(w.east * 10) / 10.0, Math.round(w.north * 10) / 10.0, age, (if (w.altitude > 0) w.altitude else d.altitude).toInt()) },
            "st" to if (landed) "landed" else "flying",
            // phone's UTC offset (minutes): the server keeps your track until your local midnight
            "tz" to java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000,
            "pub" to (sharing && settings.publicMap),
            // flight archive (apps from 0.9.57): what the server keeps of your shared flights for My flights / Air buddies
            // ("pub", "me", "off"), and this phone's private key (the server keeps it hashed; it proves this is your phone)
            "arc" to settings.flightArchive, "ak" to settings.archiveKey, "cls" to settings.polarClass,
            "op" to (if (wantOthers && settings.othersAll) "all" else wantOthers),
            "at" to wantTraffic,
            "th" to ths.map { linkedMapOf("k" to it.key / 1000, "lat" to r5(it.lat), "lon" to r5(it.lon), "avg" to it.avg,
                "lo" to it.bottom, "hi" to it.top, "ca" to it.coreAlt,   // core height: where lat/lon are (apps from 0.9.50)
 "age" to ((d.timeMs - it.endMs) / 1000).coerceAtLeast(0),
                "we" to it.windE, "wn" to it.windN,
                "kd" to it.kind.toString(), "tn" to it.turns) },   // T thermal / L lift, full turns (apps from 0.9.51)   // your wind while climbing it: others can then place it right when the wind changes
        ))
        val reply = http("$base/api/pos", body)
        if (reply == null) { if (wantTraffic) directTraffic(d.lat, d.lon); return }   // server unreachable: aircraft from the networks
        watched = sharing && runCatching { Json.parse(reply).obj()["fast"] == true }.getOrDefault(false)
        // Sent: forget those points (new ones may have been added meanwhile)
        if (batch.isNotEmpty()) synchronized(pending) {
            // only the points sent (the oldest; some may have been dropped meanwhile if the backlog hit its limit)
            val lastSent = batch.last().t
            while (pending.isNotEmpty() && pending.first().t <= lastSent) pending.removeFirst()
        }
        if (more) lastSendMs = 0L   // more of the backlog to send: the next request at once
        if (ths.isNotEmpty()) synchronized(pendingThermals) { ths.forEach { t -> if (pendingThermals[t.key] === t) pendingThermals.remove(t.key) } }
        runCatching {
            Json.parse(reply).obj()["thermals"].arr().map { o ->
                val m = o.obj()
                com.skynav.core.LiveThermals.Dot(m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, m["avg"].dbl() ?: 0.0,
                    (m["alt"].dbl() ?: 0.0).toInt(), (m["top"].dbl() ?: 0.0).toInt(), (m["age"].dbl() ?: 0.0).toLong(), (m["n"].dbl() ?: 1.0).toInt(),
                    m["we"].dbl(), m["wn"].dbl(), if (m["kd"].str() == "L") 'L' else 'T')
            }.filter { it.ageS <= com.skynav.core.LiveThermals.MAX_AGE_S }
        }.getOrNull()?.let { FlightRepository.setLiveThermals(if (settings.showNearby) it else emptyList()) }
        val nowS = System.currentTimeMillis() / 1000
        val list = runCatching {
            Json.parse(reply).obj()["pilots"].arr().map { o ->
                val m = o.obj()
                Buddy(m["id"].str().orEmpty(), m["name"].str().orEmpty(), m["glider"].str().orEmpty(),
                    m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(), m["vario"].dbl() ?: 0.0,
                    (m["trk"].dbl() ?: 0.0).toInt(), nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong()), m["sn"].str().orEmpty(),
                    m["w"].arr().getOrNull(0)?.dbl(), m["w"].arr().getOrNull(1)?.dbl(),
                    (m["w"].arr().getOrNull(2)?.dbl() ?: 0.0).toLong(), m["w"].arr().getOrNull(3)?.dbl() ?: 0.0)
            }
        }.getOrNull() ?: return
        FlightRepository.setBuddies(if (settings.showNearby) list else emptyList())
        if (wantTraffic) parseTraffic(reply, nowS)?.let { list ->
            // an empty answer just after aircraft were seen (the server was fetching) keeps them for 20 s
            val nowMs = System.currentTimeMillis()
            if (list.isNotEmpty()) { lastTraffic = list; lastTrafficMs = nowMs; FlightRepository.setTraffic(list) }
            else {
                // none from the server (the networks sometimes refuse it): this phone asks them itself
                directTraffic(d.lat, d.lon)
                if (lastTraffic.isNotEmpty() && nowMs - lastTrafficMs < 20_000L) Unit
                else if (nowMs - directMs > 30_000L) FlightRepository.setTraffic(list)
            }
        }
        if (wantOthers) runCatching {
            Json.parse(reply).obj()["others"].arr().map { o ->
                val m = o.obj()
                val src = m["src"].str().orEmpty()
                Buddy("o:" + m["id"].str().orEmpty(), m["name"].str().orEmpty().ifBlank { src + " " + m["type"].str().orEmpty() }, src,
                    m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(), m["vario"].dbl() ?: 0.0,
                    (m["trk"].dbl() ?: 0.0).toInt(), (nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong())).coerceAtLeast(0), m["type"].str().orEmpty())
            }
        }.getOrNull()?.let { list ->
            // an empty answer right after pilots were seen (the server had just woken up, or missed a listen) doesn't
            // wipe them: the last ones stay, getting older, for up to a minute, so the dots don't blink
            val nowMs = System.currentTimeMillis()
            if (list.isNotEmpty()) { lastOthers = list; lastOthersMs = nowMs; FlightRepository.setOthers(list) }
            else if (lastOthers.isNotEmpty() && nowMs - lastOthersMs < 60_000L) {
                val gone = (nowMs - lastOthersMs) / 1000
                FlightRepository.setOthers(lastOthers.map { it.copy(ageS = it.ageS + gone) }.filter { it.ageS <= 180 })
            } else FlightRepository.setOthers(list)
        }
    }


    /** When this phone last got aircraft straight from the ADS-B networks, and last asked them. */
    @Volatile private var directMs = 0L
    @Volatile private var directAskMs = 0L

    /**
     * Aircraft straight from adsb.fi and adsb.lol (shared DirectTraffic), at most every 15 s, when the server has none:
     * the networks sometimes refuse the server but accept a phone. Found ones go on the map like the server's.
     */
    private fun directTraffic(lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        if (now - directAskMs < com.skynav.core.DirectTraffic.EVERY_MS) return
        directAskMs = now
        Thread {
            val lists = com.skynav.core.DirectTraffic.urls(lat, lon).mapNotNull { u ->
                runCatching {
                    val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", "SkyNav-app (paragliding; skynav.support@gmail.com)")
                    if (c.responseCode != 200) null
                    else com.skynav.core.DirectTraffic.parse(c.inputStream.bufferedReader().use { it.readText() }, System.currentTimeMillis() / 1000)
                }.getOrNull()
            }
            val list = com.skynav.core.DirectTraffic.merge(lists, lat, lon)
            if (list.isNotEmpty()) {
                directMs = System.currentTimeMillis()
                lastTraffic = list; lastTrafficMs = directMs
                FlightRepository.setTraffic(list)
            }
        }.start()
    }

    companion object {
        /** The server's "traffic" list (aircraft with ADS-B), or null if the reply couldn't be read. */
        fun parseTraffic(reply: String, nowS: Long): List<com.skynav.core.Traffic>? = runCatching {
            Json.parse(reply).obj()["traffic"].arr().map { o ->
                val m = o.obj()
                com.skynav.core.Traffic(m["id"].str().orEmpty(), m["cs"].str().orEmpty(), m["type"].str().orEmpty(),
                    m["k"].str()?.firstOrNull() ?: 'A', m["lat"].dbl() ?: 0.0, m["lon"].dbl() ?: 0.0, (m["alt"].dbl() ?: 0.0).toInt(),
                    m["vr"].dbl(), m["gs"].dbl()?.toInt(), (m["trk"].dbl() ?: 0.0).toInt(),
                    (nowS - ((m["t"].dbl() ?: nowS.toDouble()).toLong())).coerceAtLeast(0))
            }
        }.getOrNull()
    }

    private fun sendSkylines(pkt: ByteArray) {
        runCatching {
            val addr = skylinesAddr ?: java.net.InetAddress.getByName(com.skynav.core.SkyLines.HOST).also { skylinesAddr = it }
            val sock = udp ?: java.net.DatagramSocket().also { udp = it }
            sock.send(java.net.DatagramPacket(pkt, pkt.size, addr, com.skynav.core.SkyLines.PORT))
        }.onFailure { skylinesAddr = null } // e.g. no signal: look the address up again next time
    }

    /** No LiveTrack24 calls before this time: after a failed login (2 min) or a "14;" rate-limit block (20 min). */
    private var ltPauseUntil = 0L
    private var ltPrivacy = 1

    private fun lt24Point(d: FlightData) {
        val s = settings
        if (!s.lt24Enabled || s.lt24AppKey.isBlank() || s.lt24AppSecret.isBlank() || s.lt24User.isBlank()) return
        if (System.currentTimeMillis() < ltPauseUntil) return
        // log in once per flight (getUserID with the token: the password itself is never sent)
        if (ltUserId == null) {
            val r = http(LiveTrack24.loginUrl(s.lt24AppKey, appVersion, s.deviceId, s.lt24User, s.lt24Pass, s.lt24AppSecret))
            if (r != null && lt24Blocked(r)) return
            ltUserId = r?.let { LiveTrack24.parseUserId(it) }
            if (ltUserId == null) { ltPauseUntil = System.currentTimeMillis() + 120_000; return }   // wrong login / no signal: try again in 2 min
        }
        if (ltSession == null) {
            ltSession = LiveTrack24.newSessionId()
            ltToken = LiveTrack24.token(s.lt24Pass, ltSession!!, s.lt24AppSecret)
            ltPacket = 1
            ltPrivacy = s.lt24Privacy   // fixed for the whole session, as LiveTrack24 asks
            lt24Log("start")
        }
        val url = LiveTrack24.trackUrl(s.lt24AppKey, appVersion, s.deviceId, ltSession!!, ltUserId!!, ltToken, ltPacket,
            d.timeMs / 1000, d.lat, d.lon, d.altitude.toInt(), (d.groundSpeed * 3.6).toInt(), d.track.toInt(),
            privacy = ltPrivacy, info = LiveTrack24.trackInfo(s.gliderType, "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"))
        val r = http(url) ?: return
        if (lt24Blocked(r)) return
        if (r.startsWith("0;")) ltPacket++
    }

    /** "14;…": LiveTrack24's rate limit (over 60 calls a minute): stop for 20 minutes as asked. */
    private fun lt24Blocked(reply: String): Boolean {
        if (!reply.trimStart().startsWith("14;")) return false
        ltPauseUntil = System.currentTimeMillis() + 20 * 60_000L
        return true
    }

    private fun lt24Log(what: String) {
        val t = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss zzz", java.util.Locale.US).format(java.util.Date())
        settings.lt24Sessions = settings.lt24Sessions + "$what $t (privacy ${settings.lt24Privacy})"
    }

    private fun lt24End() {
        val s = settings
        val sid = ltSession ?: return
        val uid = ltUserId ?: return
        if (System.currentTimeMillis() >= ltPauseUntil) http(LiveTrack24.trackEndUrl(s.lt24AppKey, appVersion, s.deviceId, sid, uid, ltToken, ltPacket, ltPrivacy))
        lt24Log("end")
        ltSession = null
        ltUserId = null   // next flight logs in again (once per flight)
    }

    private fun http(url: String, jsonBody: String? = null): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        try {
            if (jsonBody != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(jsonBody.toByteArray()) }
            }
            if (c.responseCode in 200..299) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
        } catch (e: java.io.IOException) {
            // no connection to this address at all: the next requests go to the server's other address
            com.skynav.AppConfig.unreachable(url); throw e
        } finally { c.disconnect() }
    }.getOrNull()

    fun stop() { io.execute { lt24End(); runCatching { udp?.close() } }; io.shutdown() }
}

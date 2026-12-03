package com.skynav.core

import kotlin.math.abs
import kotlin.math.roundToInt

data class IgcHeader(
    val pilot: String,
    val gliderType: String = "",
    val gliderId: String = "",
    val appVersion: String = "0.1",
    val device: String = "Android",
    val hasBarometer: Boolean = true,
    /** Operating system, written in HFFTYFRTYPE ("SkyNav,Android" / "SkyNav,iOS"). */
    val platform: String = "Android",
)

/**
 * Writes IGC files (FAI IGC spec, B-record = 1 fix). Lines end with CRLF as the spec requires.
 *
 * Manufacturer code "XSN" uses the X prefix reserved for non-approved loggers. With a [signer], the
 * file ends with SkyNav's G (security) record, checked by the vali-xsn validator (see IgcSigner).
 */
class IgcWriter(private val out: TextSink, private val header: IgcHeader, private val signer: IgcLineSigner? = null) : AutoCloseable {
    private var headerWritten = false
    var fixCount = 0
        private set

    private fun line(s: String) { out.write(s); out.write("\r\n"); signer?.line(s) }

    private fun writeHeader(firstFixMs: Long) {
        val d = UtcDate.parts(firstFixMs)
        val ddmmyy = fmt("%02d%02d%02d", d.day, d.month, d.year % 100)
        line("AXSNSKYNAV")
        line("HFDTEDATE:$ddmmyy,01")
        line("HFPLTPILOTINCHARGE:${clean(header.pilot)}")
        line("HFCM2CREW2:NIL")
        line("HFGTYGLIDERTYPE:${clean(header.gliderType)}")
        line("HFGIDGLIDERID:${clean(header.gliderId)}")
        line("HFDTMGPSDATUM:WGS84")
        line("HFRFWFIRMWAREVERSION:${clean(header.appVersion)}")
        line("HFRHWHARDWAREVERSION:${clean(header.device)}")
        line("HFFTYFRTYPE:SkyNav,${clean(header.platform)}")
        line("HFGPSRECEIVER:${clean(header.device)}")
        line("HFPRSPRESSALTSENSOR:${if (header.hasBarometer) clean(header.device) else "NIL"}")
        line("HFALGALTGPS:ELL")
        line("HFALPALTPRESSURE:ISA")
        line("HFTZNTIMEZONE:0")
        headerWritten = true
    }

    /** The second of the last B record: IGC times have whole seconds, so one fix per second is written (some phones
     *  deliver several a second; with the same time they confuse every program reading the file). */
    private var lastFixSec = Long.MIN_VALUE

    fun writeFix(fix: Fix) {
        val sec = KMath.floorDiv(fix.timeMs, 1000L)
        if (sec == lastFixSec) return
        lastFixSec = sec
        if (!headerWritten) writeHeader(fix.timeMs)
        line(formatB(fix))
        fixCount++
    }

    /** An L (comment) line, ignored by other programs: [text] after "L" (start it with a 3-letter code, e.g. SKY). */
    fun writeComment(text: String) { if (headerWritten) line("L" + clean(text)) }

    fun flush() = out.flush()
    override fun close() {
        // the signature covers everything written; nothing may be added after it
        val sg = signer
        if (headerWritten && sg != null) runCatching { sg.gLines() }.getOrNull()?.forEach { out.write(it); out.write("\r\n") }
        out.flush(); out.close()
    }

    companion object {
        fun clean(s: String) = s.replace(Regex("[\\r\\n]"), " ").trim()

        fun formatB(f: Fix): String {
            val t = UtcDate.parts(f.timeMs)
            val time = fmt("%02d%02d%02d", t.hour, t.minute, t.second)
            val pAlt = f.pressureAlt?.let { alt5(it) } ?: "00000"
            val gAlt = alt5(f.gpsAltitude)
            val validity = if (f.accuracy < 50f) 'A' else 'V'
            return "B$time${lat(f.lat)}${lon(f.lon)}$validity$pAlt$gAlt"
        }

        /** DDMMmmmN */
        fun lat(v: Double): String {
            val a = abs(v)
            var deg = a.toInt()
            var minThousandths = ((a - deg) * 60_000).roundToInt()
            if (minThousandths >= 60_000) { deg++; minThousandths -= 60_000 }
            return "%02d%05d%c".fmt(deg, minThousandths, if (v >= 0) 'N' else 'S')
        }

        /** DDDMMmmmE */
        fun lon(v: Double): String {
            val a = abs(v)
            var deg = a.toInt()
            var minThousandths = ((a - deg) * 60_000).roundToInt()
            if (minThousandths >= 60_000) { deg++; minThousandths -= 60_000 }
            return "%03d%05d%c".fmt(deg, minThousandths, if (v >= 0) 'E' else 'W')
        }

        /** 5-char altitude, negative as -XXXX. */
        fun alt5(m: Double): String {
            val r = m.roundToInt().coerceIn(-9999, 99999)
            return if (r < 0) "-%04d".fmt(-r) else "%05d".fmt(r)
        }
    }
}

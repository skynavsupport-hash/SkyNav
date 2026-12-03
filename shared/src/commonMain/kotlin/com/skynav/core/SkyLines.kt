package com.skynav.core


/**
 * SkyLines live tracking (open protocol, same as XCSoar): a 48-byte UDP "fix" packet to
 * tracking.skylines.aero:5597. The key is the pilot's personal "Live Tracking Key" from
 * skylines.aero → Settings → Tracking (shown in hex). FlyXC.app shows SkyLines pilots once
 * they add their SkyLines account in FlyXC's settings.
 */
object SkyLines {
    const val HOST = "tracking.skylines.aero"
    const val PORT = 5597
    private const val MAGIC = 0x5df4b67bL
    private const val TYPE_FIX = 3
    private const val FLAG_LOCATION = 0x1; private const val FLAG_TRACK = 0x2; private const val FLAG_GROUND_SPEED = 0x4
    private const val FLAG_ALTITUDE = 0x10; private const val FLAG_VARIO = 0x20

    /** Parses the key as shown on the SkyLines website (hex). */
    fun parseKey(s: String): Long? = s.trim().removePrefix("0x").takeIf { it.isNotEmpty() }?.let {
        runCatching { it.toULong(16).toLong() }.getOrNull()
    }

    /** CRC16-CCITT with initial value 0 (XModem), as the protocol specifies. */
    fun crc16(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xff) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xffff
        }
        return crc
    }

    /**
     * @param msOfDay milliseconds since 00:00 UTC (may exceed one day after midnight)
     * @param groundSpeed m/s, vario m/s, altitude m MSL, track degrees
     */
    fun fixPacket(key: Long, msOfDay: Long, lat: Double, lon: Double, track: Double, groundSpeed: Double, altitude: Double, vario: Double): ByteArray {
        val bb = BeWriter(48)
        bb.putInt(MAGIC.toInt()); bb.putShort(0.toShort()); bb.putShort(TYPE_FIX.toShort()); bb.putLong(key)
        bb.putInt(FLAG_LOCATION or FLAG_TRACK or FLAG_GROUND_SPEED or FLAG_ALTITUDE or FLAG_VARIO)
        bb.putInt(msOfDay.toInt())
        bb.putInt((lat * 1e6).toInt()); bb.putInt((lon * 1e6).toInt())
        bb.putInt(0) // reserved
        bb.putShort((((track % 360) + 360) % 360).toInt().toShort())
        bb.putShort((groundSpeed * 16).toInt().coerceIn(0, 65535).toShort())
        bb.putShort(0.toShort()) // airspeed unknown
        bb.putShort(altitude.toInt().coerceIn(-32768, 32767).toShort())
        bb.putShort((vario * 256).toInt().coerceIn(-32768, 32767).toShort())
        bb.putShort(0.toShort()) // engine noise
        val out = bb.array()
        val crc = crc16(out)
        out[4] = (crc shr 8).toByte(); out[5] = crc.toByte()
        return out
    }
}

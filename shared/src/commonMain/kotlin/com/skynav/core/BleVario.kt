package com.skynav.core

/**
 * Everything about a Bluetooth LE vario that isn't radio: which characteristics to listen to, how to decode them,
 * and the NMEA text stream. Shared so the iPhone app (CoreBluetooth) reads varios exactly like the Android app's
 * ble/ExternalVario.kt: HM-10 / Nordic UART text (BlueFly, XCTracer, SkyDrop BLE…), the Bluetooth environmental
 * sensing values and the Vector Vario's own service.
 *
 * The platform code finds the device, connects, discovers services and then:
 *  1. calls [plan] with the characteristics it found, and subscribes to / polls what the plan says;
 *  2. passes every received value to [onValue].
 * Readings come out through [onReading] (→ FlightComputer.onExternalAir / onPressure / onExternalVario, as Android's
 * FlightService.onExternal does) and positions from a vario's own GPS through [onGps].
 *
 * UUIDs are strings in any common form ("2A6D", "0000ffe1-0000-1000-8000-00805f9b34fb", upper or lower case).
 */
class BleVario {
    /** A characteristic as the platform sees it. */
    data class Characteristic(val uuid: String, val canNotify: Boolean, val canIndicate: Boolean, val canRead: Boolean)

    /** What to do with a connected device. [error] set: it doesn't send anything SkyNav can use. */
    data class Plan(val subscribe: List<String>, val poll: List<String>, val sends: String, val error: String?)

    var onReading: ((ExternalReading, Long) -> Unit)? = null
    var onGps: ((Fix) -> Unit)? = null

    /** The newest reading with gaps filled from earlier ones (for the device screen). */
    var lastReading: ExternalReading? = null
        private set
    var lastSentence: String = ""
        private set
    var lastGpsMs: Long = 0
        private set

    private var lastWindMs: Double? = null
    private var lastWindFrom: Double? = null
    private val nmeaGps = NmeaGps { f -> lastGpsMs = currentTimeMillis(); onGps?.invoke(f) }
    private val assembler = LineAssembler { line ->
        runCatching { nmeaGps.feed(line) }
        lastSentence = line.take(60)
        Nmea.parse(line)?.let { deliver(it) }
    }

    /** Chooses the characteristics to use, as Android does (the text channel unless it's a Vector Vario, plus air values). */
    fun plan(serviceUuids: List<String>, chars: List<Characteristic>): Plan {
        lastWindMs = null; lastWindFrom = null
        val byId = chars.associateBy { norm(it.uuid) }
        val air = AIR_VALUES.mapNotNull { byId[it] }
        val isVV = serviceUuids.any { norm(it) == VV_SERVICE }
        val text = if (isVV) null else NOTIFY_CANDIDATES.firstNotNullOfOrNull { byId[it] }
            ?: if (air.isEmpty()) chars.firstOrNull { it.canNotify } else null
        if (text == null && air.isEmpty()) return Plan(emptyList(), emptyList(), "", "This device doesn't send vario data")
        val sub = ArrayList<String>(); val poll = ArrayList<String>()
        text?.let { sub += it.uuid }
        for (c in air) { if (c.canNotify || c.canIndicate) sub += c.uuid else if (c.canRead) poll += c.uuid }
        val sends = buildList {
            if (text != null) add("Vario data")
            air.mapNotNull { NAMES[norm(it.uuid)] }.forEach { if (it !in this) add(it) }
        }.joinToString(" · ")
        return Plan(sub, poll, sends, null)
    }

    /** A value received (notification, indication or read) from characteristic [uuid]. */
    fun onValue(uuid: String, b: ByteArray) {
        val id = norm(uuid)
        if (id !in AIR_VALUES) { assembler.feed(b); return }
        val r = runCatching { decode(id, b) }.getOrNull() ?: return
        lastSentence = r.sentence
        deliver(r)
    }

    private fun deliver(r: ExternalReading) {
        lastReading = merged(lastReading, r)
        onReading?.invoke(r, currentTimeMillis())
    }

    private fun decode(id: String, b: ByteArray): ExternalReading? = when (id) {
        PRESSURE -> if (b.size >= 4) ExternalReading(pressureHpa = (s32le(b).toLong() and 0xffffffffL) / 1000.0, sentence = "BLE pressure") else null
        TEMP -> if (b.size >= 2) ExternalReading(tempC = s16le(b) / 100.0, sentence = "BLE temperature") else null
        HUMIDITY -> if (b.size >= 2) ExternalReading(humidity = u16le(b) / 100.0, sentence = "BLE humidity") else null
        VV_VARIO -> if (b.size >= 4) ExternalReading(vario = s32le(b) / 10.0, sentence = "BLE vario") else null
        VV_TAS -> if (b.size >= 4) ExternalReading(tasMs = s32le(b) / 10.0, sentence = "BLE airspeed") else null
        VV_IAS -> if (b.size >= 4) ExternalReading(iasMs = s32le(b) / 10.0, sentence = "BLE IAS") else null
        VV_NETTO -> if (b.size >= 4) ExternalReading(nettoMs = s32le(b) / 10.0, sentence = "BLE netto") else null
        VV_G -> if (b.size >= 4) ExternalReading(gLoad = s32le(b) / 10.0, sentence = "BLE G") else null
        VV_GLIDE -> if (b.size >= 2) ExternalReading(vvGlide = s16le(b) / 10.0, sentence = "BLE glide") else null
        // degrees 0–359; in case a firmware sends tenths, anything over 360 is read as tenths
        VV_HEADING -> if (b.size >= 2) s16le(b).let { h -> ExternalReading(headingDeg = (if (h > 360) h / 10.0 else h.toDouble()).mod(360.0), sentence = "BLE heading") } else null
        BATTERY -> if (b.isNotEmpty()) ExternalReading(batteryPercent = u(b, 0).coerceIn(0, 100), sentence = "BLE battery") else null
        VV_GPS -> {
            // the Vector Vario sends its GPS as NMEA text ($GGA / $RMC) in a Bluetooth value: one or more lines
            asciiString(b).split('\n', '\r').map { it.trim() }.filter { it.startsWith("$") }.forEach { runCatching { nmeaGps.feed(it) } }
            null
        }
        WIND_SPEED, WIND_FROM -> {
            // speed and direction arrive separately: pass the pair on once both are known
            if (b.size < 2) null else {
                if (id == WIND_SPEED) lastWindMs = u16le(b) / 100.0 else lastWindFrom = u16le(b) / 100.0
                val sp = lastWindMs; val dir = lastWindFrom
                if (sp != null && dir != null) ExternalReading(windMs = sp, windFromDeg = dir, sentence = "BLE wind") else null
            }
        }
        else -> null
    }

    companion object {
        private fun u16(x: String) = "0000$x-0000-1000-8000-00805f9b34fb"
        private fun vv(x: String) = "$x-0197-47e0-a825-d4777b9a5d67"
        /** Text (NMEA) channels: HM-10 (XCTracer, many DIY varios) and Nordic UART TX. */
        val NOTIFY_CANDIDATES = listOf(u16("ffe1"), "6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        val VV_SERVICE = vv("2fce4890")
        val PRESSURE = u16("2a6d")      // uint32, 0.1 Pa
        val TEMP = u16("2a6e")          // sint16, 0.01 °C
        val HUMIDITY = u16("2a6f")      // uint16, 0.01 %
        val WIND_SPEED = u16("2a70")    // uint16, cm/s
        val WIND_FROM = u16("2a71")     // uint16, 0.01 °, where the wind comes from
        val VV_VARIO = vv("2fce4891")   // int32, dm/s
        val VV_TAS = vv("2fce4892")     // int32, dm/s
        val VV_IAS = vv("2fce4893")     // int32, dm/s
        val VV_G = vv("2fce4895")       // int32, 0.1 G
        val VV_HEADING = vv("2fce4896") // int16, ° true (0–359)
        val VV_GLIDE = vv("2fce4900")   // int16, glide ratio × 10 (− climbing)
        val VV_NETTO = vv("2fce4902")   // int32, dm/s
        val VV_GPS = vv("2fce4899")     // text: $GGA / $RMC
        val BATTERY = u16("2a19")       // uint8, % (battery service 180F)
        val AIR_VALUES = listOf(PRESSURE, TEMP, HUMIDITY, WIND_SPEED, WIND_FROM, VV_VARIO, VV_TAS,
            VV_IAS, VV_G, VV_HEADING, VV_GLIDE, VV_NETTO, VV_GPS, BATTERY)
        private val NAMES = mapOf(PRESSURE to "Pressure", VV_VARIO to "Vario", WIND_SPEED to "Wind", TEMP to "Temperature",
            HUMIDITY to "Humidity", VV_TAS to "Airspeed", VV_NETTO to "Netto", VV_IAS to "IAS", VV_GLIDE to "Glide",
            VV_HEADING to "Heading", VV_G to "G", VV_GPS to "GPS", BATTERY to "Battery")

        /** Any UUID spelling → full lower-case 128-bit form ("2A6D" → "00002a6d-0000-1000-8000-00805f9b34fb"). */
        fun norm(uuid: String): String {
            val s = uuid.trim().lowercase()
            return when (s.length) { 4 -> u16(s); 8 -> "$s-0000-1000-8000-00805f9b34fb"; else -> s }
        }

        /** Merges a new reading into the previous one (each sentence / Bluetooth value carries only a few fields). */
        fun merged(o: ExternalReading?, r: ExternalReading): ExternalReading = if (o == null) r else r.copy(
            pressureHpa = r.pressureHpa ?: o.pressureHpa, vario = r.vario ?: o.vario, altitude = r.altitude ?: o.altitude,
            batteryPercent = r.batteryPercent ?: o.batteryPercent, tempC = r.tempC ?: o.tempC, humidity = r.humidity ?: o.humidity,
            windMs = r.windMs ?: o.windMs, windFromDeg = r.windFromDeg ?: o.windFromDeg, tasMs = r.tasMs ?: o.tasMs,
            nettoMs = r.nettoMs ?: o.nettoMs, iasMs = r.iasMs ?: o.iasMs, vvGlide = r.vvGlide ?: o.vvGlide,
            headingDeg = r.headingDeg ?: o.headingDeg, gLoad = r.gLoad ?: o.gLoad)

        private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xff
        private fun u16le(b: ByteArray) = u(b, 0) or (u(b, 1) shl 8)
        private fun s16le(b: ByteArray) = u16le(b).toShort().toInt()
        private fun s32le(b: ByteArray) = u(b, 0) or (u(b, 1) shl 8) or (u(b, 2) shl 16) or (u(b, 3) shl 24)
        private fun asciiString(b: ByteArray) = b.map { (it.toInt() and 0x7f).toChar() }.toCharArray().concatToString()
    }
}

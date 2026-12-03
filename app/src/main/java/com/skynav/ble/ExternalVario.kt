package com.skynav.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.skynav.core.ExternalReading
import com.skynav.core.LineAssembler
import com.skynav.core.Nmea
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class BtKind { BLE, CLASSIC }
data class BtDevice(val name: String, val address: String, val kind: BtKind, val rssi: Int? = null)

enum class BtStatus { OFF, SCANNING, CONNECTING, CONNECTED }

data class BtState(
    val status: BtStatus = BtStatus.OFF,
    val device: BtDevice? = null,
    val lastSentence: String = "",
    val lastReading: ExternalReading? = null,
    val lastReadingMs: Long = 0,
    val error: String? = null,
    /** What the connected vario sends, for Settings, e.g. "Pressure · Wind · Temperature". */
    val sends: String = "",
    /** When the vario's own GPS last gave a valid position (0 = never): SkyNav then uses it instead of the phone's. */
    val lastGpsMs: Long = 0,
)

/**
 * Connection to an external Bluetooth vario (BLE or classic serial). Most varios stream NMEA
 * sentences; we parse them and hand the readings (mainly pressure) to the flight computer,
 * which then uses the vario's better barometer instead of the phone's.
 *
 * Callers must hold the Bluetooth permissions (BLUETOOTH_SCAN/CONNECT on Android 12+).
 */
@SuppressLint("MissingPermission")
object ExternalVario {
    // UART-style services used by varios: HM-10 (XCTracer, many DIY), Nordic UART, and generic.
    private val NOTIFY_CANDIDATES = listOf(
        UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb"), // HM-10 / XCTracer
        UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e"), // Nordic UART TX
    )
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Standard Bluetooth environmental sensing values (service 181A) and the Vector Vario's own service.
    private fun u16(x: String) = UUID.fromString("0000$x-0000-1000-8000-00805f9b34fb")
    private fun vv(x: String) = UUID.fromString("$x-0197-47e0-a825-d4777b9a5d67")
    private val VV_SERVICE = vv("2fce4890")
    private val PRESSURE = u16("2a6d")      // uint32, 0.1 Pa
    private val TEMP = u16("2a6e")          // sint16, 0.01 °C
    private val HUMIDITY = u16("2a6f")      // uint16, 0.01 %
    private val WIND_SPEED = u16("2a70")    // uint16, cm/s
    private val WIND_FROM = u16("2a71")     // uint16, 0.01 °, where the wind comes from
    private val VV_VARIO = vv("2fce4891")   // int32, dm/s
    private val VV_TAS = vv("2fce4892")     // int32, dm/s
    // Vector Vario service, more values (vectorvario.com → support → developers)
    private val VV_IAS = vv("2fce4893")     // int32, dm/s
    private val VV_G = vv("2fce4895")       // int32, 0.1 G
    private val VV_HEADING = vv("2fce4896") // int16, ° true (0–359)
    private val VV_GLIDE = vv("2fce4900")   // int16, glide ratio × 10 (− climbing)
    private val VV_NETTO = vv("2fce4902")   // int32, dm/s
    private val VV_GPS = vv("2fce4899")     // text: $GGA / $RMC
    private val BATTERY = u16("2a19")       // uint8, % (battery service 180F)
    private val AIR_VALUES = listOf(PRESSURE, TEMP, HUMIDITY, WIND_SPEED, WIND_FROM, VV_VARIO, VV_TAS,
        VV_IAS, VV_G, VV_HEADING, VV_GLIDE, VV_NETTO, VV_GPS, BATTERY)
    private val NAMES = mapOf(PRESSURE to "Pressure", VV_VARIO to "Vario", WIND_SPEED to "Wind", TEMP to "Temperature",
        HUMIDITY to "Humidity", VV_TAS to "Airspeed", VV_NETTO to "Netto", VV_IAS to "IAS", VV_GLIDE to "Glide",
        VV_HEADING to "Heading", VV_G to "G", VV_GPS to "GPS", BATTERY to "Battery")

    // Android allows one GATT operation at a time: descriptor writes and reads go through this queue.
    private val ops = ArrayDeque<(BluetoothGatt) -> Boolean>()
    @Volatile private var opBusy = false
    private val polled = ArrayList<BluetoothGattCharacteristic>()   // values that can be read but not subscribed to
    private var lastWindMs: Double? = null
    private var lastWindFrom: Double? = null
    private val SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(BtState())
    val state: StateFlow<BtState> = _state.asStateFlow()
    private val _found = MutableStateFlow<List<BtDevice>>(emptyList())
    val found: StateFlow<List<BtDevice>> = _found.asStateFlow()

    /** Set by the flight service; called on a Bluetooth thread. */
    @Volatile var listener: ((ExternalReading, Long) -> Unit)? = null

    private var gatt: BluetoothGatt? = null
    private var socket: BluetoothSocket? = null
    private var scanCb: ScanCallback? = null
    @Volatile private var wanted: BtDevice? = null
    private var appCtx: Context? = null

    /** Positions from a vario with its own GPS (RMC/GGA or XCTRC). */
    @Volatile var gpsListener: ((com.skynav.core.Fix) -> Unit)? = null
    private var lastGps = 0L
    private val nmeaGps = com.skynav.core.NmeaGps { f ->
        gpsListener?.invoke(f)
        lastGps = System.currentTimeMillis()
        if (_state.value.lastGpsMs == 0L || lastGps - _state.value.lastGpsMs > 2000) _state.value = _state.value.copy(lastGpsMs = lastGps)
    }

    private var lastUi = 0L
    private var lastR: ExternalReading? = null
    private val assembler = LineAssembler { line ->
        runCatching { nmeaGps.feed(line) }
        val r = Nmea.parse(line)
        val now = System.currentTimeMillis()
        if (r != null) listener?.invoke(r, now)
        // the screen shows these: at most 3 updates a second (varios send 10–20 lines a second, and every
        // update redrew the page)
        // merge: pressure from one sentence type, battery from another …
        if (r != null) lastR = merged(lastR, r)
        if (now - lastUi >= 330) {
            lastUi = now
            _state.value = _state.value.copy(lastSentence = line.take(60), lastReading = lastR ?: _state.value.lastReading,
                lastReadingMs = if (lastR != null) now else _state.value.lastReadingMs)
        }
    }

    /** The newest reading with gaps filled from earlier ones (each sentence / Bluetooth value carries a few fields). */
    private fun merged(o: ExternalReading?, r: ExternalReading): ExternalReading = if (o == null) r else r.copy(
        pressureHpa = r.pressureHpa ?: o.pressureHpa, vario = r.vario ?: o.vario, altitude = r.altitude ?: o.altitude,
        batteryPercent = r.batteryPercent ?: o.batteryPercent, tempC = r.tempC ?: o.tempC, humidity = r.humidity ?: o.humidity,
        windMs = r.windMs ?: o.windMs, windFromDeg = r.windFromDeg ?: o.windFromDeg, tasMs = r.tasMs ?: o.tasMs,
        nettoMs = r.nettoMs ?: o.nettoMs, iasMs = r.iasMs ?: o.iasMs, vvGlide = r.vvGlide ?: o.vvGlide,
        headingDeg = r.headingDeg ?: o.headingDeg, gLoad = r.gLoad ?: o.gLoad)

    /** The Vector Vario sends its GPS as NMEA text ($GGA / $RMC) in a Bluetooth value: one or more lines. */
    private fun feedGpsText(t: String) {
        t.split('\n', '\r').map { it.trim() }.filter { it.startsWith("$") }.forEach { line -> runCatching { nmeaGps.feed(line) } }
    }

    private fun adapter(ctx: Context): BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    fun isBluetoothOn(ctx: Context) = adapter(ctx)?.isEnabled == true

    /** Paired (bonded) devices: classic serial varios like BlueFly/SkyDrop appear here after pairing in Android settings. */
    fun paired(ctx: Context): List<BtDevice> = adapter(ctx)?.bondedDevices.orEmpty().map {
        BtDevice(it.name ?: it.address, it.address, if (it.type == BluetoothDevice.DEVICE_TYPE_LE) BtKind.BLE else BtKind.CLASSIC)
    }

    fun startScan(ctx: Context) {
        val scanner = adapter(ctx)?.bluetoothLeScanner ?: run { setError("Bluetooth is off"); return }
        stopScan(ctx)
        _found.value = emptyList()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return // unnamed = not a vario
                val d = BtDevice(name, result.device.address, BtKind.BLE, result.rssi)
                _found.value = (_found.value.filter { it.address != d.address } + d).sortedByDescending { it.rssi ?: -200 }
            }
            override fun onScanFailed(errorCode: Int) = setError("Scan failed ($errorCode)")
        }
        scanCb = cb
        scanner.startScan(cb)
        if (_state.value.status == BtStatus.OFF) _state.value = _state.value.copy(status = BtStatus.SCANNING, error = null)
        main.postDelayed({ stopScan(ctx) }, 15_000)
    }

    fun stopScan(ctx: Context) {
        scanCb?.let { cb -> runCatching { adapter(ctx)?.bluetoothLeScanner?.stopScan(cb) } }
        scanCb = null
        if (_state.value.status == BtStatus.SCANNING) _state.value = _state.value.copy(status = BtStatus.OFF)
    }

    fun connect(ctx: Context, d: BtDevice) {
        stopScan(ctx)
        disconnect()
        wanted = d
        appCtx = ctx.applicationContext
        val dev = adapter(ctx)?.getRemoteDevice(d.address) ?: run { setError("Bluetooth is off"); return }
        _state.value = BtState(status = BtStatus.CONNECTING, device = d)
        when (d.kind) {
            BtKind.BLE -> gatt = dev.connectGatt(ctx.applicationContext, false, gattCb, BluetoothDevice.TRANSPORT_LE)
            BtKind.CLASSIC -> Thread({ classicLoop(dev, d) }, "bt-classic").start()
        }
    }

    fun disconnect() {
        wanted = null
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        socket?.let { runCatching { it.close() } }
        socket = null
        _state.value = BtState()
    }

    private fun setError(msg: String) { _state.value = _state.value.copy(error = msg) }

    // ---------------- BLE ----------------

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(185) // bigger packets = whole sentences at once on most phones
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                if (gatt == g) gatt = null
                val again = wanted
                if (again != null) {
                    // Auto-reconnect (vario switched off and on, out of range for a moment…)
                    _state.value = _state.value.copy(status = BtStatus.CONNECTING, error = "Connection lost – reconnecting")
                    val c = appCtx
                    main.postDelayed({ if (wanted == again && c != null) gatt = g.device.connectGatt(c, true, this, BluetoothDevice.TRANSPORT_LE) }, 2000)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            synchronized(ops) { ops.clear(); opBusy = false }
            polled.clear(); lastWindMs = null; lastWindFrom = null
            val all = g.services.flatMap { it.characteristics }
            // Air values (Vector Vario and other varios with the standard environmental service): use whichever
            // the device has. Varios without them work exactly as before, through their text (NMEA) channel.
            val air = AIR_VALUES.mapNotNull { u -> all.firstOrNull { it.uuid == u } }
            val isVV = g.services.any { it.uuid == VV_SERVICE }
            // The Vector Vario's serial channel only carries GPS sentences, which we don't need from it
            val nmea = if (isVV) null else NOTIFY_CANDIDATES.firstNotNullOfOrNull { u -> all.firstOrNull { it.uuid == u } }
                ?: if (air.isEmpty()) all.firstOrNull { it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 } else null
            if (nmea == null && air.isEmpty()) { setError("This device doesn't send vario data"); return }
            nmea?.let { subscribe(g, it) }
            for (c in air) {
                if (c.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) subscribe(g, c)
                else if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) polled.add(c)
            }
            if (polled.isNotEmpty()) main.postDelayed(pollTick(g), 1000)
            val sends = buildList {
                if (nmea != null) add("Vario data")
                air.mapNotNull { NAMES[it.uuid] }.forEach { if (it !in this) add(it) }
            }.joinToString(" · ")
            _state.value = _state.value.copy(status = BtStatus.CONNECTED, error = null, sends = sends)
            nextOp(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { opBusy = false; nextOp(g) }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) onAirValue(c.uuid, value)
            opBusy = false; nextOp(g)
        }

        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) {
                if (status == BluetoothGatt.GATT_SUCCESS) c.value?.let { onAirValue(c.uuid, it) }
                opBusy = false; nextOp(g)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid in AIR_VALUES) onAirValue(c.uuid, value) else synchronized(assembler) { assembler.feed(value) }
        }

        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) c.value?.let { if (c.uuid in AIR_VALUES) onAirValue(c.uuid, it) else synchronized(assembler) { assembler.feed(it) } }
        }
    }

    private fun subscribe(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        synchronized(ops) {
            ops.addLast { gg ->
                gg.setCharacteristicNotification(c, true)
                val desc = c.getDescriptor(CCCD) ?: return@addLast false
                val v = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                if (Build.VERSION.SDK_INT >= 33) gg.writeDescriptor(desc, v) == BluetoothGatt.GATT_SUCCESS
                else @Suppress("DEPRECATION") run { desc.value = v; gg.writeDescriptor(desc) }
            }
        }
    }

    /** Runs the next queued GATT operation; an operation that couldn't start is skipped. */
    private fun nextOp(g: BluetoothGatt) {
        while (true) {
            val op = synchronized(ops) { if (opBusy) return; ops.removeFirstOrNull()?.also { opBusy = true } } ?: return
            val started = runCatching { op(g) }.getOrDefault(false)
            if (started) return
            opBusy = false
        }
    }

    /** Values that can only be read are asked for once a second, while connected. */
    private fun pollTick(g: BluetoothGatt): Runnable = object : Runnable {
        override fun run() {
            if (gatt != g || _state.value.status != BtStatus.CONNECTED) return
            synchronized(ops) { if (ops.isEmpty()) polled.forEach { c -> ops.addLast { gg -> gg.readCharacteristic(c) } } }
            nextOp(g)
            main.postDelayed(this, 1000)
        }
    }

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xff
    private fun u16le(b: ByteArray) = u(b, 0) or (u(b, 1) shl 8)
    private fun s16le(b: ByteArray) = u16le(b).toShort().toInt()
    private fun s32le(b: ByteArray) = u(b, 0) or (u(b, 1) shl 8) or (u(b, 2) shl 16) or (u(b, 3) shl 24)

    /** One air value from the vario (little-endian, as Bluetooth sends them) to an [ExternalReading]. */
    private fun onAirValue(id: UUID, b: ByteArray) {
        val r = runCatching { when (id) {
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
            VV_GPS -> { feedGpsText(String(b, Charsets.US_ASCII)); null }
            WIND_SPEED, WIND_FROM -> {
                // speed and direction arrive separately: pass the pair on once both are known
                if (b.size < 2) null else {
                    if (id == WIND_SPEED) lastWindMs = u16le(b) / 100.0 else lastWindFrom = u16le(b) / 100.0
                    val sp = lastWindMs; val dir = lastWindFrom
                    if (sp != null && dir != null) ExternalReading(windMs = sp, windFromDeg = dir, sentence = "BLE wind") else null
                }
            }
            else -> null
        } }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        listener?.invoke(r, now)
        // the screen: merged, at most 3 updates a second (the Vector Vario sends some values 5 times a second)
        lastR = merged(lastR, r)
        if (now - lastUi >= 330) { lastUi = now; _state.value = _state.value.copy(lastSentence = r.sentence, lastReading = lastR, lastReadingMs = now) }
    }

    // ---------------- Classic (SPP serial) ----------------

    private fun classicLoop(dev: BluetoothDevice, d: BtDevice) {
        while (wanted == d) {
            try {
                val s = dev.createRfcommSocketToServiceRecord(SPP)
                socket = s
                s.connect()
                _state.value = _state.value.copy(status = BtStatus.CONNECTED, error = null)
                val buf = ByteArray(512)
                val input = s.inputStream
                while (wanted == d) {
                    val n = input.read(buf)
                    if (n < 0) break
                    synchronized(assembler) { assembler.feed(buf.copyOf(n)) }
                }
            } catch (e: Exception) {
                if (wanted == d) _state.value = _state.value.copy(status = BtStatus.CONNECTING, error = "Waiting for ${d.name}…")
            } finally {
                runCatching { socket?.close() }
            }
            if (wanted == d) Thread.sleep(3000)
        }
    }
}

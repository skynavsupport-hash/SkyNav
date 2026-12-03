package com.skynav.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sqrt

/*
 * Portable stand-ins for the few JVM APIs core/ used, so the same code compiles for Android (JVM) and iOS.
 * Each one matches the JVM behaviour it replaces, so outputs (IGC lines, simulator runs, test results) are unchanged.
 * Real platform differences (clock, zlib, files, locks) are the expect declarations at the bottom.
 */

/** java.lang.Math, as used in core. */
object KMath {
    const val PI: Double = kotlin.math.PI
    private const val DEG_TO_RAD = 0.017453292519943295
    private const val RAD_TO_DEG = 57.29577951308232
    fun toRadians(deg: Double): Double = deg * DEG_TO_RAD
    fun toDegrees(rad: Double): Double = rad * RAD_TO_DEG
    /** Math.round: nearest, halves rounded up (towards +∞); NaN → 0. */
    fun round(x: Double): Long {
        if (x.isNaN()) return 0L
        val f = floor(x)
        return (if (x - f >= 0.5) f + 1.0 else f).toLong()
    }
    /** Math.rint: nearest, halves to even. */
    fun rint(x: Double): Double = kotlin.math.round(x)
    fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)
}

// ---------------------------------------------------------------------------------------------------------------
// String.format(Locale.US, …) for the conversions core uses: %d %f %s %c %x %X %%, flags - + 0 space, width, precision.
// %f rounds half-up on the shortest decimal form of the double, as java.util.Formatter does.

fun fmt(pattern: String, vararg args: Any?): String = formatJava(pattern, args)

private fun formatJava(pattern: String, args: Array<out Any?>): String {
    val sb = StringBuilder()
    var i = 0; var argIx = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c != '%') { sb.append(c); i++; continue }
        i++
        require(i < pattern.length) { "Bad format: $pattern" }
        var left = false; var plus = false; var zero = false; var space = false
        loop@ while (i < pattern.length) {
            when (pattern[i]) { '-' -> left = true; '+' -> plus = true; '0' -> zero = true; ' ' -> space = true; else -> break@loop }
            i++
        }
        var width = 0
        while (i < pattern.length && pattern[i].isDigit()) { width = width * 10 + (pattern[i] - '0'); i++ }
        var prec = -1
        if (i < pattern.length && pattern[i] == '.') {
            i++; prec = 0
            while (i < pattern.length && pattern[i].isDigit()) { prec = prec * 10 + (pattern[i] - '0'); i++ }
        }
        val conv = pattern[i++]
        if (conv == '%') { sb.append('%'); continue }
        if (conv == 'n') { sb.append('\n'); continue }
        val arg = args.getOrNull(argIx++)
        var body: String
        var numeric = true
        when (conv) {
            'd' -> body = when (arg) {
                is Int -> arg.toString(); is Long -> arg.toString(); is Short -> arg.toString(); is Byte -> arg.toString()
                else -> throw IllegalArgumentException("%d needs an integer, got $arg")
            }
            'x', 'X' -> {
                body = when (arg) {
                    is Byte -> (arg.toInt() and 0xff).toString(16)
                    is Short -> (arg.toInt() and 0xffff).toString(16)
                    is Int -> arg.toUInt().toString(16)
                    is Long -> arg.toULong().toString(16)
                    else -> throw IllegalArgumentException("%x needs an integer, got $arg")
                }
                if (conv == 'X') body = body.uppercase()
            }
            'f' -> body = when (arg) {
                is Double -> fixed(arg, if (prec < 0) 6 else prec)
                is Float -> fixed(arg.toString().toDouble(), if (prec < 0) 6 else prec)
                is Int -> throw IllegalArgumentException("%f needs a floating point value, got Int")
                else -> throw IllegalArgumentException("%f needs a floating point value, got $arg")
            }
            'c' -> { numeric = false; body = (arg as Char).toString() }
            's' -> { numeric = false; body = arg.toString().let { if (prec >= 0 && it.length > prec) it.substring(0, prec) else it } }
            else -> throw IllegalArgumentException("Unsupported conversion %$conv in $pattern")
        }
        if (numeric && body[0] != '-' && body[0].isDigit()) {
            if (plus) body = "+$body" else if (space) body = " $body"
        }
        if (body.length < width) {
            val pad = width - body.length
            body = when {
                left -> body + " ".repeat(pad)
                zero && numeric -> {
                    val signLen = if (body[0] == '-' || body[0] == '+' || body[0] == ' ') 1 else 0
                    body.substring(0, signLen) + "0".repeat(pad) + body.substring(signLen)
                }
                else -> " ".repeat(pad) + body
            }
        }
        sb.append(body)
    }
    return sb.toString()
}

/** Pattern-first form, for `"%.1f".fmt(x)` call sites. */
@kotlin.jvm.JvmName("fmtReceiver")
fun String.fmt(vararg args: Any?): String = formatJava(this, args)

private fun fixed(v: Double, prec: Int): String {
    if (v.isNaN()) return "NaN"
    if (v.isInfinite()) return if (v > 0) "Infinity" else "-Infinity"
    val neg = v < 0.0 || (v == 0.0 && 1.0 / v < 0.0)
    // shortest decimal digits of |v|: value = 0.d1d2d3… × 10^point
    val s = abs(v).toString()
    val ePos = s.indexOfFirst { it == 'E' || it == 'e' }
    val mant = if (ePos >= 0) s.substring(0, ePos) else s
    val exp = if (ePos >= 0) s.substring(ePos + 1).toInt() else 0
    val dot = mant.indexOf('.')
    val intPart = if (dot >= 0) mant.substring(0, dot) else mant
    val fracPart = if (dot >= 0) mant.substring(dot + 1) else ""
    var digits = intPart + fracPart
    var point = intPart.length + exp
    val lead = digits.indexOfFirst { it != '0' }
    if (lead < 0) { digits = ""; point = 0 } else { digits = digits.substring(lead); point -= lead }
    digits = digits.trimEnd('0')
    // round half-up to prec decimals
    val keep = point + prec
    if (keep < digits.length) {
        if (keep < 0) { digits = ""; point = 0 }
        else {
            val roundUp = digits[keep] >= '5'
            var kept = digits.substring(0, keep)
            if (roundUp) {
                val arr = kept.toCharArray()
                var j = arr.size - 1
                while (j >= 0) { if (arr[j] == '9') { arr[j] = '0'; j-- } else { arr[j] = arr[j] + 1; break } }
                kept = arr.concatToString()
                if (j < 0) { kept = "1$kept"; point++ }
            }
            digits = kept.trimEnd('0')
            if (digits.isEmpty()) point = 0
        }
    }
    val sb = StringBuilder()
    if (point <= 0) sb.append('0')
    else for (k in 0 until point) sb.append(if (k < digits.length) digits[k] else '0')
    if (prec > 0) {
        sb.append('.')
        for (k in 0 until prec) {
            val idx = point + k
            sb.append(if (idx >= 0 && idx < digits.length) digits[idx] else '0')
        }
    }
    return if (neg) "-$sb" else sb.toString()
}

// ---------------------------------------------------------------------------------------------------------------

/** java.util.Random, bit-for-bit (same seed → same sequence), so the thermal simulator replays identically. */
class JRandom(seed: Long) {
    private var s = (seed xor MULT) and MASK
    private var nextNextGaussian = 0.0
    private var haveNextNextGaussian = false

    private fun next(bits: Int): Int {
        s = (s * MULT + 0xBL) and MASK
        return (s ushr (48 - bits)).toInt()
    }
    fun nextInt(): Int = next(32)
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive" }
        var r = next(31)
        val m = bound - 1
        if (bound and m == 0) return ((bound.toLong() * r.toLong()) shr 31).toInt()
        var u = r
        while (true) { r = u % bound; if (u - r + m < 0) u = next(31) else break }
        return r
    }
    fun nextLong(): Long = (next(32).toLong() shl 32) + next(32)
    fun nextBoolean(): Boolean = next(1) != 0
    fun nextDouble(): Double = ((next(26).toLong() shl 27) + next(27)) * DOUBLE_UNIT
    fun nextGaussian(): Double {
        if (haveNextNextGaussian) { haveNextNextGaussian = false; return nextNextGaussian }
        var v1: Double; var v2: Double; var q: Double
        do {
            v1 = 2 * nextDouble() - 1; v2 = 2 * nextDouble() - 1
            q = v1 * v1 + v2 * v2
        } while (q >= 1 || q == 0.0)
        val multiplier = sqrt(-2 * ln(q) / q)
        nextNextGaussian = v2 * multiplier
        haveNextNextGaussian = true
        return v1 * multiplier
    }

    companion object {
        private const val MULT = 0x5DEECE66DL
        private const val MASK = (1L shl 48) - 1
        private const val DOUBLE_UNIT = 1.1102230246251565E-16   // 2^-53, as java.util.Random
        /** An unpredictable seed, like `new Random()`. */
        fun unseeded() = JRandom(kotlin.random.Random.nextLong())
    }
}

// ---------------------------------------------------------------------------------------------------------------

/** UTC calendar maths (replaces java.time / Calendar in UTC). Proleptic Gregorian, like java.time. */
object UtcDate {
    data class Parts(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int, val dayOfYear: Int)

    fun isLeap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
    fun lengthOfMonth(y: Int, m: Int) = when (m) { 2 -> if (isLeap(y)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

    /** Days since 1970-01-01; throws for an invalid date, as LocalDate.of does. */
    fun epochDay(y: Int, m: Int, d: Int): Long {
        require(m in 1..12) { "Invalid month $m" }
        require(d in 1..lengthOfMonth(y, m)) { "Invalid day $d for $y-$m" }
        val yy = (if (m <= 2) y - 1 else y).toLong()
        val era = (if (yy >= 0) yy else yy - 399) / 400
        val yoe = yy - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    /** Epoch milliseconds of a UTC date and time; throws for invalid fields, as LocalDateTime.of does. */
    fun epochMs(y: Int, m: Int, d: Int, h: Int = 0, mi: Int = 0, s: Int = 0): Long {
        require(h in 0..23 && mi in 0..59 && s in 0..59) { "Invalid time $h:$mi:$s" }
        return epochDay(y, m, d) * 86_400_000L + h * 3_600_000L + mi * 60_000L + s * 1000L
    }

    fun parts(ms: Long): Parts {
        val days = ms.floorDiv(86_400_000L)
        val msOfDay = ms - days * 86_400_000L
        val z = days + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val y = (yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt()
        val secOfDay = (msOfDay / 1000).toInt()
        val dayOfYear = (days - epochDay(y, 1, 1)).toInt() + 1
        return Parts(y, m, d, secOfDay / 3600, (secOfDay / 60) % 60, secOfDay % 60, dayOfYear)
    }
}

// ---------------------------------------------------------------------------------------------------------------

/** MD5 (RFC 1321), for the LiveTrack24 login hash. */
object Md5 {
    private val S = intArrayOf(7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21)
    private val K = IntArray(64) { (abs(kotlin.math.sin((it + 1).toDouble())) * 4294967296.0).toLong().toInt() }

    fun digest(input: ByteArray): ByteArray {
        val msgLen = input.size
        val padLen = ((msgLen + 8) / 64 + 1) * 64
        val msg = input.copyOf(padLen)
        msg[msgLen] = 0x80.toByte()
        val bits = msgLen.toLong() * 8
        for (i in 0 until 8) msg[padLen - 8 + i] = (bits ushr (8 * i)).toByte()
        var a0 = 0x67452301; var b0 = 0xefcdab89.toInt(); var c0 = 0x98badcfe.toInt(); var d0 = 0x10325476
        val m = IntArray(16)
        for (chunk in 0 until padLen / 64) {
            for (i in 0 until 16) {
                val o = chunk * 64 + i * 4
                m[i] = (msg[o].toInt() and 0xff) or ((msg[o + 1].toInt() and 0xff) shl 8) or
                    ((msg[o + 2].toInt() and 0xff) shl 16) or ((msg[o + 3].toInt() and 0xff) shl 24)
            }
            var a = a0; var b = b0; var c = c0; var d = d0
            for (i in 0 until 64) {
                val f: Int; val g: Int
                when (i / 16) {
                    0 -> { f = (b and c) or (b.inv() and d); g = i }
                    1 -> { f = (d and b) or (d.inv() and c); g = (5 * i + 1) % 16 }
                    2 -> { f = b xor c xor d; g = (3 * i + 5) % 16 }
                    else -> { f = c xor (b or d.inv()); g = (7 * i) % 16 }
                }
                val t = d; d = c; c = b
                b += (a + f + K[i] + m[g]).rotateLeft(S[i])
                a = t
            }
            a0 += a; b0 += b; c0 += c; d0 += d
        }
        val out = ByteArray(16)
        for ((n, v) in intArrayOf(a0, b0, c0, d0).withIndex()) for (i in 0 until 4) out[n * 4 + i] = (v ushr (8 * i)).toByte()
        return out
    }
}

/** URLEncoder.encode(s, "UTF-8"): letters, digits and . - * _ kept, space → +, the rest %XX of the UTF-8 bytes. */
fun urlEncode(s: String): String {
    val sb = StringBuilder()
    for (b in s.encodeToByteArray()) {
        val c = (b.toInt() and 0xff)
        val ch = c.toChar()
        when {
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '.' || ch == '-' || ch == '*' || ch == '_' -> sb.append(ch)
            ch == ' ' -> sb.append('+')
            else -> { sb.append('%'); sb.append(HEX[c shr 4]); sb.append(HEX[c and 15]) }
        }
    }
    return sb.toString()
}
private const val HEX = "0123456789ABCDEF"

/** Little/big-endian reads and writes (replaces java.nio.ByteBuffer). */
fun ByteArray.leInt(off: Int): Int = (this[off].toInt() and 0xff) or ((this[off + 1].toInt() and 0xff) shl 8) or
    ((this[off + 2].toInt() and 0xff) shl 16) or ((this[off + 3].toInt() and 0xff) shl 24)
fun ByteArray.leLong(off: Int): Long = (leInt(off).toLong() and 0xffffffffL) or (leInt(off + 4).toLong() shl 32)
fun ByteArray.putBeShort(off: Int, v: Int) { this[off] = (v shr 8).toByte(); this[off + 1] = v.toByte() }
fun ByteArray.putBeInt(off: Int, v: Int) { for (i in 0 until 4) this[off + i] = (v shr (24 - 8 * i)).toByte() }
fun ByteArray.putBeLong(off: Int, v: Long) { for (i in 0 until 8) this[off + i] = (v shr (56 - 8 * i)).toByte() }
fun ByteArray.beUShort(off: Int): Int = ((this[off].toInt() and 0xff) shl 8) or (this[off + 1].toInt() and 0xff)
fun ByteArray.beInt(off: Int): Int = ((this[off].toInt() and 0xff) shl 24) or ((this[off + 1].toInt() and 0xff) shl 16) or
    ((this[off + 2].toInt() and 0xff) shl 8) or (this[off + 3].toInt() and 0xff)

/** Text output for the IGC writer (a java.io.Writer on Android, a file handle on iOS). */
interface TextSink : AutoCloseable {
    fun write(s: String)
    fun flush()
}

/** Something that signs IGC lines and produces the G records (IgcSigner on Android; a Security-framework signer on iOS). */
interface IgcLineSigner {
    fun line(s: String)
    fun gLines(): List<String>
}

/** A file read at random offsets (PMTiles packs). */
interface RandomAccessSource : AutoCloseable {
    val length: Long
    fun readFully(offset: Long, out: ByteArray)
}

// ---- platform parts -------------------------------------------------------------------------------------------

/** Wall clock, milliseconds since 1970 (System.currentTimeMillis). */
expect fun currentTimeMillis(): Long

/** zlib / gzip, as java.util.zip does it. */
expect object Compression {
    /** zlib-wrapped inflate (java.util.zip.Inflater()); stops quietly at truncated input. */
    fun zlibInflate(data: ByteArray): ByteArray
    /** zlib-wrapped deflate at the default level (java.util.zip.Deflater()). */
    fun zlibDeflate(data: ByteArray): ByteArray
    /** gzip decompression (GZIPInputStream). */
    fun gunzip(data: ByteArray): ByteArray
}

/** Opens a file for random-access reads. */
expect fun openRandomAccess(path: String): RandomAccessSource

/** A mutual-exclusion lock (synchronized). */
expect class SimpleLock() {
    fun <T> withLock(block: () -> T): T
}

/** Sequential big-endian writer over a fixed buffer (the java.nio.ByteBuffer calls SkyLines used). */
class BeWriter(size: Int) {
    private val buf = ByteArray(size)
    private var pos = 0
    fun putInt(v: Int) { buf.putBeInt(pos, v); pos += 4 }
    fun putShort(v: Short) { buf.putBeShort(pos, v.toInt()); pos += 2 }
    fun putLong(v: Long) { buf.putBeLong(pos, v); pos += 8 }
    fun array(): ByteArray = buf
}

/** Base64 as java.util.Base64's basic encoder/decoder (decoding accepts missing padding). */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
private val B64 = kotlin.io.encoding.Base64.Default.withPadding(kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL)
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
fun b64Encode(b: ByteArray): String = kotlin.io.encoding.Base64.Default.encode(b)
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
fun b64Decode(s: String): ByteArray = B64.decode(s)

package com.skynav.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/**
 * The portable stand-ins in Portable.kt must behave exactly like the JVM APIs core/ used before it became
 * multiplatform: same strings, same random sequences, same dates, same hashes. Each is checked against the
 * real JVM API on many random inputs.
 */
class PortableTest {
    private val rnd = java.util.Random(42)

    @Test fun fmtMatchesStringFormat() {
        val patterns = listOf("%.0f", "%.1f", "%.2f", "%.3f", "%.5f", "%+.0f", "%+.1f", "%06.3f", "%.1f km")
        repeat(20_000) {
            val v = when (it % 4) {
                0 -> (rnd.nextDouble() - 0.5) * 200
                1 -> (rnd.nextDouble() - 0.5) * 2e6
                2 -> rnd.nextInt(20_000) / 1000.0 - 10          // exact halves and short decimals
                else -> (rnd.nextDouble() - 0.5) * 1e-3
            }
            for (p in patterns) assertEquals("$p of $v", String.format(Locale.US, p, v), fmt(p, v))
        }
        for (v in listOf(0.0, -0.0, 0.05, 0.15, 0.25, 0.35, 2.5, -2.5, 0.125, 9.995, 99.95, 1e7, 1.5e-7, 123456789.125))
            for (p in patterns) assertEquals("$p of $v", String.format(Locale.US, p, v), fmt(p, v))
        repeat(5_000) {
            val i = rnd.nextInt(200_000) - 100_000
            for (p in listOf("%d", "%02d", "%03d", "%05d", "-%04d", "%x", "%02X", "%+d"))
                assertEquals("$p of $i", String.format(Locale.US, p, i), fmt(p, i))
            val b = i.toByte()
            assertEquals(String.format("%02x", b), fmt("%02x", b))
            assertEquals(String.format("%02X", b), fmt("%02X", b))
        }
        assertEquals(String.format(Locale.US, "%02d%05d%c", 7, 1234, 'N'), fmt("%02d%05d%c", 7, 1234, 'N'))
        assertEquals(String.format(Locale.US, "%.2f°%s %.2f°%s · %d km", 18.5, "N", 73.25, "E", 40),
            fmt("%.2f°%s %.2f°%s · %d km", 18.5, "N", 73.25, "E", 40))
        assertEquals(String.format("\\u%04x", 7), fmt("\\u%04x", 7))
        assertEquals(String.format(Locale.US, "%.1f", 1.25f), fmt("%.1f", 1.25f))
    }

    @Test fun jRandomMatchesJavaUtilRandom() {
        for (seed in listOf(0L, 1L, 7L, -3L, 123456789L, Long.MAX_VALUE)) {
            val a = java.util.Random(seed); val b = JRandom(seed)
            repeat(2_000) {
                when (it % 6) {
                    0 -> assertEquals(a.nextInt(), b.nextInt())
                    1 -> assertEquals(a.nextInt(3), b.nextInt(3))
                    2 -> assertEquals(a.nextInt(0xFFFFFF), b.nextInt(0xFFFFFF))
                    3 -> assertEquals(a.nextBoolean(), b.nextBoolean())
                    4 -> assertEquals(a.nextDouble(), b.nextDouble(), 0.0)
                    else -> assertEquals(a.nextGaussian(), b.nextGaussian(), 1e-15)
                }
            }
            assertEquals(a.nextLong(), b.nextLong())
            assertEquals(a.nextInt(64), b.nextInt(64))
        }
    }

    @Test fun utcDateMatchesJavaTime() {
        repeat(20_000) {
            val ms = (rnd.nextDouble() * 4e12 - 1e12).toLong()   // 1938 … 2096
            val dt = java.time.Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC)
            val p = UtcDate.parts(ms)
            assertEquals(UtcDate.Parts(dt.year, dt.monthValue, dt.dayOfMonth, dt.hour, dt.minute, dt.second, dt.dayOfYear), p)
            assertEquals(LocalDate.of(dt.year, dt.monthValue, dt.dayOfMonth).toEpochDay(), UtcDate.epochDay(p.year, p.month, p.day))
            assertEquals(LocalDateTime.of(dt.year, dt.monthValue, dt.dayOfMonth, dt.hour, dt.minute, dt.second).toEpochSecond(ZoneOffset.UTC) * 1000,
                UtcDate.epochMs(p.year, p.month, p.day, p.hour, p.minute, p.second))
        }
        assertEquals(runCatching { LocalDate.of(2026, 2, 29) }.isFailure, runCatching { UtcDate.epochDay(2026, 2, 29) }.isFailure)
        assertEquals(runCatching { LocalDate.of(2024, 2, 29) }.isFailure, runCatching { UtcDate.epochDay(2024, 2, 29) }.isFailure)
    }

    @Test fun md5UrlEncodeBase64MatchJvm() {
        val md = MessageDigest.getInstance("MD5")
        repeat(500) {
            val bytes = ByteArray(rnd.nextInt(300)).also { rnd.nextBytes(it) }
            assertArrayEquals(md.digest(bytes), Md5.digest(bytes))
            assertEquals(java.util.Base64.getEncoder().encodeToString(bytes), b64Encode(bytes))
            assertArrayEquals(bytes, b64Decode(java.util.Base64.getEncoder().encodeToString(bytes)))
        }
        for (s in listOf("Mangesh Pilot", "a+b/c?d=e&f", "pässwörd ✈", "~!@#$%^&*()_-.", ""))
            assertEquals(java.net.URLEncoder.encode(s, "UTF-8"), urlEncode(s))
    }

    @Test fun compressionRoundTrips() {
        val text = ("{\"taskType\":\"CLASSIC\",\"t\":[" + (1..200).joinToString(",") { "{\"n\":\"TP$it\"}" } + "]}").encodeToByteArray()
        assertArrayEquals(text, Compression.zlibInflate(Compression.zlibDeflate(text)))
        val gz = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(text) } }.toByteArray()
        assertArrayEquals(text, Compression.gunzip(gz))
    }
}

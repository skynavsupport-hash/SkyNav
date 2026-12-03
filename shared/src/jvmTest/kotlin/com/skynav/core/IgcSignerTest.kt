package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class IgcSignerTest {
    private fun flight(signer: IgcSigner?): String {
        val sw = StringWriter()
        val w = IgcWriter(sw, IgcHeader(pilot = "Test Pilot", gliderType = "Ozone Rush 6"), signer)
        val t0 = 1_731_580_000_000L
        for (k in 0 until 50) w.writeFix(Fix(t0 + k * 1000, 18.5 + k * 1e-4, 73.8, 1200.0 + k, 1290.0, 1250.0, 8.0, 90.0, 5f))
        w.close()
        return sw.toString()
    }

    @Test fun signedFileVerifiesAndTamperingIsCaught() {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val priv = Base64.getEncoder().encodeToString(kp.private.encoded)
        val pub = Base64.getEncoder().encodeToString(kp.public.encoded)
        val text = flight(IgcSigner.fromBase64(priv)!!)
        val g = text.lines().filter { it.startsWith("G") }
        assertEquals(2, g.size)
        assertTrue(g[0].startsWith("G01") && g[0].length == 67 && g[1].startsWith("G02") && g[1].length == 67)
        assertTrue(text.trimEnd().endsWith(g[1]))                          // G record is last
        assertEquals(IgcSigner.Check.VALID, IgcSigner.verify(text, pub))
        // line endings changed to LF: still valid
        assertEquals(IgcSigner.Check.VALID, IgcSigner.verify(text.replace("\r\n", "\n"), pub))
        // one altitude edited: invalid
        val b = text.lines().first { it.startsWith("B") }
        assertEquals(IgcSigner.Check.INVALID, IgcSigner.verify(text.replace(b, b.dropLast(1) + "9"), pub))
        // another key: invalid; no G record: unsigned
        assertEquals(IgcSigner.Check.INVALID, IgcSigner.verify(text))
        assertEquals(IgcSigner.Check.UNSIGNED, IgcSigner.verify(flight(null), pub))
    }

    @Test fun derRoundTrip() {
        val r = ByteArray(32) { (it + 0x80).toByte() }; val s = ByteArray(32) { if (it < 3) 0 else it.toByte() }
        val (r2, s2) = IgcSigner.derToRaw(IgcSigner.rawToDer(r, s))
        assertTrue(r.contentEquals(r2) && s.contentEquals(s2))
    }
}

package com.skynav.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.StringWriter
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The pure-Kotlin signer (used on iPhone) must produce G records that java.security and vali-xsn accept, and vice versa. */
class IgcSecurityTest {
    private val rnd = java.util.Random(9)

    @Test fun sha256AndHmacMatchJava() {
        val md = MessageDigest.getInstance("SHA-256")
        repeat(300) {
            val b = ByteArray(rnd.nextInt(400)).also { rnd.nextBytes(it) }
            assertArrayEquals(md.digest(b), Sha256.hash(b))
            // incremental, in odd pieces
            val s = Sha256(); var i = 0
            while (i < b.size) { val n = minOf(b.size - i, 1 + rnd.nextInt(70)); s.update(b, i, n); i += n }
            assertArrayEquals(md.digest(b), s.digest())
            val key = ByteArray(rnd.nextInt(100)).also { rnd.nextBytes(it) }
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(if (key.isEmpty()) ByteArray(1) else key, "HmacSHA256")) }
            if (key.isNotEmpty()) assertArrayEquals(mac.doFinal(b), Sha256.hmac(key, b))
        }
    }

    /** RFC 6979 A.2.5: P-256, SHA-256, message "sample". */
    @Test fun rfc6979TestVector() {
        val d = U256.fromHex("C9AFA9D845BA75166B5C215767B1D6934E50C3DB36E89B127B8A622B120F6721")
        val (r, s) = P256.sign(d, Sha256.hash("sample".encodeToByteArray()))
        assertEquals("EFD48B2AACB6A8FD1140DD9CD45E81D69D2C877B56AAF991C34D0EA84EAF3716", r.joinToString("") { "%02X".format(it) })
        assertEquals("F7CB1C942D657C41D436C7A1B6E29F65F3E900DBB9AFF4064DC4AB2F843ACDA8", s.joinToString("") { "%02X".format(it) })
    }

    private fun igcText(signer: IgcLineSigner?): String {
        val sw = StringWriter()
        IgcWriter(sw.asTextSink(), IgcHeader(pilot = "Ä Pilot", device = "iPhone", platform = "iOS"), signer).use { w ->
            for (i in 0 until 120) w.writeFix(Fix(1_764_724_530_000L + i * 1000, 18.9 + i * 1e-4, 73.8, 1200.0 + i, 1210.0, 1205.0 + i, 9.0, 90.0, 5f))
        }
        return sw.toString()
    }

    @Test fun kotlinSignedFilesVerifyInJavaAndBack() {
        repeat(5) {
            val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val priv = Base64.getEncoder().encodeToString(kp.private.encoded)
            val pub = Base64.getEncoder().encodeToString(kp.public.encoded)

            val kSigner = IgcEcdsaSigner.fromBase64(priv)
            assertNotNull(kSigner)
            val text = igcText(kSigner)
            assertEquals(IgcSigner.Check.VALID, IgcSigner.verify(text, pub))          // java.security accepts it
            assertEquals(IgcSecurity.Check.VALID, IgcSecurity.verify(text, pub))
            val tampered = text.replaceFirst("B0115", "B0116")
            assertEquals(IgcSigner.Check.INVALID, IgcSigner.verify(tampered, pub))
            assertEquals(IgcSecurity.Check.INVALID, IgcSecurity.verify(tampered, pub))

            // and files signed by the Android signer pass the Kotlin check
            val jText = igcText(IgcSigner.fromBase64(priv))
            assertEquals(IgcSecurity.Check.VALID, IgcSecurity.verify(jText, pub))
        }
        assertEquals(IgcSecurity.Check.UNSIGNED, IgcSecurity.verify(igcText(null)))
        assertNull(IgcEcdsaSigner.fromBase64(""))
        assertNull(IgcEcdsaSigner.fromBase64("not a key"))
    }
}

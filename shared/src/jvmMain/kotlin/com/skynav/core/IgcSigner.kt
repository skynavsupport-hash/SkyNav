package com.skynav.core

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * SkyNav's IGC security record (G record): an ECDSA P-256 / SHA-256 signature over the file.
 *
 * Signed content: every line except G lines and empty lines, without its line ending, each followed
 * by "\n" (so CRLF ↔ LF conversions don't break it). Written at the end of the file as
 *   G01<r, 64 hex>
 *   G02<s, 64 hex>
 * where "1" in G01 is the key version. The private key comes from local.properties at build time
 * (IGC_SIGN_KEY); the validator (vali-xsn, see /validator) and the comp scoring page hold only the
 * public key below.
 */
class IgcSigner(private val key: PrivateKey) : IgcLineSigner {
    private val sig = Signature.getInstance("SHA256withECDSA").apply { initSign(key) }

    /** Feed one written line (without its line ending). G and empty lines are skipped. */
    override fun line(s: String) {
        if (s.isEmpty() || s[0] == 'G') return
        sig.update(s.toByteArray(Charsets.US_ASCII)); sig.update(NL)
    }

    /** The G lines for everything fed so far. */
    override fun gLines(): List<String> {
        val (r, s) = derToRaw(sig.sign())
        return listOf("G01" + hex(r), "G02" + hex(s))
    }

    enum class Check { VALID, INVALID, UNSIGNED }

    companion object {
        const val KEY_VERSION = 1
        /** Public key v1 (X.509 / SubjectPublicKeyInfo, base64). Also in validator/vali-xsn.go and the comp page. */
        const val PUBLIC_KEY_V1 =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE4TZDiu3DoalxoTh7yF3zWJbIf7VoI/TyFutayA2LWT5JDKDVjwmdAaTyvz3gT4p8nXixb5czsASHmIBk37zI9w=="
        private val NL = byteArrayOf('\n'.code.toByte())

        /** From the base64 PKCS#8 private key in local.properties; null if missing or broken (files are then unsigned). */
        fun fromBase64(b64: String): IgcSigner? = runCatching {
            if (b64.isBlank()) return null
            IgcSigner(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64.trim()))))
        }.getOrNull()

        /** Checks a whole IGC text against the public key. */
        fun verify(igc: String, publicKeyB64: String = PUBLIC_KEY_V1): Check {
            val lines = igc.split('\n').map { it.trimEnd('\r') }
            val g = lines.filter { it.startsWith("G") }
            val r = g.firstOrNull { it.startsWith("G01") }?.substring(3)
            val s = g.firstOrNull { it.startsWith("G02") }?.substring(3)
            if (r == null || s == null) return Check.UNSIGNED
            return runCatching {
                val pub: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)))
                val v = Signature.getInstance("SHA256withECDSA").apply { initVerify(pub) }
                for (l in lines) if (l.isNotEmpty() && l[0] != 'G') { v.update(l.toByteArray(Charsets.US_ASCII)); v.update(NL) }
                if (v.verify(rawToDer(unhex(r), unhex(s)))) Check.VALID else Check.INVALID
            }.getOrDefault(Check.INVALID)
        }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
        private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        /** DER SEQUENCE{INTEGER r, INTEGER s} → (r, s) as 32-byte unsigned big-endian. */
        fun derToRaw(der: ByteArray): Pair<ByteArray, ByteArray> {
            var i = 2
            if (der[1].toInt() and 0x80 != 0) i += der[1].toInt() and 0x7f
            fun int(): ByteArray {
                require(der[i].toInt() == 0x02); val n = der[i + 1].toInt(); val v = der.copyOfRange(i + 2, i + 2 + n); i += 2 + n
                val t = v.dropWhile { it.toInt() == 0 }.toByteArray()
                return ByteArray(32 - t.size) + t
            }
            val r = int(); val s = int()
            return r to s
        }
        fun rawToDer(r: ByteArray, s: ByteArray): ByteArray {
            fun int(x: ByteArray): ByteArray {
                var t = x.dropWhile { it.toInt() == 0 }.toByteArray(); if (t.isEmpty()) t = byteArrayOf(0)
                if (t[0].toInt() and 0x80 != 0) t = byteArrayOf(0) + t
                return byteArrayOf(0x02, t.size.toByte()) + t
            }
            val body = int(r) + int(s)
            return byteArrayOf(0x30, body.size.toByte()) + body
        }
    }
}

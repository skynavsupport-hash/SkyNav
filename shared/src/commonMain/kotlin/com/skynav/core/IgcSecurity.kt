package com.skynav.core

/*
 * SkyNav's IGC G record in plain Kotlin, so the iPhone app signs flights exactly like the Android app:
 * ECDSA P-256 / SHA-256 over every line except G lines and empty lines, each followed by "\n" (see IgcSigner.kt).
 * Signatures are deterministic (RFC 6979), so no random number generator is involved. Verified against
 * java.security in PortableTest / IgcSecurityTest, and against the RFC 6979 test vectors.
 */

/** Signs IGC lines with SkyNav's private key (works on every platform; Android may keep using IgcSigner). */
class IgcEcdsaSigner(private val d: IntArray) : IgcLineSigner {
    private val sha = Sha256()

    override fun line(s: String) {
        if (s.isEmpty() || s[0] == 'G') return
        sha.update(asciiBytes(s)); sha.update(NL)
    }

    override fun gLines(): List<String> {
        val (r, s) = P256.sign(d, sha.digest())
        return listOf("G01" + hex(r), "G02" + hex(s))
    }

    companion object {
        private val NL = byteArrayOf('\n'.code.toByte())

        /** From the base64 PKCS#8 private key (as in local.properties); null if missing or broken (files are then unsigned). */
        fun fromBase64(b64: String): IgcEcdsaSigner? = runCatching {
            if (b64.isBlank()) return null
            val d = Der.ecPrivateKey(b64Decode(b64.trim()))
            require(P256.isValidScalar(d))
            IgcEcdsaSigner(d)
        }.getOrNull()

        private fun hex(b: ByteArray) = b.joinToString("") { fmt("%02X", it) }
    }
}

/** Checks SkyNav G records (the same check as IgcSigner.verify and the vali-xsn validator). */
object IgcSecurity {
    enum class Check { VALID, INVALID, UNSIGNED }

    const val PUBLIC_KEY_V1 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE4TZDiu3DoalxoTh7yF3zWJbIf7VoI/TyFutayA2LWT5JDKDVjwmdAaTyvz3gT4p8nXixb5czsASHmIBk37zI9w=="

    fun verify(igc: String, publicKeyB64: String = PUBLIC_KEY_V1): Check {
        val lines = igc.split('\n').map { it.trimEnd('\r') }
        val r = lines.firstOrNull { it.startsWith("G01") }?.substring(3)
        val s = lines.firstOrNull { it.startsWith("G02") }?.substring(3)
        if (r == null || s == null) return Check.UNSIGNED
        return runCatching {
            val q = Der.ecPublicKey(b64Decode(publicKeyB64))
            val sha = Sha256()
            for (l in lines) if (l.isNotEmpty() && l[0] != 'G') { sha.update(asciiBytes(l)); sha.update(byteArrayOf(10)) }
            if (P256.verify(q, sha.digest(), unhex(r), unhex(s))) Check.VALID else Check.INVALID
        }.getOrDefault(Check.INVALID)
    }

    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** String → bytes as java's US_ASCII encoder does it: anything outside ASCII becomes '?'. */
internal fun asciiBytes(s: String): ByteArray = ByteArray(s.length) { val c = s[it].code; (if (c < 128) c else '?'.code).toByte() }

// ---------------------------------------------------------------------------------------------------------------

/** SHA-256 (FIPS 180-4), incremental. */
class Sha256 {
    private val h = intArrayOf(0x6a09e667, -0x4498517b, 0x3c6ef372, -0x5ab00ac6, 0x510e527f, -0x64fa9774, 0x1f83d9ab, 0x5be0cd19)
    private val block = ByteArray(64)
    private var blockLen = 0
    private var total = 0L
    private val w = IntArray(64)

    fun update(b: ByteArray, off: Int = 0, len: Int = b.size - off) {
        var i = off
        val end = off + len
        total += len
        while (i < end) {
            val n = minOf(64 - blockLen, end - i)
            b.copyInto(block, blockLen, i, i + n)
            blockLen += n; i += n
            if (blockLen == 64) { compress(); blockLen = 0 }
        }
    }

    fun digest(): ByteArray {
        val bits = total * 8
        update(byteArrayOf(0x80.toByte()))
        while (blockLen != 56) update(byteArrayOf(0))
        val len = ByteArray(8) { (bits ushr (56 - 8 * it)).toByte() }
        update(len)
        return ByteArray(32) { (h[it / 4] ushr (24 - 8 * (it % 4))).toByte() }
    }

    private fun compress() {
        for (t in 0 until 16) w[t] = block.beInt(t * 4)
        for (t in 16 until 64) {
            val s0 = w[t - 15].rotateRight(7) xor w[t - 15].rotateRight(18) xor (w[t - 15] ushr 3)
            val s1 = w[t - 2].rotateRight(17) xor w[t - 2].rotateRight(19) xor (w[t - 2] ushr 10)
            w[t] = w[t - 16] + s0 + w[t - 7] + s1
        }
        var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]; var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
        for (t in 0 until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val ch = (e and f) xor (e.inv() and g)
            val t1 = hh + s1 + ch + K[t] + w[t]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val t2 = s0 + maj
            hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
    }

    companion object {
        private val K = longArrayOf(
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
        ).let { a -> IntArray(64) { a[it].toInt() } }

        fun hash(b: ByteArray): ByteArray = Sha256().apply { update(b) }.digest()

        fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
            val k = (if (key.size > 64) hash(key) else key).copyOf(64)
            val inner = Sha256().apply { update(ByteArray(64) { (k[it].toInt() xor 0x36).toByte() }); parts.forEach { update(it) } }.digest()
            return Sha256().apply { update(ByteArray(64) { (k[it].toInt() xor 0x5c).toByte() }); update(inner) }.digest()
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------

/**
 * 256-bit arithmetic modulo an odd modulus, in Montgomery form, on 8 little-endian 32-bit limbs.
 * Constant-time behaviour is not a goal here: the key ships inside the app anyway.
 */
internal class Mod256(hexModulus: String) {
    val m: IntArray = U256.fromHex(hexModulus)
    private val mInv: UInt
    private val r2: IntArray
    val one: IntArray

    init {
        var x = 1u
        val m0 = m[0].toUInt()
        repeat(5) { x *= 2u - m0 * x }          // Newton: x = m0^-1 mod 2^32
        mInv = 0u - x
        var r = U256.fromInt(1)
        repeat(512) { r = addRaw(r, r) }         // 2^512 mod m
        r2 = r
        one = toMont(U256.fromInt(1))
    }

    /** (a + b) mod m for a, b < m. */
    fun addRaw(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(8); var c = 0uL
        for (i in 0 until 8) { val s = a[i].toUInt().toULong() + b[i].toUInt().toULong() + c; out[i] = s.toInt(); c = s shr 32 }
        return if (c != 0uL || U256.cmp(out, m) >= 0) U256.subRaw(out, m) else out
    }
    fun add(a: IntArray, b: IntArray) = addRaw(a, b)
    fun sub(a: IntArray, b: IntArray): IntArray = if (U256.cmp(a, b) >= 0) U256.subRaw(a, b) else U256.subRaw(U256.addNoMod(a, m), b)

    /** Montgomery product a·b·R⁻¹ mod m (CIOS). */
    fun mul(a: IntArray, b: IntArray): IntArray {
        val t = ULongArray(10)
        for (i in 0 until 8) {
            val bi = b[i].toUInt().toULong()
            var c = 0uL
            for (j in 0 until 8) {
                val s = t[j] + a[j].toUInt().toULong() * bi + c
                t[j] = s and MASK; c = s shr 32
            }
            var s = t[8] + c; t[8] = s and MASK; t[9] = s shr 32
            val q = ((t[0].toUInt() * mInv)).toULong()
            s = t[0] + q * m[0].toUInt().toULong(); c = s shr 32
            for (j in 1 until 8) {
                s = t[j] + q * m[j].toUInt().toULong() + c
                t[j - 1] = s and MASK; c = s shr 32
            }
            s = t[8] + c; t[7] = s and MASK; c = s shr 32
            t[8] = t[9] + c; t[9] = 0uL
        }
        val out = IntArray(8) { t[it].toInt() }
        return if (t[8] != 0uL || U256.cmp(out, m) >= 0) U256.subRaw(out, m) else out
    }
    fun sqr(a: IntArray) = mul(a, a)
    fun toMont(a: IntArray) = mul(U256.reduceOnce(a, m), r2)
    fun fromMont(a: IntArray) = mul(a, U256.fromInt(1))
    /** a^e (a in Montgomery form, e a plain 256-bit number). */
    fun pow(a: IntArray, e: IntArray): IntArray {
        var r = one
        for (bit in 255 downTo 0) { r = sqr(r); if (U256.bit(e, bit)) r = mul(r, a) }
        return r
    }
    /** a⁻¹ (Fermat; m prime). */
    fun inv(a: IntArray) = pow(a, U256.subRaw(m, U256.fromInt(2)))
    fun isZero(a: IntArray) = a.all { it == 0 }

    private companion object { val MASK = 0xffffffffuL }
}

internal object U256 {
    fun fromInt(v: Int) = IntArray(8).also { it[0] = v }
    fun fromHex(h: String): IntArray = fromBytes(ByteArray(32) { h.padStart(64, '0').substring(it * 2, it * 2 + 2).toInt(16).toByte() })
    /** Big-endian bytes (up to 32; longer input keeps the last 32) → limbs. */
    fun fromBytes(b: ByteArray): IntArray {
        val p = if (b.size >= 32) b.copyOfRange(b.size - 32, b.size) else ByteArray(32 - b.size) + b
        return IntArray(8) { p.beInt(28 - it * 4) }
    }
    fun toBytes(a: IntArray): ByteArray = ByteArray(32).also { o -> for (i in 0 until 8) o.putBeInt(28 - i * 4, a[i]) }
    fun cmp(a: IntArray, b: IntArray): Int {
        for (i in 7 downTo 0) { val x = a[i].toUInt(); val y = b[i].toUInt(); if (x != y) return if (x > y) 1 else -1 }
        return 0
    }
    fun subRaw(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(8); var borrow = 0L
        for (i in 0 until 8) {
            val d = (a[i].toLong() and 0xffffffffL) - (b[i].toLong() and 0xffffffffL) - borrow
            out[i] = d.toInt(); borrow = if (d < 0) 1 else 0
        }
        return out
    }
    /** a + b ignoring the carry out of 256 bits (only used where the true result is < 2^256 + m, then b subtracted). */
    fun addNoMod(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(8); var c = 0uL
        for (i in 0 until 8) { val s = a[i].toUInt().toULong() + b[i].toUInt().toULong() + c; out[i] = s.toInt(); c = s shr 32 }
        return out
    }
    fun reduceOnce(a: IntArray, m: IntArray) = if (cmp(a, m) >= 0) subRaw(a, m) else a
    fun bit(a: IntArray, i: Int) = (a[i / 32] ushr (i % 32)) and 1 == 1
    fun isZero(a: IntArray) = a.all { it == 0 }
}

/** NIST P-256 ECDSA with SHA-256. */
internal object P256 {
    private val F = Mod256("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff")
    private val N = Mod256("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551")
    private val B = F.toMont(U256.fromHex("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b"))
    private val G = Pt(
        F.toMont(U256.fromHex("6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296")),
        F.toMont(U256.fromHex("4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5")),
        F.one,
    )

    /** Jacobian point, coordinates in Montgomery form; z = 0 is the point at infinity. */
    class Pt(val x: IntArray, val y: IntArray, val z: IntArray) { val inf get() = U256.isZero(z) }
    private val INF = Pt(F.one, F.one, IntArray(8))

    private fun dbl(p: Pt): Pt {
        if (p.inf) return p
        val delta = F.sqr(p.z); val gamma = F.sqr(p.y); val beta = F.mul(p.x, gamma)
        val t = F.mul(F.sub(p.x, delta), F.add(p.x, delta))
        val alpha = F.add(F.add(t, t), t)
        val beta4 = F.add(F.add(beta, beta), F.add(beta, beta))
        val x3 = F.sub(F.sqr(alpha), F.add(beta4, beta4))
        val z3 = F.sub(F.sub(F.sqr(F.add(p.y, p.z)), gamma), delta)
        val g2 = F.sqr(gamma); val g4 = F.add(g2, g2); val g8 = F.add(g4, g4)
        val y3 = F.sub(F.mul(alpha, F.sub(beta4, x3)), F.add(g8, g8))
        return Pt(x3, y3, z3)
    }

    private fun add(p: Pt, q: Pt): Pt {
        if (p.inf) return q
        if (q.inf) return p
        val z1z1 = F.sqr(p.z); val z2z2 = F.sqr(q.z)
        val u1 = F.mul(p.x, z2z2); val u2 = F.mul(q.x, z1z1)
        val s1 = F.mul(F.mul(p.y, q.z), z2z2); val s2 = F.mul(F.mul(q.y, p.z), z1z1)
        val h = F.sub(u2, u1); val rr = F.sub(s2, s1)
        if (F.isZero(h)) return if (F.isZero(rr)) dbl(p) else INF
        val h2 = F.add(h, h); val i = F.sqr(h2); val j = F.mul(h, i)
        val r = F.add(rr, rr); val v = F.mul(u1, i)
        val x3 = F.sub(F.sub(F.sqr(r), j), F.add(v, v))
        val s1j = F.mul(s1, j)
        val y3 = F.sub(F.mul(r, F.sub(v, x3)), F.add(s1j, s1j))
        val z3 = F.mul(F.sub(F.sub(F.sqr(F.add(p.z, q.z)), z1z1), z2z2), h)
        return Pt(x3, y3, z3)
    }

    private fun mulPt(k: IntArray, p: Pt): Pt {
        var r = INF
        for (bit in 255 downTo 0) { r = dbl(r); if (U256.bit(k, bit)) r = add(r, p) }
        return r
    }

    /** Affine x (plain, not Montgomery). */
    private fun affineX(p: Pt): IntArray = F.fromMont(F.mul(p.x, F.inv(F.sqr(p.z))))

    fun isValidScalar(d: IntArray) = !U256.isZero(d) && U256.cmp(d, N.m) < 0

    /** (r, s) as 32-byte big-endian, for private key [d] and message hash [h]. */
    fun sign(d: IntArray, h: ByteArray): Pair<ByteArray, ByteArray> {
        val e = U256.reduceOnce(U256.fromBytes(h), N.m)
        val xOct = U256.toBytes(d); val hOct = U256.toBytes(e)
        // RFC 6979 3.2, HMAC-SHA256, qlen = hlen = 256
        var v = ByteArray(32) { 1 }; var key = ByteArray(32)
        key = Sha256.hmac(key, v, byteArrayOf(0), xOct, hOct); v = Sha256.hmac(key, v)
        key = Sha256.hmac(key, v, byteArrayOf(1), xOct, hOct); v = Sha256.hmac(key, v)
        while (true) {
            v = Sha256.hmac(key, v)
            val k = U256.fromBytes(v)
            if (isValidScalar(k)) {
                val r = U256.reduceOnce(affineX(mulPt(k, G)), N.m)
                if (!U256.isZero(r)) {
                    val kInv = N.inv(N.toMont(k))
                    val rd = N.mul(N.toMont(r), N.toMont(d))
                    val s = N.fromMont(N.mul(kInv, N.add(N.toMont(e), rd)))
                    if (!U256.isZero(s)) return U256.toBytes(r) to U256.toBytes(s)
                }
            }
            key = Sha256.hmac(key, v, byteArrayOf(0)); v = Sha256.hmac(key, v)
        }
    }

    /** Checks (r, s) for public key [q] = (x, y) (plain big-endian 32-byte coordinates) and hash [h]. */
    fun verify(q: Pair<ByteArray, ByteArray>, h: ByteArray, rB: ByteArray, sB: ByteArray): Boolean {
        val r = U256.fromBytes(rB); val s = U256.fromBytes(sB)
        if (!isValidScalar(r) || !isValidScalar(s) || rB.size > 32 || sB.size > 32) return false
        val qx = U256.fromBytes(q.first); val qy = U256.fromBytes(q.second)
        if (U256.cmp(qx, F.m) >= 0 || U256.cmp(qy, F.m) >= 0) return false
        val qp = Pt(F.toMont(qx), F.toMont(qy), F.one)
        // on the curve: y² = x³ − 3x + b
        val x3 = F.mul(F.sqr(qp.x), qp.x)
        val rhs = F.add(F.sub(x3, F.add(F.add(qp.x, qp.x), qp.x)), B)
        if (U256.cmp(F.sqr(qp.y), rhs) != 0) return false
        val e = U256.reduceOnce(U256.fromBytes(h), N.m)
        val w = N.inv(N.toMont(s))
        val u1 = N.fromMont(N.mul(N.toMont(e), w)); val u2 = N.fromMont(N.mul(N.toMont(r), w))
        val p = add(mulPt(u1, G), mulPt(u2, qp))
        if (p.inf) return false
        return U256.cmp(U256.reduceOnce(affineX(p), N.m), r) == 0
    }
}

/** Just enough DER to read EC keys: PKCS#8 private keys and X.509 SubjectPublicKeyInfo public keys. */
internal object Der {
    private class Tlv(val tag: Int, val start: Int, val len: Int)

    private fun read(b: ByteArray, at: Int): Tlv {
        val tag = b[at].toInt() and 0xff
        var i = at + 1
        var len = b[i++].toInt() and 0xff
        if (len and 0x80 != 0) {
            val n = len and 0x7f; len = 0
            repeat(n) { len = (len shl 8) or (b[i++].toInt() and 0xff) }
        }
        require(i + len <= b.size) { "DER truncated" }
        return Tlv(tag, i, len)
    }

    private fun children(b: ByteArray, t: Tlv): List<Tlv> {
        val out = ArrayList<Tlv>(); var i = t.start
        while (i < t.start + t.len) { val c = read(b, i); out += c; i = c.start + c.len }
        return out
    }

    /** PKCS#8 { version, algorithm, OCTET STRING { ECPrivateKey { 1, OCTET STRING d, … } } } → d. */
    fun ecPrivateKey(pkcs8: ByteArray): IntArray {
        val top = read(pkcs8, 0); require(top.tag == 0x30)
        val octet = children(pkcs8, top).first { it.tag == 0x04 }
        val inner = read(pkcs8, octet.start); require(inner.tag == 0x30)
        val dField = children(pkcs8, inner).first { it.tag == 0x04 }
        return U256.fromBytes(pkcs8.copyOfRange(dField.start, dField.start + dField.len))
    }

    /** SubjectPublicKeyInfo { algorithm, BIT STRING 0x00 04 x y } → (x, y). */
    fun ecPublicKey(spki: ByteArray): Pair<ByteArray, ByteArray> {
        val top = read(spki, 0); require(top.tag == 0x30)
        val bits = children(spki, top).first { it.tag == 0x03 }
        val p = spki.copyOfRange(bits.start + 1, bits.start + bits.len)
        require(p.size == 65 && p[0].toInt() == 4) { "Not an uncompressed P-256 point" }
        return p.copyOfRange(1, 33) to p.copyOfRange(33, 65)
    }
}

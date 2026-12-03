package com.skynav.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.skynav.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Flight claims on XContest through its "Gate Flight" API (API_gate_flight_documentation):
 *  1. GET /api/gate/ticket/?key&hash=sha1(key+secret) → a one-use ticket
 *  2. POST multipart /api/gate/request/?flight&key&ticket&hash=sha1(ticket+key+secret)&authticket=
 *     with login[username], login[password] and the IGC; the answer is the whole claim form.
 *  3. If XContest needs more (takeoff, glider category, segment…), the pilot answers in our form
 *     and we POST again with the session's authTicket (no login, no IGC), until phase 3 (claimed).
 * The API key and shared secret come from local.properties at build time (XContest's advice: keep
 * them in the app). The pilot's password is kept on the phone, encrypted with an Android Keystore key.
 */
object XContestClient {
    private const val BASE = "https://www.xcontest.org/api/gate"
    val available: Boolean get() = BuildConfig.XCONTEST_KEY.isNotBlank() && BuildConfig.XCONTEST_SECRET.isNotBlank()

    // ---------------------------------------------------------------- form model
    data class Option(val value: String, val text: String, val selected: Boolean)
    data class Message(val type: String, val text: String)
    data class Control(
        val ident: String, val type: String, val name: String, val label: String,
        val required: Boolean, val valid: Boolean,
        val value: String, val values: List<String>, val checked: Boolean,
        val options: List<Option>, val emptyLabel: String, val messages: List<Message>,
        val alternativeFor: String?,
    )
    /** One answer from XContest. phase 1 = form only, 2 = needs fixing, 3 = claimed. */
    data class Result(
        val phase: Int, val success: Boolean, val authTicket: String?, val controls: List<Control>,
        val formMessages: List<Message>, val flightUrl: String?, val pilot: String?,
    ) {
        val problems: List<Message> get() = formMessages.filter { it.type == "error" } +
            controls.flatMap { c -> c.messages.filter { it.type == "error" } }
        val warnings: List<Message> get() = (formMessages + controls.flatMap { it.messages }).filter { it.type != "error" }
    }
    class XcError(msg: String) : Exception(msg)

    // ---------------------------------------------------------------- API
    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun ticket(): String {
        val key = BuildConfig.XCONTEST_KEY
        val (_, body) = http("GET", "$BASE/ticket/?key=${enc(key)}&hash=${sha1(key + BuildConfig.XCONTEST_SECRET)}", null, null)
        val j = JSONObject(body)
        j.optJSONObject("error")?.let { throw XcError(it.optString("message", "XContest refused the request")) }
        return j.optString("ticket").ifBlank { throw XcError("XContest gave no ticket") }
    }

    /** First request of a claim: log in, upload the IGC and everything we already know. */
    fun claim(username: String, password: String, igc: File, active: Boolean, glider: String, gliderCatg: String?): Result {
        val fields = mutableListOf(
            "login[username]" to username, "login[password]" to password,
            "flight[is_active]" to if (active) "Y" else "N",
            "flight[class]" to "3",                                     // FAI-3, paragliding
        )
        if (glider.isNotBlank()) fields += "flight[glider_name]" to glider
        if (!gliderCatg.isNullOrBlank()) fields += "flight[glider_catg]" to gliderCatg
        return gate("", fields, igc)
    }

    /** Next request of the same claim, with the pilot's answers (every control, as a browser would). */
    fun resubmit(authTicket: String, controls: List<Control>, answers: Map<String, Any?>): Result {
        val fields = mutableListOf<Pair<String, String>>()
        for (c in controls) {
            if (c.type == "TYPE_FILE") continue
            val a = answers[c.ident]
            when (c.type) {
                "TYPE_LOGICAL" -> if ((a as? Boolean) ?: c.checked) fields += c.name to "Y"
                "TYPE_CHOOSE_MORE" -> {
                    val n = if (c.name.endsWith("[]")) c.name else c.name + "[]"
                    @Suppress("UNCHECKED_CAST")
                    ((a as? List<String>) ?: c.values).forEach { fields += n to it }
                }
                else -> fields += c.name to ((a as? String) ?: c.value)
            }
        }
        return gate(authTicket, fields, null)
    }

    private fun gate(authTicket: String, fields: List<Pair<String, String>>, igc: File?): Result {
        val key = BuildConfig.XCONTEST_KEY
        val t = ticket()
        val url = "$BASE/request/?flight&key=${enc(key)}&ticket=${enc(t)}&hash=${sha1(t + key + BuildConfig.XCONTEST_SECRET)}" +
            "&authticket=${enc(authTicket)}&lng=en"
        val boundary = "----SkyNav" + System.nanoTime()
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
        for ((k, v) in fields) { w("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n") }
        if (igc != null) {
            val name = if (igc.name.endsWith(".igc", true)) igc.name else igc.name + ".igc"
            w("--$boundary\r\nContent-Disposition: form-data; name=\"flight[tracklog]\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n")
            out.write(igc.readBytes()); w("\r\n")
        }
        w("--$boundary--\r\n")
        val (_, body) = http("POST", url, out.toByteArray(), "multipart/form-data; boundary=$boundary")
        return parse(body, authTicket)
    }

    private fun parse(body: String, prevAuth: String): Result {
        val j = runCatching { JSONObject(body) }.getOrElse { throw XcError("Unexpected answer from XContest") }
        j.optJSONObject("error")?.let { throw XcError(it.optString("message", "XContest refused the request")) }
        val form = j.optJSONObject("form") ?: throw XcError("XContest sent no form")
        val ctl = form.optJSONObject("controls") ?: JSONObject()
        val controls = ctl.keys().asSequence().mapNotNull { k -> ctl.optJSONObject(k)?.let { control(k, it) } }.toList()
        val ext = form.optJSONObject("extinfo")
        val auth = j.optJSONObject("authData")
        return Result(
            phase = form.optInt("phase", 0), success = j.optBoolean("success", false),
            authTicket = j.optString("authTicket").ifBlank { prevAuth.ifBlank { null } },
            controls = controls, formMessages = messages(form),
            flightUrl = ext?.optString("flightUrl")?.ifBlank { null },
            pilot = auth?.let { listOf(it.optString("firstName"), it.optString("lastName")).filter { s -> s.isNotBlank() }.joinToString(" ").ifBlank { it.optString("username") } },
        )
    }

    private fun control(k: String, o: JSONObject): Control {
        val opts = o.optJSONArray("options")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            Option(it.optString("value"), it.optString("text", it.optString("value")), it.optBoolean("selected"))
        } } ?: emptyList()
        val v = o.opt("value")
        val values = (v as? JSONArray)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: opts.filter { it.selected }.map { it.value }
        val alt = o.opt("alternativeFor")?.let { if (it is JSONArray) it.optString(0) else it.toString() }?.ifBlank { null }
        return Control(
            ident = o.optString("ident", k), type = o.optString("type"), name = o.optString("name", "flight[$k]"),
            label = o.optString("label", k), required = o.optBoolean("isRequired"), valid = o.optBoolean("isValid", true),
            value = if (v is JSONArray || v == null || v == JSONObject.NULL) "" else v.toString(), values = values,
            checked = o.optBoolean("checked"), options = opts, emptyLabel = o.optString("emptyValueLabel", ""),
            messages = messages(o), alternativeFor = alt,
        )
    }

    private fun messages(o: JSONObject): List<Message> {
        val out = mutableListOf<Message>()
        o.optJSONArray("messages")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let {
            out += Message(it.optString("type", "error"), it.optString("label", it.optString("code")))
        } }
        // errors without a message: show their code so the pilot knows which field
        o.optJSONObject("errors")?.let { e -> for (k in e.keys()) if (out.none { it.type == "error" }) out += Message("error", e.optString(k, k)) }
        return out
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun http(method: String, url: String, body: ByteArray?, type: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 60000; c.requestMethod = method
            c.setRequestProperty("User-Agent", "SkyNav/" + BuildConfig.VERSION_NAME)
            if (body != null) {
                c.doOutput = true; c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code !in 200..299 && !text.trimStart().startsWith("{")) throw XcError("XContest server error $code")
            return code to text
        } finally { c.disconnect() }
    }

    // ---------------------------------------------------------------- the pilot's account on this phone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("xcontest", Context.MODE_PRIVATE)
    fun username(ctx: Context): String = prefs(ctx).getString("user", "") ?: ""
    fun password(ctx: Context): String = prefs(ctx).getString("pw", null)?.let { runCatching { decrypt(it) }.getOrNull() } ?: ""
    fun saveAccount(ctx: Context, user: String, pw: String) =
        prefs(ctx).edit().putString("user", user.trim()).putString("pw", if (pw.isEmpty()) null else encrypt(pw)).apply()
    fun forgetAccount(ctx: Context) = prefs(ctx).edit().remove("user").remove("pw").apply()
    /** EN category of the pilot's glider (A, B, C, D, Z = CCC/open, T = tandem), used if XContest doesn't know the glider. */
    fun category(ctx: Context): String = prefs(ctx).getString("catg", null)
        ?: com.skynav.core.Polar.xcontestCategory((ctx.applicationContext as com.skynav.SkyNavApp).settings.polarClass)
    fun setCategory(ctx: Context, v: String) = prefs(ctx).edit().putString("catg", v).apply()
    val CATEGORIES = listOf("T" to "Tandem", "A" to "EN-A", "B" to "EN-B", "C" to "EN-C", "D" to "EN-D", "Z" to "CCC / open / proto")

    /** Claim flights as active (public, scored) or inactive (hidden: for testing). */
    fun active(ctx: Context): Boolean = prefs(ctx).getBoolean("active", true)
    fun setActive(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("active", v).apply()

    /** Flights already claimed: IGC file name → flight page. */
    fun claimedUrl(ctx: Context, igcName: String): String? = prefs(ctx).getString("f:$igcName", null)
    fun markClaimed(ctx: Context, igcName: String, url: String) = prefs(ctx).edit().putString("f:$igcName", url).apply()
    fun forgetClaim(ctx: Context, igcName: String) = prefs(ctx).edit().remove("f:$igcName").apply()

    private const val KEY_ALIAS = "skynav_xcontest"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }
    private fun encrypt(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }
    private fun decrypt(s: String): String {
        val (iv, ct) = s.split(":", limit = 2)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(ct, Base64.NO_WRAP)))
    }
}

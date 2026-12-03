package com.skynav.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.skynav.core.Json
import com.skynav.core.arr
import com.skynav.core.dbl
import com.skynav.core.obj
import com.skynav.core.str
import com.skynav.data.Settings
import com.skynav.ui.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The flight archive on the SkyNav server: your shared flights kept for 2 years, on "My flights" in a browser and, if
 * public, in the Air buddies list of pilots who took off from the same place that day. Signing in on a computer: the
 * page shows a QR code (and 6 digits); this phone confirms it with its private key. No passwords.
 */
object ArchiveApi {
    /** POST to the live server with this phone's id and key added (see ArchiveClient). */
    fun call(s: Settings, path: String, extra: Map<String, Any?> = emptyMap()): Result<Map<String, Any?>> =
        com.skynav.data.ArchiveClient.call(s, path, extra)
    /** The 6 digits from what the scanner read (the page's QR code holds …/link/123456), or from what was typed. */
    fun codeOf(text: String): String? = Regex("(\\d{3})\\s?(\\d{3})\\s*$").find(text.trim())?.let { it.groupValues[1] + it.groupValues[2] }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlightArchiveSettings(s: Settings, open: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var arc by remember { mutableStateOf(s.flightArchive) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var sessions by remember { mutableStateOf<List<Map<String, Any?>>?>(null) }
    var askDelete by remember { mutableStateOf(false) }

    fun go(path: String, extra: Map<String, Any?> = emptyMap(), done: (Map<String, Any?>) -> Unit) {
        busy = true; status = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { ArchiveApi.call(s, path, extra) }
            busy = false
            r.onSuccess(done).onFailure { status = "⚠ " + (it.message ?: "No connection") }
        }
    }
    fun loadSessions() = go("/api/link/list") { m -> sessions = m["sessions"].arr().map { it.obj() } }
    fun link(c: String) {
        val digits = ArchiveApi.codeOf(c)
        if (digits == null) { status = "⚠ That isn't a SkyNav sign-in code (6 digits)"; return }
        go("/api/link/confirm", mapOf("code" to digits)) { code = ""; loadSessions(); status = "✓ Your computer is signed in" }
    }
    val scanner = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { link(it) } }
    LaunchedEffect(open) { if (open && sessions == null) loadSessions() }

    var signIn by remember { mutableStateOf(false) }
    var sendProg by remember { mutableStateOf<String?>(null) }

    // 1. Keep my flights
    Column {
        Text("Keep my flights", color = Sky.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("pub" to "Public", "me" to "Only me", "off" to "Off").forEach { (k, t) ->
                FilterChip(arc == k, { arc = k; s.flightArchive = k }, { Text(t) })
            }
        }
    }
    // 2. Upload my tracklogs to server (the flights in Tracklogs, up to 2 years old, not sent yet)
    OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy && sendProg == null && arc != "off", onClick = {
        sendProg = "Uploading…"
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                com.skynav.data.ArchiveClient.sendAll(ctx, recentDays = 0) { i, t -> sendProg = "Uploading $i of $t…" }
            }
            val onServer = withContext(Dispatchers.IO) { com.skynav.data.ArchiveClient.countOnServer(ctx) }
            sendProg = null
            val there = onServer?.let { " · $it of your flights are on the server now" } ?: ""
            status = when {
                r.total == 0 && r.error == null -> "✓ Nothing new to upload$there"
                r.error == null -> "✓ ${r.sent} flights uploaded$there"
                else -> "⚠ ${r.sent} of ${r.total} uploaded. Last problem: ${r.error}$there"
            }
        }
    }) { Text(sendProg ?: "Upload my tracklogs to server") }
    // 3. Delete all my flights from the server
    OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { askDelete = true }) { Text("Delete all my flights from the server") }
    // 4. Sign in on the computer (scan its QR code, or type its 6 digits)
    Button(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { signIn = true }) { Text("Sign in on the computer") }
    status?.let { Text(it, color = if (it.startsWith("✓")) Sky.climb else Sky.warn, fontSize = 13.sp) }
    // 5. Every computer and laptop signed in with this phone: signed out at once (shown when there's one)
    if (!sessions.isNullOrEmpty())
        OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { go("/api/link/revoke", mapOf("all" to true)) { loadSessions() } }) {
            Text("Sign out all linked devices (" + sessions!!.size + ")") }

    if (signIn) AlertDialog(onDismissRequest = { signIn = false },
        title = { Text("Sign in on the computer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("skynav.co.in/flights", color = Sky.accent, fontSize = 16.sp)
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    signIn = false
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setPrompt("Scan the QR code on the My flights page").setBeepEnabled(false).setOrientationLocked(false))
                }) { Text("Scan QR code") }
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6); if (code.length == 6) { signIn = false; link(code) } }, singleLine = true,
                    label = { Text("or 6 digits") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { signIn = false }) { Text("Close") } })
    if (askDelete) AlertDialog(onDismissRequest = { askDelete = false },
        title = { Text("Delete all your flights from the server?") },
        text = { Text("Every flight the SkyNav server kept for you is deleted for good, and all computers are signed out. The IGC files on this phone stay.") },
        confirmButton = { TextButton(onClick = { askDelete = false; go("/api/arc/delall") {
            scope.launch { com.skynav.data.ArchiveClient.forgetAll(ctx) }
            status = "✓ All your flights were deleted from the server"; sessions = emptyList() } }) { Text("Delete all") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } })
}

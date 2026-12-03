package com.skynav.ui.flights

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.data.XContestClient
import com.skynav.data.XContestClient.Control
import com.skynav.ui.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Claims one flight on XContest: account (first time), sending, then — only if XContest needs
 * more — its questions (takeoff, glider category, which part of the track…), until claimed.
 */
@Composable
fun XContestDialog(igc: File, glider: String, onDone: (claimedUrl: String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(XContestClient.username(ctx)) }
    var pw by remember { mutableStateOf(XContestClient.password(ctx)) }
    var catg by remember { mutableStateOf(XContestClient.category(ctx)) }
    var active by remember { mutableStateOf(XContestClient.active(ctx)) }
    // steps: "account", "busy", "form", "done", "error"
    var step by remember { mutableStateOf(if (user.isBlank() || pw.isBlank()) "account" else "busy") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<XContestClient.Result?>(null) }
    val answers = remember { mutableStateMapOf<String, Any?>() }

    fun handle(r: XContestClient.Result) {
        result = r; answers.clear()
        if (r.phase == 3) {
            r.flightUrl?.let { XContestClient.markClaimed(ctx, igc.name, it) }
            step = "done"
        } else step = "form"
    }
    fun run(block: () -> XContestClient.Result) {
        step = "busy"; error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(block) }
            r.onSuccess { handle(it) }.onFailure { e ->
                error = e.message ?: "Couldn't reach XContest"
                // a failed login goes back to the account page
                step = if ((error ?: "").contains("login", true)) "account" else "error"
            }
        }
    }
    fun send() = run { XContestClient.claim(user.trim(), pw, igc, active, glider, catg) }
    // saved account: start straight away
    LaunchedEffect(Unit) { if (step == "busy") send() }

    val title = when (step) { "done" -> "Flight claimed"; "form" -> "XContest needs a few details"; else -> "Claim on XContest" }
    AlertDialog(
        onDismissRequest = { if (step != "busy") onDone(result?.flightUrl?.takeIf { step == "done" }) },
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    "account" -> {
                        error?.let { Text(it, color = Sky.warn, fontSize = 13.sp) }
                        Text("Your XContest login. It's kept on this phone only, encrypted, and sent only to XContest.", fontSize = 13.sp, color = Sky.dim)
                        OutlinedTextField(user, { user = it }, label = { Text("XContest username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Text("Glider category: set from your wing in Settings → Pilot & wing (used if XContest doesn't know your glider)", fontSize = 13.sp)
                        XContestClient.CATEGORIES.forEach { (v, l) -> Choice(l, catg == v) { catg = v } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Public (scored). Off = hidden, for testing", Modifier.weight(1f), fontSize = 13.sp)
                            Switch(active, { active = it })
                        }
                    }
                    "busy" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(); Text("Sending to XContest…")
                    }
                    "error" -> Text(error ?: "Something went wrong", color = Sky.warn)
                    "done" -> {
                        val r = result!!
                        Text("${igc.name} is on XContest${r.pilot?.let { " for $it" } ?: ""}${if (!active) " (not public)" else ""}. It can take half a minute before its page opens.")
                        r.warnings.forEach { Text("• " + it.text, fontSize = 13.sp, color = Sky.dim) }
                    }
                    "form" -> {
                        val r = result!!
                        r.problems.forEach { Text("• " + it.text, color = Sky.warn, fontSize = 13.sp) }
                        r.warnings.forEach { Text("• " + it.text, fontSize = 13.sp, color = Sky.dim) }
                        // only what needs an answer: invalid controls and their alternatives (custom takeoff / glider category)
                        val ask = r.controls.filter { it.type != "TYPE_FILE" && (!it.valid || it.messages.any { m -> m.type == "error" }) }.map { it.ident }.toSet()
                        r.controls.filter { it.ident in ask || (it.alternativeFor != null && it.alternativeFor in ask) }.forEach { c -> Editor(c, answers) }
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                "account" -> TextButton(enabled = user.isNotBlank() && pw.isNotBlank(), onClick = {
                    XContestClient.saveAccount(ctx, user, pw); XContestClient.setCategory(ctx, catg); XContestClient.setActive(ctx, active); send()
                }) { Text("Claim flight") }
                "form" -> {
                    val r = result!!
                    // an IGC already on XContest can't be fixed here
                    val dup = r.controls.any { c -> c.type == "TYPE_FILE" && !c.valid }
                    if (!dup && r.authTicket != null) TextButton(onClick = { run { XContestClient.resubmit(r.authTicket, r.controls, answers.toMap()) } }) { Text("Send") }
                    else TextButton(onClick = { onDone(null) }) { Text("Close") }
                }
                "done" -> TextButton(onClick = {
                    result?.flightUrl?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    onDone(result?.flightUrl)
                }) { Text("Open flight") }
                "error" -> TextButton(onClick = { send() }) { Text("Try again") }
                else -> {}
            }
        },
        dismissButton = {
            when (step) {
                "busy" -> {}
                "done" -> TextButton(onClick = { onDone(result?.flightUrl) }) { Text("Close") }
                else -> TextButton(onClick = { onDone(null) }) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick); Text(label, fontSize = 14.sp)
    }
}

/** One XContest form control, drawn from its definition. */
@Composable
private fun Editor(c: Control, answers: MutableMap<String, Any?>) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(c.label + if (c.required) " *" else "", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        c.messages.forEach { Text(it.text, fontSize = 12.sp, color = if (it.type == "error") Sky.warn else Sky.dim) }
        when (c.type) {
            "TYPE_LOGICAL" -> {
                val v = (answers[c.ident] as? Boolean) ?: c.checked
                Switch(v, { answers[c.ident] = it })
            }
            "TYPE_CHOOSE_ONE" -> {
                val v = (answers[c.ident] as? String) ?: c.value
                c.options.filter { it.value.isNotEmpty() }.forEach { o -> Choice(o.text, v == o.value) { answers[c.ident] = o.value } }
                if (c.options.any { it.value.isEmpty() } && c.emptyLabel.isNotBlank()) Choice(c.emptyLabel, v.isEmpty()) { answers[c.ident] = "" }
            }
            "TYPE_CHOOSE_MORE" -> {
                @Suppress("UNCHECKED_CAST")
                val v = (answers[c.ident] as? List<String>) ?: c.values
                c.options.forEach { o ->
                    Row(Modifier.fillMaxWidth().clickable { answers[c.ident] = if (o.value in v) v - o.value else v + o.value }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(o.value in v, { on -> answers[c.ident] = if (on) v + o.value else v - o.value }); Text(o.text, fontSize = 14.sp)
                    }
                }
            }
            else -> {   // TYPE_TEXT, TYPE_TEXT_CHOOSE_ONE (free text plus suggestions)
                val v = (answers[c.ident] as? String) ?: c.value
                OutlinedTextField(v, { answers[c.ident] = it }, singleLine = c.type != "TYPE_TEXT", modifier = Modifier.fillMaxWidth())
                if (c.type == "TYPE_TEXT_CHOOSE_ONE") c.options.filter { it.value.isNotEmpty() }.take(8).forEach { o ->
                    Text("↳ " + o.text, fontSize = 13.sp, color = Sky.accent, modifier = Modifier.fillMaxWidth().clickable { answers[c.ident] = o.value }.padding(vertical = 4.dp))
                }
            }
        }
    }
}

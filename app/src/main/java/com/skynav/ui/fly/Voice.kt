package com.skynav.ui.fly

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.ui.Sky
import kotlinx.coroutines.flow.MutableStateFlow

/** Voice → instrument pages: "show page 2", "next page" (read by [FreeTiles]). */
object VoiceBus {
    /** [n] = page number (1-based) or null; [delta] = +1 next / -1 previous; [id] makes each request new. */
    data class PageCmd(val n: Int?, val delta: Int, val id: Long = System.nanoTime())
    val page = MutableStateFlow<PageCmd?>(null)
}

/** Holds "start listening" so the command handler can listen again for a number. */
class VoiceStarter { var start: () -> Unit = {} }

/** One thing a spoken name can mean: a pilot, a waypoint or a turnpoint of the task. */
data class VoiceTarget(val label: String, val detail: String, val code: String = "", val act: () -> Unit)

/**
 * The phone's speech recogniser (Google's, usually; works offline when the phone's offline speech
 * pack for English is installed). One phrase per tap of the mic button.
 */
class VoiceListener(private val ctx: Context) {
    private var sr: SpeechRecognizer? = null

    fun available() = SpeechRecognizer.isRecognitionAvailable(ctx)

    /** After the phone's own (on-device) recogniser said it can't do English, use the normal one. */
    private var onDeviceFailed = false
    /** After the normal recogniser said English isn't there offline (error 12/13), ask it online for this session. */
    private var offlineFailed = false

    fun start(hints: List<String>, onPartial: (String) -> Unit, onDone: (List<String>) -> Unit, onError: (String) -> Unit) {
        stop()
        // On-device recognition (Android 12+, offline pack installed): works with no signal, which is
        // normal in the air; otherwise the usual recogniser (needs internet unless "prefer offline" works)
        val onDevice = !onDeviceFailed && OfflineSpeech.onDeviceAvailable(ctx)
        val r = if (onDevice && android.os.Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            else SpeechRecognizer.createSpeechRecognizer(ctx)
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(b: Bundle?) {
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onResults(b: Bundle?) {
                onDone(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()); stop()
            }
            override fun onError(error: Int) {
                // 12 = language not supported, 13 = language unavailable (on-device pack missing): try the other recogniser
                if (onDevice && (error == 12 || error == 13)) { onDeviceFailed = true; stop(); start(hints, onPartial, onDone, onError); return }
                // the normal recogniser asked for offline but the English pack isn't on the phone: try again online
                if (!onDevice && !offlineFailed && (error == 12 || error == 13)) { offlineFailed = true; stop(); start(hints, onPartial, onDone, onError); return }
                onError(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, 11 ->
                        "Download the offline speech pack"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow the microphone in Settings → Sound & voice"
                    SpeechRecognizer.ERROR_CLIENT -> "Try again"
                    10 -> "Busy: try again in a few seconds"
                    12, 13 -> "Download the offline speech pack"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Busy: try again"
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone busy: try again"
                    else -> "Voice didn't work: try again"
                }); stop()
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            // in the air there's often no signal: offline first, unless the English pack turned out not to be there
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !offlineFailed)
            // names of pilots and waypoints help the recogniser spell them (Android 13+)
            if (android.os.Build.VERSION.SDK_INT >= 33 && hints.isNotEmpty())
                putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints.take(100)))
        }
        runCatching { r.startListening(i) }.onFailure { onError("Voice not available: ${it.message}"); stop() }
    }

    fun stop() { runCatching { sr?.destroy() }; sr = null }
}

/** Listening / heard text / numbered choices, shown under the top bar. */
@Composable
fun VoicePanel(listening: Boolean, heard: String, message: String?, choices: List<VoiceTarget>, onPick: (Int) -> Unit, onClose: () -> Unit) {
    if (!listening && heard.isEmpty() && message == null && choices.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(Color(0xE6101820), RoundedCornerShape(12.dp))
        .clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (listening) Text(if (heard.isEmpty()) "🎤 Listening… (find …, go to …, page …)" else "🎤 $heard", color = Color.White, fontSize = 15.sp)
        else if (heard.isNotEmpty()) Text("“$heard”", color = Sky.dim, fontSize = 13.sp)
        message?.let { Text(it, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        choices.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().clickable { onPick(i + 1) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}.", color = Sky.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                Column {
                    Text(c.label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (c.detail.isNotEmpty()) Text(c.detail, color = Sky.dim, fontSize = 12.sp)
                }
            }
        }
        if (choices.isNotEmpty()) Text("Say the number, or tap", color = Sky.dim, fontSize = 12.sp)
    }
}


/**
 * The phone's offline English speech recognition: is it there, and download it from inside SkyNav
 * (Android 13+ can download the on-device pack directly; older phones get the voice-input settings).
 */
object OfflineSpeech {
    const val LANG = "en-IN"

    fun onDeviceAvailable(ctx: Context) =
        android.os.Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANG)
    }

    /** "Ready offline", "Downloading…", "Not downloaded" or "Unknown on this phone" (Android 12 and older). Main thread. */
    fun status(ctx: Context, done: (ready: Boolean?, text: String) -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 33 || !onDeviceAvailable(ctx)) {
            done(null, if (SpeechRecognizer.isRecognitionAvailable(ctx)) "Check that offline English speech is downloaded" else "No speech recognition on this phone")
            return
        }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        runCatching {
            r.checkRecognitionSupport(intent(), ctx.mainExecutor, object : android.speech.RecognitionSupportCallback {
                override fun onSupportResult(s: android.speech.RecognitionSupport) {
                    val en = { l: List<String> -> l.any { it.startsWith("en") } }
                    when {
                        en(s.installedOnDeviceLanguages) -> done(true, "Ready offline: works without internet")
                        en(s.pendingOnDeviceLanguages) -> done(false, "Downloading the offline English pack…")
                        else -> done(false, "Offline English not downloaded: needs internet in the air")
                    }
                    r.destroy()
                }
                override fun onError(error: Int) { done(null, "Couldn't check offline speech ($error)"); r.destroy() }
            })
        }.onFailure { done(null, "Couldn't check offline speech"); r.destroy() }
    }

    /** Start the download of the offline English pack (Android 13+), else open the voice-input settings. */
    fun download(ctx: Context) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && onDeviceAvailable(ctx)) {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            val ok = runCatching { r.triggerModelDownload(intent()) }.isSuccess
            r.destroy()
            if (ok) return
        }
        openSettings(ctx)
    }

    /** Android's voice input settings (where the Google offline speech pack is managed). */
    fun openSettings(ctx: Context) {
        val tries = listOf(
            Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent("com.google.android.googlequicksearchbox.action.VOICE_SEARCH_SETTINGS"),
            Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS))
        for (i in tries) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

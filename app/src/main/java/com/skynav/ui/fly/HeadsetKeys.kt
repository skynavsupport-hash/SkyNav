package com.skynav.ui.fly

import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Headphone buttons (Shokz OpenRun and other Bluetooth headsets) as SkyNav's remote, while the flying screen is open.
 *
 * A headset's play/pause button doesn't arrive as a key on the screen: Android gives it to the app playing media,
 * through its media session. So SkyNav holds one, marked as playing (its vario is the sound in the pilot's ears), and
 * presses come here even with the screen off. The headset counts the presses itself: one sends play/pause, two next,
 * three previous on some headsets (here: press = voice command, double = Zello, triple = readout). Others (Shokz OpenRun) send a triple press as play/pause and then next: a next
 * within [TRIPLE_MS] of a play/pause is taken as the triple press, and the single press's voice command is undone. Holding the button calls the phone's assistant (the headset decides that), and the volume buttons
 * stay volume. Music played in another app takes the session over until the flying screen opens again.
 */
@Composable
fun HeadsetKeys(enabled: Boolean, onPress: () -> Unit, onDouble: () -> Unit, onTriple: () -> Unit, onUndoPress: () -> Unit, onStop: () -> Unit) {
    if (!enabled) return
    val ctx = LocalContext.current
    val press by rememberUpdatedState(onPress)
    val double by rememberUpdatedState(onDouble)
    val triple by rememberUpdatedState(onTriple)
    val stop by rememberUpdatedState(onStop)
    val undo by rememberUpdatedState(onUndoPress)
    DisposableEffect(Unit) {
        val ms = MediaSession(ctx.applicationContext, "SkyNav headset")
        var lastPress = 0L
        ms.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(intent: Intent): Boolean {
                @Suppress("DEPRECATION")
                val e = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                         else intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)) ?: return false
                val mine = when (e.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> true
                    else -> false
                }
                if (!mine) return false
                if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true    // one action per press
                val now = android.os.SystemClock.uptimeMillis()
                when (e.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_NEXT ->
                        if (now - lastPress < TRIPLE_MS) { lastPress = 0L; undo(); triple() }   // press + double = triple
                        else double()
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { lastPress = 0L; triple() }
                    else -> { lastPress = now; press() }
                }
                return true
            }
        }, Handler(Looper.getMainLooper()))
        ms.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f).build())
        // Android gives the headset's button to the app that last played sound, not just to an active session: in the
        // simulator, or on the ground before the vario makes a sound, the press went to another app until the headset
        // was switched off and on (Dec 2026). So SkyNav plays a moment of silence to become that app: now, when a
        // Bluetooth headset connects, and when the screen comes back.
        fun claim() {
            ms.isActive = false; ms.isActive = true
            playSilence()
        }
        claim()
        val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val devices = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
                if (added.any { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        (Build.VERSION.SDK_INT >= 31 && it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET) })
                    Handler(Looper.getMainLooper()).postDelayed({ claim() }, 1500)
            }
        }
        am.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        val owner = (ctx as? androidx.lifecycle.LifecycleOwner)
        val resume = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) claim()
        }
        owner?.lifecycle?.addObserver(resume)
        onDispose {
            owner?.lifecycle?.removeObserver(resume)
            am.unregisterAudioDeviceCallback(devices)
            ms.isActive = false
            ms.release()
            stop()
        }
    }
}

/** About a quarter of a second of silence through the media stream: makes SkyNav the app the headset buttons go to. */
private fun playSilence() {
    Thread {
        try {
            val rate = 22050; val n = rate / 4
            val t = android.media.AudioTrack.Builder()
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate)
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
            t.write(ShortArray(n), 0, n)
            t.play()
            Thread.sleep(400)
            t.stop(); t.release()
        } catch (_: Throwable) { }
    }.start()
}

/** A next this soon after a play/pause: one triple press, as headsets like the Shokz OpenRun send it. */
private const val TRIPLE_MS = 1500L

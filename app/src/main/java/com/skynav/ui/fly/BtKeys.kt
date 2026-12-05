package com.skynav.ui.fly

import android.view.KeyEvent

/**
 * Key presses from a Bluetooth button (camera shutter remote and the like: they pair as a keyboard and send a key,
 * usually volume up). MainActivity passes every key here first; whoever is listening (the learn step in Settings, or
 * the flying screen) takes the ones it wants. Keys from the phone's own buttons are never taken, so its volume
 * buttons keep working even when the remote sends volume up too.
 */
object BtKeys {
    /** Settings → Sound & voice → Bluetooth button, while learning. Returns true to consume. */
    @Volatile var learner: ((KeyEvent) -> Boolean)? = null
    /** The flying screen, while open and a button is set. Returns true to consume. */
    @Volatile var flying: ((KeyEvent) -> Boolean)? = null
    /** The flying screen's remote keys (zoom, pan, pages: [RemoteKeys]). Returns true to consume. */
    @Volatile var remote: ((KeyEvent) -> Boolean)? = null

    /** Keys that are never a button: leaving the screen and the like. */
    private val NEVER = setOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_APP_SWITCH,
        KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_UNKNOWN, KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP)

    fun dispatch(e: KeyEvent): Boolean {
        if (e.keyCode in NEVER || !external(e)) return false
        if (e.action != KeyEvent.ACTION_DOWN && e.action != KeyEvent.ACTION_UP) return false
        learner?.let { return it(e) }
        remote?.let { if (it(e)) return true }
        flying?.let { if (it(e)) return true }
        // a remote key set to a map action is SkyNav's anywhere in the app (no volume changing on another screen)
        if (RemoteKeys.match(RemoteKeys.saved(), e) != null) return true
        // The remote set as the button: its keys are SkyNav's anywhere in the app (no volume creeping up while you
        // hold it on another screen); keys held down repeat, so the repeats are swallowed too
        val dev = savedDevice()
        if (dev.isNotEmpty() && e.device?.descriptor == dev) return true
        return false
    }

    /** The remote set in Settings (its device descriptor), "" when none. Set by MainActivity. */
    @Volatile var savedDevice: () -> String = { "" }

    /** From a Bluetooth/USB device, not the phone's own buttons (before Android 10: anything not built in). */
    private fun external(e: KeyEvent): Boolean {
        val d = e.device ?: return false
        return if (android.os.Build.VERSION.SDK_INT >= 29) d.isExternal
        else !d.isVirtual && d.name?.let { n -> !n.contains("gpio", true) && !n.contains("qpnp", true) && !n.contains("pmic", true) } ?: false
    }

    /** "Volume up", "Enter", "Play/pause"… */
    fun name(code: Int): String = when (code) {
        0 -> "Not set"
        KeyEvent.KEYCODE_VOLUME_UP -> "Volume up"
        KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume down"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "Play/pause"
        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }
}

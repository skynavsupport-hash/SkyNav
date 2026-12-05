package com.skynav.ui.fly

import android.view.KeyEvent

/**
 * Remote keys: any key of any Bluetooth remote (media remote, page turner, game pad, keyboard) set to a map action in
 * Settings → Sound & voice → Remote keys. Nothing depends on what the key is called: the learn step records the key
 * code the remote really sends and which remote sent it (Android's device descriptor), so two remotes that both send
 * "volume up" can do different things, and the phone's own volume buttons are never taken.
 */
object RemoteKeys {
    enum class Act(val label: String, val repeats: Boolean) {
        ZOOM_IN("Zoom in", false), ZOOM_OUT("Zoom out", false),
        PAN_UP("Pan up", true), PAN_DOWN("Pan down", true), PAN_LEFT("Pan left", true), PAN_RIGHT("Pan right", true),
        PAGE_NEXT("Next page", false), PAGE_PREV("Previous page", false),
        RECENTER("Back to my position", false),
    }

    data class Key(val code: Int, val dev: String)

    /** Saved as one line per action: ACTION, tab, key code, tab, device descriptor. */
    fun read(s: String): Map<Act, Key> = s.lines().mapNotNull { l ->
        val f = l.split('\t')
        val a = runCatching { Act.valueOf(f[0]) }.getOrNull() ?: return@mapNotNull null
        val c = f.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
        a to Key(c, f.getOrNull(2).orEmpty())
    }.toMap()

    fun write(m: Map<Act, Key>): String = m.entries.joinToString("\n") { (a, k) -> "${a.name}\t${k.code}\t${k.dev}" }

    /** The action this key press is set to, if any (same key from the same remote; any remote if none was saved). */
    fun match(m: Map<Act, Key>, e: KeyEvent): Act? {
        val dev = e.device?.descriptor.orEmpty()
        return m.entries.firstOrNull { (_, k) -> k.code == e.keyCode && (k.dev.isEmpty() || k.dev == dev) }?.key
    }

    /** Set by MainActivity: the saved keys, read fresh from Settings. */
    @Volatile var saved: () -> Map<Act, Key> = { emptyMap() }
}

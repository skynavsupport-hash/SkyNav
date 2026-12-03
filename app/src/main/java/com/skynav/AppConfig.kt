package com.skynav

/**
 * Addresses built into the app, so pilots don't have to type anything.
 * Change them here and rebuild.
 */
object AppConfig {
    /** Your GitHub user name (the owner of the skynav-maps repository with the map packs). */
    const val GITHUB_USER = "skynavsupport-hash"

    /** SkyNav live server (nearby pilots, live links, My flights …): its own address. */
    const val LIVE_SERVER = "https://skynav.co.in"
    /** The same server's first address (Cloudflare's): still answers, for apps before 0.9.57 and links shared then,
     *  and used by this app for a while when the new address can't be reached on a pilot's network. */
    const val LIVE_SERVER_OLD = "https://skynav-live.skynav4all.workers.dev"

    @Volatile private var oldUntil = 0L
    /** The address to use now: the new one, unless it couldn't be reached in the last 10 minutes. */
    fun liveBase(): String = if (System.currentTimeMillis() < oldUntil) LIVE_SERVER_OLD else LIVE_SERVER
    /** A request to [url] couldn't connect at all (not an error reply): use the other address for 10 minutes. */
    fun unreachable(url: String) {
        if (url.startsWith(LIVE_SERVER)) oldUntil = System.currentTimeMillis() + 10 * 60_000L
        else if (url.startsWith(LIVE_SERVER_OLD)) oldUntil = 0L
    }

    /**
     * Region packs list. The packs are published on GitHub by the "Build map packs" action, but the
     * phone downloads them through the live server (/gh/…), which relays them over Cloudflare's network:
     * much faster in India than GitHub directly. Direct address, if ever needed:
     * https://github.com/$GITHUB_USER/skynav-maps/releases/latest/download/packs.json
     */
    const val PACKS_URL = "$LIVE_SERVER/gh/packs.json"

    val packsConfigured: Boolean get() = GITHUB_USER != "YOUR-USERNAME" && GITHUB_USER.isNotBlank()
}

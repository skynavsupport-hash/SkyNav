package com.skynav.service

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Quiet in flight (Settings → Quiet in flight): from takeoff to landing, no calls and no notifications over the
 * flying screen — a call or a pop-up while thermalling or low is a distraction and a safety risk.
 *
 *  - Notifications: Android's Do Not Disturb, set by SkyNav (with the pilot's "Do Not Disturb access") to let only
 *    alarms and media through (so the vario, the voice and Zello still sound) and to hide pop-ups, full-screen
 *    alerts and the status-bar peek. The pilot's own Do Not Disturb setting is put back on landing.
 *  - Calls: SkyNav as the phone's "call screening" app (Android 10+, the pilot chooses it once) rejects incoming
 *    calls while flying; they show as missed calls afterwards. Optionally a second call from the same number
 *    within 3 minutes rings through (someone who really needs you, as Android's "repeat callers").
 */
object FlyQuiet {
    @Volatile var active = false
        private set
    /** Rejected callers (number → time) for "let a repeat call through". */
    private val rejected = HashMap<String, Long>()

    fun hasDndAccess(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted

    fun hasCallScreening(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 29 &&
        runCatching { ctx.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING) }
            .getOrDefault(false)

    /** Takeoff: quiet the phone (whatever access the pilot gave). */
    fun start(ctx: Context) {
        val s = com.skynav.data.Settings(ctx)
        if (!s.quietFlight || active) return
        active = true
        synchronized(rejected) { rejected.clear() }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) return
        runCatching {
            // the pilot's own setting, to put back on landing (kept in the settings in case the app is restarted)
            val p = nm.notificationPolicy
            s.quietSaved = listOf(nm.currentInterruptionFilter, p.priorityCategories, p.priorityCallSenders,
                p.priorityMessageSenders, p.suppressedVisualEffects).joinToString(",")
            val media = if (Build.VERSION.SDK_INT >= 28) NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
                NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA else NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS
            // repeat callers through only if the pilot wants them (the call screening lets them through too)
            val cats = media or (if (s.quietRepeat) NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS else 0)
            val hide = if (Build.VERSION.SDK_INT >= 28) NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT or
                NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE or
                NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST
                else @Suppress("DEPRECATION") (NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_ON or NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF)
            nm.notificationPolicy = NotificationManager.Policy(cats, NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                NotificationManager.Policy.PRIORITY_SENDERS_ANY, hide)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }
    }

    /** Landing (or the flight stopped): put the pilot's own Do Not Disturb setting back. */
    fun stop(ctx: Context) {
        if (!active) { restoreIfLeft(ctx); return }
        active = false
        restoreIfLeft(ctx)
    }

    /** Put back a saved setting (also after the app was killed in flight). */
    fun restoreIfLeft(ctx: Context) {
        val s = com.skynav.data.Settings(ctx)
        val saved = s.quietSaved.split(',').mapNotNull { it.toIntOrNull() }
        if (saved.size < 5) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.isNotificationPolicyAccessGranted) runCatching {
            nm.notificationPolicy = NotificationManager.Policy(saved[1], saved[2], saved[3], saved[4])
            nm.setInterruptionFilter(saved[0])
        }
        s.quietSaved = ""
    }

    /** The call screening's question: reject this incoming call? (Not while on the ground; a repeat within 3 minutes
     *  rings through if the pilot allows it.) */
    fun shouldReject(ctx: Context, number: String?): Boolean {
        if (!active) return false
        val s = com.skynav.data.Settings(ctx)
        if (!s.quietFlight) return false
        val now = System.currentTimeMillis()
        val key = number?.filter { it.isDigit() }?.takeLast(10).orEmpty()
        synchronized(rejected) {
            val before = rejected[key]
            if (s.quietRepeat && key.isNotEmpty() && before != null && now - before < 3 * 60_000) { rejected.remove(key); return false }
            rejected[key] = now
        }
        return true
    }
}

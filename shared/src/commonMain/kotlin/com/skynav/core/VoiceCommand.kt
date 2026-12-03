package com.skynav.core

/**
 * Spoken commands (the phone's speech recogniser turns speech into text; this turns the text into a
 * command). Kept small and forgiving, because recognisers write "go to", "goto", "TP1", "tp one",
 * "teepee 1" and so on:
 *
 *  - "find Mangesh", "where is Mangesh"           → [Find]
 *  - "go to Mangesh", "go to Kamshet", "go to TP1" → [GoTo] / [GoToTurnpoint]; "go to takeoff" / "go to goal"
 *  - "show page 2", "page two", "next page"        → [Page] / [NextPage] / [PrevPage]
 *  - "1", "one", "number two", "second"            → [Pick] (choose from a numbered list on screen)
 *  - "cancel", "stop", "stop go to"                → [Cancel]
 *  - "north up", "track up"                        → [NorthUp] / [TrackUp]
 *  - "skip turnpoint", "skip", "next turnpoint"   → [SkipTurnpoint]; "previous turnpoint", "undo skip" → [PrevTurnpoint]
 *  - "skip TP 2", "skip turnpoint two", "skip B02" → [SkipTo] (that turnpoint, and any before it, skipped)
 */
sealed class VoiceCommand {
    data class Find(val name: String) : VoiceCommand()
    data class GoTo(val target: String) : VoiceCommand()
    data class GoToTurnpoint(val n: Int) : VoiceCommand()
    object GoToTakeoff : VoiceCommand()
    object GoToGoal : VoiceCommand()
    data class Page(val n: Int) : VoiceCommand()
    object NextPage : VoiceCommand()
    object PrevPage : VoiceCommand()
    data class Pick(val n: Int) : VoiceCommand()
    object Cancel : VoiceCommand()
    object NorthUp : VoiceCommand()
    object TrackUp : VoiceCommand()
    object SkipTurnpoint : VoiceCommand()
    object PrevTurnpoint : VoiceCommand()
    /** Skip up to and including a task turnpoint: by number ([n], as "go to TP n") or by [name]. */
    data class SkipTo(val n: Int?, val name: String?) : VoiceCommand()
    data class Unknown(val text: String) : VoiceCommand()
}

object VoiceParser {
    private val NUMBERS = mapOf(
        "zero" to 0, "one" to 1, "won" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20,
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7,
        "eighth" to 8, "ninth" to 9, "tenth" to 10,
    )
    /** Sound-alikes of small numbers, accepted only where a number is expected on its own. */
    private val LOOSE = mapOf("to" to 2, "too" to 2, "for" to 4, "fore" to 4, "ate" to 8, "tree" to 3)

    /** "2", "two", "second" → 2; with [loose] also "to", "for" (only when the whole phrase is a number). */
    fun number(word: String, loose: Boolean = false): Int? {
        val w = word.trim().trimEnd('.', ')').trimStart('#')
        w.toIntOrNull()?.let { return it }
        Regex("^(\\d+)(st|nd|rd|th)$").find(w)?.let { return it.groupValues[1].toInt() }
        return NUMBERS[w] ?: if (loose) LOOSE[w] else null
    }

    fun normalize(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun parse(text: String): VoiceCommand {
        val t = normalize(text)
        if (t.isEmpty()) return VoiceCommand.Unknown(text)

        // a choice from the numbered list: "2", "two", "number two", "option 2", "the second one"
        Regex("^(?:number |option |no |the )?(\\w+)(?: one)?$").find(t)?.let { m ->
            if (t.split(' ').size <= 3) number(m.groupValues[1], loose = true)?.let { return VoiceCommand.Pick(it) }
        }
        if (Regex("^(cancel|stop|stop go ?to|stop navigation|never ?mind|close|clear|clear go ?to|cancel go ?to)$").matches(t))
            return VoiceCommand.Cancel
        if (Regex("^(north up|map north up|north)$").matches(t)) return VoiceCommand.NorthUp
        if (Regex("^(track up|heading up|course up|map track up)$").matches(t)) return VoiceCommand.TrackUp
        // task turnpoints ("tp", "turn point", "way point", "cylinder" as recognisers write them)
        val tp = "(?:turn ?point|tp|tee ?pee|point|way ?point|cylinder)"
        if (Regex("^(?:skip(?: (?:the |this )?$tp)?|next $tp|$tp skip)$").matches(t)) return VoiceCommand.SkipTurnpoint
        if (Regex("^(?:(?:previous|last|back) $tp|$tp back|go back(?: a| one)? $tp|undo skip|un ?skip)$").matches(t)) return VoiceCommand.PrevTurnpoint
        // "skip TP 2", "skip tp02", "skip turnpoint two", "skip B02", "skip Kamshet"
        Regex("^skip (?:the )?(.+)$").find(t)?.let { m ->
            val what = m.groupValues[1].trim()
            Regex("^(?:tp|t p|tee pee|teepee|tipi|tea pee|turn ?point|way ?point|point|cylinder)(?: number)?\\s*(\\w+)$").find(what)?.let { n ->
                number(n.groupValues[1], loose = true)?.let { return VoiceCommand.SkipTo(it, null) }
            }
            return VoiceCommand.SkipTo(null, what)
        }

        // pages
        if (Regex("^(show |go to |open )?next (page|screen)$").matches(t)) return VoiceCommand.NextPage
        if (Regex("^(show |go to |open )?(previous|last|back) (page|screen)$|^(page|screen) back$").matches(t)) return VoiceCommand.PrevPage
        Regex("^(?:show |go to |goto |open |switch to )?(?:the )?(?:page|screen|pej|paige) (?:number )?(\\w+)$").find(t)?.let { m ->
            number(m.groupValues[1], loose = true)?.let { return VoiceCommand.Page(it) }
        }

        // go to …
        Regex("^(?:go ?to|goto|navigate to|fly to|take me to|head to|go)\\s+(?:the )?(.+)$").find(t)?.let { m ->
            return goTo(m.groupValues[1].trim())
        }
        // find …
        Regex("^(?:find|where is|where s|wheres|where are|where|were is|wear is|ware is|we re is|whereis|locate|search for|search|look for|show me|show)\\s+(?:is\\s+)?(.+)$").find(t)?.let { m ->
            val who = m.groupValues[1].trim()
            if (who.isNotEmpty()) return VoiceCommand.Find(who)
        }
        return VoiceCommand.Unknown(text)
    }

    private fun goTo(target: String): VoiceCommand {
        if (Regex("^(takeoff|take off|launch|home|start point)$").matches(target)) return VoiceCommand.GoToTakeoff
        if (Regex("^(goal|the goal|finish)$").matches(target)) return VoiceCommand.GoToGoal
        // turnpoint: "tp1", "tp 1", "t p one", "teepee 2", "turn point three", "turnpoint 4", "tp two"
        Regex("^(?:tp|t p|tee pee|teepee|tipi|tea pee|turn ?point|waypoint number|point)\\s*(\\w+)$").find(target)?.let { m ->
            number(m.groupValues[1], loose = true)?.let { return VoiceCommand.GoToTurnpoint(it) }
        }
        return VoiceCommand.GoTo(target)
    }
}

/** Matches a spoken name against pilot or waypoint names, forgiving the recogniser's spelling. */
object NameMatch {
    private val LETTERS = mapOf("ay" to "a", "eh" to "a", "be" to "b", "bee" to "b", "see" to "c", "sea" to "c", "si" to "c",
        "dee" to "d", "di" to "d", "ee" to "e", "ef" to "f", "eff" to "f", "gee" to "g", "ji" to "g", "aitch" to "h", "eye" to "i",
        "jay" to "j", "kay" to "k", "el" to "l", "em" to "m", "en" to "n", "oh" to "o", "pee" to "p", "pea" to "p", "cue" to "q",
        "queue" to "q", "are" to "r", "ar" to "r", "es" to "s", "ess" to "s", "tee" to "t", "tea" to "t", "you" to "u", "vee" to "v",
        "ex" to "x", "why" to "y", "zed" to "z", "zee" to "z")
    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val cur = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = cur
            }
        }
        return d[b.length]
    }
    private fun sim(a: String, b: String): Double = if (a.isEmpty() || b.isEmpty()) 0.0 else 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)

    /** How well [query] matches [name] (and its short code), 0 = not at all, 100 = exactly. */
    fun score(query: String, name: String, code: String = ""): Double {
        val q = VoiceParser.normalize(query); val n = VoiceParser.normalize(name)
        if (q.isEmpty() || n.isEmpty()) return 0.0
        if (q == n) return 100.0
        if (code.isNotEmpty() && q.replace(" ", "") == code.lowercase()) return 95.0
        val qt = q.split(' '); val nt = n.split(' ')
        if (q.replace(" ", "") == n.replace(" ", "")) return 98.0
        // first word: exactly or nearly the same
        val first = nt.maxOf { sim(qt[0], it) }
        if (first < 0.75) return if (sim(q, n) >= 0.8) 70.0 else 0.0
        var s = 60.0 + 20.0 * first
        // more words: "mangesh d" → the next word or its initial
        for (w in qt.drop(1)) {
            // an initial is often heard as its letter's name: "Mangesh C" → "mangesh see"
            val wl = if (w.length == 1) w else LETTERS[w] ?: w
            val best = nt.drop(1).maxOfOrNull { x ->
                if (x.length == 1) (if (x[0] == wl[0] && (wl.length == 1 || w.length > 1)) 1.0 else 0.0)
                else if (w.length == 1) (if (x[0] == w[0]) 1.0 else 0.0) else sim(w, x)
            } ?: 0.0
            s += if (best >= 0.75) 10.0 else -10.0
        }
        if (n.startsWith(q)) s += 5.0
        return s.coerceAtMost(97.0)
    }

    /** Indices into [names] that match, best first; only those close to the best (so "mangesh d" picks one). */
    fun rank(query: String, names: List<String>, codes: List<String> = emptyList()): List<Int> {
        val sc = names.indices.map { it to score(query, names[it], codes.getOrElse(it) { "" }) }.filter { it.second >= 70.0 }
        val top = sc.maxOfOrNull { it.second } ?: return emptyList()
        return sc.filter { it.second >= top - 7.0 }.sortedByDescending { it.second }.map { it.first }
    }
}

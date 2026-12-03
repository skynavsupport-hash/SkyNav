package com.skynav.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Flight insights for the in-app replay: the same analysis as the web replay's Insights (server/src/replay.js,
 * analyse + insights), from the track alone. Thermals = 30 s+ of turning ≥ 8°/s (over ±10 s) with a climb of
 * 0.25 m/s or more; glides = the 60 s+ stretches between them. Every finding with a time points at that moment.
 */
object FlightInsights {
    class Finding(val timeMs: Long?, val text: String, internal var w: Int = 0)
    class Result(val stats: List<Pair<String, String>>, val good: List<Finding>, val tips: List<Finding>)

    private class Th(val from: Int, val to: Int, val gain: Double, val dur: Double) {
        val avg get() = gain / dur
        var right = false; var first30 = 0.0; var last60 = 0.0; var core = 0.0
    }
    private class Gl(val from: Int, val to: Int, val dist: Double, val loss: Double, val ld: Double?, val spd: Double)

    fun analyse(t: IgcTrack): Result {
        val p = t.points; val n = p.size
        val alt = DoubleArray(n) { t.alt(p[it]).toDouble() }
        val tm = LongArray(n) { p[it].timeMs }
        fun d(a: Int, b: Int) = Geo.distance(p[a].lat, p[a].lon, p[b].lat, p[b].lon)
        fun br(a: Int, b: Int) = Geo.bearing(p[a].lat, p[a].lon, p[b].lat, p[b].lon)
        val dur = if (n > 1) (tm[n - 1] - tm[0]) / 1000.0 else 0.0
        if (n < 60 || dur < 300) return Result(emptyList(), emptyList(), listOf(Finding(null, "Flight too short for an analysis (under 5 minutes).")))

        // climb (±5 s) and ground speed per point
        val climb = DoubleArray(n); val spd = DoubleArray(n)
        run { var j0 = 0; var j1 = 0
            for (i in 0 until n) {
                while (tm[j0] < tm[i] - 5000) j0++
                while (j1 + 1 < n && tm[j1 + 1] <= tm[i] + 5000) j1++
                val dt = (tm[j1] - tm[j0]) / 1000.0
                climb[i] = if (dt > 0) (alt[j1] - alt[j0]) / dt else 0.0
                val k = max(0, i - 1); val dts = (tm[i] - tm[k]) / 1000.0
                spd[i] = if (dts > 0) d(k, i) / dts else 0.0
            } }
        var len = 0.0; var maxFrom = 0.0
        for (i in 1 until n) { len += d(i - 1, i); maxFrom = max(maxFrom, d(0, i)) }
        // turning: heading change per second over ±10 s
        val hd = arrayOfNulls<Double>(n)
        for (i in 1 until n) if (d(i - 1, i) > 2) hd[i] = br(i - 1, i)
        val cum = DoubleArray(n)
        for (i in 1 until n) { val a = hd[i]; val b = hd[i - 1]; cum[i] = cum[i - 1] + if (a != null && b != null) abs(Geo.angleDiff(a, b)) else 0.0 }
        val turn = DoubleArray(n)
        run { var j0 = 0; var j1 = 0
            for (i in 0 until n) {
                while (tm[j0] < tm[i] - 10000) j0++
                while (j1 + 1 < n && tm[j1 + 1] <= tm[i] + 10000) j1++
                val dt = (tm[j1] - tm[j0]) / 1000.0
                turn[i] = if (dt > 0) (cum[j1] - cum[j0]) / dt else 0.0
            } }
        val th = ArrayList<Th>()
        run { var s = -1
            for (i in 0..n) {
                val on = i < n && turn[i] >= 8
                if (on && s < 0) s = i
                if (!on && s >= 0) {
                    val e = i - 1; val du = (tm[e] - tm[s]) / 1000.0; val g = alt[e] - alt[s]
                    if (du >= 30 && g > 0 && g / du >= 0.25) th += Th(s, e, g, du)
                    s = -1
                }
            } }

        fun mm(s: Double) = s.roundToInt().let { if (it < 90) "$it s" else "${(s / 60).roundToInt()} min" }
        fun km(m: Double) = if (m < 1000) "${m.roundToInt()} m" else fmt("%.1f km", m / 1000)
        fun f1(x: Double) = (if (x > 0) "+" else "") + fmt("%.1f", x)
        val stats = ArrayList<Pair<String, String>>(); val good = ArrayList<Finding>(); val tips = ArrayList<Finding>()

        val circ = th.sumOf { it.dur }; val gainAll = th.sumOf { it.gain }
        val avgTh = if (circ > 0) gainAll / circ else 0.0
        var lN = 0; var lG = 0.0; var lD = 0.0; var rN = 0; var rG = 0.0; var rD = 0.0
        val circleT = ArrayList<Double>()
        for (x in th) {
            var sum = 0.0; var cw = 0.0
            for (k in x.from + 1..x.to) {
                val b0 = br(k - 1, k); val b1 = if (k + 1 <= x.to) br(k, k + 1) else b0
                val dh = Geo.angleDiff(b1, b0); sum += abs(dh); cw += dh
            }
            x.right = cw > 0
            if (x.right) { rN++; rG += x.gain; rD += x.dur } else { lN++; lG += x.gain; lD += x.dur }
            if (sum > 300) circleT += x.dur / (sum / 360)
            var j = x.from; while (j < x.to && tm[j] < tm[x.from] + 30000) j++
            x.first30 = (alt[j] - alt[x.from]) / max(1.0, (tm[j] - tm[x.from]) / 1000.0)
            var k2 = x.to; while (k2 > x.from && tm[k2] > tm[x.to] - 60000) k2--
            x.last60 = (alt[x.to] - alt[k2]) / max(1.0, (tm[x.to] - tm[k2]) / 1000.0)
            var best = 0.0; var a = x.from
            for (k in x.from..x.to) { while (tm[a] < tm[k] - 20000) a++; val dd = (tm[k] - tm[a]) / 1000.0; if (dd >= 15) best = max(best, (alt[k] - alt[a]) / dd) }
            x.core = best
        }
        // glides: 60 s+ between thermals
        val glides = ArrayList<Gl>()
        run { var prevEnd = 0
            for ((from, to) in th.map { it.from to it.to } + listOf((n - 1) to (n - 1))) {
                val s0 = prevEnd; val e0 = from; prevEnd = to
                if (e0 - s0 < 2 || tm[e0] - tm[s0] < 60000) continue
                val dd = d(s0, e0); val dh = alt[s0] - alt[e0]
                glides += Gl(s0, e0, dd, dh, if (dh > 5) dd / dh else null, dd / ((tm[e0] - tm[s0]) / 1000.0))
            } }
        var sinkS = 0.0; var sinkN = 0; var calmS = 0.0; var calmN = 0
        for (g in glides) for (k in g.from..g.to) { val c = climb[k]; if (c < -2) { sinkS += spd[k]; sinkN++ } else if (c > -1 && c < 0.5) { calmS += spd[k]; calmN++ } }
        val gTime = glides.sumOf { (tm[it.to] - tm[it.from]) / 1000.0 }; val gDist = glides.sumOf { it.dist }; val gLoss = glides.sumOf { max(0.0, it.loss) }
        val avgLD = if (gLoss > 20) gDist / gLoss else null

        stats += "Circling" to "${mm(circ)} (${(100 * circ / dur).roundToInt()}%) in ${th.size} thermals"
        if (th.isNotEmpty()) stats += "Average climb in thermals" to "${f1(avgTh)} m/s (best core ${f1(th.maxOf { it.core })})"
        if (glides.isNotEmpty()) stats += "Gliding" to "${mm(gTime)}, ${km(gDist)}" + (avgLD?.let { ", glide 1:" + fmt("%.1f", it) } ?: "")
        circleT.sort()
        if (circleT.isNotEmpty()) stats += "Time per circle" to "${circleT[circleT.size / 2].roundToInt()} s (median)"
        if (lN + rN > 0) stats += "Turn direction" to "left ${lN}× (${if (lD > 0) f1(lG / lD) else "–"} m/s) · right ${rN}× (${if (rD > 0) f1(rG / rD) else "–"} m/s)"
        stats += "Distance" to "${km(maxFrom)} from takeoff, track ${km(len)}"

        if (th.isEmpty()) return Result(stats, good, listOf(Finding(null, "No thermals were circled. If there was lift, try turning in the first good surge: a full 360 tells you more than flying straight through it.")))
        val weakCentre = th.filter { it.dur >= 90 && it.core > 1 && it.avg < 0.5 * it.core }
        if (weakCentre.isNotEmpty()) { val w = weakCentre.maxBy { it.dur }
            tips += Finding(tm[w.from], "Centring: in ${weakCentre.size} thermal${if (weakCentre.size > 1) "s" else ""} you climbed at less than half the core you found (e.g. ${f1(w.avg)} m/s vs a core of ${f1(w.core)}). When the vario surges, flatten the turn for 2–3 s, then bank back in to move your circle onto the core.") }
        else if (avgTh > 0.8) good += Finding(null, "Well centred: your average climb in thermals (${f1(avgTh)} m/s) was close to the cores you found.")
        val slow = th.filter { it.dur >= 120 && it.first30 < 0.3 * it.avg }
        if (slow.isNotEmpty()) tips += Finding(tm[slow[0].from], "Slow start: in ${slow.size} thermal${if (slow.size > 1) "s" else ""} the first 30 s climbed little compared with the rest. Commit to the turn on the strong side, where the surge was, rather than circling where you first felt it.")
        val late = th.filter { it.dur >= 150 && it.last60 < 0.3 * max(0.2, it.avg) && it.last60 < 0.4 }
        if (late.isNotEmpty()) tips += Finding(tm[late[0].to] - 60000, "Leaving: you stayed about ${mm(60.0 * late.size)} in total in thermals that had already weakened (last minute under +0.4 m/s). Leave when the climb drops to about half of what the thermal gave you, unless you need the height for a crossing.")
        val weak = th.filter { it.avg < 0.5 && it.dur >= 120 }; val weakT = weak.sumOf { it.dur }
        if (weak.isNotEmpty() && th.any { it.avg >= 1.2 } && weakT >= 240)
            tips += Finding(tm[weak[0].from], "Weak lift: ${mm(weakT)} was spent circling in lift under 0.5 m/s, while the day also had thermals over 1.2 m/s. High up, keep gliding to the next good source; take weak lift only when low.")
        if (lN >= 3 && rN >= 3 && lD > 180 && rD > 180) { val lc = lG / lD; val rc = rG / rD
            if (abs(lc - rc) > 0.4) tips += Finding(null, "Turn direction: you climbed better turning ${if (lc > rc) "left" else "right"} (${f1(max(lc, rc))} vs ${f1(minOf(lc, rc))} m/s). Practise centring in your weaker direction on easy days.")
            else good += Finding(null, "You centre equally well in both directions.") }
        else if (lN + rN >= 4 && (lN == 0 || rN == 0)) tips += Finding(null, "You only turned ${if (lN > 0) "left" else "right"}. Turning the other way is sometimes needed (traffic rules, the side the core is on): practise it on easy days.")
        if (circleT.size >= 3) { val med = circleT[circleT.size / 2]
            when { med > 30 -> tips += Finding(null, "Wide circles: about ${med.roundToInt()} s per turn. In most thermals a steadier, steeper bank (18–25 s per circle) keeps you nearer the core.")
                med < 14 -> tips += Finding(null, "Very tight circles: about ${med.roundToInt()} s per turn. Such steep banks sink more; ease off a little unless the core is really narrow.")
                else -> good += Finding(null, "Good circle size: about ${med.roundToInt()} s per turn.") } }
        if (sinkN >= 20 && calmN >= 20) { val vs = sinkS / sinkN * 3.6; val vc = calmS / calmN * 3.6
            if (vs < vc + 3) tips += Finding(null, "Speed in sink: you flew about as fast in strong sink (${vs.roundToInt()} km/h) as in calm air (${vc.roundToInt()} km/h). Use the speed bar in sink to spend less time in it, and slow down again in lift.")
            else good += Finding(null, "You sped up in sink (${vs.roundToInt()} vs ${vc.roundToInt()} km/h in calm air).") }
        glides.filter { it.ld != null && it.dist > 1500 && it.ld < 5 }.minByOrNull { it.ld!! }?.let { b ->
            val slowG = b.spd * 3.6 < 25
            tips += Finding(tm[b.from], "Hard glide: 1:${fmt("%.1f", b.ld)} over ${km(b.dist)} (lost ${b.loss.roundToInt()} m" +
                (if (slowG) ", at only ${(b.spd * 3.6).roundToInt()} km/h over the ground: probably into wind" else "") +
                "). Look for a better line next time: along sunny slopes, under clouds or upwind of the trigger, rather than straight through sinking air" +
                (if (slowG) "; into wind, use some speed bar" else "") + ".") }
        if (avgLD != null && avgLD >= 8) good += Finding(null, "Efficient gliding: 1:${fmt("%.1f", avgLD)} on average between thermals.")
        val bt = th.maxBy { it.avg }
        good += Finding(tm[bt.from], "Best thermal: ${f1(bt.avg)} m/s average, +${bt.gain.roundToInt()} m in ${mm(bt.dur)}.")
        val weights = listOf("Centring" to 9, "Weak lift" to 8, "Leaving" to 7, "Speed in sink" to 6, "Slow start" to 5, "Hard glide" to 4,
            "Wide circles" to 4, "Very tight" to 4, "Turn direction" to 3, "You only" to 2)
        tips.forEach { f -> f.w = weights.firstOrNull { f.text.startsWith(it.first) }?.second ?: 0 }
        val top = tips.sortedByDescending { it.w }.take(4).ifEmpty {
            listOf(Finding(null, "Nothing stands out. Next step: fly further from the hill. Pick the next thermal source before you leave the current one.")) }
        return Result(stats, good, top)
    }
}

package com.skynav.core

import kotlin.math.atan2

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class TpType { TAKEOFF, TURNPOINT, SSS, ESS, GOAL }
enum class SssDirection { EXIT, ENTER }
enum class GoalType { CYLINDER, LINE }
enum class SssType { RACE, ELAPSED_TIME }

/** Turnpoint shape: a cylinder (tag by crossing its edge) or an FAI 90° sector (tag by entering it). */
enum class TpShape { CYLINDER, SECTOR }

data class TaskPoint(
    val waypoint: Waypoint,
    val type: TpType = TpType.TURNPOINT,
    val radius: Double = 400.0,
    val shape: TpShape = TpShape.CYLINDER,
)

/**
 * A competition task in the XCTrack/FAI style. Times are UTC seconds-of-day.
 * The last point is the goal, whatever its type field says.
 */
data class Task(
    val points: List<TaskPoint>,
    val sssType: SssType = SssType.RACE,
    val sssDirection: SssDirection = SssDirection.EXIT,
    val startGates: List<Int> = emptyList(),
    val goalType: GoalType = GoalType.CYLINDER,
    val deadline: Int? = null,
    val takeoffOpen: Int? = null,
    val takeoffClose: Int? = null,
) {
    val sssIndex: Int get() = points.indexOfFirst { it.type == TpType.SSS }

    /**
     * The point p the goal line is at right angles to (CIVL S7F 2026 6.2.3.1): the optimised route's
     * touch point on the last control zone before goal. Its name is the last point whose centre is not
     * the goal itself (with ESS and goal on the same turnpoint, the turnpoint before them). Falls back
     * to that point's centre.
     */
    fun goalLineFrom(): Waypoint = goalFrom

    private val goalFrom: Waypoint by lazy {
        val g = points.last().waypoint
        var named = points[maxOf(0, points.size - 2)].waypoint
        for (i in points.size - 2 downTo 0) {
            val w = points[i].waypoint
            if (Geo.distance(w.lat, w.lon, g.lat, g.lon) > 50.0) { named = w; break }
        }
        if (points.size < 2) return@lazy named
        // route to the goal's centre (no line, so no recursion), touch point on the point before goal
        val asPoint = copy(goalType = GoalType.CYLINDER, points = points.mapIndexed { i, p -> if (i == points.lastIndex) p.copy(radius = 0.0) else p })
        val route = runCatching { TaskGeometry.optimize(asPoint, startLat = null, startLon = null, fromIndex = 0) }.getOrNull()
        val p = route?.getOrNull(points.size - 2)
        if (p != null && Geo.distance(p.lat, p.lon, g.lat, g.lon) > 50.0) named.copy(lat = p.lat, lon = p.lon) else named
    }

    /**
     * Start window for the map's OPEN / CLOSED band: open from the first start gate until the task
     * deadline, closed before and after. Times are UTC seconds of the day; a window that crosses
     * UTC midnight is handled. Null when the task has no start time.
     */
    fun startWindowOpen(nowSecUtc: Int): Boolean? {
        val gate = startGates.firstOrNull() ?: return null
        val end = deadline ?: return nowSecUtc >= gate
        return if (end > gate) nowSecUtc in gate until end else nowSecUtc >= gate || nowSecUtc < end
    }
    /**
     * Axis of an FAI sector at point [i] (degrees): the sector opens away from the course, centred on the
     * bisector of the inbound and outbound legs (straight on, for a last point). Null if it can't be set.
     */
    fun sectorAxis(i: Int): Double? {
        val c = points.getOrNull(i)?.waypoint ?: return null
        val prev = points.getOrNull(i - 1)?.waypoint
        val next = points.getOrNull(i + 1)?.waypoint
        return when {
            prev != null && next != null -> {
                val a = KMath.toRadians(Geo.bearing(c.lat, c.lon, prev.lat, prev.lon))
                val b = KMath.toRadians(Geo.bearing(c.lat, c.lon, next.lat, next.lon))
                val inward = KMath.toDegrees(atan2(sin(a) + sin(b), cos(a) + cos(b)))
                (inward + 180 + 360) % 360
            }
            prev != null -> Geo.bearing(prev.lat, prev.lon, c.lat, c.lon)
            next != null -> (Geo.bearing(c.lat, c.lon, next.lat, next.lon) + 180) % 360
            else -> null
        }
    }

    /** True when (lat, lon) is inside point [i]'s FAI sector (90°, radius = the point's radius). */
    fun inSector(i: Int, lat: Double, lon: Double): Boolean {
        val tp = points[i]
        val axis = sectorAxis(i) ?: return false
        if (Geo.distance(tp.waypoint.lat, tp.waypoint.lon, lat, lon) > tp.radius) return false
        return abs(Geo.angleDiff(Geo.bearing(tp.waypoint.lat, tp.waypoint.lon, lat, lon), axis)) <= 45.0
    }

    val essIndex: Int get() = points.indexOfFirst { it.type == TpType.ESS }.let { if (it < 0) points.lastIndex else it }
    val goalIndex: Int get() = points.lastIndex

    /** Optimised task distance (metres) from the first point through all cylinders to goal. */
    fun optimizedDistance(): Double {
        val route = TaskGeometry.optimize(this, startLat = null, startLon = null, fromIndex = 0)
        return TaskGeometry.length(route)
    }
}

/** Shortest route touching each cylinder edge (the "optimised" route every comp instrument shows). */
object TaskGeometry {
    data class P(val lat: Double, val lon: Double)

    /**
     * @param startLat/startLon pilot position (route starts there) or null to start at point [fromIndex]'s centre.
     * @return the optimised touch points for points [fromIndex]..goal (pilot position not included).
     */
    fun optimize(task: Task, startLat: Double?, startLon: Double?, fromIndex: Int): List<P> {
        val pts = task.points.subList(fromIndex.coerceIn(0, task.points.size), task.points.size)
        if (pts.isEmpty()) return emptyList()
        val start = if (startLat != null && startLon != null) P(startLat, startLon) else null
        val route = pts.map { P(it.waypoint.lat, it.waypoint.lon) }.toMutableList()
        val lastIsLine = task.goalType == GoalType.LINE

        for (pass in 0 until 12) {
            for (i in route.indices) {
                val tp = pts[i]
                // With no pilot position, the first point is the route origin (its centre)
                if (start == null && i == 0) continue
                val prev = if (i == 0) start!! else route[i - 1]
                val next = route.getOrNull(i + 1)
                route[i] = if (i == route.lastIndex && lastIsLine && pts.size >= 2) {
                    closestOnGoalLine(tp, task.goalLineFrom(), prev)
                } else if (tp.shape == TpShape.SECTOR) P(tp.waypoint.lat, tp.waypoint.lon) // FAI: via the vertex
                else bestPointOnCircle(tp, prev, next)
            }
        }
        return route
    }

    fun length(route: List<P>, startLat: Double? = null, startLon: Double? = null): Double {
        var d = 0.0
        var prev: P? = if (startLat != null && startLon != null) P(startLat, startLon) else null
        for (p in route) {
            prev?.let { d += Geo.distance(it.lat, it.lon, p.lat, p.lon) }
            prev = p
        }
        return d
    }

    /** Point on the cylinder edge minimising |prev-X| + |X-next| (or just |prev-X| for the last point). */
    private fun bestPointOnCircle(tp: TaskPoint, prev: P, next: P?): P {
        val c = tp.waypoint
        if (tp.radius <= 1.0) return P(c.lat, c.lon)
        fun pointAt(angle: Double): P {
            val e = tp.radius * sin(angle); val n = tp.radius * cos(angle)
            return P(c.lat + KMath.toDegrees(n / Geo.EARTH_RADIUS_M),
                c.lon + KMath.toDegrees(e / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(c.lat)))))
        }
        fun cost(a: Double): Double {
            val x = pointAt(a)
            return Geo.distance(prev.lat, prev.lon, x.lat, x.lon) +
                (next?.let { Geo.distance(x.lat, x.lon, it.lat, it.lon) } ?: 0.0)
        }
        // Coarse scan then golden-section refinement around the best sample
        var best = 0.0; var bestC = Double.MAX_VALUE
        val steps = 72
        for (k in 0 until steps) {
            val a = 2 * PI * k / steps
            val cc = cost(a)
            if (cc < bestC) { bestC = cc; best = a }
        }
        var lo = best - 2 * PI / steps; var hi = best + 2 * PI / steps
        val g = 0.6180339887
        repeat(30) {
            val a1 = hi - g * (hi - lo); val a2 = lo + g * (hi - lo)
            if (cost(a1) < cost(a2)) hi = a2 else lo = a1
        }
        return pointAt((lo + hi) / 2)
    }

    /** Goal line: perpendicular to the last leg, total length = 2 × radius, centred on the goal. */
    private fun closestOnGoalLine(goal: TaskPoint, before: Waypoint, from: P): P {
        val g = goal.waypoint
        val legBearing = KMath.toRadians(Geo.bearing(before.lat, before.lon, g.lat, g.lon))
        // unit vector along the line (perpendicular to the leg), in (east, north)
        val ue = cos(legBearing); val un = -sin(legBearing)
        val (fe, fn) = Geo.offsetMeters(g.lat, g.lon, from.lat, from.lon)
        val t = (fe * ue + fn * un).coerceIn(-goal.radius, goal.radius)
        val e = t * ue; val n = t * un
        return P(g.lat + KMath.toDegrees(n / Geo.EARTH_RADIUS_M),
            g.lon + KMath.toDegrees(e / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(g.lat)))))
    }
}

/** Live task progress shown on the flying screen. */
data class TaskState(
    val active: Boolean = false,
    val nextIndex: Int = 0,
    val nextName: String = "",
    val nextType: TpType = TpType.TURNPOINT,
    /** Distance to the optimised touch point of the next cylinder (what the pilot must still fly). */
    val distanceToNext: Double = 0.0,
    val bearingToNext: Double = 0.0,
    val distanceToGoal: Double = 0.0,
    /** Optimised task distance (takeoff/start → goal), metres. */
    val taskDistance: Double = 0.0,
    /** Glide ratio needed to reach goal at goal elevation, null when not reachable/meaningful. */
    val requiredGlideGoal: Double? = null,
    val requiredGlideNext: Double? = null,
    /** Seconds until the next start gate opens (negative = open), null when not applicable. */
    val startCountdown: Int? = null,
    val started: Boolean = false,
    /** The task has a start (SSS). Without one it counts from takeoff: there's nothing to cross first. */
    val hasStart: Boolean = true,
    val startTimeMs: Long? = null,
    /** When you actually crossed the start line (for the "TASK STARTED" message). */
    val startCrossedMs: Long? = null,
    val essReached: Boolean = false,
    val goalReached: Boolean = false,
    val speedSectionSeconds: Long? = null,
    /** Optimised route from the pilot onwards, for drawing on the map. */
    val route: List<TaskGeometry.P> = emptyList(),
    /** Index of the point that was just tagged (for an audio/visual cue), cleared next fix. */
    val justTagged: Int? = null,
    /** Points skipped by hand (navigation only: the IGC is scored as flown). */
    val skipped: Set<Int> = emptySet(),
    /** You're inside a later turnpoint's cylinder while the target is still an earlier one: its index (offer ⏭). */
    val suggestSkipTo: Int? = null,
    /** Index of the point "Back" would return to, null when there's none. */
    val backTo: Int? = null,
)

/**
 * Follows a task in flight: start detection with gates, tagging cylinders by crossing their edge,
 * ESS/goal, and distances along the optimised route.
 *
 * Tagging rule (like XCTrack): a point counts when you cross its edge. If you were outside when it
 * became your target you tag it by entering, if you were inside you tag it by leaving.
 */
class TaskNavigator(val task: Task) {
    private var next = firstTarget()
    private var insideWhenTargeted: Boolean? = null
    private var started = false
    private var startTimeMs: Long? = null
    private var startCrossedMs: Long? = null
    private var essTimeMs: Long? = null
    private var goalReached = false
    private var lastAlong: Double? = null
    private var lastInsideSss: Boolean? = null

    /** Optimised task length, computed once. */
    val taskDistance: Double by lazy { task.optimizedDistance() }

    private fun firstTarget() = if (task.points.firstOrNull()?.type == TpType.TAKEOFF) 1 else 0

    private val skipped = mutableSetOf<Int>()   // reported in ascending order (see the snapshot below)
    private var startSkipped = false

    /**
     * Skip the target by hand (navigation only), on to [to] (default: the point after it), every point before that
     * counted as skipped. Skipping the start counts you as started now. Goal can't be skipped. Returns the first point
     * skipped (on the way to takeoff: the takeoff, now no longer the target), or null when nothing was skipped.
     */
    fun skip(nowMs: Long, to: Int? = null): Int? {
        if (task.points.size < 2 || goalReached) return null
        if (task.points.firstOrNull()?.type == TpType.TAKEOFF && !reachedTakeoff && !started && next == firstTarget()) {
            reachedTakeoff = true
            if (to == null) return 0
        }
        val dest = (to ?: (next + 1)).coerceAtMost(task.goalIndex)
        if (dest <= next) return null
        val first = next
        for (k in next until dest) {
            skipped += k
            // skipping the start: counted as started now, quietly (no "TASK STARTED"), and crossing the start
            // cylinder later doesn't restart it (it was skipped because it was wrong or out of reach)
            if (k == task.sssIndex && !started) { started = true; startSkipped = true; startTimeMs = nowMs; startCrossedMs = null }
        }
        next = dest; insideWhenTargeted = null; lastAlong = null
        return first
    }

    /** Back to the point before the target (undoing a skip or a wrong tag). Returns it, or null when there's none. */
    fun back(): Int? {
        if (goalReached) { goalReached = false; insideWhenTargeted = null; return next }
        if (next <= firstTarget()) return null
        next--
        skipped.remove(next)
        if (next == task.sssIndex && startSkipped) { started = false; startSkipped = false; startTimeMs = null; startCrossedMs = null }
        if (essTimeMs != null && next <= task.essIndex) essTimeMs = null
        insideWhenTargeted = null; lastAlong = null
        return next
    }

    fun onFix(fix: Fix, altitude: Double): TaskState {
        if (task.points.size < 2) return TaskState()
        var tagged: Int? = null
        val secOfDay = ((fix.timeMs / 1000) % 86_400).toInt()
        val sss = task.sssIndex

        // ---- Start: crossing the SSS cylinder in the required direction after a gate opened
        if (sss >= 0 && !startSkipped && (next == sss || (started && next == sss + 1 && !hasTaggedAfterStart))) {
            val sp = task.points[sss]
            val inside = dist(fix, sp) <= sp.radius
            val prevInside = lastInsideSss
            lastInsideSss = inside
            val gateOpen = task.startGates.isEmpty() || secOfDay >= task.startGates.first()
            val crossed = prevInside != null && when (task.sssDirection) {
                SssDirection.EXIT -> prevInside && !inside
                SssDirection.ENTER -> !prevInside && inside
            }
            if (crossed && gateOpen) {
                started = true
                startCrossedMs = fix.timeMs
                startTimeMs = if (task.sssType == SssType.RACE && task.startGates.isNotEmpty()) {
                    val gate = task.startGates.lastOrNull { it <= secOfDay } ?: task.startGates.first()
                    fix.timeMs - (secOfDay - gate) * 1000L
                } else fix.timeMs
                if (next == sss) { next = sss + 1; insideWhenTargeted = null; tagged = sss }
            }
        }

        // ---- Normal turnpoints, ESS and goal
        if (next != sss && next <= task.goalIndex && !goalReached) {
            val tp = task.points[next]
            val isGoalLine = next == task.goalIndex && task.goalType == GoalType.LINE
            val reached = if (isGoalLine) crossedGoalLine(fix)
                else if (tp.shape == TpShape.SECTOR) task.inSector(next, fix.lat, fix.lon)
                else {
                val inside = dist(fix, tp) <= tp.radius
                val wasInside = insideWhenTargeted ?: inside.also { insideWhenTargeted = it }
                inside != wasInside
            }
            if (reached) {
                tagged = next
                if (started) hasTaggedAfterStart = true
                if (next == task.essIndex && essTimeMs == null) essTimeMs = fix.timeMs
                if (next == task.goalIndex) goalReached = true
                else { next++; insideWhenTargeted = null; lastAlong = null }
            }
        }

        // ---- Getting to launch: until you've been inside the takeoff (or start) cylinder, before the start,
        // navigate to takeoff so the line from you joins the task instead of jumping to the start.
        // Display only: takeoff is never a point you must tag.
        val hasTakeoff = task.points.firstOrNull()?.type == TpType.TAKEOFF
        if (hasTakeoff && !reachedTakeoff) {
            val inTakeoff = dist(fix, task.points[0]) <= task.points[0].radius
            // being in the start cylinder counts too: you're on site (or already flying near the start)
            val inStart = sss >= 0 && dist(fix, task.points[sss]) <= task.points[sss].radius
            if (inTakeoff || inStart) reachedTakeoff = true
        }
        val toTakeoff = hasTakeoff && !reachedTakeoff && !started && next == firstTarget()

        // ---- Inside a later turnpoint's cylinder while still aimed at an earlier one (a missed tag): offer ⏭ to it
        var suggest: Int? = null
        if (!goalReached && next != sss && (started || sss < 0) && next < task.goalIndex) {
            val cur = task.points[next]
            val inCur = cur.shape != TpShape.SECTOR && dist(fix, cur) <= cur.radius
            if (!inCur) for (j in next + 1 until task.goalIndex) {
                val p = task.points[j]
                if (p.shape != TpShape.SECTOR && dist(fix, p) <= p.radius) { suggest = j; break }
            }
        }

        // ---- Distances along the optimised route from the pilot
        val target = if (toTakeoff) 0 else next.coerceAtMost(task.goalIndex)
        val route = TaskGeometry.optimize(task, fix.lat, fix.lon, target)
        val first = route.firstOrNull()
        val toNext = first?.let { Geo.distance(fix.lat, fix.lon, it.lat, it.lon) } ?: 0.0
        val toGoal = if (goalReached) 0.0 else TaskGeometry.length(route, fix.lat, fix.lon)
        val goalElev = task.points.last().waypoint.elevation
        val nextElev = task.points[target].waypoint.elevation
        val countdown = if (!started && task.startGates.isNotEmpty()) {
            val upcoming = task.startGates.firstOrNull { it > secOfDay }
            (upcoming ?: task.startGates.last()) - secOfDay
        } else null

        return TaskState(
            active = true,
            nextIndex = target,
            nextName = task.points[target].waypoint.name,
            nextType = if (target == task.goalIndex) TpType.GOAL else task.points[target].type,
            distanceToNext = toNext,
            bearingToNext = first?.let { Geo.bearing(fix.lat, fix.lon, it.lat, it.lon) } ?: 0.0,
            distanceToGoal = toGoal,
            taskDistance = taskDistance,
            requiredGlideGoal = glide(toGoal, altitude - goalElev),
            requiredGlideNext = glide(toNext, altitude - nextElev),
            startCountdown = countdown,
            started = started,
            hasStart = sss >= 0,
            startTimeMs = startTimeMs,
            startCrossedMs = startCrossedMs,
            essReached = essTimeMs != null,
            goalReached = goalReached,
            speedSectionSeconds = startTimeMs?.let { st -> ((essTimeMs ?: fix.timeMs) - st) / 1000 },
            route = route,
            justTagged = tagged,
            skipped = skipped.sorted().toSet(),
            suggestSkipTo = suggest,
            backTo = if (goalReached) task.goalIndex else if (next > firstTarget()) next - 1 else null,
        )
    }

    private var hasTaggedAfterStart = false
    private var reachedTakeoff = false

    private fun glide(dist: Double, height: Double): Double? =
        if (dist < 50) null else if (height <= 1) 99.0 else (dist / height).coerceAtMost(99.0)

    private fun dist(fix: Fix, tp: TaskPoint) = Geo.distance(fix.lat, fix.lon, tp.waypoint.lat, tp.waypoint.lon)

    /**
     * Goal line reached (S7F 2026 9.2.3.1): entering its control zone from any direction. The zone is
     * the line (with 5 m tolerance on the approach side) plus the semicircle of radius r behind it.
     */
    private fun crossedGoalLine(fix: Fix): Boolean {
        val g = task.points.last()
        val before = task.goalLineFrom()
        val b = KMath.toRadians(Geo.bearing(before.lat, before.lon, g.waypoint.lat, g.waypoint.lon))
        val (fe, fn) = Geo.offsetMeters(g.waypoint.lat, g.waypoint.lon, fix.lat, fix.lon)
        val along = fe * sin(b) + fn * cos(b)          // + beyond the line
        val lateral = abs(fe * cos(b) - fn * sin(b))
        val tol = 5.0
        val inside = (along >= -tol && along <= 0 && lateral <= g.radius) ||
            (along >= 0 && along * along + lateral * lateral <= (g.radius + tol) * (g.radius + tol))
        val wasOutside = lastAlong?.let { it < 0.5 } ?: false   // 1 = inside at the previous fix
        lastAlong = if (inside) 1.0 else 0.0
        return inside && wasOutside
    }
}

/** XCTrack .xctsk (version 1 JSON) – the de-facto task exchange format. */
object Xctsk {
    fun parse(text: String): Task {
        val root = Json.parse(text).obj()
        val tps = root["turnpoints"].arr().map { o ->
            val m = o.obj(); val w = m["waypoint"].obj()
            TaskPoint(
                Waypoint(
                    name = w["name"].str().orEmpty(),
                    lat = w["lat"].dbl() ?: 0.0, lon = w["lon"].dbl() ?: 0.0,
                    elevation = w["altSmoothed"].dbl() ?: 0.0,
                    description = w["description"].str().orEmpty(),
                ),
                type = when (m["type"].str()) { "TAKEOFF" -> TpType.TAKEOFF; "SSS" -> TpType.SSS; "ESS" -> TpType.ESS; else -> TpType.TURNPOINT },
                radius = m["radius"].dbl() ?: 400.0,
                shape = if (m["shape"].str() == "SECTOR") TpShape.SECTOR else TpShape.CYLINDER,
            )
        }
        val sss = root["sss"].obj()
        val goal = root["goal"].obj()
        val takeoff = root["takeoff"].obj()
        return Task(
            points = tps,
            sssType = if (sss["type"].str() == "ELAPSED-TIME") SssType.ELAPSED_TIME else SssType.RACE,
            sssDirection = if (sss["direction"].str() == "ENTER") SssDirection.ENTER else SssDirection.EXIT,
            startGates = sss["timeGates"].arr().mapNotNull { it.str()?.let(::parseTime) },
            goalType = if (goal["type"].str() == "LINE") GoalType.LINE else GoalType.CYLINDER,
            deadline = goal["deadline"].str()?.let(::parseTime),
            takeoffOpen = takeoff["timeOpen"].str()?.let(::parseTime),
            takeoffClose = takeoff["timeClose"].str()?.let(::parseTime),
        )
    }

    fun write(task: Task): String {
        val root = LinkedHashMap<String, Any?>()
        root["taskType"] = "CLASSIC"
        root["version"] = 1
        root["earthModel"] = "WGS84"
        root["turnpoints"] = task.points.mapIndexed { i, tp ->
            LinkedHashMap<String, Any?>().apply {
                when {
                    tp.type == TpType.TAKEOFF -> put("type", "TAKEOFF")
                    tp.type == TpType.SSS -> put("type", "SSS")
                    tp.type == TpType.ESS && i != task.goalIndex -> put("type", "ESS")
                }
                put("radius", tp.radius.toInt())
                if (tp.shape == TpShape.SECTOR) put("shape", "SECTOR") // SkyNav extension; others ignore it
                put("waypoint", linkedMapOf(
                    "name" to tp.waypoint.name, "description" to tp.waypoint.description,
                    "lat" to tp.waypoint.lat, "lon" to tp.waypoint.lon,
                    "altSmoothed" to tp.waypoint.elevation.toInt(),
                ))
            }
        }
        if (task.takeoffOpen != null || task.takeoffClose != null) root["takeoff"] = LinkedHashMap<String, Any?>().apply {
            task.takeoffOpen?.let { put("timeOpen", formatTime(it)) }
            task.takeoffClose?.let { put("timeClose", formatTime(it)) }
        }
        if (task.sssIndex >= 0) root["sss"] = linkedMapOf(
            "type" to if (task.sssType == SssType.ELAPSED_TIME) "ELAPSED-TIME" else "RACE",
            "direction" to task.sssDirection.name,
            "timeGates" to task.startGates.map(::formatTime),
        )
        root["goal"] = LinkedHashMap<String, Any?>().apply {
            put("type", task.goalType.name)
            task.deadline?.let { put("deadline", formatTime(it)) }
        }
        return Json.stringify(root)
    }

    /** "12:30:00Z" → seconds of day (UTC). */
    fun parseTime(s: String): Int? {
        val m = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?Z?$""").find(s.trim()) ?: return null
        return m.groupValues[1].toInt() * 3600 + m.groupValues[2].toInt() * 60 + (m.groupValues[3].toIntOrNull() ?: 0)
    }

    fun formatTime(sec: Int) = "%02d:%02d:%02dZ".fmt(sec / 3600, (sec % 3600) / 60, sec % 60)
}

package com.skynav.core

/** The Task screen's edits (Android's TaskScreen), as plain functions both apps can call. */
object TaskEdit {
    fun empty(): Task = Task(emptyList())
    /** Adds a waypoint: the first point is the takeoff (400 m), the others turnpoints (1 km), as Android. */
    fun add(t: Task, w: Waypoint): Task {
        val type = if (t.points.isEmpty()) TpType.TAKEOFF else TpType.TURNPOINT
        return t.copy(points = t.points + TaskPoint(w, type, if (type == TpType.TAKEOFF) 400.0 else 1000.0))
    }
    fun setType(t: Task, i: Int, type: TpType): Task = t.copy(points = t.points.toMutableList().also { it[i] = it[i].copy(type = type) })
    fun moveUp(t: Task, i: Int): Task = if (i <= 0) t else t.copy(points = t.points.toMutableList().also { val x = it[i]; it[i] = it[i - 1]; it[i - 1] = x })
    fun moveDown(t: Task, i: Int): Task = if (i >= t.points.lastIndex) t else t.copy(points = t.points.toMutableList().also { val x = it[i]; it[i] = it[i + 1]; it[i + 1] = x })
    fun remove(t: Task, i: Int): Task = t.copy(points = t.points.toMutableList().also { it.removeAt(i) })
    /** Radius and shape: "CYLINDER", "SECTOR" (turnpoints and ESS) or "LINE" (the goal). */
    fun setShape(t: Task, i: Int, radius: Double, shape: String): Task {
        val isGoal = i == t.goalIndex && i > 0
        val pts = t.points.toMutableList().also { it[i] = it[i].copy(radius = radius, shape = if (shape == "SECTOR") TpShape.SECTOR else TpShape.CYLINDER) }
        return t.copy(points = pts, goalType = if (isGoal) (if (shape == "LINE") GoalType.LINE else GoalType.CYLINDER) else t.goalType)
    }
    fun shapeOf(t: Task, i: Int): String = when {
        i == t.goalIndex && i > 0 && t.goalType == GoalType.LINE -> "LINE"
        t.points.getOrNull(i)?.shape == TpShape.SECTOR -> "SECTOR"
        else -> "CYLINDER"
    }
    fun canSector(t: Task, i: Int): Boolean = !(i == t.goalIndex && i > 0) && i > 0 && t.points.getOrNull(i)?.type in setOf(TpType.TURNPOINT, TpType.ESS)
    fun setExit(t: Task, exit: Boolean): Task = t.copy(sssDirection = if (exit) SssDirection.EXIT else SssDirection.ENTER)
    /** Start gate / deadline in UTC seconds of the day, or -1 to clear. */
    fun setStartGate(t: Task, utcSec: Int): Task = t.copy(startGates = if (utcSec < 0) emptyList() else listOf(utcSec))
    fun startGate(t: Task): Int = t.startGates.firstOrNull() ?: -1
    fun setGoalLine(t: Task, line: Boolean): Task = t.copy(goalType = if (line) GoalType.LINE else GoalType.CYLINDER)
    fun setDeadline(t: Task, utcSec: Int): Task = t.copy(deadline = if (utcSec < 0) null else utcSec)
    fun deadline(t: Task): Int = t.deadline ?: -1
    /** The point's label in the list: GOAL, TAKEOFF, TP, SSS, ESS. */
    fun label(t: Task, i: Int): String = if (i == t.points.lastIndex && t.points.size > 1) "GOAL" else t.points[i].type.name.replace("TURNPOINT", "TP")
    fun detail(t: Task, i: Int): String {
        val tp = t.points[i]
        val isGoal = i == t.points.lastIndex && t.points.size > 1
        return when {
            isGoal && t.goalType == GoalType.LINE -> "Line ${(tp.radius * 2).toInt()} m"
            tp.shape == TpShape.SECTOR -> "Sector 90° · r ${tp.radius.toInt()} m"
            else -> "Cylinder · r ${tp.radius.toInt()} m"
        } + " · ${tp.waypoint.elevation.toInt()} m  ✎"
    }
    fun types(): List<TpType> = listOf(TpType.TAKEOFF, TpType.TURNPOINT, TpType.SSS, TpType.ESS)
    fun isExit(t: Task): Boolean = t.sssDirection == SssDirection.EXIT
    fun isGoalLine(t: Task): Boolean = t.goalType == GoalType.LINE
}

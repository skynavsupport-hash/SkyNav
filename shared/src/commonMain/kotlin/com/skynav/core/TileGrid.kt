package com.skynav.core

/**
 * Layout helpers for the instrument-tile editor, on the edit grid (columns across, rows down).
 * A tile is a block of whole cells: [col], [row] = top-left cell, [cols] × [rows] = size.
 */
data class GridBlock(val col: Int, val row: Int, val cols: Int, val rows: Int) {
    val right get() = col + cols
    val bottom get() = row + rows
}

object TileGrid {
    const val MIN = 2

    private fun overlapsRows(a: GridBlock, b: GridBlock) = a.row < b.bottom && b.row < a.bottom
    private fun overlapsCols(a: GridBlock, b: GridBlock) = a.col < b.right && b.col < a.right

    /** Every tile on the page gets the selected tile's size; each keeps its top-left corner (moved in if it would run off). */
    fun matchSize(t: List<GridBlock>, sel: Int, cols: Int, rows: Int): List<GridBlock> {
        val s = t[sel]
        return t.map { it.copy(cols = s.cols, rows = s.rows, col = it.col.coerceAtMost(cols - s.cols), row = it.row.coerceAtMost(rows - s.rows)) }
    }

    /** Stretch the selected tile right up to the next tile beside it (same rows), or the screen edge. */
    fun stretchRight(t: List<GridBlock>, sel: Int, cols: Int): List<GridBlock> {
        val s = t[sel]
        val limit = t.filterIndexed { i, o -> i != sel && overlapsRows(o, s) && o.col >= s.right }.minOfOrNull { it.col } ?: cols
        return t.mapIndexed { i, o -> if (i == sel) o.copy(cols = (limit - s.col).coerceAtLeast(s.cols)) else o }
    }

    /** Stretch the selected tile down to the next tile below it (same columns), or the bottom edge. */
    fun stretchDown(t: List<GridBlock>, sel: Int, rows: Int): List<GridBlock> {
        val s = t[sel]
        val limit = t.filterIndexed { i, o -> i != sel && overlapsCols(o, s) && o.row >= s.bottom }.minOfOrNull { it.row } ?: rows
        return t.mapIndexed { i, o -> if (i == sel) o.copy(rows = (limit - s.row).coerceAtLeast(s.rows)) else o }
    }

    /**
     * Spread the row: the tiles whose top is on the selected tile's row share the full width in equal widths,
     * left to right in their current order (when it doesn't divide evenly, the left ones get one column more).
     */
    fun spreadRow(t: List<GridBlock>, sel: Int, cols: Int): List<GridBlock> {
        val r = t[sel].row
        val members = t.indices.filter { t[it].row == r }.sortedBy { t[it].col }
        val n = members.size
        if (cols / n < MIN) return t
        val base = cols / n; val extra = cols % n
        val out = t.toMutableList(); var c = 0
        members.forEachIndexed { k, i -> val w = base + if (k < extra) 1 else 0; out[i] = t[i].copy(col = c, cols = w); c += w }
        return out
    }

    /**
     * Spread the column: the tiles whose left edge is on the selected tile's column share the height they
     * span together (top of the highest to bottom of the lowest) in equal heights, top to bottom.
     */
    fun spreadColumn(t: List<GridBlock>, sel: Int): List<GridBlock> {
        val c = t[sel].col
        val members = t.indices.filter { t[it].col == c }.sortedBy { t[it].row }
        if (members.size < 2) return t
        val top = members.minOf { t[it].row }; val span = members.maxOf { t[it].bottom } - top
        val n = members.size
        if (span / n < MIN) return t
        val base = span / n; val extra = span % n
        val out = t.toMutableList(); var r = top
        members.forEachIndexed { k, i -> val h = base + if (k < extra) 1 else 0; out[i] = t[i].copy(row = r, rows = h); r += h }
        return out
    }
}

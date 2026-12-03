package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TileGridTest {
    private val g = { c: Int, r: Int, w: Int, h: Int -> GridBlock(c, r, w, h) }

    @Test fun matchSizeKeepsCornersAndStaysOnGrid() {
        val t = listOf(g(0, 30, 3, 4), g(9, 30, 2, 2), g(6, 36, 3, 3))
        val m = TileGrid.matchSize(t, 0, 12, 40)
        assertEquals(listOf(g(0, 30, 3, 4), g(9, 30, 3, 4), g(6, 36, 3, 4)), m)
        assertEquals(g(10, 36, 2, 4), TileGrid.matchSize(listOf(g(0, 0, 2, 4), g(11, 38, 1, 1)), 0, 12, 40)[1])
    }

    @Test fun stretchStopsAtNeighbourOrEdge() {
        val t = listOf(g(0, 30, 3, 4), g(8, 31, 4, 4), g(4, 20, 2, 2))
        assertEquals(g(0, 30, 8, 4), TileGrid.stretchRight(t, 0, 12)[0])      // up to the tile at col 8 (rows overlap)
        assertEquals(g(8, 31, 4, 9), TileGrid.stretchDown(t, 1, 40)[1])       // nothing below: to the bottom
        assertEquals(g(4, 20, 2, 20), TileGrid.stretchDown(t, 2, 40)[2])      // col 4-5: no tile below overlaps
    }

    @Test fun spreadRowShareWidthEqually() {
        val t = listOf(g(5, 30, 2, 4), g(0, 30, 3, 4), g(9, 30, 2, 4), g(0, 35, 6, 4))
        val s = TileGrid.spreadRow(t, 0, 12)
        assertEquals(g(0, 30, 4, 4), s[1]); assertEquals(g(4, 30, 4, 4), s[0]); assertEquals(g(8, 30, 4, 4), s[2])
        assertEquals(g(0, 35, 6, 4), s[3])   // other row untouched
        val five = (0 until 5).map { g(it * 2, 0, 2, 3) }
        assertEquals(listOf(3, 3, 2, 2, 2), TileGrid.spreadRow(five, 0, 12).map { it.cols })
    }

    @Test fun spreadColumnShareHeightEqually() {
        val t = listOf(g(0, 26, 4, 3), g(0, 30, 4, 6), g(0, 37, 4, 3))
        val s = TileGrid.spreadColumn(t, 1)
        assertEquals(listOf(g(0, 26, 4, 5), g(0, 31, 4, 5), g(0, 36, 4, 4)), s)
    }
}

package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastCheckTest {
    @Test fun highestPointAndAverages() {
        val t = IgcTrack("p", "g", listOf(
            IgcPoint(1000, 18.7, 73.4, 900, 950), IgcPoint(2000, 18.71, 73.41, 1700, 1820), IgcPoint(3000, 18.72, 73.42, 1500, 1600)))
        val h = ForecastCheck.highest(t)!!
        assertEquals(2000L, h.timeMs); assertEquals(18.71, h.lat, 1e-9)
        // no GPS height: pressure height decides
        assertEquals(3000L, ForecastCheck.highest(IgcTrack("p", "g", listOf(IgcPoint(1000, 0.0, 0.0, 900, 0), IgcPoint(3000, 0.0, 0.0, 1200, 0))))!!.timeMs)
        val s = ForecastCheck.stats(listOf(100.0, -50.0, null, 250.0))!!
        assertEquals(3, s.n); assertEquals(100.0, s.mean, 1e-9); assertEquals(400.0 / 3, s.meanAbs, 1e-9)
        assertNull(ForecastCheck.stats(listOf(null)))
    }
}

package com.skynav.core

import org.junit.Assert.assertTrue
import org.junit.Test

/** The RealTime simulator flying a task: it glides in once it's high enough and lands at the goal, not kilometres
 *  past it (Dec 2026: it climbed on, then glided on after the goal and came down on a hillside). */
class SimTaskTest {
    @Test fun landsAtTheGoal() {
        val lat0 = 18.76; val lon0 = 73.50
        val goal = Triple(18.76 + 0.09, 73.50 + 0.05, 400.0)          // ~11 km NNE
        val sim = ThermalSim(lat0, lon0, 1200.0, tour = true, ground0 = 600.0, route = listOf(goal))
        var s = sim.step(0.1)
        var steps = 0; var maxAltOnLastLeg = 0.0
        while (!sim.landed && steps < 40 * 60 * 10) { s = sim.step(0.1); sim.glideAhead(0.3); steps++; if (!sim.landing) maxAltOnLastLeg = maxOf(maxAltOnLastLeg, s.altitude) }
        assertTrue("landed", sim.landed)
        assertTrue("went on final glide", sim.finalGlide)
        val d = Geo.distance(s.lat, s.lon, goal.first, goal.second)
        assertTrue("landed ${d.toInt()} m from the goal", d < 1500)
    }
}

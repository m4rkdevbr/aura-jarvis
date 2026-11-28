package app.dzz.copilot.ui

import app.dzz.copilot.voice.AuraPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbMotionTest {
    @Test fun offIsFrozenAndOtherPhasesStayWellBelowDisplayRate() {
        assertEquals(0, OrbMotion.fps(AuraPhase.Off))
        AuraPhase.entries.forEach { assertTrue(OrbMotion.fps(it) <= 30) }
    }

    @Test fun breathGoesFromRestToPeakAndBack() {
        val period = OrbMotion.periodMs(AuraPhase.Listening)
        assertEquals(0.94f, OrbMotion.breath(0, period, AuraPhase.Listening), 1e-4f)
        assertEquals(1.04f, OrbMotion.breath(period.toLong(), period, AuraPhase.Listening), 1e-4f)
        assertEquals(0.94f, OrbMotion.breath(period * 2L, period, AuraPhase.Listening), 1e-4f)
        assertEquals(0.96f, OrbMotion.breath(4_000, 4_000, AuraPhase.Off), 1e-4f)
        (0L..10_000L step 37).forEach {
            val b = OrbMotion.breath(it, period, AuraPhase.Listening)
            assertTrue(b in 0.94f..1.04f)
        }
    }

    @Test fun spinMakesOneTurnPerFourPeriods() {
        assertEquals(0f, OrbMotion.spin(0, 1_000), 1e-4f)
        assertEquals(180f, OrbMotion.spin(2_000, 1_000), 1e-4f)
        assertEquals(0f, OrbMotion.spin(4_000, 1_000), 1e-4f)
    }
}

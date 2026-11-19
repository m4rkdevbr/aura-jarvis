package app.dzz.copilot.ui.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudMathTest {
    @Test fun cpuPercentMatchesTopScale() {
        assertEquals(50f, HudMath.cpuPercent(1_000, 2_000)!!, 1e-3f)
        assertEquals(150f, HudMath.cpuPercent(3_000, 2_000)!!, 1e-3f) // more than one core
        assertNull(HudMath.cpuPercent(10, 0))
        assertNull(HudMath.cpuPercent(-5, 1_000))
    }

    @Test fun pixelShiftStaysSmallAndVisitsEveryPosition() {
        val seen = (0L until 9L).map { HudMath.pixelShift(it) }.toSet()
        assertEquals(9, seen.size)
        (0L until 1_000L).forEach {
            val (dx, dy) = HudMath.pixelShift(it)
            assertTrue(dx in -4..4 && dy in -4..4)
        }
    }

    @Test fun nightIsDimmer() {
        assertTrue(HudMath.dim(3) < HudMath.dim(15))
        assertEquals(1f, HudMath.dim(12))
    }

    @Test fun relativeTimeReadsNaturally() {
        val now = 1_000_000_000L
        assertEquals("agora", HudMath.relative(now + 30_000, now))
        assertEquals("em 25 min", HudMath.relative(now + 25 * 60_000, now))
        assertEquals("em 2h30", HudMath.relative(now + 150 * 60_000, now))
        assertEquals("em 3h", HudMath.relative(now + 180 * 60_000, now))
        assertEquals("há 10 min", HudMath.relative(now - 10 * 60_000, now))
        assertEquals("há 5h", HudMath.relative(now - 300 * 60_000, now))
        assertEquals("há 16d",HudMath.relative(now - 407 * 3_600_000L, now))
        assertEquals("em 3d", HudMath.relative(now + 72 * 3_600_000L, now))
    }

    @Test fun levelsWarnBeforeTheyFail() {
        assertEquals(HudMath.Level.Ok, HudMath.level(0.9f, highIsGood = true))
        assertEquals(HudMath.Level.Bad, HudMath.level(0.1f, highIsGood = true))
        assertEquals(HudMath.Level.Warn, HudMath.level(0.7f, highIsGood = false))
        assertEquals(HudMath.Level.Bad, HudMath.level(0.95f, highIsGood = false))
    }

    @Test fun formatting() {
        assertEquals("1.0 GB", HudMath.gb(1_073_741_824L))
        assertEquals("2h 5min", HudMath.uptime(125 * 60_000L))
        assertEquals("1d 1h", HudMath.uptime(25 * 3_600_000L))
        assertEquals(0.5f, HudMath.fraction(5, 10), 1e-6f)
        assertEquals(0f, HudMath.fraction(5, 0), 1e-6f)
    }
}

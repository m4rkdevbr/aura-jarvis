package app.dzz.copilot.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatencyMeterTest {
    @Test fun measuresFromLastVoiceToFirstReplyAudio() {
        val m = LatencyMeter()
        m.userVoice(1_000)
        m.userVoice(1_400) // still talking
        assertEquals(800L, m.replyAudio(2_200))
        assertNull(m.replyAudio(2_300)) // later chunks of the same reply do not count
        assertEquals(800L, m.stats.value.lastMs)
    }

    @Test fun greetingWithoutUserSpeechIsNotASample() {
        val m = LatencyMeter()
        assertNull(m.replyAudio(500))
        assertEquals(0, m.stats.value.samples)
    }

    @Test fun toolTurnsAreKeptApart() {
        val m = LatencyMeter()
        m.userVoice(0)
        m.toolDone("web_search", 4_000)
        assertNull(m.replyAudio(5_000))
        assertEquals(4_000L, m.stats.value.lastToolMs)
        assertEquals("web_search", m.stats.value.lastTool)
        m.userVoice(10_000)
        assertEquals(700L, m.replyAudio(10_700)) // next plain turn counts again
    }

    @Test fun medianAndP90OverTheWindow() {
        val m = LatencyMeter(window = 10)
        listOf(500L, 600L, 700L, 800L, 900L, 1_000L, 1_100L, 1_200L, 1_300L, 3_000L).forEachIndexed { i, ms ->
            val t = i * 100_000L
            m.userVoice(t)
            m.replyAudio(t + ms)
        }
        assertEquals(900L, m.stats.value.medianMs)
        assertEquals(1_300L, m.stats.value.p90Ms)
        assertEquals(10, m.stats.value.samples)
    }

    @Test fun absurdGapsAreIgnored() {
        val m = LatencyMeter()
        m.userVoice(0)
        assertNull(m.replyAudio(LatencyMeter.MAX_SAMPLE_MS + 1))
    }
}

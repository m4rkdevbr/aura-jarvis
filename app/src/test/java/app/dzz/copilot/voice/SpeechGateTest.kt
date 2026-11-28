package app.dzz.copilot.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    @Test fun steadyRoomNoiseIsNeverSpeech() {
        val gate = SpeechGate()
        // A fan or TV hum at 500 RMS: above the absolute minimum, but it is the floor.
        repeat(500) { assertFalse("frame $it", gate.push(500.0) && it > 50) }
    }

    @Test fun clearSpeechNeedsAFewFramesInARow() {
        val gate = SpeechGate()
        repeat(100) { gate.push(150.0) } // quiet room
        assertFalse(gate.push(2_000.0))
        assertFalse(gate.push(2_000.0))
        assertTrue(gate.push(2_000.0)) // 60 ms of speech
        assertFalse(gate.push(150.0)) // one quiet frame ends it
    }

    @Test fun aSingleClickIsNotSpeech() {
        val gate = SpeechGate()
        repeat(100) { gate.push(150.0) }
        assertFalse(gate.push(5_000.0))
        assertFalse(gate.push(150.0))
        assertFalse(gate.push(150.0))
    }

    @Test fun speechOverANoisyRoomStillCounts() {
        val gate = SpeechGate()
        repeat(300) { gate.push(600.0) } // noisy room learns its floor
        repeat(2) { gate.push(3_000.0) }
        assertTrue(gate.push(3_000.0))
    }
}

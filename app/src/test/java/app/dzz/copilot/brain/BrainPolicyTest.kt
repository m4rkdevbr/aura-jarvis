package app.dzz.copilot.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainPolicyTest {
    @Test fun geminiLeadsAndReservesKeepTheirOrder() {
        val given = listOf("OpenRouter", "Local", "Groq", "Gemini")
        assertEquals(listOf("Gemini", "Groq", "OpenRouter", "Local"), BrainPolicy.ordered(given) { it })
    }

    @Test fun lfmOnlyStartsByItselfInOfflineMode() {
        assertFalse(BrainPolicy.lfmAutoStart(onlyLocal = false))
        assertTrue(BrainPolicy.lfmAutoStart(onlyLocal = true))
    }

    @Test fun roleLabelsMainAndReserve() {
        assertEquals("Gemini (principal)", BrainPolicy.role("Gemini"))
        assertEquals("Groq (reserva)", BrainPolicy.role("Groq"))
        assertEquals("—", BrainPolicy.role(""))
    }

    @Test fun failingProviderIsBenchedAndComesBackAfterSuccess() {
        var clock = 0L
        val bench = ProviderBench { clock }
        bench.failed("Groq")
        assertTrue(bench.benched("Groq"))
        assertEquals(listOf("Gemini"), bench.usable(listOf("Gemini", "Groq")) { it })
        clock += ProviderBench.BASE_MS + 1
        assertFalse(bench.benched("Groq"))
        bench.failed("Groq") // second failure: longer bench
        clock += ProviderBench.BASE_MS + 1
        assertTrue(bench.benched("Groq"))
        bench.succeeded("Groq")
        assertFalse(bench.benched("Groq"))
    }

    @Test fun mainBrainBenchIsShortAndNeverEmptiesTheList() {
        var clock = 0L
        val bench = ProviderBench { clock }
        repeat(10) { bench.failed("Gemini") }
        clock += 60_001
        assertFalse(bench.benched("Gemini"))
        repeat(3) { bench.failed("Gemini"); bench.failed("Groq") }
        assertEquals(listOf("Gemini", "Groq"), bench.usable(listOf("Gemini", "Groq")) { it })
    }
}

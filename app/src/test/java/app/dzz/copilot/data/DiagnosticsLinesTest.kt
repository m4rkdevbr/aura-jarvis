package app.dzz.copilot.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticsLinesTest {
    @Test
    fun firstReadTakesEverything() {
        assertEquals(listOf("a", "b"), Diagnostics.newLines(null, listOf("a", "b")))
    }

    @Test
    fun takesOnlyLinesAfterTheLastSeen() {
        assertEquals(listOf("c", "d"), Diagnostics.newLines("b", listOf("a", "b", "c", "d")))
    }

    @Test
    fun nothingNewWhenLastSeenIsStillLast() {
        assertEquals(emptyList<String>(), Diagnostics.newLines("c", listOf("a", "b", "c")))
    }

    @Test
    fun lastSeenScrolledOutTakesWholeWindow() {
        assertEquals(listOf("x", "y"), Diagnostics.newLines("old", listOf("x", "y")))
    }
}

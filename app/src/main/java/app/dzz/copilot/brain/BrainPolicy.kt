package app.dzz.copilot.brain

/**
 * One main brain, the rest as reserves.
 *
 * Gemini is the main brain (Gemini Live for voice, Gemini Flash for the tool agent). Groq and
 * OpenRouter are cloud reserves, Gemma 4 runs inside the app when there is no cloud, and the LFM3
 * server is the last resort (it no longer starts on its own; see [lfmAutoStart]).
 *
 * A provider that fails is benched for a while ([ProviderBench]) so each question does not wait for
 * the same timeout again; the main brain gets the shortest bench so it comes back first.
 */
object BrainPolicy {
    const val MAIN = "Gemini"
    val CLOUD_ORDER = listOf("Gemini", "Groq", "OpenRouter")

    /** Sorts cloud providers so the main brain is first and reserves follow in a fixed order. */
    fun <T> ordered(providers: List<T>, label: (T) -> String): List<T> =
        providers.sortedBy { p -> CLOUD_ORDER.indexOf(label(p)).let { if (it < 0) CLOUD_ORDER.size else it } }

    /** The LFM3 server costs ~1 GB of RAM: start it by itself only in "everything on the phone" mode. */
    fun lfmAutoStart(onlyLocal: Boolean): Boolean = onlyLocal

    /** Human label for the HUD: main brain or which reserve answered. */
    fun role(provider: String): String = when {
        provider.isBlank() -> "—"
        provider.startsWith(MAIN) -> "$provider (principal)"
        else -> "$provider (reserva)"
    }
}

/**
 * Remembers failures per provider and benches it: 30 s after the first failure, doubling up to 10 min
 * (the main brain at most 1 min). A success clears the record. Thread-safe; time is injected for tests.
 */
class ProviderBench(private val now: () -> Long = { System.currentTimeMillis() }) {
    private val failures = HashMap<String, Int>()
    private val until = HashMap<String, Long>()

    @Synchronized
    fun benched(label: String): Boolean = (until[label] ?: 0L) > now()

    @Synchronized
    fun failed(label: String) {
        val count = (failures[label] ?: 0) + 1
        failures[label] = count
        val cap = if (label.startsWith(BrainPolicy.MAIN)) 60_000L else 600_000L
        val wait = (BASE_MS shl (count - 1).coerceAtMost(5)).coerceAtMost(cap)
        until[label] = now() + wait
    }

    @Synchronized
    fun succeeded(label: String) {
        failures.remove(label)
        until.remove(label)
    }

    /** Providers to try now: the ones not benched; if every one is benched, all of them (never none). */
    fun <T> usable(providers: List<T>, label: (T) -> String): List<T> {
        val open = providers.filterNot { benched(label(it)) }
        return open.ifEmpty { providers }
    }

    companion object {
        const val BASE_MS = 30_000L
    }
}

package app.dzz.copilot.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Latency numbers for the HUD, in milliseconds. */
data class LatencyStats(
    val lastMs: Long? = null,
    val medianMs: Long? = null,
    val p90Ms: Long? = null,
    val samples: Int = 0,
    val lastToolMs: Long? = null,
    val lastTool: String = "",
)

/**
 * Perceived conversation latency: from the user's last voiced frame to the first audio chunk of the
 * reply. It includes the server deciding the user stopped talking, the model thinking and the
 * network — exactly what the user feels. Turns that called a tool are kept apart ([toolDone]) so
 * a 6 s web search does not hide how fast plain conversation is.
 *
 * Feed it from the audio threads; time is injected for tests.
 */
class LatencyMeter(private val window: Int = 30) {
    private val samples = ArrayDeque<Long>()
    private var lastVoiceAt = 0L
    private var waiting = false
    private var toolInTurn = false
    private val _stats = MutableStateFlow(LatencyStats())
    val stats: StateFlow<LatencyStats> = _stats.asStateFlow()

    /** A microphone frame with voice while Aura is silent: the user is (still) talking. */
    @Synchronized
    fun userVoice(atMs: Long) {
        lastVoiceAt = atMs
        waiting = true
        toolInTurn = false
    }

    /** A tool ran during this turn; its reply is not a conversation-latency sample. */
    @Synchronized
    fun toolDone(name: String, ms: Long) {
        toolInTurn = true
        _stats.value = _stats.value.copy(lastToolMs = ms, lastTool = name)
    }

    /** First audio of the reply arrived. Returns the sample recorded, or null. */
    @Synchronized
    fun replyAudio(atMs: Long): Long? {
        if (!waiting) return null
        waiting = false
        val ms = atMs - lastVoiceAt
        if (toolInTurn || ms <= 0 || ms > MAX_SAMPLE_MS) return null
        samples.addLast(ms)
        while (samples.size > window) samples.removeFirst()
        val sorted = samples.sorted()
        _stats.value = _stats.value.copy(
            lastMs = ms,
            medianMs = percentile(sorted, 0.5),
            p90Ms = percentile(sorted, 0.9),
            samples = sorted.size,
        )
        return ms
    }

    @Synchronized
    fun reset() {
        waiting = false
        lastVoiceAt = 0L
        toolInTurn = false
    }

    companion object {
        const val MAX_SAMPLE_MS = 15_000L

        /** Nearest-rank percentile of an ascending list. */
        fun percentile(sorted: List<Long>, p: Double): Long? {
            if (sorted.isEmpty()) return null
            val rank = kotlin.math.ceil(p * sorted.size).toInt().coerceIn(1, sorted.size)
            return sorted[rank - 1]
        }

        /** App-wide meter shown on the HUD. */
        val shared = LatencyMeter()
    }
}

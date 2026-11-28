package app.dzz.copilot.copilot

/**
 * Picks the reserve voice: the Android TTS voice that keeps working without internet.
 *
 * The old choice ranked by quality first, so a "very high quality" network voice could win and then
 * fail exactly when it was needed (no internet, Gemini Live down). Here a voice that is installed
 * and offline always beats one that needs the network; then Brazilian Portuguese, a female voice
 * (Aura's identity) and quality break the tie.
 */
object OfflineVoice {
    data class Candidate(
        val name: String,
        val language: String,
        val country: String,
        val quality: Int,
        val needsNetwork: Boolean,
        val notInstalled: Boolean,
    )

    fun pick(voices: List<Candidate>, isMale: (String) -> Boolean): Candidate? =
        voices.filter { it.language.equals("pt", true) && !isMale(it.name) }.maxByOrNull(::score)

    fun score(v: Candidate): Int {
        var s = 0
        if (!v.needsNetwork && !v.notInstalled) s += 10_000
        if (v.country.equals("BR", true)) s += 1_000
        val n = v.name.lowercase()
        if (n.contains("female") || n.contains("-f") || n.contains("fem")) s += 500
        return s + v.quality
    }

    /** Cloud voice deadline: past this the reply is spoken by the reserve voice instead. */
    const val CLOUD_TIMEOUT_S = 5L
}

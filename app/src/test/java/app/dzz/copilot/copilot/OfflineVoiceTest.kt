package app.dzz.copilot.copilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineVoiceTest {
    private fun v(name: String, quality: Int = 300, net: Boolean = false, missing: Boolean = false, country: String = "BR", lang: String = "pt") =
        OfflineVoice.Candidate(name, lang, country, quality, net, missing)

    private val male: (String) -> Boolean = { it.contains("male") && !it.contains("female") }

    @Test fun installedOfflineVoiceBeatsABetterNetworkVoice() {
        val pick = OfflineVoice.pick(
            listOf(
                v("pt-br-x-afs-network", quality = 500, net = true),
                v("pt-br-x-afs-local", quality = 300),
            ),
            male,
        )
        assertEquals("pt-br-x-afs-local", pick?.name)
    }

    @Test fun notInstalledVoiceDoesNotCountAsOffline() {
        val pick = OfflineVoice.pick(listOf(v("pt-br-a-local", missing = true, quality = 500), v("pt-pt-b-local", country = "PT")), male)
        assertEquals("pt-pt-b-local", pick?.name)
    }

    @Test fun brazilianFemaleWinsAmongOfflineVoices() {
        val pick = OfflineVoice.pick(
            listOf(v("pt-pt-female", country = "PT", quality = 400), v("pt-br-female"), v("pt-br-male", quality = 500)),
            male,
        )
        assertEquals("pt-br-female", pick?.name)
    }

    @Test fun noPortugueseVoiceMeansSystemDefault() {
        assertNull(OfflineVoice.pick(listOf(v("en-us-female", lang = "en", country = "US")), male))
    }
}

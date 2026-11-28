package app.dzz.copilot.projector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectorRulesTest {
    private val installed = ProjectorRules.parsePackages(
        """
        package:com.globo.globotv
        package:com.amazon.amazonvideo.livingroom
        package:com.waxrain.airplaydmr2
        package:org.smarttube.stable
        package:com.android.tv.settings
        package:org.xbmc.kodi
        """.trimIndent(),
    )

    @Test
    fun spokenKeysBecomeKeyCodes() {
        assertEquals("KEYCODE_DPAD_UP", ProjectorRules.keyFor("cima"))
        assertEquals("KEYCODE_DPAD_CENTER", ProjectorRules.keyFor("OK"))
        assertEquals("KEYCODE_HOME", ProjectorRules.keyFor("Início"))
        assertEquals("KEYCODE_MEDIA_PAUSE", ProjectorRules.keyFor("pausa"))
        assertEquals("KEYCODE_MEDIA_PLAY_PAUSE", ProjectorRules.keyFor("play_pause"))
        assertEquals("KEYCODE_MEDIA_REWIND", ProjectorRules.keyFor("voltar vídeo"))
        assertEquals("KEYCODE_BACK", ProjectorRules.keyFor("voltar"))
        assertEquals("KEYCODE_VOLUME_MUTE", ProjectorRules.keyFor("mudo"))
        assertEquals("KEYCODE_ENTER", ProjectorRules.keyFor("keycode_enter"))
        assertNull(ProjectorRules.keyFor("abacaxi"))
    }

    @Test
    fun appNamesPickInstalledPackages() {
        assertEquals("Globoplay" to "com.globo.globotv", ProjectorRules.matchApp("Globo Play", installed))
        assertEquals("Prime Video" to "com.amazon.amazonvideo.livingroom", ProjectorRules.matchApp("prime video", installed))
        assertEquals("SmartTube" to "org.smarttube.stable", ProjectorRules.matchApp("smarttube", installed))
        assertEquals("Espelhar" to "com.waxrain.airplaydmr2", ProjectorRules.matchApp("espelhamento", installed))
        assertEquals("org.xbmc.kodi", ProjectorRules.matchApp("Kodi", installed)?.second)
        assertNull(ProjectorRules.matchApp("netflix", installed))
    }

    @Test
    fun readsProjectorState() {
        assertEquals(true, ProjectorRules.parseAwake("Power Manager State:\n  mWakefulness=Awake\n"))
        assertEquals(false, ProjectorRules.parseAwake("  mWakefulness=Asleep"))
        assertNull(ProjectorRules.parseAwake("nada"))
        assertEquals(
            "com.globo.globotv",
            ProjectorRules.parseFocus("  mCurrentFocus=Window{1a2b u0 com.globo.globotv/com.globo.MainActivity}"),
        )
        assertEquals(7 to 15, ProjectorRules.parseVolume("[V] will get volume\nvolume is 7 in range [0..15]"))
        assertNull(ProjectorRules.parseVolume(""))
    }

    @Test
    fun textIsSafeForTheShell() {
        assertEquals("'cancao%sde%sninar'", ProjectorRules.inputText("canção de ninar"))
        assertEquals("'it'\\''s'", ProjectorRules.inputText("it's"))
        assertEquals("'a;%srm%s-rf'", ProjectorRules.inputText("a; rm -rf"))
        assertNull(ProjectorRules.safeLink("intent://x#Intent;end"))
        assertNull(ProjectorRules.safeLink("https://a.com/x; reboot"))
        assertEquals("https://youtu.be/dQw4w9WgXcQ", ProjectorRules.safeLink(" https://youtu.be/dQw4w9WgXcQ "))
        assertEquals("foto_praia_1.jpg", ProjectorRules.remoteName("foto praia 1.jpg"))
        assertEquals("rm", ProjectorRules.remoteName("'; rm"))
        assertEquals("arquivo", ProjectorRules.remoteName("';?"))
    }

    @Test
    fun findsYoutubeIds() {
        assertEquals("dQw4w9WgXcQ", ProjectorRules.youtubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3"))
        assertEquals("dQw4w9WgXcQ", ProjectorRules.youtubeId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ProjectorRules.youtubeId("https://youtube.com/shorts/dQw4w9WgXcQ"))
        assertNull(ProjectorRules.youtubeId("https://globoplay.globo.com/"))
    }

    @Test
    fun wakeOnLanPacket() {
        val mac = ProjectorRules.parseMac("aa:bb:cc:dd:ee:01")!!
        val p = ProjectorRules.magicPacket(mac)
        assertEquals(102, p.size)
        assertTrue((0 until 6).all { p[it] == 0xff.toByte() })
        assertEquals(0x01.toByte(), p[101])
        assertNull(ProjectorRules.parseMac("00:00:00:00:00:00"))
        assertNull(ProjectorRules.parseMac("nada"))
        assertTrue(ProjectorRules.validHost("192.168.0.84"))
        assertTrue(!ProjectorRules.validHost("1.2.3.4; reboot"))
    }
}

package app.dzz.copilot.projector

import java.text.Normalizer

/** Pure rules for the projector: spoken words to key codes, app names to packages, parsing. */
object ProjectorRules {
    const val DEFAULT_HOST = "192.168.0.84"
    const val DEFAULT_PORT = 5555

    class App(val label: String, val aliases: List<String>, val packages: List<String>)

    /** Apps seen on the projector (projetor-backup-pacotes.txt) and in the PC panel. */
    val APPS = listOf(
        App("SmartTube", listOf("smarttube", "smart tube", "youtube sem anuncio"),
            listOf("org.smarttube.stable", "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv")),
        App("YouTube", listOf("youtube", "you tube"), listOf("com.google.android.youtube.tv", "com.google.android.youtube")),
        App("Globoplay", listOf("globoplay", "globo play", "globo"), listOf("com.globo.globotv")),
        App("Prime Video", listOf("prime video", "prime", "amazon"), listOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod.thirdpartyclient")),
        App("Netflix", listOf("netflix"), listOf("com.netflix.ninja", "com.netflix.mediaclient")),
        App("Disney+", listOf("disney"), listOf("com.disney.disneyplus")),
        App("Max", listOf("hbo", "max"), listOf("com.wbd.stream", "com.hbo.hbonow")),
        App("Spotify", listOf("spotify"), listOf("com.spotify.tv.android", "com.spotify.music")),
        App("VLC", listOf("vlc"), listOf("org.videolan.vlc")),
        App("Espelhar", listOf("espelhar", "espelhamento", "airplay", "espelho"), listOf("com.waxrain.airplaydmr2")),
        App("Miracast", listOf("miracast", "transmitir tela"), listOf("com.droidlogic.miracast")),
        App("IPTV", listOf("iptv", "tv ao vivo", "canais"), listOf("com.global.unitviptv")),
        App("Navegador", listOf("chrome", "navegador", "internet"), listOf("com.android.chrome")),
        App("Arquivos", listOf("arquivos", "gerenciador de arquivos", "pasta"), listOf("com.droidlogic.FileBrower")),
        App("Fotos", listOf("fotos", "imagens", "galeria"), listOf("com.droidlogic.imageplayer")),
        App("Músicas", listOf("musica", "musicas", "player de musica"), listOf("com.droidlogic.musicplayer")),
        App("Downloader", listOf("downloader"), listOf("com.esaba.downloader")),
        App("Loja de apps", listOf("loja", "app store", "play store", "google play"),
            listOf("com.android.vending", "com.overseas.store.appstore", "com.master.tv.market")),
        App("Ajustes", listOf("ajustes", "configuracoes", "configuracao", "settings"), listOf("com.android.tv.settings")),
        App("Correção de imagem", listOf("correcao", "trapezio", "keystone", "foco", "ajuste da imagem"), listOf("com.softwinner.tcorrection")),
    )

    /** Spoken name → Android key code. */
    private val KEYS = linkedMapOf(
        "KEYCODE_DPAD_UP" to listOf("cima", "acima", "sobe", "subir", "up"),
        "KEYCODE_DPAD_DOWN" to listOf("baixo", "abaixo", "desce", "descer", "down"),
        "KEYCODE_DPAD_LEFT" to listOf("esquerda", "left"),
        "KEYCODE_DPAD_RIGHT" to listOf("direita", "right"),
        "KEYCODE_DPAD_CENTER" to listOf("ok", "enter", "confirmar", "selecionar", "centro", "clicar"),
        "KEYCODE_BACK" to listOf("voltar", "back", "retornar"),
        "KEYCODE_HOME" to listOf("inicio", "home", "tela inicial"),
        "KEYCODE_MENU" to listOf("menu", "opcoes"),
        "KEYCODE_MEDIA_PLAY_PAUSE" to listOf("play pause", "play_pause", "playpause", "pausar ou continuar"),
        "KEYCODE_MEDIA_PLAY" to listOf("play", "continuar", "retomar", "tocar"),
        "KEYCODE_MEDIA_PAUSE" to listOf("pause", "pausa", "pausar"),
        "KEYCODE_MEDIA_STOP" to listOf("stop", "parar"),
        "KEYCODE_MEDIA_FAST_FORWARD" to listOf("avancar", "adiantar", "fast forward"),
        "KEYCODE_MEDIA_REWIND" to listOf("retroceder", "voltar video", "rebobinar", "rewind"),
        "KEYCODE_MEDIA_NEXT" to listOf("proximo", "next"),
        "KEYCODE_MEDIA_PREVIOUS" to listOf("anterior", "previous"),
        "KEYCODE_VOLUME_UP" to listOf("volume mais", "vol mais", "aumentar volume", "volume up", "mais volume"),
        "KEYCODE_VOLUME_DOWN" to listOf("volume menos", "vol menos", "baixar volume", "volume down", "menos volume"),
        "KEYCODE_VOLUME_MUTE" to listOf("mudo", "mute", "silenciar"),
        "KEYCODE_POWER" to listOf("power", "liga desliga"),
        "KEYCODE_SETTINGS" to listOf("configuracoes rapidas", "ajustes rapidos"),
        "KEYCODE_SEARCH" to listOf("buscar", "pesquisar", "search"),
        "KEYCODE_DEL" to listOf("apagar", "backspace", "deletar"),
    )

    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9+_ ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** "cima" → KEYCODE_DPAD_UP; also accepts a raw KEYCODE_* or a number. */
    fun keyFor(name: String): String? {
        val raw = name.trim()
        if (raw.uppercase().startsWith("KEYCODE_") && raw.length > 8) return raw.uppercase().replace(Regex("[^A-Z0-9_]"), "")
        if (raw.isNotEmpty() && raw.all { it.isDigit() } && raw.length <= 3) return raw
        val n = normalize(raw).replace('_', ' ')
        if (n.isEmpty()) return null
        KEYS.forEach { (code, words) -> if (words.any { it == n }) return code }
        KEYS.forEach { (code, words) -> if (words.any { it.length > 3 && n.contains(it) }) return code }
        return null
    }

    fun keyNames(): String = "cima, baixo, esquerda, direita, ok, voltar, inicio, menu, play, pausa, play pause, " +
        "parar, avancar, retroceder, proximo, anterior, volume mais, volume menos, mudo, buscar, apagar"

    /** Picks the app the user named among what is installed. Returns (label, package). */
    fun matchApp(query: String, installed: Set<String>): Pair<String, String>? {
        val q = normalize(query)
        if (q.isEmpty()) return null
        if (q in installed) return q to q
        val byAlias = APPS.filter { app -> app.aliases.any { q == it || q.contains(it) } || normalize(app.label) == q }
            .sortedByDescending { app -> app.aliases.filter { q.contains(it) }.maxOfOrNull { it.length } ?: 0 }
        for (app in byAlias) {
            val pkg = app.packages.firstOrNull { it in installed } ?: continue
            return app.label to pkg
        }
        // Fallback: a package whose name contains the spoken word ("kodi" → org.xbmc.kodi).
        val token = q.replace(" ", "")
        if (token.length >= 3) {
            installed.filter { it.lowercase().replace(".", "").contains(token) }
                .minByOrNull { it.length }
                ?.let { return query.trim() to it }
        }
        return null
    }

    fun parsePackages(output: String): Set<String> = output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .filter { it.isNotEmpty() }
        .toSet()

    /** dumpsys power → true awake, false asleep/dozing, null unknown. */
    fun parseAwake(dumpsys: String): Boolean? {
        val m = Regex("mWakefulness=(\\w+)").find(dumpsys) ?: return null
        return m.groupValues[1].equals("Awake", ignoreCase = true)
    }

    /** dumpsys window → package in front ("mCurrentFocus=Window{… u0 com.pkg/.Act}"). */
    fun parseFocus(dumpsys: String): String? {
        val line = dumpsys.lineSequence().firstOrNull { it.contains("mCurrentFocus=") || it.contains("mFocusedApp=") } ?: return null
        return Regex("([a-zA-Z][\\w]*(?:\\.[\\w]+)+)/").find(line)?.groupValues?.get(1)
    }

    /** "volume is 7 in range [0..15]" (cmd media_session volume --get) → (7, 15). */
    fun parseVolume(output: String): Pair<Int, Int>? {
        val m = Regex("volume is (\\d+) in range \\[(\\d+)\\.\\.(\\d+)]").find(output) ?: return null
        return m.groupValues[1].toInt() to m.groupValues[3].toInt()
    }

    fun labelFor(pkg: String?): String? = pkg?.let { p -> APPS.firstOrNull { p in it.packages }?.label ?: p }

    /** Quotes a value for the projector's /system/bin/sh. */
    fun shellQuote(text: String): String = "'" + text.replace("'", "'\\''") + "'"

    /**
     * Text for `input text`: it only types ASCII and uses %s for spaces, so accents are removed
     * ("canção" → "cancao") and the whole thing is shell-quoted.
     */
    fun inputText(text: String): String {
        val ascii = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .filter { it.code in 32..126 }
            .replace("%", "\\%")
            .replace(" ", "%s")
        return shellQuote(ascii)
    }

    /** Only web links and local files can be opened by the tool (no intent: or content tricks). */
    fun safeLink(url: String): String? {
        val u = url.trim()
        if (u.isEmpty() || u.any { it.isWhitespace() }) return null
        val lower = u.lowercase()
        return if (lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("vnd.youtube:")) u else null
    }

    /** Video id from a YouTube link, for the TV app. */
    fun youtubeId(url: String): String? {
        val patterns = listOf(
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("/shorts/([A-Za-z0-9_-]{11})"),
            Regex("/embed/([A-Za-z0-9_-]{11})"),
            Regex("/live/([A-Za-z0-9_-]{11})"),
        )
        return patterns.firstNotNullOfOrNull { it.find(url)?.groupValues?.get(1) }
    }

    /** Safe file name for /sdcard/Download on the projector. */
    fun remoteName(name: String): String {
        val clean = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_', '.')
        return clean.ifEmpty { "arquivo" }.take(80)
    }

    fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/aac"
        "pdf" -> "application/pdf"
        else -> "*/*"
    }

    fun parseMac(text: String): ByteArray? {
        val parts = text.trim().split(':', '-')
        if (parts.size != 6) return null
        return runCatching { ByteArray(6) { parts[it].toInt(16).toByte() } }.getOrNull()
            ?.takeIf { mac -> mac.any { it != 0.toByte() } && mac.any { it != 0xff.toByte() } }
    }

    /** Wake-on-LAN magic packet: 6 × FF then the MAC 16 times. */
    fun magicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6)
        val out = ByteArray(6 + 16 * 6) { 0xff.toByte() }
        for (i in 0 until 16) System.arraycopy(mac, 0, out, 6 + i * 6, 6)
        return out
    }

    fun validHost(host: String): Boolean =
        host.isNotBlank() && host.length <= 253 && Regex("^[A-Za-z0-9.-]+$").matches(host.trim())
}

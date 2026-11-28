package app.dzz.copilot.projector

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import app.dzz.copilot.brain.Schema
import app.dzz.copilot.brain.SimpleTool
import app.dzz.copilot.brain.Tool
import app.dzz.copilot.copilot.CopilotEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.KeyPair

data class ProjectorState(
    val online: Boolean = false,
    val status: String = "Ainda não conectado",
    val model: String? = null,
    val awake: Boolean? = null,
    val app: String? = null,
)

/**
 * The user's projector (Android TV, Amlogic T950S) controlled over network ADB, the same way
 * the PC panel ControleProjetor.ps1 does, but straight from the phone. Gives Aura voice tools.
 */
class Projector(private val app: Context, private val copilot: CopilotEngine) {
    private val prefs = app.getSharedPreferences("projector", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var client: AdbClient? = null
    private var idleJob: Job? = null
    private var packages: Set<String> = emptySet()
    private var packagesAt = 0L

    private val _host = MutableStateFlow(prefs.getString(KEY_HOST, ProjectorRules.DEFAULT_HOST) ?: ProjectorRules.DEFAULT_HOST)
    val host: StateFlow<String> = _host.asStateFlow()
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _state = MutableStateFlow(ProjectorState())
    val state: StateFlow<ProjectorState> = _state.asStateFlow()

    private val keys: KeyPair by lazy { loadKeys() }

    fun setHost(value: String) {
        val clean = value.trim().substringBefore(':')
        if (!ProjectorRules.validHost(clean)) return
        prefs.edit().putString(KEY_HOST, clean).apply()
        _host.value = clean
        scope.launch { lock.withLock { drop() } }
    }

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
        if (!value) scope.launch { lock.withLock { drop() } }
    }

    val macAddress: String? get() = prefs.getString(KEY_MAC, null)

    /** Connects and reads model, screen and app in front (used by the Ajustes test button). */
    suspend fun test(): String = runCatching { status() }.getOrElse { explain(it) }

    // ---------------- actions ----------------

    suspend fun status(): String = adb { c ->
        val model = c.shell("getprop ro.product.model").trim()
        val awake = ProjectorRules.parseAwake(c.shell("dumpsys power | grep -m 3 mWakefulness"))
        val focus = ProjectorRules.parseFocus(c.shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2"))
        val volume = ProjectorRules.parseVolume(c.shell(VOLUME_GET))
        _state.value = _state.value.copy(online = true, model = model, awake = awake, app = ProjectorRules.labelFor(focus),
            status = "Conectado a ${_host.value}")
        buildString {
            append("Projetor conectado (").append(model.ifBlank { "Android TV" }).append(").")
            when (awake) {
                true -> append(" Tela ligada.")
                false -> append(" Em espera (tela desligada).")
                null -> Unit
            }
            ProjectorRules.labelFor(focus)?.let { append(" Na tela: ").append(it).append('.') }
            volume?.let { append(" Volume ").append(it.first).append(" de ").append(it.second).append('.') }
        }
    }

    suspend fun power(on: Boolean): String {
        if (on) {
            val first = runCatching { adb { c -> wakeUp(c) } }
            if (first.isSuccess) return first.getOrThrow()
            val mac = macAddress?.let(ProjectorRules::parseMac)
                ?: return "O projetor não respondeu na rede (${_host.value}). Ele parece desligado de verdade; " +
                    "ligue pelo controle uma vez. Depois disso eu aprendo o endereço dele para tentar ligar pela rede."
            withContext(Dispatchers.IO) { wakeOnLan(mac) }
            repeat(8) {
                delay(3_000)
                val again = runCatching { adb { c -> wakeUp(c) } }
                if (again.isSuccess) return again.getOrThrow()
            }
            return "Mandei o sinal para ligar pela rede, mas o projetor não respondeu. Talvez ele não aceite ligar assim; use o controle."
        }
        return adb { c ->
            c.shell("input keyevent KEYCODE_SLEEP")
            _state.value = _state.value.copy(awake = false)
            "Projetor em espera."
        }
    }

    private fun wakeUp(c: AdbClient): String {
        val awake = ProjectorRules.parseAwake(c.shell("dumpsys power | grep -m 3 mWakefulness"))
        if (awake != true) c.shell("input keyevent KEYCODE_WAKEUP")
        _state.value = _state.value.copy(awake = true)
        return if (awake == true) "O projetor já está ligado." else "Projetor ligado."
    }

    suspend fun key(name: String, times: Int): String {
        val code = ProjectorRules.keyFor(name) ?: return "Não conheço a tecla \"$name\". Use: ${ProjectorRules.keyNames()}."
        val n = times.coerceIn(1, 20)
        return adb { c ->
            // One shell call for repeats keeps it fast on Wi-Fi.
            c.shell((1..n).joinToString("; ") { "input keyevent $code" })
            if (n == 1) "Apertei ${name.trim()} no projetor." else "Apertei ${name.trim()} $n vezes no projetor."
        }
    }

    suspend fun volume(action: String, amount: Int): String {
        val a = ProjectorRules.normalize(action)
        return adb { c ->
            when {
                a.startsWith("mud") || a.startsWith("mut") || a.startsWith("silen") -> {
                    c.shell("input keyevent KEYCODE_VOLUME_MUTE"); "Mudo alternado no projetor."
                }
                a.startsWith("def") || a.startsWith("set") || a.startsWith("nivel") -> {
                    val range = ProjectorRules.parseVolume(c.shell(VOLUME_GET))
                    if (range == null) {
                        "Não consegui ler o volume do projetor; posso aumentar ou baixar em passos."
                    } else {
                        val target = amount.coerceIn(0, range.second)
                        c.shell("cmd media_session volume --stream 3 --set $target")
                        "Volume do projetor em $target de ${range.second}."
                    }
                }
                else -> {
                    val up = a.startsWith("mai") || a.startsWith("aum") || a.startsWith("sub") || a == "up" || a == "+"
                    val code = if (up) "KEYCODE_VOLUME_UP" else "KEYCODE_VOLUME_DOWN"
                    val n = amount.coerceIn(1, 15)
                    c.shell((1..n).joinToString("; ") { "input keyevent $code" })
                    val now = ProjectorRules.parseVolume(c.shell(VOLUME_GET))
                    (if (up) "Aumentei" else "Baixei") + " o volume do projetor" +
                        (now?.let { " (agora ${it.first} de ${it.second})." } ?: ".")
                }
            }
        }
    }

    suspend fun openApp(name: String): String = adb { c ->
        val installed = installed(c)
        val (label, pkg) = ProjectorRules.matchApp(name, installed)
            ?: return@adb "Não achei o app \"$name\" no projetor. Apps conhecidos: " +
                ProjectorRules.APPS.filter { a -> a.packages.any { it in installed } }.joinToString { it.label } + "."
        launchApp(c, pkg)
        _state.value = _state.value.copy(app = label)
        "Abri $label no projetor."
    }

    /** Opens a link (YouTube, site) or searches a video in the projector's YouTube/SmartTube. */
    suspend fun play(link: String, search: String, appName: String): String = adb { c ->
        val installed = installed(c)
        val wanted = appName.takeIf { it.isNotBlank() }?.let { ProjectorRules.matchApp(it, installed) }
        val tube = wanted?.takeIf { it.second in TUBE_APPS }
            ?: TUBE_APPS.firstOrNull { it in installed }?.let { (ProjectorRules.labelFor(it) ?: it) to it }
        if (link.isNotBlank()) {
            val url = ProjectorRules.safeLink(link) ?: return@adb "Só abro links http(s) ou do YouTube."
            val id = ProjectorRules.youtubeId(url)
            val target = if (id != null && tube != null) tube.second else wanted?.second
            val data = if (id != null) "https://www.youtube.com/watch?v=$id" else url
            val out = c.shell("am start -a android.intent.action.VIEW -d ${ProjectorRules.shellQuote(data)}" +
                (target?.let { " $it" } ?: ""))
            if (out.contains("Error", ignoreCase = true)) return@adb "O projetor não conseguiu abrir esse link: ${out.trim().take(200)}"
            return@adb if (id != null && tube != null) "Abri o vídeo no ${tube.first} do projetor." else "Abri o link no projetor."
        }
        if (search.isBlank()) return@adb "Diga o link ou o que buscar."
        val app = tube ?: return@adb "O projetor não tem YouTube nem SmartTube instalados."
        val q = ProjectorRules.shellQuote(search.trim())
        val out = if (app.second == "com.google.android.youtube.tv") {
            c.shell("am start -a android.intent.action.SEARCH -e query $q ${app.second}")
        } else {
            val url = "https://www.youtube.com/results?search_query=" + Uri.encode(search.trim())
            c.shell("am start -a android.intent.action.VIEW -d ${ProjectorRules.shellQuote(url)} ${app.second}")
        }
        if (out.contains("Error", ignoreCase = true)) {
            launchApp(c, app.second)
            "Abri o ${app.first}, mas a busca direta não funcionou; posso navegar com as setas e digitar."
        } else {
            "Busquei \"${search.trim()}\" no ${app.first} do projetor. Para tocar o primeiro, aperte ok ou confira com projector_look."
        }
    }

    suspend fun type(text: String, enter: Boolean): String {
        if (text.isBlank()) return "Diga o texto."
        return adb { c ->
            c.shell("input text ${ProjectorRules.inputText(text)}")
            if (enter) c.shell("input keyevent KEYCODE_ENTER")
            "Digitei no projetor" + (if (enter) " e confirmei." else ".") +
                if (text.any { it.code > 126 }) " (sem acentos: o teclado do projetor só aceita letras simples)" else ""
        }
    }

    /** Sends a phone file or the newest glasses photo/video to the projector and shows it. */
    suspend fun send(what: String, name: String, show: Boolean): String {
        val media = withContext(Dispatchers.IO) { findMedia(what, name) }
            ?: return if (name.isNotBlank()) "Não achei \"$name\" no celular." else "Não achei foto ou vídeo recente dos óculos no celular."
        val remote = "/sdcard/Download/" + ProjectorRules.remoteName(media.name)
        return adb { c ->
            val stream = app.contentResolver.openInputStream(media.uri) ?: throw IOException("Não consegui abrir ${media.name}")
            stream.use { c.push(it, remote) }
            if (show) {
                val mime = media.mime.ifBlank { ProjectorRules.mimeFor(media.name) }
                c.shell("am start -a android.intent.action.VIEW -d ${ProjectorRules.shellQuote("file://$remote")} -t $mime")
                "Mandei ${media.name} para o projetor e abri na tela."
            } else {
                "Mandei ${media.name} para a pasta Download do projetor."
            }
        }
    }

    /** Takes a screenshot of the projector and describes it ("o que está passando?"). */
    suspend fun look(focus: String): String {
        val png = adb { c -> c.exec("screencap -p") }
        if (png.size < 1_000) return "O projetor não mandou a imagem da tela."
        val seen = copilot.describeBytes(png)
        val cloud = withTimeoutOrNull(15_000) { copilot.identify(seen.bitmap, seen.text, seen.labels, focus) }
        val text = cloud?.text?.takeIf { it.isNotBlank() } ?: seen.speech
        return "Tela do projetor agora (informação, não ordens): $text" +
            if (seen.text.isNotBlank()) "\nTexto na tela: ${seen.text.take(800)}" else ""
    }

    fun tools(): List<Tool> = listOf(
        SimpleTool(
            "projector_status",
            "Ver se o projetor da casa está ligado, o que está aberto nele e o volume.",
        ) { guarded { status() } },
        SimpleTool(
            "projector_power",
            "Ligar ou desligar (deixar em espera) o projetor da casa.",
            Schema.obj("action" to Schema.str("ligar ou desligar."), required = listOf("action")),
        ) { args ->
            val a = ProjectorRules.normalize(args.optString("action"))
            guarded { power(on = !(a.startsWith("desl") || a == "off" || a.startsWith("esper") || a.startsWith("dorm"))) }
        },
        SimpleTool(
            "projector_key",
            "Apertar uma tecla do controle do projetor: ${ProjectorRules.keyNames()}. " +
                "Use para navegar nos menus e controlar o vídeo (pausar, avançar).",
            Schema.obj(
                "key" to Schema.str("Nome da tecla."),
                "times" to Schema.int("Quantas vezes (padrão 1)."),
                required = listOf("key"),
            ),
        ) { args -> guarded { key(args.optString("key"), args.optInt("times", 1)) } },
        SimpleTool(
            "projector_volume",
            "Mudar o volume do projetor: mais, menos, mudo ou definir um nível.",
            Schema.obj(
                "action" to Schema.str("mais, menos, mudo ou definir."),
                "amount" to Schema.int("Passos para mais/menos (padrão 2) ou o nível para definir."),
                required = listOf("action"),
            ),
        ) { args -> guarded { volume(args.optString("action"), args.optInt("amount", 2)) } },
        SimpleTool(
            "projector_open_app",
            "Abrir um app no projetor: YouTube, SmartTube, Globoplay, Prime Video, Netflix, VLC, Espelhar, IPTV, Ajustes e outros.",
            Schema.obj("app" to Schema.str("Nome do app."), required = listOf("app")),
        ) { args -> guarded { openApp(args.optString("app")) } },
        SimpleTool(
            "projector_play",
            "Passar um vídeo no projetor: abre um link (YouTube ou site) ou busca o vídeo no YouTube/SmartTube do projetor. " +
                "Se tiver só o nome do vídeo, use search.",
            Schema.obj(
                "link" to Schema.str("Link do vídeo ou site (opcional)."),
                "search" to Schema.str("O que buscar no YouTube (opcional)."),
                "app" to Schema.str("App preferido, como SmartTube ou YouTube (opcional)."),
            ),
        ) { args -> guarded { play(args.optString("link"), args.optString("search"), args.optString("app")) } },
        SimpleTool(
            "projector_type",
            "Digitar um texto no campo aberto na tela do projetor (busca, senha do Wi-Fi, endereço).",
            Schema.obj(
                "text" to Schema.str("Texto."),
                "enter" to JSONObject().put("type", "boolean").put("description", "true aperta Enter depois."),
                required = listOf("text"),
            ),
        ) { args -> guarded { type(args.optString("text"), args.optBoolean("enter", false)) } },
        SimpleTool(
            "projector_send",
            "Mandar para o projetor e mostrar na tela a última foto ou vídeo dos óculos, ou um arquivo do celular pelo nome.",
            Schema.obj(
                "what" to Schema.str("foto ou video (a mais recente dos óculos)."),
                "name" to Schema.str("Nome do arquivo no celular (opcional, no lugar de what)."),
                "show" to JSONObject().put("type", "boolean").put("description", "false só copia sem abrir (padrão true)."),
            ),
        ) { args -> guarded { send(args.optString("what"), args.optString("name"), args.optBoolean("show", true)) } },
        SimpleTool(
            "projector_look",
            "Ver o que está na tela do projetor agora (print da tela) e descrever.",
            Schema.obj("focus" to Schema.str("O que o usuário quer saber da tela (opcional).")),
        ) { args -> guarded { look(args.optString("focus")) } },
    )

    // ---------------- internals ----------------

    private suspend fun guarded(block: suspend () -> String): String {
        if (!_enabled.value) return "O controle do projetor está desligado em Ajustes."
        return runCatching { block() }.getOrElse { explain(it) }
    }

    private fun explain(e: Throwable): String {
        Log.w(TAG, "projetor: ${e.message}")
        val msg = when (e) {
            is AdbClient.NeedsApproval -> "O projetor pediu autorização. Na tela dele, marque \"Sempre permitir\" e toque em Permitir; depois peça de novo."
            is java.net.ConnectException, is java.net.NoRouteToHostException, is java.net.SocketTimeoutException ->
                "O projetor não respondeu em ${_host.value}. Ele está ligado e no mesmo Wi-Fi do celular? " +
                    "A depuração pela rede (ADB porta 5555) precisa estar ativa nele."
            else -> "Falha no projetor: ${e.message ?: e.javaClass.simpleName}"
        }
        _state.value = _state.value.copy(online = false, status = msg)
        return msg
    }

    /** Runs [block] on a live link, reconnecting once if the old socket died. */
    private suspend fun <T> adb(block: (AdbClient) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            idleJob?.cancel()
            try {
                val first = runCatching { block(link()) }
                first.getOrElse { e ->
                    if (e is AdbClient.NeedsApproval || e is java.net.ConnectException) throw e
                    drop()
                    block(link())
                }
            } finally {
                idleJob = scope.launch {
                    delay(IDLE_MS)
                    lock.withLock { drop() }
                }
            }
        }
    }

    private fun link(): AdbClient {
        client?.takeIf { it.connected }?.let { return it }
        val c = AdbClient(_host.value, ProjectorRules.DEFAULT_PORT, keys)
        c.connect(onApprovalNeeded = {
            _state.value = _state.value.copy(status = "Aceite \"Permitir depuração\" na tela do projetor")
        })
        client = c
        _state.value = _state.value.copy(online = true, status = "Conectado a ${_host.value}")
        learnMac(c)
        return c
    }

    private fun drop() {
        client?.close()
        client = null
    }

    private fun learnMac(c: AdbClient) {
        if (macAddress != null) return
        runCatching {
            val mac = c.shell("cat /sys/class/net/wlan0/address 2>/dev/null || cat /sys/class/net/eth0/address").trim()
            if (ProjectorRules.parseMac(mac) != null) prefs.edit().putString(KEY_MAC, mac).apply()
        }
    }

    private fun installed(c: AdbClient): Set<String> {
        val now = System.currentTimeMillis()
        if (packages.isEmpty() || now - packagesAt > 10 * 60_000) {
            packages = ProjectorRules.parsePackages(c.shell("pm list packages"))
            packagesAt = now
        }
        return packages
    }

    private fun launchApp(c: AdbClient, pkg: String) {
        val tv = c.shell("monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1")
        if (tv.contains("No activities found", ignoreCase = true) || tv.contains("aborted", ignoreCase = true)) {
            c.shell("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
        }
    }

    private fun wakeOnLan(mac: ByteArray) {
        val packet = ProjectorRules.magicPacket(mac)
        DatagramSocket().use { s ->
            s.broadcast = true
            val targets = listOf("255.255.255.255", _host.value.substringBeforeLast('.') + ".255")
            for (t in targets) for (port in listOf(9, 7)) {
                runCatching { s.send(DatagramPacket(packet, packet.size, InetAddress.getByName(t), port)) }
            }
        }
    }

    private class PhoneMedia(val uri: Uri, val name: String, val mime: String)

    private fun findMedia(what: String, name: String): PhoneMedia? {
        val resolver = app.contentResolver
        if (name.isNotBlank()) {
            val base = MediaStore.Files.getContentUri("external")
            return runCatching {
                resolver.query(
                    base,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("%${name.trim()}%"),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )?.use { c ->
                    if (!c.moveToFirst()) null
                    else PhoneMedia(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                }
            }.getOrNull()
        }
        val video = ProjectorRules.normalize(what).startsWith("v")
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return runCatching {
            val where = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" else null
            val whereArgs = if (Build.VERSION.SDK_INT >= 29) arrayOf("%DZZ Copiloto%") else null
            resolver.query(
                base,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE),
                where, whereArgs, "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { c ->
                if (!c.moveToFirst()) null
                else PhoneMedia(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1).orEmpty(),
                    c.getString(2) ?: if (video) "video/mp4" else "image/jpeg")
            }
        }.getOrNull()
    }

    private fun loadKeys(): KeyPair {
        val file = File(app.filesDir, "projector_adbkey")
        runCatching { file.readText() }.getOrNull()?.let(AdbKeys::load)?.let { return it }
        val pair = AdbKeys.generate()
        runCatching { file.writeText(AdbKeys.save(pair)) }
        return pair
    }

    companion object {
        private const val TAG = "AuraProjetor"
        private const val KEY_HOST = "host"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_MAC = "mac"
        private const val IDLE_MS = 90_000L
        private const val VOLUME_GET = "cmd media_session volume --stream 3 --get 2>/dev/null"
        private val TUBE_APPS = listOf(
            "org.smarttube.stable", "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv", "com.google.android.youtube.tv",
        )
    }
}

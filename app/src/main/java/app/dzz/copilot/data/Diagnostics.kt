package app.dzz.copilot.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Local-only diagnostics: a rolling event log, the last crash, and an export the user shares
 * by hand. Nothing here is sent anywhere on its own.
 */
class Diagnostics(private val context: Context) {
    private val dir = File(context.filesDir, "diagnostics").apply { mkdirs() }
    private val events = File(dir, "events.log")
    private val crash = File(dir, "last-crash.txt")
    private val lock = Any()
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** Keeps the previous handler so the system still shows its crash dialog / kills the process. */
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                crash.writeText(
                    "Quando: ${LocalDateTime.now().format(stamp)}\n" +
                        "Thread: ${thread.name}\n" +
                        header() + "\n" + trace,
                )
                record("CRASH ${error.javaClass.simpleName}: ${error.message}")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(line: String) {
        synchronized(lock) {
            runCatching {
                events.appendText("${LocalDateTime.now().format(stamp)} $line\n")
                if (events.length() > MAX_LOG_BYTES) {
                    val keep = events.readText().takeLast((MAX_LOG_BYTES / 2).toInt())
                    events.writeText(keep.substringAfter('\n'))
                }
            }.onFailure { Log.w(TAG, "record failed", it) }
        }
    }

    fun lastCrash(): String? = crash.takeIf { it.exists() }?.readText()

    fun batteryExempt(): Boolean = isBatteryExempt(context)

    /** Full plain-text report; [extra] carries live state (link, diagnosis) from the caller. */
    fun report(extra: String): String {
        val log = synchronized(lock) { if (events.exists()) events.readText() else "" }
        return buildString {
            appendLine("Diagnóstico do Aura — ${LocalDateTime.now().format(stamp)}")
            appendLine(header())
            appendLine("Isenção de bateria: ${if (batteryExempt()) "sim" else "não"}")
            appendLine()
            appendLine("== Estado agora ==")
            appendLine(extra)
            appendLine()
            appendLine("== Última falha ==")
            appendLine(lastCrash() ?: "nenhuma registrada")
            appendLine()
            appendLine("== Eventos recentes ==")
            append(log.takeLast(MAX_REPORT_LOG_CHARS))
        }
    }

    /**
     * Saves the report to Downloads/Aura (Android 10+) and returns a share intent with the text.
     * Returns the saved file name (or null) alongside the intent.
     */
    fun export(extra: String): Pair<String?, Intent> {
        val text = report(extra)
        val name = "aura-diagnostico-${LocalDateTime.now().format(FILE_STAMP)}.txt"
        val saved = if (Build.VERSION.SDK_INT >= 29) runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Aura")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching null
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            name
        }.getOrNull() else null
        record("Diagnóstico exportado${if (saved != null) " ($saved)" else ""}")
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico do Aura")
            // Binder limit: keep the shared text well under 1 MB.
            putExtra(Intent.EXTRA_TEXT, text.takeLast(MAX_SHARE_CHARS))
        }
        return saved to Intent.createChooser(share, "Exportar diagnóstico")
    }

    private fun header(): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return "App ${context.packageName} $version · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    companion object {
        private const val TAG = "AuraDiag"
        private const val MAX_LOG_BYTES = 256 * 1024L
        private const val MAX_REPORT_LOG_CHARS = 120_000
        private const val MAX_SHARE_CHARS = 150_000
        private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        fun isBatteryExempt(context: Context): Boolean {
            val power = context.getSystemService(PowerManager::class.java) ?: return true
            return power.isIgnoringBatteryOptimizations(context.packageName)
        }

        /**
         * Lines of [current] that came after the last line we already stored. The glasses log is
         * a rolling window of 40 lines, so we look for the previous last line inside it.
         */
        fun newLines(previousLast: String?, current: List<String>): List<String> {
            if (previousLast == null) return current
            val at = current.lastIndexOf(previousLast)
            return if (at < 0) current else current.drop(at + 1)
        }
    }
}

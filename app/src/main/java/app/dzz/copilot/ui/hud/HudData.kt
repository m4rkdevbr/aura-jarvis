package app.dzz.copilot.ui.hud

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale

/** One snapshot of the phone, read every couple of seconds while the HUD is on screen. */
data class HudVitals(
    val batteryPct: Int? = null,
    val batteryTempC: Float? = null,
    val charging: Boolean = false,
    val ramUsedBytes: Long = 0,
    val ramTotalBytes: Long = 0,
    val storageFreeBytes: Long = 0,
    val storageTotalBytes: Long = 0,
    /** Average current clock of all cores over the highest max clock, 0..1 (a load proxy). */
    val cpuClockFraction: Float? = null,
    val cpuClockGhz: Float? = null,
    /** Aura's own CPU use since the last sample, in % of one core (same scale as `top`). */
    val auraCpuPct: Float? = null,
    val thermal: String = "—",
    val network: String = "sem rede",
    val online: Boolean = false,
    val uptimeMs: Long = 0,
)

data class HudEvent(val title: String, val beginMs: Long, val allDay: Boolean)

/** Pure helpers behind the HUD, kept free of Android types so they can be unit tested. */
object HudMath {
    /** % of one core used by the process between two samples. */
    fun cpuPercent(cpuMsDelta: Long, wallMsDelta: Long): Float? {
        if (wallMsDelta <= 0 || cpuMsDelta < 0) return null
        return cpuMsDelta * 100f / wallMsDelta
    }

    fun fraction(used: Long, total: Long): Float = if (total <= 0) 0f else (used.toFloat() / total).coerceIn(0f, 1f)

    fun gb(bytes: Long): String = String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)

    fun uptime(ms: Long): String {
        val minutes = ms / 60_000
        val days = minutes / 1_440
        val hours = (minutes % 1_440) / 60
        val mins = minutes % 60
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${mins}min"
            else -> "${mins}min"
        }
    }

    /** "agora", "em 25 min", "em 3h", "há 10 min". */
    fun relative(targetMs: Long, nowMs: Long): String {
        val diffMin = (targetMs - nowMs) / 60_000
        return when {
            diffMin in -1..1 -> "agora"
            diffMin > 0 && diffMin < 60 -> "em $diffMin min"
            diffMin >= 2_880 -> "em ${diffMin / 1_440}d"
            diffMin >= 60 -> "em ${diffMin / 60}h${(diffMin % 60).takeIf { it > 0 }?.let { "%02d".format(it) } ?: ""}"
            diffMin > -60 -> "há ${-diffMin} min"
            diffMin > -2_880 -> "há ${-diffMin / 60}h"
            else -> "há ${-diffMin / 1_440}d"
        }
    }

    /**
     * Anti burn-in: the whole HUD drifts through a 3x3 grid, one step a minute, at most [maxDp]
     * from the centre. Returns (dx, dy) in dp.
     */
    fun pixelShift(minute: Long, maxDp: Int = 4): Pair<Int, Int> {
        val step = (minute % 9).toInt()
        return ((step % 3) - 1) * maxDp to ((step / 3) - 1) * maxDp
    }

    /** Overall brightness of the HUD: dimmer at night so the OLED rests and the room stays dark. */
    fun dim(hour: Int): Float = when (hour) {
        in 0..5 -> 0.35f
        in 23..23 -> 0.5f
        else -> 1f
    }

    fun thermalLabel(status: Int): String = when (status) {
        0 -> "normal"
        1 -> "morno"
        2 -> "quente"
        3 -> "muito quente"
        4, 5, 6 -> "crítico"
        else -> "—"
    }

    /** Colour band for a 0..1 value where high is bad (RAM, heat) or good (battery). */
    fun level(value: Float, highIsGood: Boolean): Level {
        val v = if (highIsGood) 1f - value else value
        return when {
            v >= 0.85f -> Level.Bad
            v >= 0.65f -> Level.Warn
            else -> Level.Ok
        }
    }

    enum class Level { Ok, Warn, Bad }
}

/** Reads [HudVitals] and calendar events. Call from a background dispatcher. */
class HudSampler(context: Context) {
    private val app = context.applicationContext
    private val activity = app.getSystemService(ActivityManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private var lastCpuMs = Process.getElapsedCpuTime()
    private var lastWallMs = SystemClock.elapsedRealtime()
    private val maxClockKhz: Long by lazy { cores().maxOfOrNull { readLong(File(it, "cpufreq/cpuinfo_max_freq")) ?: 0L } ?: 0L }

    fun sample(): HudVitals {
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1

        val mem = ActivityManager.MemoryInfo().also { activity?.getMemoryInfo(it) }
        val stat = runCatching { StatFs(app.filesDir.absolutePath) }.getOrNull()

        val cpuMs = Process.getElapsedCpuTime()
        val wallMs = SystemClock.elapsedRealtime()
        val auraCpu = HudMath.cpuPercent(cpuMs - lastCpuMs, wallMs - lastWallMs)
        lastCpuMs = cpuMs
        lastWallMs = wallMs

        val clocks = cores().mapNotNull { readLong(File(it, "cpufreq/scaling_cur_freq")) }
        val avgKhz = if (clocks.isEmpty()) null else clocks.average()
        val caps = connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val network = when {
            caps == null -> "sem rede"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados móveis"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cabo"
            else -> "Rede"
        }
        val thermal = if (Build.VERSION.SDK_INT >= 29 && power != null) HudMath.thermalLabel(power.currentThermalStatus) else "—"

        return HudVitals(
            batteryPct = if (level >= 0 && scale > 0) level * 100 / scale else null,
            batteryTempC = if (temp != Int.MIN_VALUE) temp / 10f else null,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            ramUsedBytes = mem.totalMem - mem.availMem,
            ramTotalBytes = mem.totalMem,
            storageFreeBytes = stat?.availableBytes ?: 0,
            storageTotalBytes = stat?.totalBytes ?: 0,
            cpuClockFraction = if (avgKhz != null && maxClockKhz > 0) (avgKhz / maxClockKhz).toFloat().coerceIn(0f, 1f) else null,
            cpuClockGhz = avgKhz?.let { (it / 1_000_000.0).toFloat() },
            auraCpuPct = auraCpu,
            thermal = thermal,
            network = network,
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            uptimeMs = SystemClock.elapsedRealtime(),
        )
    }

    /** Next calendar entries in the coming [hours], soonest first. Empty without permission. */
    fun upcoming(hours: Int = 36, max: Int = 5): List<HudEvent> {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val start = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(start.toString())
            .appendPath((start + hours * 3_600_000L).toString())
            .build()
        val events = ArrayList<HudEvent>()
        runCatching {
            app.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null,
                null,
                CalendarContract.Instances.BEGIN + " ASC",
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size < max) {
                    events += HudEvent(
                        title = cursor.getString(0).orEmpty().ifBlank { "Compromisso" },
                        beginMs = cursor.getLong(1),
                        allDay = cursor.getInt(2) == 1,
                    )
                }
            }
        }
        return events
    }

    private fun cores(): List<File> =
        File("/sys/devices/system/cpu").listFiles { f -> f.name.matches(Regex("cpu\\d+")) }?.sortedBy { it.name }.orEmpty()

    private fun readLong(file: File): Long? = runCatching { file.readText().trim().toLong() }.getOrNull()
}

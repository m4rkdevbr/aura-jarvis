package app.dzz.copilot.ui.hud

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.dzz.copilot.glasses.LinkPhase
import app.dzz.copilot.hub
import app.dzz.copilot.phone.Inbox
import app.dzz.copilot.ui.Danger
import app.dzz.copilot.ui.FieldGreen
import app.dzz.copilot.ui.MutedField
import app.dzz.copilot.ui.Paper
import app.dzz.copilot.ui.Violet
import app.dzz.copilot.ui.orbLabel
import app.dzz.copilot.ui.rememberOrbClock
import app.dzz.copilot.voice.AuraPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HudCyan = Color(0xFF38E1FF)
private val HudAmber = Color(0xFFFFB547)
private val HudLine = Color(0x5538E1FF)
private val HudDim = Color(0xFF6E7A99)
private val Mono = FontFamily.Monospace

private const val SAMPLE_MS = 2_000L
private const val CALENDAR_MS = 60_000L

/**
 * "Modo Jarvis": a full-screen, always-on dashboard for a phone dedicated to Aura. Black
 * background and a slow drift against OLED burn-in, dimmer at night, keeps the screen on and hides
 * the system bars. Data refreshes every 2 s (calendar every minute) and only while visible; the
 * reactor animates at a capped rate (see [rememberOrbClock]).
 */
@Composable
fun HudScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    val hub = context.hub()
    val aura by hub.aura.state.collectAsState()
    val glasses by hub.glasses.snapshot.collectAsState()
    val tasks by hub.vault.tasks.collectAsState()
    val issues by hub.aura.health.issues.collectAsState()
    val latency by app.dzz.copilot.voice.LatencyMeter.shared.stats.collectAsState()

    val sampler = remember { HudSampler(context) }
    var vitals by remember { mutableStateOf(HudVitals()) }
    var events by remember { mutableStateOf(emptyList<HudEvent>()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastCalendar = 0L
            while (true) {
                now = System.currentTimeMillis()
                vitals = withContext(Dispatchers.IO) { sampler.sample() }
                if (now - lastCalendar >= CALENDAR_MS) {
                    events = withContext(Dispatchers.IO) { sampler.upcoming() }
                    lastCalendar = now
                }
                delay(SAMPLE_MS)
            }
        }
    }
    KeepScreenOnImmersive()

    val messages = remember(now / CALENDAR_MS) {
        Inbox.init(context)
        Inbox.since(System.currentTimeMillis() - 24 * 3_600_000L)
    }
    val openTasks = tasks.filterNot { it.done }.sortedBy { it.dueAt ?: Long.MAX_VALUE }

    val minute = now / 60_000
    val (dx, dy) = HudMath.pixelShift(minute)
    val dim = HudMath.dim(LocalTime.now().hour)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer { alpha = dim },
    ) {
        val landscape = maxWidth > maxHeight
        val reactorLandscape = minOf(maxHeight * 0.62f, 340.dp)
        val reactorPortrait = minOf(maxWidth * 0.68f, 300.dp)
        Box(
            Modifier
                .fillMaxSize()
                .offset(dx.dp, dy.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            val reactor: @Composable (Dp) -> Unit = { size ->
                Reactor(
                    phase = aura.phase,
                    vitals = vitals,
                    size = size,
                    onTap = { hub.aura.talk() },
                )
            }
            val auraPanel: @Composable (Modifier) -> Unit = { m ->
                HudPanel("AURA", m) {
                    Pair2(orbLabel(aura.phase).uppercase(Locale.ROOT), if (aura.glassesMic) "mic óculos" else "mic celular", HudDim, labelColor = phaseColor(aura.phase))
                    val brain = if (hub.aura.live.active) "Gemini Live (principal)" else app.dzz.copilot.brain.BrainPolicy.role(hub.copilot.brainProvider())
                    Pair2("cérebro", brain, if (brain.contains("reserva")) HudAmber else HudDim)
                    Pair2("latência", latencyText(latency), latencyColor(latency.medianMs ?: latency.lastMs))
                    if (aura.heard.isNotBlank()) Line("› ${aura.heard}", Paper, maxLines = 2)
                    Line(aura.reply, MutedField, maxLines = 3)
                }
            }
            val agendaPanel: @Composable (Modifier) -> Unit = { m ->
                HudPanel("AGENDA", m) {
                    if (events.isEmpty() && openTasks.isEmpty()) Line("Dia livre.", HudDim)
                    events.take(4).forEach { e ->
                        val whenText = if (e.allDay) "dia todo" else HudMath.relative(e.beginMs, now)
                        Pair2(e.title, whenText, if (!e.allDay && e.beginMs - now in 0..3_600_000L) HudAmber else Paper)
                    }
                    openTasks.take(4).forEach { t ->
                        Pair2("□ ${t.title}", t.dueAt?.let { HudMath.relative(it, now) } ?: "", MutedField)
                    }
                }
            }
            val systemPanel: @Composable (Modifier) -> Unit = { m ->
                HudPanel("SISTEMA", m) {
                    val ram = HudMath.fraction(vitals.ramUsedBytes, vitals.ramTotalBytes)
                    Pair2(
                        "Bateria",
                        listOfNotNull(
                            vitals.batteryPct?.let { "$it%" },
                            vitals.batteryTempC?.let { String.format(Locale.US, "%.0f°C", it) },
                            if (vitals.charging) "⚡" else null,
                        ).joinToString(" "),
                        levelColor(HudMath.level((vitals.batteryPct ?: 0) / 100f, highIsGood = true)),
                    )
                    Pair2("RAM", "${(ram * 100).toInt()}% ${HudMath.gb(vitals.ramUsedBytes).removeSuffix(" GB")}G",levelColor(HudMath.level(ram, highIsGood = false)))
                    Pair2("CPU", vitals.cpuClockGhz?.let { String.format(Locale.US, "%.2f GHz", it) } ?: "—", Paper)
                    Pair2("Aura", vitals.auraCpuPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—", Paper)
                    Pair2("Térmica", vitals.thermal, if (vitals.thermal == "normal") Paper else HudAmber)
                    Pair2("Rede", vitals.network + if (vitals.online) " ✓" else " ✗", if (vitals.online) Paper else Danger)
                    Pair2("Disco", "${HudMath.gb(vitals.storageFreeBytes)} livre", Paper)                }
            }
            val glassesPanel: @Composable (Modifier) -> Unit = { m ->
                HudPanel("ÓCULOS", m) {
                    val ready = glasses.phase == LinkPhase.Ready
                    Pair2(glasses.name ?: "não pareados", if (ready) "ONLINE" else "OFFLINE", if (ready) FieldGreen else HudDim)
                    glasses.battery?.let { Pair2("Bateria", "$it%" + if (glasses.charging) " · carregando" else "", Paper) }
                    Line(glasses.status, MutedField, maxLines = 1)
                }
            }
            val inboxPanel: @Composable (Modifier) -> Unit = { m ->
                HudPanel("MENSAGENS · ${messages.size} em 24h", m) {
                    if (messages.isEmpty()) Line("Nada novo.", HudDim)
                    messages.take(if (landscape) 3 else 5).forEach { item ->
                        Pair2("${item.app}: ${item.title}", HudMath.relative(item.postedAt, now), MutedField)
                    }
                    issues.lastOrNull()?.let { Line("⚠ ${it.area}: ${it.problem}", HudAmber, maxLines = 2) }
                }
            }

            if (landscape) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        auraPanel(Modifier.fillMaxWidth().weight(1f))
                        agendaPanel(Modifier.fillMaxWidth().weight(1f))
                    }
                    Column(
                        Modifier.weight(1.1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Clock(now, onExit)
                        Spacer(Modifier.height(8.dp))
                        reactor(reactorLandscape)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        systemPanel(Modifier.fillMaxWidth().weight(1.5f))
                        glassesPanel(Modifier.fillMaxWidth().weight(0.68f))
                        inboxPanel(Modifier.fillMaxWidth().weight(0.82f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Clock(now, onExit)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        reactor(reactorPortrait)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            auraPanel(Modifier.fillMaxWidth().weight(1f))
                            agendaPanel(Modifier.fillMaxWidth().weight(1f))
                        }
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            systemPanel(Modifier.fillMaxWidth().weight(1.2f))
                            glassesPanel(Modifier.fillMaxWidth().weight(0.5f))
                        }
                    }
                    inboxPanel(Modifier.fillMaxWidth().height(170.dp))
                }
            }
        }
    }
}

/** Big clock and date. Long-press-free exit: tapping the clock leaves the HUD. */
@Composable
private fun Clock(now: Long, onExit: () -> Unit) {
    val locale = Locale("pt", "BR")
    val time = remember(now / 1_000) { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) }
    val day = remember(now / 60_000) {
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", locale)).uppercase(locale)
    }
    Column(
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onExit),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(time, style = TextStyle(fontFamily = Mono, fontSize = 56.sp, fontWeight = FontWeight.Light, color = HudCyan, letterSpacing = 4.sp))
        Text(day, style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = HudDim, letterSpacing = 3.sp))
    }
}

/**
 * The arc reactor: core coloured by Aura's phase, a slowly turning tick ring, and three gauges —
 * battery (outer), memory (middle) and CPU clock (inner). Tap to talk.
 */
@Composable
private fun Reactor(phase: AuraPhase, vitals: HudVitals, size: Dp, onTap: () -> Unit) {
    val clock = rememberOrbClock(
        when (phase) {
            AuraPhase.Off -> 0
            AuraPhase.Listening -> 10
            AuraPhase.Awake, AuraPhase.Running -> 24
        },
    )
    val period = when (phase) {
        AuraPhase.Off -> 1
        AuraPhase.Listening -> 24_000
        AuraPhase.Awake -> 8_000
        AuraPhase.Running -> 4_000
    }
    val spin = remember(period) { derivedStateOf { (clock.longValue % period).toFloat() / period * 360f } }
    val pulse = remember(period) {
        derivedStateOf {
            val t = (clock.longValue % (period / 4L).coerceAtLeast(1)).toFloat() / (period / 4f).coerceAtLeast(1f)
            0.85f + 0.15f * (if (t < 0.5f) t * 2 else (1 - t) * 2)
        }
    }
    val core = phaseColor(phase)
    val battery = (vitals.batteryPct ?: 0) / 100f
    val ram = HudMath.fraction(vitals.ramUsedBytes, vitals.ramTotalBytes)
    val cpu = vitals.cpuClockFraction ?: 0f
    val batteryColor = levelColor(HudMath.level(battery, highIsGood = true))
    val ramColor = levelColor(HudMath.level(ram, highIsGood = false), base = HudCyan)

    Box(
        Modifier
            .size(size)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        // Static gauges: redrawn only when the 2 s sample changes.
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            gauge(r * 0.95f, battery, batteryColor, 5.dp.toPx())
            gauge(r * 0.82f, ram, ramColor, 4.dp.toPx())
            gauge(r * 0.70f, cpu, Violet, 4.dp.toPx())
        }
        // Moving parts live in their own layers so a tick never redraws the gauges.
        Canvas(Modifier.fillMaxSize(0.58f).graphicsLayer { rotationZ = spin.value }) {
            ticks(this.size.minDimension / 2, core.copy(alpha = 0.7f))
        }
        Canvas(
            Modifier.fillMaxSize(0.38f).graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            },
        ) {
            val r = this.size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), core, core.copy(alpha = 0.15f), Color.Transparent)), r)
            drawCircle(core, r * 0.98f, style = Stroke(1.5.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = size * 0.36f)) {
            Text(
                "BAT ${vitals.batteryPct ?: "—"}%  RAM ${(ram * 100).toInt()}%  CPU ${vitals.cpuClockGhz?.let { String.format(Locale.US, "%.1f", it) } ?: "—"}G",
                style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = HudDim, letterSpacing = 1.sp),
            )
        }
    }
}

private fun DrawScope.gauge(radius: Float, fraction: Float, color: Color, width: Float) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2, radius * 2)
    // Track, then value, both from 135° over 270° like an instrument dial.
    drawArc(HudLine, 135f, 270f, false, topLeft, arcSize, style = Stroke(width, cap = StrokeCap.Round))
    if (fraction > 0f) {
        drawArc(color, 135f, 270f * fraction.coerceIn(0f, 1f), false, topLeft, arcSize, style = Stroke(width, cap = StrokeCap.Round))
    }
}

private fun DrawScope.ticks(radius: Float, color: Color) {
    val long = radius * 0.16f
    val short = radius * 0.07f
    for (i in 0 until 60) {
        rotate(i * 6f) {
            val len = if (i % 5 == 0) long else short
            drawLine(color, Offset(center.x, center.y - radius), Offset(center.x, center.y - radius + len), strokeWidth = if (i % 5 == 0) 3f else 1.5f)
        }
    }
}

@Composable
private fun HudPanel(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .border(1.dp, HudLine, RoundedCornerShape(6.dp))
            .background(Color(0xFF03070C), RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(HudCyan, RoundedCornerShape(1.dp)))
            Spacer(Modifier.width(8.dp))
            Text(title, style = TextStyle(fontFamily = Mono, fontSize = 11.sp, color = HudCyan, letterSpacing = 3.sp, fontWeight = FontWeight.Bold))
        }
        content()
    }
}

private val PanelText = 12.sp

@Composable
private fun Line(text: String, color: Color, bold: Boolean = false, maxLines: Int = 1) {
    if (text.isBlank()) return
    Text(
        text,
        style = TextStyle(fontFamily = Mono, fontSize = PanelText, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Label on the left, value on the right; the label shrinks first, the value never wraps. */
@Composable
private fun Pair2(label: String, value: String, color: Color, labelColor: Color = MutedField) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = TextStyle(fontFamily = Mono, fontSize = PanelText, color = labelColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(
                value,
                style = TextStyle(fontFamily = Mono, fontSize = PanelText, color = color),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** "820 ms · med 900 · p90 1,4 s" or "sem medidas" before the first conversation. */
private fun latencyText(s: app.dzz.copilot.voice.LatencyStats): String {
    val last = s.lastMs ?: return "sem medidas"
    fun f(ms: Long) = if (ms < 1_000) "$ms ms" else String.format(Locale.US, "%.1f s", ms / 1_000.0)
    return if (s.samples < 3) f(last) else "${f(last)} · med ${f(s.medianMs ?: last)}"
}

/** Green under 1 s (the goal), amber up to 1.5 s, red above. */
private fun latencyColor(ms: Long?): Color = when {
    ms == null -> HudDim
    ms <= 1_000 -> FieldGreen
    ms <= 1_500 -> HudAmber
    else -> Danger
}

private fun phaseColor(phase: AuraPhase): Color = when (phase) {
    AuraPhase.Off -> HudDim
    AuraPhase.Listening -> HudCyan
    AuraPhase.Awake -> FieldGreen
    AuraPhase.Running -> Violet
}

private fun levelColor(level: HudMath.Level, base: Color = FieldGreen): Color = when (level) {
    HudMath.Level.Ok -> base
    HudMath.Level.Warn -> HudAmber
    HudMath.Level.Bad -> Danger
}

/** Screen stays on and system bars hide while the HUD is shown; both are restored on exit. */
@Composable
private fun KeepScreenOnImmersive() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        view.keepScreenOn = true
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

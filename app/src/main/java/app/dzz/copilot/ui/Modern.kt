package app.dzz.copilot.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dzz.copilot.voice.AuraPhase

/** What the orb shows: idle, listening for "Aura", in a conversation, or working. */
fun orbLabel(phase: AuraPhase): String = when (phase) {
    AuraPhase.Off -> "Desligada"
    AuraPhase.Listening -> "Esperando \"Aura\""
    AuraPhase.Awake -> "Conversando"
    AuraPhase.Running -> "Pensando"
}

/** Orb motion as plain math over a millisecond clock, so it can be unit tested. */
object OrbMotion {
    fun periodMs(phase: AuraPhase): Int = when (phase) {
        AuraPhase.Off -> 4_000
        AuraPhase.Listening -> 2_600
        AuraPhase.Awake -> 1_100
        AuraPhase.Running -> 800
    }

    /** Redraws per second: frozen when off, calm while waiting, smooth while talking/working. */
    fun fps(phase: AuraPhase): Int = when (phase) {
        AuraPhase.Off -> 0
        AuraPhase.Listening -> 12
        AuraPhase.Awake, AuraPhase.Running -> 30
    }

    /** Scale that eases 0.94 → peak → 0.94 once per [periodMs] * 2 (same as the old reverse tween). */
    fun breath(ms: Long, periodMs: Int, phase: AuraPhase): Float {
        val peak = if (phase == AuraPhase.Off) 0.96f else 1.04f
        val cycle = (ms % (periodMs * 2L)).toFloat() / periodMs // 0..2
        val linear = if (cycle <= 1f) cycle else 2f - cycle
        val eased = linear * linear * (3f - 2f * linear) // smoothstep
        return 0.94f + (peak - 0.94f) * eased
    }

    /** Ring angle in degrees: one turn every [periodMs] * 4. */
    fun spin(ms: Long, periodMs: Int): Float = (ms % (periodMs * 4L)).toFloat() / (periodMs * 4L) * 360f
}

/**
 * Milliseconds since the caller appeared, ticking [fps] times a second (0 = frozen) and only while
 * the screen is visible. Shared by the orb and the HUD reactor.
 */
@Composable
internal fun rememberOrbClock(fps: Int): MutableLongState {
    val clock = remember { mutableLongStateOf(0L) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(fps, lifecycle) {
        if (fps <= 0) return@LaunchedEffect
        // Only while the screen is visible: the composition stays alive in the background and a
        // plain loop kept ticking there (~15% CPU with the app minimised).
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val start = SystemClock.uptimeMillis() - clock.longValue
            val step = 1_000L / fps
            while (true) {
                clock.longValue = SystemClock.uptimeMillis() - start
                delay(step)
            }
        }
    }
    return clock
}

/**
 * Aura's presence: a glowing violet-to-cyan orb that breathes while she waits, pulses faster
 * while she talks or works, and goes grey when off. Tapping it starts a conversation.
 */
@Composable
fun AuraOrb(phase: AuraPhase, size: Dp = 200.dp, onClick: (() -> Unit)? = null) {
    val speed = OrbMotion.periodMs(phase)
    // The orb used to animate at the display rate (60 fps at 1440x3040, ~28 ms per frame), which
    // kept ~60–110% of a CPU core busy whenever the screen was open. A capped clock gives the same
    // motion at a fraction of the frames, and none at all while Aura is off. The values are read
    // only inside graphicsLayer lambdas, so a tick redraws the layer without recomposing.
    val clock = rememberOrbClock(OrbMotion.fps(phase))
    val breath = remember(phase) { derivedStateOf { OrbMotion.breath(clock.longValue, speed, phase) } }
    val spin = remember(phase) { derivedStateOf { OrbMotion.spin(clock.longValue, speed) } }
    val off = phase == AuraPhase.Off
    val core = if (off) listOf(Color(0xFF3A3F55), Color(0xFF1A1D2B)) else listOf(Cyan, Violet, Color(0xFF2B1B6B))
    val clickModifier = if (onClick != null) {
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    } else {
        Modifier
    }
    Box(Modifier.size(size).then(clickModifier), contentAlignment = Alignment.Center) {
        // Soft halo.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = breath.value * 1.08f
                    scaleY = breath.value * 1.08f
                }
                .background(
                    Brush.radialGradient(listOf((if (off) Color.Gray else Violet).copy(alpha = 0.35f), Color.Transparent)),
                    CircleShape,
                ),
        )
        // Rotating ring.
        Canvas(Modifier.fillMaxSize(0.86f).graphicsLayer { rotationZ = spin.value }) {
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(Color.Transparent, (if (off) Color.Gray else Cyan).copy(alpha = 0.9f), Color.Transparent),
                ),
                style = Stroke(width = 3.dp.toPx()),
            )
        }
        // Core.
        Box(
            Modifier
                .fillMaxSize(0.66f)
                .graphicsLayer {
                    scaleX = breath.value
                    scaleY = breath.value
                    clip = true
                    shape = CircleShape
                }
                .background(Brush.radialGradient(core, center = Offset.Unspecified))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
        )
    }
}

/** Big rounded action tile for the home grid. */
@Composable
fun ActionTile(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .clip(shape)
            .background(GlassHigh)
            .border(1.dp, GlassEdge, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(CopperBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = Paper,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** Small coloured dot + text, for connection and microphone state. */
@Composable
fun StatusDot(label: String, on: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) FieldGreen else MutedField.copy(alpha = 0.6f)))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) Paper else MutedField, fontWeight = FontWeight.Medium)
    }
}

package app.dzz.copilot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.dzz.copilot.data.Diagnostics

/** True while Android may put Aura to sleep; re-read every time the screen comes back. */
@Composable
fun rememberBatteryRestricted(): Boolean {
    val context = LocalContext.current
    var restricted by remember { mutableStateOf(!Diagnostics.isBatteryExempt(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) restricted = !Diagnostics.isBatteryExempt(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return restricted
}

/**
 * Asks for the battery-optimization exemption. Aura keeps a Bluetooth link and a microphone
 * service alive; without the exemption Samsung's battery saver kills them in the background.
 */
@SuppressLint("BatteryLife")
fun requestBatteryExemption(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(direct) }.isFailure) {
        runCatching { context.startActivity(fallback) }
    }
}

@Composable
fun BatteryExemptionCard() {
    val context = LocalContext.current
    SectionCard("Deixe a Aura funcionar em segundo plano") {
        Text(
            "A economia de bateria do Android pode desligar a conexão com os óculos e a escuta quando a tela apaga. " +
                "Libere a Aura para ela continuar ligada.",
            style = mutedStyle(),
        )
        Row {
            ActionButton("Liberar agora") { requestBatteryExemption(context) }
        }
    }
}

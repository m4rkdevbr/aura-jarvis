package app.dzz.copilot.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.dzz.copilot.glasses.GlassesSnapshot
import app.dzz.copilot.glasses.IssueLevel
import app.dzz.copilot.glasses.LinkDiagnosis
import app.dzz.copilot.glasses.LinkDoctor
import app.dzz.copilot.glasses.LinkFacts
import app.dzz.copilot.glasses.RecoveryAction
import app.dzz.copilot.hub

/** Live facts the link doctor needs that are not in the glasses snapshot. */
data class PhoneFacts(val bluetoothOn: Boolean, val permissionsOk: Boolean, val rivals: List<String>)

/** Bluetooth on/off, permissions and rival apps; refreshed on Bluetooth changes and on resume. */
@Composable
fun rememberPhoneFacts(): PhoneFacts {
    val context = LocalContext.current
    var facts by remember { mutableStateOf(readPhoneFacts(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                facts = readPhoneFacts(context)
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) facts = readPhoneFacts(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return facts
}

fun readPhoneFacts(context: Context): PhoneFacts {
    val adapter = context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
    val needed = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val permissionsOk = needed.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val rivals = LinkDoctor.knownRivals
        .filter { context.packageManager.getLaunchIntentForPackage(it.packageName) != null }
        .map { it.label }
    return PhoneFacts(adapter?.isEnabled == true, permissionsOk, rivals)
}

fun diagnoseLink(snap: GlassesSnapshot, phone: PhoneFacts, hasSavedDevice: Boolean): LinkDiagnosis? =
    LinkDoctor.diagnose(
        LinkFacts(
            phase = snap.phase,
            status = snap.status,
            lastError = snap.lastError,
            qcChannel = snap.qcChannel,
            alternateChannel = snap.alternateChannel,
            bluetoothOn = phone.bluetoothOn,
            permissionsOk = phone.permissionsOk,
            hasSavedDevice = hasSavedDevice,
            rivalApps = phone.rivals,
            wifiGlasses = snap.beken,
        ),
    )

/** Opens the system screen of the rival app so the user can tap Force stop. */
fun openRivalAppSettings(context: Context, label: String) {
    val pkg = LinkDoctor.knownRivals.firstOrNull { it.label == label }?.packageName ?: return
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Builds the diagnostics report with the live link state and opens the share sheet. */
fun exportDiagnostics(context: Context) {
    val hub = context.hub()
    val snap = hub.glasses.snapshot.value
    val phone = readPhoneFacts(context)
    val diagnosis = diagnoseLink(snap, phone, hasSavedDevice = !hub.store.deviceAddress.value.isNullOrBlank())
    val extra = buildString {
        appendLine("Óculos: ${snap.name ?: "nenhum"} · ${snap.phase} · ${snap.status}")
        appendLine("Canal QC: ${snap.qcChannel} · alternativo: ${snap.alternateChannel} · bateria: ${snap.battery ?: "?"}")
        appendLine("Firmware: ${snap.firmware ?: "?"}")
        appendLine("Último erro: ${snap.lastError ?: "nenhum"}")
        appendLine("Bluetooth ligado: ${phone.bluetoothOn} · permissões: ${phone.permissionsOk} · apps concorrentes: ${phone.rivals.ifEmpty { listOf("nenhum") }.joinToString()}")
        appendLine("Diagnóstico: ${diagnosis?.let { "${it.issue} — ${it.title}" } ?: "tudo certo"}")
        appendLine("Importação: ${hub.media.progress.value.message}")
        appendLine()
        appendLine("Registro dos óculos (últimas linhas):")
        append(hub.glasses.diagnostics.value)
    }
    val (saved, share) = hub.diagnostics.export(extra)
    if (saved != null) {
        android.widget.Toast.makeText(context, "Salvo em Downloads/Aura/$saved", android.widget.Toast.LENGTH_LONG).show()
    }
    runCatching { context.startActivity(share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun openBluetoothSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun LinkDoctorCard(diagnosis: LinkDiagnosis, onAction: (RecoveryAction) -> Unit) {
    SectionCard(diagnosis.title) {
        Text(
            diagnosis.detail,
            style = MaterialTheme.typography.bodyMedium,
            color = when (diagnosis.level) {
                IssueLevel.Error -> MaterialTheme.colorScheme.error
                IssueLevel.Warning -> MaterialTheme.colorScheme.tertiary
                IssueLevel.Info -> MaterialTheme.colorScheme.secondary
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(diagnosis.primary.label) { onAction(diagnosis.primary) }
            diagnosis.secondary?.let { second ->
                QuietButton(second.label) { onAction(second) }
            }
        }
    }
}

package app.dzz.copilot.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dzz.copilot.hub
import app.dzz.copilot.projector.ProjectorRules
import kotlinx.coroutines.launch

/** Ajustes > Projetor: address, connection test and a small remote. */
@Composable
fun ProjectorCard() {
    val hub = LocalContext.current.hub()
    val projector = hub.projector
    val enabled by projector.enabled.collectAsState()
    val host by projector.host.collectAsState()
    val state by projector.state.collectAsState()
    var address by remember(host) { mutableStateOf(host) }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun act(action: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            result = runCatching { action() }.getOrElse { it.message ?: "Falhou." }
            busy = false
        }
    }

    SectionCard("Projetor") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A Aura controla o projetor", modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = { projector.setEnabled(it) })
        }
        Text(
            "Conecta direto do celular pelo Wi-Fi (ADB na porta 5555), igual ao painel do PC. " +
                "Diga, por exemplo: \"Aura, liga o projetor\", \"abre o YouTube no projetor\", \"pausa\", " +
                "\"aumenta o volume do projetor\" ou \"manda a última foto para o projetor\".",
            style = mutedStyle(),
        )
        OutlinedTextField(
            address,
            { address = it },
            label = { Text("Endereço do projetor (IP)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (address.trim() != host && ProjectorRules.validHost(address.trim())) {
                TextButton(onClick = { projector.setHost(address) }) { Text("Salvar") }
            }
            TextButton(enabled = enabled && !busy, onClick = { act { projector.test() } }) {
                Text(if (busy) "Aguarde…" else "Testar conexão")
            }
        }
        Text("Status: ${state.status}", style = MaterialTheme.typography.bodyMedium)
        if (result.isNotBlank()) Text(result, style = MaterialTheme.typography.bodySmall)
        Text(
            "Na primeira vez o projetor pode mostrar \"Permitir depuração?\". Marque \"Sempre permitir deste computador\" e toque em Permitir.",
            style = mutedStyle(),
        )
        if (enabled) {
            Text("Controle rápido", style = MaterialTheme.typography.titleSmall)
            Remote(listOf(btn("Ligar") { projector.power(true) }, btn("Espera") { projector.power(false) },
                btn("Início") { projector.key("inicio", 1) }, btn("Voltar") { projector.key("voltar", 1) }), busy, ::act)
            Remote(listOf(btn("◀") { projector.key("esquerda", 1) }, btn("▲") { projector.key("cima", 1) },
                btn("▼") { projector.key("baixo", 1) }, btn("▶") { projector.key("direita", 1) }), busy, ::act)
            Remote(listOf(btn("OK") { projector.key("ok", 1) }, btn("⏯") { projector.key("play pause", 1) },
                btn("Vol −") { projector.volume("menos", 1) }, btn("Vol +") { projector.volume("mais", 1) }), busy, ::act)
        }
    }
}

private fun btn(label: String, action: suspend () -> String): Pair<String, suspend () -> String> = label to action

@Composable
private fun Remote(
    buttons: List<Pair<String, suspend () -> String>>,
    busy: Boolean,
    run: (suspend () -> String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.fillMaxWidth()) {
        buttons.forEach { (label, action) ->
            OutlinedButton(enabled = !busy, onClick = { run(action) }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
        }
    }
}

package app.dzz.copilot.glasses

/**
 * Turns the raw link state into a named problem plus the one action that fixes it, so the
 * Óculos screen shows "Ligar Bluetooth" or "Tentar de novo" instead of a loose error string.
 *
 * Pure on purpose (no Android types): the screen gathers [LinkFacts] and renders the result,
 * and the rules are covered by unit tests.
 */
enum class LinkIssue {
    BluetoothOff,
    PermissionMissing,
    HeldByOtherApp,
    RadioError,
    OutOfRange,
    Reconnecting,
    ScanFailed,
    ServiceDiscoveryFailed,
    NoCommandChannel,
    CommandNoReply,
    Unknown,
}

enum class RecoveryAction(val label: String) {
    EnableBluetooth("Ligar Bluetooth"),
    GrantPermission("Permitir acesso"),
    StopOtherApp("Fechar o outro app"),
    BluetoothSettings("Abrir Bluetooth"),
    Retry("Tentar de novo"),
    ReconnectNow("Reconectar agora"),
    ReopenChannel("Reabrir canal"),
    ForceReconnect("Forçar reconexão"),
    Scan("Buscar óculos"),
}

enum class IssueLevel { Info, Warning, Error }

data class LinkFacts(
    val phase: LinkPhase,
    val status: String,
    val lastError: String?,
    val qcChannel: Boolean,
    val alternateChannel: Boolean,
    val bluetoothOn: Boolean,
    val permissionsOk: Boolean,
    val hasSavedDevice: Boolean,
    /** Labels of installed apps known to grab these glasses (e.g. "YAJOR"). */
    val rivalApps: List<String> = emptyList(),
    /** Beken glasses (SMA-2340) talk over Wi‑Fi, so "no QC channel" is normal for them. */
    val wifiGlasses: Boolean = false,
)

data class LinkDiagnosis(
    val issue: LinkIssue,
    val level: IssueLevel,
    val title: String,
    val detail: String,
    val primary: RecoveryAction,
    val secondary: RecoveryAction? = null,
)

/** Apps that hold the glasses' Bluetooth link and keep Aura from getting the command channel. */
data class RivalApp(val packageName: String, val label: String)

object LinkDoctor {
    val knownRivals = listOf(
        RivalApp("com.xinkesmart.aieye", "YAJOR"),
    )

    fun diagnose(f: LinkFacts): LinkDiagnosis? {
        if (!f.permissionsOk) {
            return LinkDiagnosis(
                LinkIssue.PermissionMissing, IssueLevel.Error,
                "Falta permissão de Bluetooth",
                "Sem a permissão de dispositivos próximos o Aura não acha nem conecta os óculos.",
                RecoveryAction.GrantPermission,
            )
        }
        if (!f.bluetoothOn) {
            return LinkDiagnosis(
                LinkIssue.BluetoothOff, IssueLevel.Error,
                "Bluetooth desligado",
                "Ligue o Bluetooth do celular para conectar os óculos.",
                RecoveryAction.EnableBluetooth,
            )
        }
        val ready = f.phase == LinkPhase.Ready && (f.qcChannel || f.alternateChannel || f.wifiGlasses)
        if (ready) return null

        val error = f.lastError.orEmpty()
        val rival = f.rivalApps.firstOrNull()
        val noChannel = !f.wifiGlasses &&
            (f.phase == LinkPhase.Linked || (f.phase == LinkPhase.Ready && !f.qcChannel && !f.alternateChannel))
        val radio = error.contains("(133)") || error.contains("rádio", ignoreCase = true)

        if (rival != null && (noChannel || radio)) {
            return heldBy(rival)
        }
        if (noChannel) {
            return LinkDiagnosis(
                LinkIssue.NoCommandChannel, IssueLevel.Warning,
                "Conectado, mas sem canal de comando",
                "O som pode funcionar, mas foto, visão e importação ainda não. Feche outros apps dos óculos e reabra o canal.",
                RecoveryAction.ReopenChannel,
                RecoveryAction.ForceReconnect,
            )
        }
        return when (f.phase) {
            LinkPhase.Failed -> failed(f, error)
            LinkPhase.Idle -> idle(f, error)
            // Scanning, Connecting, Discovering: in progress, nothing to fix yet.
            else -> null
        }
    }

    private fun heldBy(rival: String) = LinkDiagnosis(
        LinkIssue.HeldByOtherApp, IssueLevel.Warning,
        "Os óculos parecem presos ao $rival",
        "Enquanto o $rival está conectado, os óculos não respondem ao Aura. Toque em Forçar parada na tela do $rival e volte aqui.",
        RecoveryAction.StopOtherApp,
        RecoveryAction.ForceReconnect,
    )

    private fun failed(f: LinkFacts, error: String): LinkDiagnosis = when {
        error.contains("(133)") || error.contains("rádio", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.RadioError, IssueLevel.Error,
            "O Bluetooth do celular travou",
            "Desligue e ligue o Bluetooth e tente de novo. Se continuar, reinicie os óculos.",
            RecoveryAction.BluetoothSettings,
            RecoveryAction.Retry,
        )
        error.contains("expirou", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.OutOfRange, IssueLevel.Warning,
            "Os óculos não responderam",
            "Aproxime os óculos do celular e confira se estão ligados.",
            RecoveryAction.Retry,
        )
        f.status.contains("busca falhou", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.ScanFailed, IssueLevel.Error,
            "A busca por Bluetooth falhou",
            "O Android recusou a busca. Espere alguns segundos e tente de novo.",
            RecoveryAction.Scan,
        )
        f.status.contains("ler serviços", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.ServiceDiscoveryFailed, IssueLevel.Error,
            "Não consegui ler os óculos",
            "A conexão abriu, mas os óculos não mostraram seus serviços. Tente reconectar.",
            RecoveryAction.ForceReconnect,
        )
        f.status.contains("Reconectando", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.Reconnecting, IssueLevel.Info,
            "Reconectando sozinho",
            "A conexão caiu e o Aura está tentando de novo. Você pode adiantar a tentativa.",
            RecoveryAction.ReconnectNow,
        )
        else -> LinkDiagnosis(
            LinkIssue.Unknown, IssueLevel.Error,
            "A conexão falhou",
            error.ifBlank { "Algo deu errado ao falar com os óculos." },
            if (f.hasSavedDevice) RecoveryAction.Retry else RecoveryAction.Scan,
        )
    }

    private fun idle(f: LinkFacts, error: String): LinkDiagnosis? = when {
        error.contains("Sem resposta", ignoreCase = true) ||
            error.contains("canal QC", ignoreCase = true) -> LinkDiagnosis(
            LinkIssue.CommandNoReply, IssueLevel.Warning,
            "Os óculos não responderam ao comando",
            "O canal de comando caiu. Reconectar costuma resolver.",
            RecoveryAction.ForceReconnect,
        )
        error.isNotBlank() -> LinkDiagnosis(
            LinkIssue.Unknown, IssueLevel.Warning,
            "Atenção",
            error,
            if (f.hasSavedDevice) RecoveryAction.Retry else RecoveryAction.Scan,
        )
        else -> null
    }
}

package app.dzz.copilot.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkDoctorTest {
    private fun facts(
        phase: LinkPhase = LinkPhase.Idle,
        status: String = "Desconectado",
        lastError: String? = null,
        qc: Boolean = false,
        bluetoothOn: Boolean = true,
        permissionsOk: Boolean = true,
        rivals: List<String> = emptyList(),
        saved: Boolean = true,
    ) = LinkFacts(phase, status, lastError, qc, false, bluetoothOn, permissionsOk, saved, rivals)

    @Test
    fun readyWithChannelHasNoIssue() {
        assertNull(LinkDoctor.diagnose(facts(phase = LinkPhase.Ready, qc = true)))
    }

    @Test
    fun idleWithoutErrorHasNoIssue() {
        assertNull(LinkDoctor.diagnose(facts()))
    }

    @Test
    fun bluetoothOffAsksToTurnItOn() {
        val d = LinkDoctor.diagnose(facts(bluetoothOn = false))!!
        assertEquals(LinkIssue.BluetoothOff, d.issue)
        assertEquals(RecoveryAction.EnableBluetooth, d.primary)
    }

    @Test
    fun missingPermissionWinsOverBluetoothOff() {
        val d = LinkDoctor.diagnose(facts(bluetoothOn = false, permissionsOk = false))!!
        assertEquals(RecoveryAction.GrantPermission, d.primary)
    }

    @Test
    fun linkedWithoutChannelAndRivalInstalledBlamesTheRival() {
        val d = LinkDoctor.diagnose(facts(phase = LinkPhase.Linked, rivals = listOf("YAJOR")))!!
        assertEquals(LinkIssue.HeldByOtherApp, d.issue)
        assertEquals(RecoveryAction.StopOtherApp, d.primary)
        assertEquals(true, d.title.contains("YAJOR"))
    }

    @Test
    fun linkedWithoutChannelAndNoRivalOffersReopen() {
        val d = LinkDoctor.diagnose(facts(phase = LinkPhase.Linked))!!
        assertEquals(LinkIssue.NoCommandChannel, d.issue)
        assertEquals(RecoveryAction.ReopenChannel, d.primary)
        assertEquals(RecoveryAction.ForceReconnect, d.secondary)
    }

    @Test
    fun gatt133IsRadioErrorOrRivalWhenOneIsInstalled() {
        val error = "O rádio Bluetooth falhou (133). Feche o app DZZ oficial."
        val plain = LinkDoctor.diagnose(facts(phase = LinkPhase.Failed, status = "Reconectando…", lastError = error))!!
        assertEquals(LinkIssue.RadioError, plain.issue)
        val rival = LinkDoctor.diagnose(
            facts(phase = LinkPhase.Failed, status = "Reconectando…", lastError = error, rivals = listOf("YAJOR")),
        )!!
        assertEquals(LinkIssue.HeldByOtherApp, rival.issue)
    }

    @Test
    fun timeoutMeansOutOfRange() {
        val d = LinkDoctor.diagnose(
            facts(phase = LinkPhase.Failed, status = "Reconectando…", lastError = "A conexão expirou. Aproxime os óculos."),
        )!!
        assertEquals(LinkIssue.OutOfRange, d.issue)
        assertEquals(RecoveryAction.Retry, d.primary)
    }

    @Test
    fun droppedLinkIsReconnectingInfo() {
        val d = LinkDoctor.diagnose(
            facts(phase = LinkPhase.Failed, status = "Reconectando…", lastError = "Conexão encerrada"),
        )!!
        assertEquals(LinkIssue.Reconnecting, d.issue)
        assertEquals(IssueLevel.Info, d.level)
        assertEquals(RecoveryAction.ReconnectNow, d.primary)
    }

    @Test
    fun scanFailureOffersScan() {
        val d = LinkDoctor.diagnose(facts(phase = LinkPhase.Failed, status = "A busca falhou", lastError = "Código 2"))!!
        assertEquals(LinkIssue.ScanFailed, d.issue)
        assertEquals(RecoveryAction.Scan, d.primary)
    }

    @Test
    fun commandWithoutReplySuggestsForceReconnect() {
        val d = LinkDoctor.diagnose(facts(lastError = "Sem resposta do óculos no modo foto."))!!
        assertEquals(LinkIssue.CommandNoReply, d.issue)
        assertEquals(RecoveryAction.ForceReconnect, d.primary)
    }

    @Test
    fun unknownFailureWithoutSavedDeviceOffersScan() {
        val d = LinkDoctor.diagnose(facts(phase = LinkPhase.Failed, status = "?", lastError = "x", saved = false))!!
        assertEquals(LinkIssue.Unknown, d.issue)
        assertEquals(RecoveryAction.Scan, d.primary)
    }

    @Test
    fun wifiGlassesWithoutQcAreFine() {
        val beken = facts(phase = LinkPhase.Ready).copy(wifiGlasses = true)
        assertNull(LinkDoctor.diagnose(beken))
        val linked = facts(phase = LinkPhase.Linked, rivals = listOf("YAJOR")).copy(wifiGlasses = true)
        assertNull(LinkDoctor.diagnose(linked))
    }

    @Test
    fun inProgressPhasesAreQuiet() {
        assertNull(LinkDoctor.diagnose(facts(phase = LinkPhase.Connecting)))
        assertNull(LinkDoctor.diagnose(facts(phase = LinkPhase.Scanning)))
    }
}

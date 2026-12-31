package com.avtech.avbandix.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.LockInput
import com.avtech.avbandix.data.LockKind
import com.avtech.avbandix.data.LockResult
import com.avtech.avbandix.data.Step
import com.avtech.avbandix.data.buildLock
import com.avtech.avbandix.data.qmi.Rat

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Number,
    imeAction: ImeAction = ImeAction.Next,
    onChange: (String) -> Unit
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) },
            onDone = { focus.clearFocus() }
        ),
    )
}

@Composable
private fun LockRow(title: String, detail: String, enabled: Boolean, onLock: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Muted(detail)
        }
        FilledTonalButton(onClick = onLock, enabled = enabled) { Text("Lock") }
    }
}

@Composable
fun CellLockScreen(ui: UiState, vm: AppViewModel) {
    var kind by rememberSaveable { mutableStateOf(LockKind.LTE) }
    var channel by rememberSaveable { mutableStateOf("") }
    var pcis by rememberSaveable { mutableStateOf("") }
    var scs by rememberSaveable { mutableStateOf("30") }
    var band by rememberSaveable { mutableStateOf("") }
    var gnbs by rememberSaveable { mutableStateOf("") }
    var idBits by rememberSaveable { mutableStateOf("24") }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Step?>(null) }

    pending?.let { step ->
        Confirm(
            "Lock SIM ${ui.sim} to this cell?",
            "${step.label}\n\nA lock can leave the phone without service if that cell isn't reachable." +
                if (ui.settings.safetyGuard) " Safety guard removes it if service doesn't return within 30 s; keep the app open." else " Safety guard is off.",
            "Lock", { pending = null }, { vm.lockCell(step) },
        )
    }

    Page {
        if (!ui.online) {
            item { ConnectionCard(ui, vm) }
            return@Page
        }
        item { SimSelector(ui, vm) }
        val m = ui.modem
        item {
            Panel(title = "Current locks", subtitle = "Read back from the modem") {
                InfoRow("LTE", when {
                    m == null || !m.lteLockValid -> "Not reported"
                    m.lteLocks.isEmpty() -> "No LTE cell lock"
                    else -> m.lteLocks.joinToString("\n") { "PCI ${it.pci} · EARFCN ${it.earfcn}" }
                })
                InfoRow("NR", m?.nrLock?.description ?: "Not reported")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::clearLteLock, enabled = ui.canWrite) { Text("Clear LTE") }
                    OutlinedButton(onClick = vm::clearNrLock, enabled = ui.canWrite) { Text("Clear NR") }
                }
                if (m?.lteLocks?.isNotEmpty() == true) Muted("The modem reports LTE lock EARFCNs as 16-bit, so values above 65535 read back truncated.")
            }
        }
        item {
            val live = ui.live
            Panel(title = "Lock from live cells", subtitle = "What the modem measures right now") {
                var any = false
                live?.primary?.takeIf { it.rat == Rat.LTE && it.pci != null && it.channel != null }?.let { c ->
                    any = true
                    LockRow("Serving LTE ${c.band ?: ""} · PCI ${c.pci}", "EARFCN ${c.channel} · ${c.rsrp.num("dBm")}", ui.canWrite) {
                        val r = buildLock(LockKind.LTE, LockInput(channel = "${c.channel}", pcis = "${c.pci}"))
                        if (r is LockResult.Ok) pending = r.step
                    }
                }
                live?.cells?.firstOrNull { it.rat == Rat.NR && it.pci != null && it.channel != null && it.band != null }?.let { c ->
                    val spacing = live.nrScsKhz
                    any = true
                    LockRow("Serving NR ${c.band} · PCI ${c.pci}", "ARFCN ${c.channel} · ${spacing?.let { "$it kHz" } ?: "SCS not reported, use manual"}", ui.canWrite && spacing != null) {
                        val r = buildLock(LockKind.NR_PCI, LockInput("${c.channel}", "${c.pci}", "$spacing", c.band!!))
                        if (r is LockResult.Ok) pending = r.step
                    }
                }
                live?.neighbors?.filter { it.pci != null }?.take(12)?.forEach { n ->
                    any = true
                    HorizontalDivider()
                    LockRow("Neighbour PCI ${n.pci}", "EARFCN ${n.channel} · ${n.rsrp.num("dBm")} · ${n.rsrq.num("dB")}", ui.canWrite) {
                        val r = buildLock(LockKind.LTE, LockInput(channel = "${n.channel}", pcis = "${n.pci}"))
                        if (r is LockResult.Ok) pending = r.step
                    }
                }
                if (!any) Muted("No lockable cells reported yet.")
                if (ui.paused) Muted("Live reads are paused.")
                else if (any) {
                    Spacer(Modifier.height(4.dp))
                    FilledTonalButton(onClick = vm::togglePaused) { Text("Pause list") }
                }
                if (ui.paused) FilledTonalButton(onClick = vm::togglePaused) { Text("Resume live reads") }
            }
        }
        item {
            Panel(title = "Manual lock", subtitle = "Not every modem accepts every type") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LockKind.entries.forEach {
                        FilterChip(selected = kind == it, onClick = { kind = it; error = null }, label = { Text(it.title) })
                    }
                }
                if (kind == LockKind.NR_GNB) {
                    Field("gNB IDs (comma separated)", gnbs, KeyboardType.Text, ImeAction.Next) { gnbs = it }
                    Field("gNB ID length in bits (22–32)", idBits, KeyboardType.Number, ImeAction.Done) { idBits = it }
                } else {
                    Field(if (kind == LockKind.LTE) "EARFCN" else "NR-ARFCN", channel, KeyboardType.Number, ImeAction.Next) { channel = it }
                    if (kind != LockKind.NR_ARFCN) {
                        val many = kind != LockKind.NR_PCI
                        Field(if (many) "PCIs (comma separated)" else "PCI", pcis, if (many) KeyboardType.Text else KeyboardType.Number, ImeAction.Next) { pcis = it }
                    }
                    if (kind != LockKind.LTE) {
                        Spacer(Modifier.height(8.dp))
                        Muted("Subcarrier spacing (kHz)")
                        Segments(listOf("15", "30", "60", "120", "240").map { it to it }, scs, true, { scs = it })
                    }
                    if (kind == LockKind.NR_PCI || kind == LockKind.NR_MULTI) Field("NR band number (e.g. 78)", band, KeyboardType.Number, ImeAction.Done) { band = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = ui.canWrite,
                    onClick = {
                        when (val r = buildLock(kind, LockInput(channel, pcis, scs, band, gnbs, idBits))) {
                            is LockResult.Ok -> { error = null; pending = r.step }
                            is LockResult.Error -> error = r.message
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Review lock") }
            }
        }
    }
}

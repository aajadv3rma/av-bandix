package com.avtech.avbandix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.Forcing
import com.avtech.avbandix.data.ModemState
import com.avtech.avbandix.data.RAT_KEYS
import com.avtech.avbandix.data.Tech
import com.avtech.avbandix.data.nrModeLabel
import com.avtech.avbandix.data.planForcing
import com.avtech.avbandix.data.ratLabel

private fun Forcing.of(t: Tech) = when (t) {
    Tech.GSM -> gsm; Tech.WCDMA -> wcdma; Tech.LTE -> lte
    Tech.NR_SA -> nrSa; Tech.NR_NSA -> nrNsa; Tech.NR -> (nrSa + nrNsa).distinct()
}

private fun Forcing.with(t: Tech, v: List<Int>) = when (t) {
    Tech.GSM -> copy(gsm = v); Tech.WCDMA -> copy(wcdma = v); Tech.LTE -> copy(lte = v)
    Tech.NR_SA -> copy(nrSa = v); Tech.NR_NSA -> copy(nrNsa = v); Tech.NR -> copy(nrSa = v, nrNsa = v)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandGroup(tech: Tech, supported: List<Int>, selected: List<Int>, enabled: Boolean, onChange: (List<Int>) -> Unit) {
    Panel(
        title = tech.title,
        subtitle = "${selected.count { it in supported }} of ${supported.size} allowed",
    ) {
        Row {
            TextButton(enabled = enabled, onClick = { onChange(supported) }) { Text("Select all") }
            TextButton(enabled = enabled, onClick = { onChange(emptyList()) }) { Text("Clear") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            supported.forEach { band ->
                val on = band in selected
                FilterChip(
                    selected = on,
                    enabled = enabled,
                    onClick = { onChange(if (on) selected - band else (selected + band).sorted()) },
                    label = { Text(tech.label(band)) },
                    leadingIcon = if (on) ({ Icon(Icons.Outlined.Check, null) }) else null,
                )
            }
        }
        if (selected.isEmpty()) Muted("An empty selection is never sent; this group will stay as it is.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BandsScreen(ui: UiState, vm: AppViewModel) {
    val modem: ModemState? = ui.modem?.takeIf { it.valid }
    val saved = modem?.forcing()
    // Edits are dropped whenever the modem reports a different configuration.
    var draft by remember(saved, ui.sim) { mutableStateOf(saved) }
    var confirm by remember { mutableStateOf(false) }

    val plan = if (modem != null) draft?.let { planForcing(it, modem) } else null
    val dirty = draft != saved

    if (confirm && plan != null) {
        Confirm(
            "Apply to SIM ${ui.sim}?",
            (plan.steps.map { "• ${it.label}" } + plan.notes).joinToString("\n").ifEmpty { "Nothing to change." } +
                if (ui.settings.safetyGuard) "\n\nSafety guard restores these if service doesn't return within 30 s. Keep the app open." else "\n\nSafety guard is off.",
            "Apply", { confirm = false }, { draft?.let { vm.applyForcing(it) } },
        )
    }

    androidx.compose.foundation.layout.Column {
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
            Page {
                if (!ui.online) {
                    item(key = "conn_card", contentType = "card") { ConnectionCard(ui, vm) }
                    return@Page
                }
                item(key = "sim_select", contentType = "sim") { SimSelector(ui, vm) }
                val d = draft
                val hw = modem?.hardware
                if (modem == null || d == null) {
                    item(key = "modem_unavailable", contentType = "muted") { Muted("Modem configuration not available. Use refresh to retry.") }
                    return@Page
                }
                item(key = "radio_techs", contentType = "panel") {
                    Panel(title = "Radio technologies", subtitle = "At least one must stay enabled") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RAT_KEYS.forEach { key ->
                                val on = key in d.rats
                                FilterChip(
                                    selected = on,
                                    enabled = ui.canWrite,
                                    onClick = { if (!on) draft = d.copy(rats = d.rats + key) else if (d.rats.size > 1) draft = d.copy(rats = d.rats - key) },
                                    label = { Text(ratLabel(key)) },
                                    leadingIcon = if (on) ({ Icon(Icons.Outlined.Check, null) }) else null,
                                )
                            }
                        }
                    }
                }
                item(key = "nr_mode", contentType = "panel") {
                    Panel(title = "NR operating mode", subtitle = "Modem reports: ${nrModeLabel(modem.nrMode)}") {
                        Segments(
                            listOf("both" to "SA + NSA", "sa" to "SA only", "nsa" to "NSA only"),
                            d.nrMode, ui.canWrite, { draft = d.copy(nrMode = it) },
                        )
                    }
                }
                if (hw == null) {
                    item(key = "hw_unavailable", contentType = "panel") { Panel(title = "Band list unavailable") { Muted("The modem did not report hardware bands, so band editing is disabled.") } }
                    return@Page
                }
                val nrTechs = if (modem.independentNr == true) listOf(Tech.NR_SA, Tech.NR_NSA) else listOf(Tech.NR)
                (listOf(Tech.LTE) + nrTechs + listOf(Tech.WCDMA, Tech.GSM)).forEach { tech ->
                    if (hw.of(tech).isNotEmpty()) item(key = tech.name, contentType = "band_group") {
                        BandGroup(tech, hw.of(tech), d.of(tech), ui.canWrite) { draft = d.with(tech, it) }
                    }
                }
                if (modem.independentNr != true && hw.nr.isNotEmpty()) item(key = "nr_mask_note", contentType = "muted") {
                    Muted(
                        if (modem.independentNr == false) "This modem rejects separate SA/NSA masks, so one combined NR mask is offered."
                        else "Separate SA/NSA support couldn't be confirmed, so one combined NR mask is offered."
                    )
                }
                item(key = "restore_bands_btn", contentType = "button") {
                    OutlinedButton(enabled = ui.canWrite, onClick = vm::resetBands, modifier = Modifier.fillMaxWidth()) {
                        Text("Restore all hardware bands")
                    }
                }
            }
        }
        if (dirty && ui.online) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp) {
                Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Muted("Unapplied changes", Modifier.weight(1f))
                    TextButton(onClick = { draft = saved }) { Text("Discard") }
                    Spacer(Modifier.height(1.dp))
                    Button(enabled = ui.canWrite, onClick = { confirm = true }) { Text("Review & apply") }
                }
            }
        }
    }
}

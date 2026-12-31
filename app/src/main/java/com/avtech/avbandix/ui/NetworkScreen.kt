package com.avtech.avbandix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.Cell
import com.avtech.avbandix.data.qmi.Rat
import java.util.Locale

@Composable
private fun CellCard(c: Cell) {
    Panel(
        title = "${c.rat.label} ${c.band ?: ""} · ${c.role}",
        subtitle = listOfNotNull(
            c.channel?.let { (if (c.rat == Rat.NR) "ARFCN " else if (c.rat == Rat.LTE) "EARFCN " else "Channel ") + it },
            c.pci?.let { (if (c.rat == Rat.WCDMA) "PSC " else "PCI ") + it },
            c.bandwidthMhz?.num("MHz"),
        ).joinToString(" · "),
    ) {
        Row(Modifier.fillMaxWidth()) {
            listOf("RSRP" to c.rsrp.num("dBm"), "RSRQ" to c.rsrq.num("dB"), "SINR" to c.snr.num("dB")).forEach { (k, v) ->
                Column(Modifier.weight(1f)) {
                    Muted(if (c.rat == Rat.WCDMA && k == "RSRP") "RSCP" else if (c.rat == Rat.GSM && k == "RSRP") "RSSI" else k)
                    Text(v, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun NetworkScreen(ui: UiState, vm: AppViewModel) {
    val context = LocalContext.current
    val live = ui.live
    val snrHistory = androidx.compose.runtime.remember(ui.history) { ui.history.map { it.snr } }
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    Page {
        if (!ui.online) {
            item(key = "conn_card", contentType = "card") { ConnectionCard(ui, vm) }
            return@Page
        }
        item(key = "sim_select", contentType = "sim") { SimSelector(ui, vm) }
        item(key = "control_actions", contentType = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = vm::togglePaused) {
                    Icon(if (ui.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (ui.paused) "Resume" else "Pause")
                }
                OutlinedButton(
                    enabled = ui.history.isNotEmpty(),
                    onClick = {
                        val csv = buildString {
                            appendLine("timestamp_ms,technology,band,rsrp_dbm,sinr_db")
                            ui.history.forEach { appendLine("${it.time},${it.technology},${it.band.orEmpty()},${it.rsrp ?: ""},${it.snr?.let { v -> "%.1f".format(Locale.US, v) } ?: ""}") }
                        }
                        shareText(context, "AV Bandix signal session", csv)
                    },
                ) {
                    Icon(Icons.Outlined.IosShare, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
            }
        }
        ui.liveError?.let { e -> item(key = "live_error", contentType = "error") { Panel(title = "Live read failed") { Muted(e) } } }
        if (live == null) {
            item(key = "waiting_modem", contentType = "muted") { Muted("Waiting for the first modem reading…") }
            return@Page
        }
        item(key = "registration", contentType = "panel") {
            Panel(title = "Registration", subtitle = "Updated ${clock(live.takenAt)}" + if (ui.paused) " · paused" else "") {
                InfoRow("State", when (live.inService) { true -> "In service"; false -> "No service"; null -> "Unknown" })
                InfoRow("Technology", live.technology)
                InfoRow("PLMN", live.plmn ?: "—")
                InfoRow("Operator", live.operator ?: "—")
                InfoRow("Roaming", when (live.roaming) { true -> "Yes"; false -> "No"; null -> "—" })
                InfoRow("TAC / LAC", live.tac?.toString() ?: "—")
                InfoRow("Cell ID", live.cellId?.toString() ?: "—")
                InfoRow("LTE RSSI", live.lteRssi?.let { "$it dBm" } ?: "—")
            }
        }
        items(live.cells, key = { "${it.rat.name}_${it.channel}_${it.pci}_${it.role}" }, contentType = { "cell_card" }) { CellCard(it) }
        item(key = "sinr_trend", contentType = "trend") {
            Panel(title = "SINR trend", subtitle = "Primary cell") {
                if (ui.history.none { it.snr != null }) Muted("The modem has not reported SINR.")
                else Trend(snrHistory, -10.0, 30.0, tertiaryColor)
            }
        }
        item(key = "neighbour_cells", contentType = "panel") {
            Panel(title = "Neighbour cells", subtitle = "${live.neighbors.size} LTE neighbours reported") {
                if (live.neighbors.isEmpty()) Muted("None reported right now.")
                live.neighbors.take(30).forEachIndexed { i, n ->
                    if (i > 0) HorizontalDivider()
                    InfoRow("PCI ${n.pci ?: "—"} · EARFCN ${n.channel}", "${n.rsrp.num("dBm")} / ${n.rsrq.num("dB")}")
                }
                if (live.nrArfcns.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    InfoRow("NR-ARFCNs listed", live.nrArfcns.joinToString())
                }
            }
        }
        if (live.failedReads.isNotEmpty()) item(key = "failed_reads", contentType = "muted") {
            Muted("Not answered by this modem in the last round: ${live.failedReads.joinToString()}.")
        }
    }
}

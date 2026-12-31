package com.avtech.avbandix.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.nrModeLabel
import com.avtech.avbandix.data.ratLabel

@Composable
private fun Hero(ui: UiState) {
    val live = ui.live
    val cell = live?.primary
    val rsrp = cell?.rsrp
    val level by animateFloatAsState(
        rsrp?.let { ((it + 120) / 50).toFloat().coerceIn(0f, 1f) } ?: 0f, tween(700), label = "gauge",
    )
    val containerColor = MaterialTheme.colorScheme.primaryContainer
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    val trackColor = contentColor.copy(alpha = 0.18f)
    val progressColor = MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "SIM ${ui.sim} · " + if (live != null) "LIVE FROM MODEM" else "NO LIVE DATA",
                        color = contentColor.copy(alpha = .7f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        live?.technology ?: if (ui.online) "Reading…" else "Offline",
                        color = contentColor,
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        live?.let { listOfNotNull(it.operator, it.plmn, if (it.roaming == true) "Roaming" else null).joinToString(" · ") }
                            ?.ifEmpty { "No network identity reported" } ?: "Waiting for modem data",
                        color = contentColor.copy(alpha = .8f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    Canvas(
                        Modifier.size(104.dp).drawWithCache {
                            val w = 10.dp.toPx()
                            val arc = Size(size.width - w, size.height - w)
                            val at = Offset(w / 2, w / 2)
                            val stroke = Stroke(w, cap = StrokeCap.Round)
                            onDrawBehind {
                                drawArc(trackColor, 135f, 270f, false, at, arc, style = stroke)
                                if (level > 0f) drawArc(progressColor, 135f, 270f * level, false, at, arc, style = stroke)
                            }
                        }
                    ) {}
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(rsrp?.toInt()?.toString() ?: "—", color = contentColor, style = MaterialTheme.typography.headlineMedium)
                        Text("dBm RSRP", color = contentColor.copy(alpha = .7f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                HeroStat("Band", cell?.band ?: "—", contentColor, Modifier.weight(1f))
                HeroStat("PCI", cell?.pci?.toString() ?: "—", contentColor, Modifier.weight(1f))
                HeroStat("SINR", cell?.snr.num("dB"), contentColor, Modifier.weight(1f))
                HeroStat("Signal", quality(rsrp), contentColor, Modifier.weight(1.2f))
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, contentColor: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = contentColor.copy(alpha = .65f), style = MaterialTheme.typography.labelSmall)
        Text(value, color = contentColor, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

@Composable
private fun Action(icon: ImageVector, title: String, body: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Muted(body)
        }
    }
}

@Composable
fun DashboardScreen(ui: UiState, vm: AppViewModel, go: (String) -> Unit) {
    var confirmRestore by remember { mutableStateOf(false) }
    if (confirmRestore) {
        Confirm(
            "Restore everything?",
            "Clears cell locks and manual PLMN, restores all hardware-supported bands and radio technologies, and sets NR to SA + NSA on SIM ${ui.sim}.",
            "Restore", { confirmRestore = false }, vm::restoreEverything,
        )
    }
    val rsrpHistory = remember(ui.history) { ui.history.map { it.rsrp } }
    val primaryColor = MaterialTheme.colorScheme.primary
    Page {
        if (!ui.online) item(key = "conn_card", contentType = "card") { ConnectionCard(ui, vm) }
        if (ui.online) item(key = "sim_select", contentType = "sim") { SimSelector(ui, vm) }
        item(key = "hero_card", contentType = "hero") { Hero(ui) }
        if (ui.online) {
            ui.liveError?.let { e -> item(key = "live_error", contentType = "error") { Panel(title = "Live read failed") { Muted(e) } } }
            item(key = "signal_trend", contentType = "trend") {
                Panel(title = "Signal trend", subtitle = "Primary cell RSRP, last ${minOf(ui.history.size, 60)} readings") {
                    if (ui.history.none { it.rsrp != null }) Muted("No signal measurements yet.")
                    else Trend(rsrpHistory, -130.0, -60.0, primaryColor)
                }
            }
            item(key = "active_forcing", contentType = "forcing") {
                Panel(title = "Active forcing", subtitle = "As stored by the modem for SIM ${ui.sim}") {
                    val m = ui.modem
                    if (m == null || !m.valid) Muted("Modem configuration not available.") else {
                        InfoRow("Radio technologies", m.rats.joinToString { ratLabel(it) }.ifEmpty { "None reported" })
                        InfoRow("LTE bands", "${m.lte.size} of ${m.hardware?.lte?.size ?: "?"}")
                        InfoRow("NR SA / NSA", "${m.nrSa.size} / ${m.nrNsa.size} of ${m.hardware?.nr?.size ?: "?"}")
                        InfoRow("NR mode", nrModeLabel(m.nrMode))
                        InfoRow("Cell lock", listOfNotNull("LTE".takeIf { m.lteLocks.isNotEmpty() }, "NR".takeIf { m.nrLock.active }).joinToString(" + ").ifEmpty { "None reported" })
                        InfoRow("Network selection", m.manualPlmn?.let { "Manual $it" } ?: "No manual PLMN reported")
                    }
                }
            }
        }
        item(key = "nav_actions_1", contentType = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Action(Icons.Outlined.Tune, "Bands & RAT", "Choose what the modem may use", Modifier.weight(1f)) { go("bands") }
                Action(Icons.Outlined.CellTower, "Cell lock", "Pin to a specific cell", Modifier.weight(1f)) { go("cells") }
            }
        }
        item(key = "nav_actions_2", contentType = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Action(Icons.Outlined.Bookmarks, "Profiles", "${ui.profiles.size} saved", Modifier.weight(1f)) { go("profiles") }
                Action(Icons.Outlined.RestartAlt, "Restore all", if (ui.canWrite) "Lift every restriction" else "Needs modem link", Modifier.weight(1f)) {
                    if (ui.canWrite) confirmRestore = true
                }
            }
        }
    }
}

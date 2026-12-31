package com.avtech.avbandix.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.Link
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.Profile
import com.avtech.avbandix.data.Tech
import com.avtech.avbandix.data.nrModeLabel
import com.avtech.avbandix.data.planForcing
import com.avtech.avbandix.data.ratLabel
import com.avtech.avbandix.ui.theme.Bad
import com.avtech.avbandix.ui.theme.Good
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProfilesScreen(ui: UiState, vm: AppViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var applying by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    val modem = ui.modem?.takeIf { it.valid }

    applying?.let { p ->
        val plan = modem?.let { planForcing(p.forcing, it) }
        Confirm(
            "Apply \"${p.name}\" to SIM ${ui.sim}?",
            plan?.let { (it.steps.map { s -> "• ${s.label}" } + it.notes).joinToString("\n").ifEmpty { "The modem already matches this profile." } }.orEmpty() +
                "\n\nProfiles don't include cell locks or PLMN selection.",
            "Apply", { applying = null }, { vm.applyProfile(p) },
        )
    }
    deleting?.let { p ->
        Confirm("Delete profile?", "\"${p.name}\" will be removed from this app. The modem isn't changed.", "Delete", { deleting = null }) { vm.deleteProfile(p.id) }
    }

    Page {
        if (!ui.online) item { ConnectionCard(ui, vm) } else item { SimSelector(ui, vm) }
        item {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            Panel(title = "Save current setup", subtitle = "RAT, band masks and NR mode of SIM ${ui.sim}") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Profile name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = modem != null && name.isNotBlank(),
                    onClick = { vm.saveProfile(name); name = ""; focus.clearFocus() },
                ) { Text("Save from modem") }
                if (modem == null) Muted("Connect to the modem to capture a profile.")
            }
        }
        if (ui.profiles.isEmpty()) item {
            Empty(Icons.Outlined.BookmarkAdd, "No profiles yet", "Capture setups like \"Home 5G\" or \"Rural LTE\" and switch in two taps.")
        }
        items(ui.profiles.reversed(), key = { it.id }) { p ->
            val f = p.forcing
            Panel(
                title = p.name,
                subtitle = "From SIM ${p.savedFromSim} · ${clock(p.id)}",
                trailing = { IconButton(onClick = { deleting = p }) { Icon(Icons.Outlined.Delete, "Delete ${p.name}") } },
            ) {
                InfoRow("Technologies", f.rats.joinToString { ratLabel(it) })
                InfoRow("LTE", f.lte.joinToString { Tech.LTE.label(it) }.ifEmpty { "—" })
                InfoRow("NR SA", f.nrSa.joinToString { Tech.NR.label(it) }.ifEmpty { "—" })
                InfoRow("NR NSA", f.nrNsa.joinToString { Tech.NR.label(it) }.ifEmpty { "—" })
                InfoRow("NR mode", nrModeLabel(f.nrMode))
                Button(onClick = { applying = p }, enabled = ui.canWrite) { Text("Apply to SIM ${ui.sim}") }
            }
        }
    }
}

@Composable
fun ToolsScreen(ui: UiState, vm: AppViewModel) {
    var mcc by rememberSaveable { mutableStateOf("") }
    var mnc by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    confirm?.let { (title, body, run) -> Confirm(title, body, "Continue", { confirm = null }, run) }

    Page {
        if (!ui.online) {
            item { ConnectionCard(ui, vm) }
            return@Page
        }
        item { SimSelector(ui, vm) }
        item {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            Panel(title = "Manual network (PLMN)", subtitle = ui.modem?.manualPlmn?.let { "Manual selection: $it" } ?: "No manual PLMN reported") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mcc,
                        onValueChange = { mcc = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.weight(1f),
                        label = { Text("MCC") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) }),
                    )
                    OutlinedTextField(
                        value = mnc,
                        onValueChange = { mnc = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.weight(1f),
                        label = { Text("MNC") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = ui.canWrite && mcc.length == 3 && mnc.length >= 2,
                        onClick = {
                            confirm = Triple("Select $mcc-$mnc manually?", "The phone loses service if your SIM can't register on this network.") {
                                vm.setPlmn(mcc.toInt(), mnc.toInt())
                            }
                        },
                    ) { Text("Lock PLMN") }
                    OutlinedButton(enabled = ui.canWrite, onClick = vm::clearPlmn) { Text("Automatic") }
                }
            }
        }
        item {
            Panel(title = "Usage preference", subtitle = "Hint to the modem; some ignore or reject it") {
                Segments(listOf("voice" to "Voice centric", "data" to "Data centric"), ui.modem?.usage, ui.canWrite, vm::setUsage)
            }
        }
        item {
            Panel(title = "Network re-attach", subtitle = "Packet-service detach, then attach") {
                Button(enabled = ui.canWrite, onClick = {
                    confirm = Triple("Re-attach now?", "Mobile data drops briefly. If the attach step is refused, toggle airplane mode to recover.") { vm.reattach() }
                }) { Text("Re-attach") }
            }
        }
        item {
            Panel(title = "Recovery", subtitle = "Undo restrictions on SIM ${ui.sim}") {
                Button(enabled = ui.canWrite, onClick = {
                    confirm = Triple("Restore everything?", "Clears cell locks and manual PLMN and restores all hardware bands and technologies.") { vm.restoreEverything() }
                }) { Text("Restore everything") }
            }
        }
    }
}

@Composable
fun ActivityScreen(ui: UiState, vm: AppViewModel) {
    val context = LocalContext.current
    Page {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = ui.log.isNotEmpty(), onClick = {
                    shareText(context, "AV Bandix activity log", ui.log.joinToString("\n") {
                        "${clock(it.time)} SIM${it.sim} ${if (it.ok) "OK" else "FAIL"} ${it.action}: ${it.detail}"
                    })
                }) { Text("Export") }
                TextButton(enabled = ui.log.isNotEmpty(), onClick = vm::clearLog) { Text("Clear") }
            }
        }
        if (ui.log.isEmpty()) item { Empty(Icons.Outlined.History, "Nothing logged", "Every connection and modem command appears here with its real result.") }
        items(ui.log) { e ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (e.ok) Good else Bad)
                    Spacer(Modifier.width(10.dp))
                    Text(e.action, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Muted("SIM ${e.sim}")
                }
                Muted((if (e.ok) "Succeeded" else "Failed") + " · ${clock(e.time)}")
                if (e.detail.isNotBlank()) Text(e.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Toggle(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Muted(body)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange)
    }
}

@Composable
fun SettingsScreen(ui: UiState, vm: AppViewModel) {
    Page {
        item {
            Panel(title = "Preferences") {
                Toggle("Safety guard", "Revert band, RAT or PLMN changes, or clear a new cell lock, if service doesn't return within 30 s. Works only while the app is running.",
                    ui.settings.safetyGuard) { vm.saveSettings(ui.settings.copy(safetyGuard = it)) }
                Spacer(Modifier.height(12.dp))
                Toggle("Connect on launch", "Request root and start the helper automatically.", ui.settings.autoConnect) {
                    vm.saveSettings(ui.settings.copy(autoConnect = it))
                }
                Spacer(Modifier.height(12.dp))
                Toggle("Follow system theme", "The toggle on the dashboard overrides this.", ui.settings.dark == null) {
                    vm.saveSettings(ui.settings.copy(dark = if (it) null else false))
                }
            }
        }
        item {
            Panel(title = "Device check", subtitle = "Only a successful connection proves compatibility") {
                val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
                InfoRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
                InfoRow("Chipset reported", soc)
                InfoRow("Android 11 or newer", "Yes (${Build.VERSION.RELEASE})")
                InfoRow("ARM64", if ("arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS) "Yes" else "No — unsupported")
                InfoRow("Root + QMI/QRTR", when (ui.link) {
                    Link.ONLINE -> "Verified"; Link.CONNECTING -> "Checking…"; Link.FAILED -> ui.failure?.title ?: "Failed"; Link.OFFLINE -> "Not tested"
                })
                InfoRow("Root helper", ui.daemonVersion?.let { "qcom-bandlockd $it" } ?: "Not started")
                if (ui.online) OutlinedButton(onClick = vm::disconnect) { Text("Stop helper & disconnect") }
                else Button(onClick = vm::connect, enabled = ui.link != Link.CONNECTING) { Text("Connect") }
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val context = LocalContext.current
    var showLicense by rememberSaveable { mutableStateOf(false) }
    val license by produceState<List<String>>(emptyList(), showLicense) {
        if (showLicense) value = withContext(Dispatchers.IO) {
            context.assets.open("LICENSE.txt").bufferedReader().readText().split("\n\n")
        }
    }
    Page {
        item {
            Panel(title = "AV Bandix", subtitle = "Version 1.0 · AVTech") {
                Text("Controls the Qualcomm modem through QMI over QRTR using a root helper.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Panel(title = "Requirements & limits") {
                listOf(
                    "Root (Magisk, KernelSU or similar), Android 11+, ARM64.",
                    "A Qualcomm modem reachable over QRTR. Behaviour varies by chipset, firmware and vendor.",
                    "On start, the helper reads NR SA/NSA masks and writes the same values back to test support.",
                    "Settings are written to the modem and can survive reboots and uninstalling this app. Restore before uninstalling.",
                    "Not included: DIAG metrics (MIMO, MCS, throughput), EARFCN-only EFS lock, data-SIM switching and replay.",
                    "Band locking may be restricted by carrier or local rules. It can interrupt calls, including emergency calls.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        item {
            Panel(title = "Open source", subtitle = "GNU GPL v3.0 · no warranty") {
                Text(
                    "The root helper (qcom-bandlockd 5.0.1) and QMI decoders come from Fronsipswu/qcom-band-menu, with thanks to h3nnes and the libqmi project. The helper's C source ships inside this app.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row {
                    TextButton(onClick = { showLicense = !showLicense }) { Text(if (showLicense) "Hide licence" else "Read licence") }
                }
            }
        }
        if (showLicense) items(license) { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
    }
}

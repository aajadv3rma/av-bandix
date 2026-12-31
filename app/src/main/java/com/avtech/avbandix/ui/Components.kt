package com.avtech.avbandix.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.avtech.avbandix.AppViewModel
import com.avtech.avbandix.Link
import com.avtech.avbandix.UiState
import com.avtech.avbandix.data.Failure
import com.avtech.avbandix.data.qmi.SimSlotStatus
import com.avtech.avbandix.ui.theme.Warn

@Composable
fun Page(content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 720.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        if (subtitle != null) Muted(subtitle)
                    }
                    trailing?.invoke()
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Dot(color: Color) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Surface(color = color.copy(alpha = 0.12f), shape = MaterialTheme.shapes.small) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(color)
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(
            value,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
fun Segments(options: List<Pair<String, String>>, selected: String?, enabled: Boolean, onSelect: (String) -> Unit, disabled: Set<String> = emptySet()) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (key, label) ->
            SegmentedButton(
                selected = key == selected,
                onClick = { onSelect(key) },
                enabled = enabled && key !in disabled,
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
            ) { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
fun SimSelector(ui: UiState, vm: AppViewModel) {
    val off = ui.simStatus.indices.filter { ui.simStatus[it] == SimSlotStatus.NO_SIM }.map { (it + 1).toString() }.toSet()
    Segments(
        (1..2).map { n ->
            "$n" to "SIM $n" + when (ui.simStatus[n - 1]) {
                SimSlotStatus.NO_SIM -> " · empty"
                SimSlotStatus.DISABLED -> " · off"
                else -> ""
            }
        },
        "${ui.sim}",
        ui.busy == null && ui.guard == null,
        { vm.selectSim(it.toInt()) },
        off,
    )
}

/** Shown instead of controls whenever there is no live modem link. */
@Composable
fun ConnectionCard(ui: UiState, vm: AppViewModel) {
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (ui.link == Link.CONNECTING) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Starting root helper…", style = MaterialTheme.typography.titleMedium)
                Muted("Approve the superuser prompt if one appears.")
            } else {
                val failed = ui.link == Link.FAILED
                Icon(
                    Icons.Outlined.PowerSettingsNew, null, Modifier.size(36.dp),
                    tint = if (failed) Warn else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (failed) ui.failure?.title ?: "Connection failed" else "Modem not connected",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (failed) ui.failureDetail else
                        "Needs root, a Qualcomm modem exposing QMI over QRTR, ARM64 and Android 11+. No readings are shown until the real modem answers.",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                if (ui.failure == Failure.SELINUX && failed) {
                    Muted("You can add one SELinux rule (app → root socket connect) using Magisk or KernelSU. It lasts until reboot.")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = vm::allowSocketRuleAndRetry) { Text("Add rule and retry") }
                    TextButton(onClick = vm::connect) { Text("Retry without it") }
                } else {
                    Button(onClick = vm::connect, enabled = ui.loaded) { Text(if (failed) "Try again" else "Connect with root") }
                }
            }
        }
    }
}

@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button(onClick = { onDismiss(); onConfirm() }) { Text(action) } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Empty(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Muted(body)
    }
}

/** Line chart of real samples; gaps where the modem reported no value. */
@Composable
fun Trend(values: List<Double?>, min: Double, max: Double, color: Color, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val path = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(96.dp)) {
        for (i in 0..3) {
            val y = size.height * i / 3
            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        if (values.isEmpty()) return@Canvas
        val step = size.width / 59f
        val shown = values.takeLast(60)
        val start = size.width - step * (shown.size - 1)
        path.rewind()
        var drawing = false
        shown.forEachIndexed { i, v ->
            if (v == null) drawing = false else {
                val x = start + i * step
                val y = size.height * (1f - ((v - min) / (max - min)).toFloat().coerceIn(0f, 1f))
                if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
                drawing = true
                if (i == shown.lastIndex) drawCircle(color, 4.dp.toPx(), Offset(x, y))
            }
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

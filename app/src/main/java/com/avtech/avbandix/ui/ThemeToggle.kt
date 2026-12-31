package com.avtech.avbandix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Day/night switch: the sun rolls across, turns into a crescent and stars appear. */
@Composable
fun ThemeToggle(dark: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val t by animateFloatAsState(
        if (dark) 1f else 0f,
        spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow),
        label = "toggle",
    )
    val track by animateColorAsState(if (dark) Color(0xFF1B2452) else Color(0xFF8CC8FF), tween(450), label = "track")
    Box(
        modifier
            .size(width = 68.dp, height = 48.dp)
            .toggleable(value = dark, role = Role.Switch, onValueChange = onToggle)
            .semantics { contentDescription = "Dark mode" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 64.dp, height = 34.dp).clip(CircleShape)) {
            val h = size.height
            val p = t.coerceIn(0f, 1f)
            drawRoundRect(track, cornerRadius = CornerRadius(h / 2))
            // Stars fade in on the left, clouds drift out on the right.
            listOf(0.18f to 0.30f, 0.30f to 0.70f, 0.42f to 0.26f, 0.12f to 0.66f).forEachIndexed { i, (x, y) ->
                drawCircle(Color.White.copy(alpha = p), (if (i % 2 == 0) 1.6.dp else 1.dp).toPx() * p, Offset(size.width * x, h * y))
            }
            val cloud = Color.White.copy(alpha = (1f - p) * 0.95f)
            val dx = p * 20.dp.toPx()
            drawCircle(cloud, h * 0.20f, Offset(size.width * 0.68f + dx, h * 0.80f))
            drawCircle(cloud, h * 0.28f, Offset(size.width * 0.82f + dx, h * 0.76f))
            drawCircle(cloud, h * 0.18f, Offset(size.width * 0.95f + dx, h * 0.66f))

            val r = h * 0.36f
            val center = Offset(h / 2 + (size.width - h) * t, h / 2)
            val body = lerp(Color(0xFFFFC73A), Color(0xFFEDF0FF), p)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0 + t * 180.0)
                val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(
                    body.copy(alpha = 1f - p), center + dir * (r * 1.05f), center + dir * (r * 1.05f + 3.dp.toPx() * (1f - p)),
                    strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round,
                )
            }
            drawCircle(body, r * (0.82f + 0.18f * p), center)
            // The bite that makes the crescent slides in from the upper right.
            drawCircle(track, r * 0.82f * p, center + Offset(r * (0.95f - 0.50f * p), -r * 0.35f))
        }
    }
}

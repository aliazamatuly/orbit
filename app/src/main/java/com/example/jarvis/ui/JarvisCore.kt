package com.example.jarvis.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING }

/** Кнопка-«ядро» Jarvis: спокойный круг, оживает, только когда слушает, думает или говорит. */
@Composable
fun JarvisCore(
    state: CoreState,
    level: Float,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    onClick: (() -> Unit)? = null
) {
    val color by animateColorAsState(
        when (state) {
            CoreState.IDLE -> Cyan
            CoreState.LISTENING -> Mint
            CoreState.THINKING -> Amber
            CoreState.SPEAKING -> Color(0xFF8FF3FF)
        },
        label = "coreColor"
    )
    val t = rememberInfiniteTransition(label = "core")
    val slow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "slow")
    val fast by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "fast")
    val pulse by t.animateFloat(
        0.92f, 1.06f,
        infiniteRepeatable(tween(if (state == CoreState.SPEAKING) 450 else 1_600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val lvl by animateFloatAsState(if (state == CoreState.LISTENING) level else 0f, label = "lvl")
    val rot = if (state == CoreState.THINKING) fast else slow

    val click = if (onClick != null) Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null
    ) { onClick() } else Modifier

    Canvas(modifier.size(size).then(click)) {
        val c = center
        val r = this.size.minDimension / 2f
        val active = state != CoreState.IDLE
        val scale = when (state) {
            CoreState.LISTENING -> 0.92f + lvl * 0.25f
            CoreState.IDLE -> 1f
            else -> pulse
        }
        // Спокойный круг: заливка + тонкое кольцо; дуга крутится, только пока Jarvis думает
        drawCircle(color.copy(alpha = 0.12f), r * 0.9f * scale, c)
        drawCircle(color.copy(alpha = 0.55f), r * 0.9f * scale, c, style = Stroke(r * 0.035f))
        if (state == CoreState.THINKING) {
            rotate(rot, c) {
                val rr = r * 0.9f
                drawArc(color, 0f, 90f, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2),
                    style = Stroke(r * 0.06f, cap = StrokeCap.Round))
            }
        }
        drawCircle(color.copy(alpha = if (active) 0.9f else 0.7f), r * 0.32f * scale, c)
    }
}

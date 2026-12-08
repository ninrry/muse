package luzzr.muse.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

private const val BAR_COUNT = 3
private const val BAR_MIN_FRACTION = 0.35f
private const val BAR_DYNAMIC_FRACTION = 0.65f
private const val BAR_SPEED_1_MS = 700
private const val BAR_SPEED_2_MS = 500
private const val BAR_SPEED_3_MS = 620

/**
 * Animated 3-bar equalizer indicator for the currently playing song.
 * Each bar pulses at a slightly different rate for a natural "EQ" look.
 *
 * @param color The color of the bars
 * @param modifier Modifier for sizing
 * @param enabled Whether to animate (false for static placeholder, saves GPU)
 */
@Composable
fun NowPlayingBars(color: Color, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val reduceMotion = LocalReduceMotion.current
    val animate = enabled && !reduceMotion

    val phase0: State<Float>?
    val phase1: State<Float>?
    val phase2: State<Float>?
    if (animate) {
        val infinite = rememberInfiniteTransition(label = "eq_bars")
        phase0 = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = BAR_SPEED_1_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_0"
        )
        phase1 = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = BAR_SPEED_2_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_1"
        )
        phase2 = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = BAR_SPEED_3_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_2"
        )
    } else {
        phase0 = null
        phase1 = null
        phase2 = null
    }

    Canvas(modifier = modifier) {
        val barWidthPx = size.width / (BAR_COUNT * 2f - 1f)
        val radius = CornerRadius(barWidthPx / 2f)
        for (index in 0 until BAR_COUNT) {
            val phase = when (index) {
                0 -> phase0?.value ?: 0f
                1 -> phase1?.value ?: 0f
                else -> phase2?.value ?: 0f
            }
            val fraction = BAR_MIN_FRACTION + phase * BAR_DYNAMIC_FRACTION
            val barHeight = size.height * fraction
            val x = index * barWidthPx * 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - barHeight),
                size = Size(barWidthPx, barHeight),
                cornerRadius = radius
            )
        }
    }
}

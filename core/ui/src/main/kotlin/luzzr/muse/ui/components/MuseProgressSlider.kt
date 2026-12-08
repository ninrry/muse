package luzzr.muse.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * A single-track progress control. Keeping the gesture surface separate from
 * the painted track avoids the default Slider thumb being painted on top of a
 * second custom thumb.
 */
@Composable
fun MuseProgressSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    onValueChangeCancel: () -> Unit = {},
    thumbColor: Color = activeColor,
    trackHeight: Dp = 4.dp,
    draggingThumbRadius: Dp = 8.dp,
    enabled: Boolean = true
) {
    var dragging by remember { mutableStateOf(false) }
    val clampedValue = value.coerceIn(0f, 1f)
    val currentValue by rememberUpdatedState(clampedValue)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentOnValueChangeCancel by rememberUpdatedState(onValueChangeCancel)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(clampedValue, 0f..1f)
                setProgress { targetValue ->
                    if (!currentEnabled) return@setProgress false
                    val coerced = targetValue.coerceIn(0f, 1f)
                    currentOnValueChange(coerced)
                    currentOnValueChangeFinished()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (!currentEnabled) return@detectTapGestures
                    currentOnValueChange(
                        valueAt(offset.x, size.width.toFloat(), currentIsRtl, currentValue)
                    )
                    currentOnValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (!currentEnabled) return@detectDragGestures
                        dragging = true
                        currentOnValueChange(
                            valueAt(offset.x, size.width.toFloat(), currentIsRtl, currentValue)
                        )
                    },
                    onDrag = { change, _ ->
                        if (!currentEnabled) return@detectDragGestures
                        change.consume()
                        currentOnValueChange(
                            valueAt(change.position.x, size.width.toFloat(), currentIsRtl, currentValue)
                        )
                    },
                    onDragEnd = {
                        if (dragging) {
                            dragging = false
                            currentOnValueChangeFinished()
                        }
                    },
                    onDragCancel = {
                        if (dragging) {
                            dragging = false
                            currentOnValueChangeCancel()
                        }
                    }
                )
            }
    ) {
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val centerY = size.height / 2f
        val track = max(trackHeight.toPx(), 1f)
        val totalWidth = size.width
        val activeWidth = totalWidth * clampedValue
        val cornerRadius = CornerRadius(track / 2f)
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(0f, centerY - track / 2f),
            size = Size(totalWidth, track),
            cornerRadius = cornerRadius
        )
        if (activeWidth > 0f) {
            val activeLeft = if (isRtl) totalWidth - activeWidth else 0f
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(activeLeft, centerY - track / 2f),
                size = Size(activeWidth, track),
                cornerRadius = cornerRadius
            )
        }
        if (dragging && totalWidth > 0f) {
            val thumbRadiusPx = draggingThumbRadius.toPx().coerceAtLeast(1f)
            val rawThumbX = if (isRtl) totalWidth - activeWidth else activeWidth
            val maxThumbX = (totalWidth - thumbRadiusPx).coerceAtLeast(thumbRadiusPx)
            val clampedThumbX = rawThumbX.coerceIn(thumbRadiusPx, maxThumbX)
            drawCircle(
                color = thumbColor,
                radius = thumbRadiusPx,
                center = Offset(clampedThumbX, centerY)
            )
        }
    }
}

private fun valueAt(x: Float, width: Float, isRtl: Boolean, fallback: Float): Float {
    if (width <= 0f) return fallback
    val fraction = (x / width).coerceIn(0f, 1f)
    return if (isRtl) 1f - fraction else fraction
}

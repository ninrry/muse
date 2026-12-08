package luzzr.muse.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * iOS 通讯录式侧边字母条：无矩形底、无阴影。
 * 单 Canvas + 预测量字形绘制，避免 27 个子组件与逐字母动画对象分配。
 */
@Composable
fun AlphabetIndexBar(
    modifier: Modifier = Modifier,
    letters: List<Char> = ALPHABET_INDEX,
    displayLabels: List<String>? = null,
    onLetterSelected: (Int) -> Unit = {},
    currentIndex: Int = -1,
    availableIndices: Set<Int> = letters.indices.toSet(),
    showCurrentIndicator: Boolean = true
) {
    var selectedIndex by remember { mutableIntStateOf(-1) }
    var isInteracting by remember { mutableStateOf(false) }
    var bubbleY by remember { mutableFloatStateOf(0f) }
    var barHeightPx by remember { mutableFloatStateOf(0f) }

    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val maxSlotHeightPx = with(density) { 26.dp.toPx() }

    val resolvedLabels = remember(letters, displayLabels) {
        if (displayLabels != null && displayLabels.size == letters.size) {
            displayLabels
        } else {
            letters.map { it.toString() }
        }
    }

    val latestLabels by rememberUpdatedState(resolvedLabels)
    val latestAvailableIndices by rememberUpdatedState(availableIndices)
    val latestOnLetterSelected by rememberUpdatedState(onLetterSelected)

    val normalStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
    val activeStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold
    )
    val measuredLayouts = remember(resolvedLabels, normalStyle, activeStyle, textMeasurer) {
        resolvedLabels.map { str ->
            Pair(
                textMeasurer.measure(str, style = normalStyle),
                textMeasurer.measure(str, style = activeStyle)
            )
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val availableColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.92f)
    val unavailableColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)

    fun selectAt(y: Float, height: Float) {
        val labels = latestLabels
        if (labels.isEmpty() || height <= 0f) return
        val itemHeight = (height / labels.size).coerceAtMost(maxSlotHeightPx)
        val trackHeight = itemHeight * labels.size
        val trackTop = (height - trackHeight) / 2f
        val index = ((y - trackTop) / itemHeight).toInt().coerceIn(0, labels.lastIndex)
        bubbleY = trackTop + (index + 0.5f) * itemHeight
        if (index != selectedIndex) {
            selectedIndex = index
            if (index in latestAvailableIndices) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                latestOnLetterSelected(index)
            }
        }
    }

    Box(
        modifier = modifier
            .width(48.dp)
            .fillMaxHeight()
            .onSizeChanged { barHeightPx = it.height.toFloat() }
            // 刻意无 background / 无 elevation，避免任何矩形阴影
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isInteracting = true
                        selectAt(offset.y, size.height.toFloat())
                    },
                    onDragEnd = {
                        isInteracting = false
                        selectedIndex = -1
                    },
                    onDragCancel = {
                        isInteracting = false
                        selectedIndex = -1
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        selectAt(change.position.y, size.height.toFloat())
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        isInteracting = true
                        try {
                            selectAt(offset.y, size.height.toFloat())
                            awaitRelease()
                        } finally {
                            isInteracting = false
                            selectedIndex = -1
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (resolvedLabels.isEmpty()) return@Canvas
            val itemHeight = (size.height / resolvedLabels.size).coerceAtMost(maxSlotHeightPx)
            val trackHeight = itemHeight * resolvedLabels.size
            val trackTop = (size.height - trackHeight) / 2f
            for (index in resolvedLabels.indices) {
                val isAvailable = index in availableIndices
                val isActive = selectedIndex == index ||
                    (!isInteracting && selectedIndex < 0 && currentIndex == index)
                val (normalLayout, activeLayout) = measuredLayouts[index]
                val layout = if (isActive) activeLayout else normalLayout
                val color = when {
                    isActive -> primaryColor
                    isAvailable -> availableColor
                    else -> unavailableColor
                }
                val x = (size.width - layout.size.width) / 2f
                val y = trackTop + index * itemHeight + (itemHeight - layout.size.height) / 2f
                drawText(
                    textLayoutResult = layout,
                    color = color,
                    topLeft = Offset(x, y)
                )
            }
        }

        // 仅交互时显示气泡，跟随当前标签；无 idle 常驻方块
        val showBubble = showCurrentIndicator && isInteracting && selectedIndex in resolvedLabels.indices
        if (showBubble) {
            val labelText = resolvedLabels[selectedIndex]
            val bubbleHeightPx = with(density) { 36.dp.toPx() }
            val bubbleOffsetXPx = with(density) { 46.dp.roundToPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val maxY = (barHeightPx - bubbleHeightPx).coerceAtLeast(0f)
                        IntOffset(
                            x = -bubbleOffsetXPx,
                            y = (bubbleY - bubbleHeightPx / 2f).coerceIn(0f, maxY).roundToInt()
                        )
                    }
                    .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = if (labelText.length > 1) 10.dp else 0.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelText,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = if (labelText.length > 1) 13.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

val ALPHABET_INDEX = listOf(
    '#', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M',
    'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z'
)

fun getAlphabetIndex(title: String): Int {
    if (title.isBlank()) return 0
    val firstChar = title.first().uppercaseChar()
    val index = ALPHABET_INDEX.indexOf(firstChar)
    return if (index >= 0) index else 0
}

fun getLetterForIndex(index: Int): Char {
    return ALPHABET_INDEX.getOrElse(index) { '#' }
}

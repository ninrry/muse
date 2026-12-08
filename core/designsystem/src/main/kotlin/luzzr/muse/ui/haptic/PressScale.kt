package luzzr.muse.ui.haptic

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Adds subtle press-scale feedback to any clickable element without `Modifier.composed` allocations.
 *
 * MUST be paired with a clickable/combinedClickable that accepts the
 * same [MutableInteractionSource].
 */
fun Modifier.pressScale(interactionSource: MutableInteractionSource, scaleTarget: Float = 0.98f): Modifier =
    this then PressScaleElement(interactionSource, scaleTarget)

private val PRESS_SCALE_SPRING = spring<Float>(
    dampingRatio = 0.85f,
    stiffness = 800f
)

private data class PressScaleElement(
    val interactionSource: MutableInteractionSource,
    val scaleTarget: Float
) : ModifierNodeElement<PressScaleNode>() {
    override fun create(): PressScaleNode = PressScaleNode(interactionSource, scaleTarget)

    override fun update(node: PressScaleNode) {
        node.update(interactionSource, scaleTarget)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
        properties["interactionSource"] = interactionSource
        properties["scaleTarget"] = scaleTarget
    }
}

private class PressScaleNode(
    private var interactionSource: MutableInteractionSource,
    private var scaleTarget: Float
) : Modifier.Node(), LayoutModifierNode {
    private val scale = Animatable(1f)
    private val activePresses = mutableListOf<PressInteraction.Press>()
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var isPressed = false

    override fun onAttach() {
        isPressed = false
        activePresses.clear()
        startCollecting()
        if (scale.value != 1f) {
            animateScale(1f)
        }
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        activePresses.clear()
        isPressed = false
    }

    fun update(newSource: MutableInteractionSource, newTarget: Float) {
        val targetChanged = scaleTarget != newTarget
        scaleTarget = newTarget
        if (interactionSource !== newSource) {
            interactionSource = newSource
            activePresses.clear()
            isPressed = false
            collectJob?.cancel()
            collectJob = null
            if (isAttached) {
                startCollecting()
                animateScale(1f)
            }
        } else if (targetChanged && isPressed && isAttached) {
            animateScale(scaleTarget)
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> activePresses.add(interaction)
                    is PressInteraction.Release -> activePresses.remove(interaction.press)
                    is PressInteraction.Cancel -> activePresses.remove(interaction.press)
                }
                val pressedNow = activePresses.isNotEmpty()
                if (pressedNow != isPressed) {
                    isPressed = pressedNow
                    animateScale(if (pressedNow) scaleTarget else 1f)
                }
            }
        }
    }

    private fun animateScale(target: Float) {
        animJob?.cancel()
        animJob = coroutineScope.launch {
            scale.animateTo(target, PRESS_SCALE_SPRING)
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val currentScale = scale.value
                scaleX = currentScale
                scaleY = currentScale
            }
        }
    }
}

package luzzr.muse.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ColorContrastTest {

    @Test
    fun `light theme text and foreground colors meet WCAG AA contrast`() {
        val textPairs = listOf(
            "LightPrimary on LightBackground" to (LightPrimary to LightBackground),
            "LightPrimary on LightSurface" to (LightPrimary to LightSurface),
            "LightPrimary on LightSurfaceContainer" to (LightPrimary to LightSurfaceContainer),
            "OnLightPrimary on LightPrimary" to (OnLightPrimary to LightPrimary),
            "OnLightPrimaryContainer on LightPrimaryContainer" to (OnLightPrimaryContainer to LightPrimaryContainer),
            "LightSecondary on LightBackground" to (LightSecondary to LightBackground),
            "OnLightSurfaceVariant on LightBackground" to (OnLightSurfaceVariant to LightBackground),
            "OnLightSurfaceVariant on LightSurfaceContainer" to (OnLightSurfaceVariant to LightSurfaceContainer),
            "OnLightSurfaceVariant on LightSurfaceContainerHigh" to
                (OnLightSurfaceVariant to LightSurfaceContainerHigh),
            "OnLightSurfaceVariant on LightSurfaceContainerHighest" to
                (OnLightSurfaceVariant to LightSurfaceContainerHighest),
            "LightTertiary on LightBackground" to (LightTertiary to LightBackground),
            "LightTertiary on LightSurface" to (LightTertiary to LightSurface),
            "OnLightTertiary on LightTertiary" to (OnLightTertiary to LightTertiary),
            "LightError on LightBackground" to (LightError to LightBackground),
            "LightError on LightSurface" to (LightError to LightSurface),
            "OnLightError on LightError" to (OnLightError to LightError),
            "OnLightErrorContainer on LightErrorContainer" to (OnLightErrorContainer to LightErrorContainer),
            "OnLightBackground on LightBackground" to (OnLightBackground to LightBackground),
            "OnLightSurface on LightSurface" to (OnLightSurface to LightSurface)
        )
        assertMinContrast(textPairs, minRatio = 4.5)
    }

    @Test
    fun `dark theme text and foreground colors meet WCAG AA contrast`() {
        val textPairs = listOf(
            "DarkPrimary on DarkBackground" to (DarkPrimary to DarkBackground),
            "DarkPrimary on DarkSurface" to (DarkPrimary to DarkSurface),
            "DarkPrimary on DarkSurfaceContainer" to (DarkPrimary to DarkSurfaceContainer),
            "OnDarkPrimary on DarkPrimary" to (OnDarkPrimary to DarkPrimary),
            "OnDarkPrimaryContainer on DarkPrimaryContainer" to (OnDarkPrimaryContainer to DarkPrimaryContainer),
            "DarkSecondary on DarkBackground" to (DarkSecondary to DarkBackground),
            "OnDarkSecondary on DarkSecondary" to (OnDarkSecondary to DarkSecondary),
            "DarkTertiary on DarkBackground" to (DarkTertiary to DarkBackground),
            "OnDarkTertiary on DarkTertiary" to (OnDarkTertiary to DarkTertiary),
            "DarkError on DarkBackground" to (DarkError to DarkBackground),
            "DarkError on DarkSurfaceContainer" to (DarkError to DarkSurfaceContainer),
            "OnDarkError on DarkError" to (OnDarkError to DarkError),
            "OnDarkErrorContainer on DarkErrorContainer" to (OnDarkErrorContainer to DarkErrorContainer),
            "OnDarkBackground on DarkBackground" to (OnDarkBackground to DarkBackground),
            "OnDarkSurfaceVariant on DarkBackground" to (OnDarkSurfaceVariant to DarkBackground),
            "OnDarkSurfaceVariant on DarkSurfaceContainer" to (OnDarkSurfaceVariant to DarkSurfaceContainer),
            "OnDarkSurfaceVariant on DarkSurfaceContainerHigh" to (OnDarkSurfaceVariant to DarkSurfaceContainerHigh)
        )
        assertMinContrast(textPairs, minRatio = 4.5)
    }

    @Test
    fun `ui outlines meet non-text contrast and light surface ramp is monotonic`() {
        val boundaryPairs = listOf(
            "LightOutline on LightBackground" to (LightOutline to LightBackground),
            "DarkOutline on DarkBackground" to (DarkOutline to DarkBackground),
            "DarkOutline on DarkSurfaceContainer" to (DarkOutline to DarkSurfaceContainer)
        )
        assertMinContrast(boundaryPairs, minRatio = 3.0)

        assertTrue(
            "Expected LightSurfaceDim < LightSurface < LightSurfaceContainerLowest luminance",
            relativeLuminance(LightSurfaceDim) < relativeLuminance(LightSurface) &&
                relativeLuminance(LightSurface) < relativeLuminance(LightSurfaceContainerLowest)
        )
    }

    private fun assertMinContrast(pairs: List<Pair<String, Pair<Color, Color>>>, minRatio: Double) {
        for ((name, colors) in pairs) {
            val ratio = contrastRatio(colors.first, colors.second)
            assertTrue("$name contrast %.2f < %.2f".format(ratio, minRatio), ratio >= minRatio)
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearize(color.red.toDouble())
        val g = linearize(color.green.toDouble())
        val b = linearize(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearize(channel: Double): Double = if (channel <= 0.04045) {
        channel / 12.92
    } else {
        ((channel + 0.055) / 1.055).pow(2.4)
    }
}

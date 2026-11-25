package dev.multisystem.client

import androidx.compose.ui.unit.LayoutDirection
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import kotlin.math.roundToInt

// Glass pages need the real page below them, at its original position and opacity, even at rest.
// Only the foreground follows push/pop and predictive-back progress; there is no covered-page parallax or dim.
internal val GlassPageTransition = navGraphicsTransition(opaqueDepth = 2f, scrim = { 0f }) { scope ->
    translationX = glassPageTranslationX(scope.relativeDepth, scope.layoutSize.width, scope.layoutDirection)
}

internal fun glassPageTranslationX(depth: Float, width: Int, direction: LayoutDirection): Float {
    if (depth >= 0f) return 0f
    val sign = if (direction == LayoutDirection.Rtl) -1f else 1f
    return (sign * (-depth).coerceIn(0f, 1f) * width).roundToInt().toFloat()
}

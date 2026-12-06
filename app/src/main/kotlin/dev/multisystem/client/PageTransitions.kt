package dev.multisystem.client

import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.pow

internal data class StackPageTransform(
    val scale: Float,
    val translationX: Float,
    val radiusPx: Float,
    val blurPx: Float,
)

/** Geometry shared by the renderer and transition regression tests. */
internal fun stackPageTransform(progress: Float, entering: Boolean, width: Float, density: Float,
                                direction: LayoutDirection): StackPageTransform {
    val p = progress.coerceIn(0f, 1f)
    val sign = if (direction == LayoutDirection.Rtl) -1f else 1f
    return if (entering) StackPageTransform(
        scale = 0.5f + 0.5f * p,
        translationX = sign * (1f - p) * width,
        radiusPx = 28f * (1f - p.pow(8f)) * density,
        blurPx = 0f,
    ) else StackPageTransform(
        scale = 0.74f + 0.26f * p,
        translationX = -sign * (1f - p) * width * 0.06f,
        radiusPx = 0f,
        blurPx = 24f * (1f - p).pow(2f) * density,
    )
}

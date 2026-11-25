package dev.multisystem.client

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class PageTransitionsTest {
    @Test fun coveredPageNeverMovesInEitherDirection() {
        LayoutDirection.entries.forEach { direction ->
            listOf(0f, 0.01f, 0.25f, 0.5f, 1f, 2f).forEach { depth ->
                assertEquals(0f, glassPageTranslationX(depth, 1080, direction), 0f)
            }
        }
    }

    @Test fun foregroundTracksPushPopAndBackGesture() {
        assertEquals(1080f, glassPageTranslationX(-1f, 1080, LayoutDirection.Ltr), 0f)
        assertEquals(540f, glassPageTranslationX(-0.5f, 1080, LayoutDirection.Ltr), 0f)
        assertEquals(0f, glassPageTranslationX(0f, 1080, LayoutDirection.Ltr), 0f)
        assertEquals(-1080f, glassPageTranslationX(-1f, 1080, LayoutDirection.Rtl), 0f)
        assertEquals(-540f, glassPageTranslationX(-0.5f, 1080, LayoutDirection.Rtl), 0f)
    }

    @Test fun foregroundOffsetIsPixelAlignedAndClamped() {
        assertEquals(360f, glassPageTranslationX(-1f / 3f, 1081, LayoutDirection.Ltr), 0f)
        assertEquals(1080f, glassPageTranslationX(-1.1f, 1080, LayoutDirection.Ltr), 0f)
    }

    @Test fun underlyingPageStaysInTheRenderWindow() {
        assertEquals(2f, GlassPageTransition.opaqueDepth, 0f)
    }
}

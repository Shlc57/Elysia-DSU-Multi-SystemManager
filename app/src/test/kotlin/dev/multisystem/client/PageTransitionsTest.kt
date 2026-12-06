package dev.multisystem.client

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTransitionsTest {
    @Test fun settledPagesFillTheScreenWithoutBlurOrClipping() {
        LayoutDirection.entries.forEach { direction ->
            listOf(true, false).forEach { entering ->
                val frame = stackPageTransform(1f, entering, 1080f, 3f, direction)
                assertEquals(1f, frame.scale, 0.00001f)
                assertEquals(0f, frame.translationX, 0f)
                assertEquals(0f, frame.radiusPx, 0f)
                assertEquals(0f, frame.blurPx, 0f)
            }
        }
    }

    @Test fun enteringPageStartsOutsideTheViewportAndStaysSharp() {
        val frame = stackPageTransform(0f, true, 1080f, 2f, LayoutDirection.Ltr)
        assertTrue(frame.translationX >= 1080f)
        assertEquals(0.5f, frame.scale, 0f)
        assertEquals(56f, frame.radiusPx, 0f)
        assertEquals(0f, frame.blurPx, 0f)
    }

    @Test fun coveredPageStaysWithinTheViewport() {
        val width = 1080f
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { progress ->
            val frame = stackPageTransform(progress, false, width, 1f, LayoutDirection.Ltr)
            val left = (width - width * frame.scale) / 2f + frame.translationX
            assertTrue(left >= -0.001f)
            assertTrue(left + width * frame.scale <= width + 0.001f)
            assertTrue(frame.scale in 0.74f..1f)
            assertTrue(frame.blurPx in 0f..24f)
        }
    }

    @Test fun layoutDirectionOnlyMirrorsTranslation() {
        listOf(true, false).forEach { entering ->
            val ltr = stackPageTransform(0.4f, entering, 1080f, 2f, LayoutDirection.Ltr)
            val rtl = stackPageTransform(0.4f, entering, 1080f, 2f, LayoutDirection.Rtl)
            assertEquals(ltr.copy(translationX = -ltr.translationX), rtl)
        }
    }

    @Test fun overshootCannotProduceInvalidScaleOrNegativeEffects() {
        listOf(true, false).forEach { entering ->
            val start = stackPageTransform(0f, entering, 1080f, 2f, LayoutDirection.Ltr)
            val end = stackPageTransform(1f, entering, 1080f, 2f, LayoutDirection.Ltr)
            assertEquals(start, stackPageTransform(-0.1f, entering, 1080f, 2f, LayoutDirection.Ltr))
            assertEquals(end, stackPageTransform(1.1f, entering, 1080f, 2f, LayoutDirection.Ltr))
        }
    }
}

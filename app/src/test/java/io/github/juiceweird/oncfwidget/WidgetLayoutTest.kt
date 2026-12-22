package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.widget.WidgetViews
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutTest {
    @Test
    fun `two Samsung columns fit one line at normal size and stack with large fonts`() {
        assertTrue(WidgetViews.isCompact(239))
        assertFalse(WidgetViews.needsStackedLayout(239, 1f))
        assertTrue(WidgetViews.needsStackedLayout(239, 1.3f))
    }

    @Test
    fun `narrow grids keep both clocks in the stacked layout`() {
        assertTrue(WidgetViews.needsStackedLayout(110, 1f))
        assertTrue(WidgetViews.needsStackedLayout(180, 1f))
    }

    @Test
    fun `unreported and wide sizes retain the settings button layout`() {
        for (width in listOf(0, 280, 491)) {
            assertFalse(WidgetViews.isCompact(width))
            assertFalse(WidgetViews.needsStackedLayout(width, 1.3f))
        }
    }
}

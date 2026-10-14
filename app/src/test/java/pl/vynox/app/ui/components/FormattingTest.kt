package pl.vynox.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {

    @Test
    fun formatsDurations() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:00", formatDuration(-5))
        assertEquals("3:32", formatDuration(212_999))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}

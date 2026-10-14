package pl.vynox.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class FormattingTest {

    @Test
    fun formatsDurations() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:00", formatDuration(-5))
        assertEquals("3:32", formatDuration(212_999))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }

    @Test
    fun picksLargestWholeAgeUnit() {
        val now = Instant.parse("2026-10-14T12:00:00Z")
        assertEquals(AgeUnit.YEARS to 14L, ageOf(Instant.parse("2012-10-12T00:00:00Z"), now))
        assertEquals(AgeUnit.MONTHS to 7L, ageOf(now.minus(Duration.ofDays(215)), now))
        assertEquals(AgeUnit.WEEKS to 2L, ageOf(now.minus(Duration.ofDays(15)), now))
        assertEquals(AgeUnit.HOURS to 6L, ageOf(now.minus(Duration.ofMinutes(370)), now))
        assertEquals(AgeUnit.DAYS to -3L, ageOf(now.plus(Duration.ofDays(3)), now))
        assertNull(ageOf(now.minusSeconds(20), now))
    }
}

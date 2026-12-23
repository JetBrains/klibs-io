package io.klibs.core.trending

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TrendingScoreTest {

    private val day = LocalDate.of(2026, 12, 15)
    private val old = LocalDate.of(2020, 1, 1)

    @Test
    fun `the window covers exactly the 14 days ending on its last day`() {
        val counts = mapOf(day to 3, day.minusDays(13) to 4, day.minusDays(14) to 50)

        assertEquals(TrendingScore(windowCount = 7, pastWindowMedian = 0.0), TrendingScore.of(counts, old, day))
    }

    @Test
    fun `a repository younger than 4 weeks before the window has no score`() {
        assertNull(TrendingScore.of(mapOf(day to 20), day.minusDays(13 + 27), day))
    }

    @Test
    fun `exactly 2 past windows are enough`() {
        // Window plus two full past windows after the history start.
        val historyStart = day.minusDays(14 * 3 - 1)
        assertNotNull(TrendingScore.of(emptyMap(), historyStart, day))
        assertNull(TrendingScore.of(emptyMap(), historyStart.plusDays(1), day))
    }

    @Test
    fun `pastWindowMedian is the median of the 13 most recent past windows`() {
        // Past window k holds k stars; past window 14 is past the cap and would move the median to 7.5.
        val counts = (1..14).associate { k -> day.minusDays(14L * k) to if (k == 14) 1_000 else k }

        assertEquals(7.0, TrendingScore.of(counts, old, day)?.pastWindowMedian)
    }

    @Test
    fun `even number of past windows takes the mean of the middle two`() {
        val historyStart = day.minusDays(14 * 5 - 1) // 4 past windows
        val counts = mapOf(
            day.minusDays(14) to 1,
            day.minusDays(28) to 3,
            day.minusDays(42) to 6,
            day.minusDays(56) to 10,
        )
        assertEquals(4.5, TrendingScore.of(counts, historyStart, day)?.pastWindowMedian)
    }

    @Test
    fun `a past window starting before the history start is left out of the median`() {
        // Past windows 1 to 3 start on or after the history start; past window 4 starts 9 days before it.
        val historyStart = day.minusDays(60)
        val counts = mapOf(
            day.minusDays(14) to 2,
            day.minusDays(28) to 4,
            day.minusDays(42) to 6,
            day.minusDays(56) to 100,
        )

        assertEquals(4.0, TrendingScore.of(counts, historyStart, day)?.pastWindowMedian)
    }

    @Test
    fun `a spike stays in the window for exactly 14 days and then does not lift the median`() {
        // One star every 7 days puts 2 stars in any 14-day window; a single day adds 40 more.
        val spikeDay = day.minusDays(5)
        val steady = generateSequence(old) { it.plusDays(1) }
            .takeWhile { !it.isAfter(day.plusDays(14)) }
            .filter { it.toEpochDay() % 7 == 0L }
            .associateWith { 1 }
        val counts = steady + (spikeDay to (steady[spikeDay] ?: 0) + 40)

        assertEquals(TrendingScore(42, 2.0), TrendingScore.of(counts, old, spikeDay))
        assertEquals(TrendingScore(42, 2.0), TrendingScore.of(counts, old, spikeDay.plusDays(13)))
        // From here the spike is one past window out of 13 and the median stays at 2.
        assertEquals(TrendingScore(2, 2.0), TrendingScore.of(counts, old, spikeDay.plusDays(14)))
    }
}

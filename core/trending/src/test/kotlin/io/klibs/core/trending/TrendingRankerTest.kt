package io.klibs.core.trending

import io.klibs.core.trending.configuration.TrendingProperties
import io.klibs.core.trending.entity.TrendingEntry
import io.klibs.core.trending.enums.TrendingExclusion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class TrendingRankerTest {

    private val uut = TrendingRanker(TrendingProperties.SignalParams(minNew = 5, minPace = 2.0))
    private val day = LocalDate.of(2026, 12, 15)
    private val now = Instant.parse("2026-12-16T01:15:00Z")

    @Test
    fun `missing fetch is no_data and does not count as fresh`() {
        val result = uut.rank(day, now, listOf(candidate(1, windowEnd = null, scoredAt = null), spiking(2)))

        assertEquals(mapOf(TrendingExclusion.NO_DATA to 1), result.exclusions)
        assertEquals(0.5, result.coverage)
        assertEquals(listOf(2), result.entries.map { it.projectId })
    }

    @Test
    fun `a window ending before the 2 day grace is stale`() {
        val result = uut.rank(day, now, listOf(spiking(1, windowEnd = day.minusDays(3))))

        assertEquals(mapOf(TrendingExclusion.STALE to 1), result.exclusions)
        assertEquals(0.0, result.coverage)
    }

    @Test
    fun `a score older than 26 hours is stale`() {
        val result = uut.rank(day, now, listOf(spiking(1, scoredAt = now.minusSeconds(26 * 3_600))))

        assertEquals(mapOf(TrendingExclusion.STALE to 1), result.exclusions)
    }

    @Test
    fun `a lagging project inside the grace keeps its own window`() {
        val windowEnd = day.minusDays(2)
        val result = uut.rank(day, now, listOf(spiking(1, windowEnd = windowEnd)))

        val entry = result.entries.single()
        assertEquals(windowEnd, entry.windowEnd)
        assertEquals(windowEnd.minusDays(13), entry.windowStart)
        assertEquals(1.0, result.coverage)
    }

    @Test
    fun `a fresh project without a score is too young but counts as fresh`() {
        val result = uut.rank(day, now, listOf(candidate(1, score = null)))

        assertEquals(mapOf(TrendingExclusion.TOO_YOUNG to 1), result.exclusions)
        assertEquals(1.0, result.coverage)
    }

    @Test
    fun `pastWindowMedian below floor uses the floor and ties break by windowCount then id`() {
        val a = candidate(3, score = TrendingScore(6, 0.0))  // pace 3.0, windowCount 6
        val b = candidate(1, score = TrendingScore(6, 0.0))  // pace 3.0, windowCount 6, lower id
        val c = candidate(2, score = TrendingScore(12, 2.0)) // pace 12/2=6

        val result = uut.rank(day, now, listOf(a, b, c))

        assertEquals(listOf(2, 1, 3), result.entries.map { it.projectId })
        assertEquals(listOf(1, 2, 3), result.entries.map { it.rank })
        assertEquals(3.0, result.entries[1].pace)
    }

    @Test
    fun `pace divides by pastWindowMedian when it is above the floor`() {
        val result = uut.rank(day, now, listOf(candidate(1, score = TrendingScore(20, 5.0))))

        assertEquals(4.0, result.entries.single().pace)
    }

    @Test
    fun `below minimum windowCount or pace does not qualify`() {
        val few = candidate(1, score = TrendingScore(4, 0.0))
        val steady = candidate(2, score = TrendingScore(20, 12.0))

        assertEquals(emptyList<TrendingEntry>(), uut.rank(day, now, listOf(few, steady)).entries)
    }

    private fun spiking(
        id: Int,
        windowEnd: LocalDate = day,
        scoredAt: Instant = now.minusSeconds(3_600),
    ) = candidate(id, windowEnd = windowEnd, scoredAt = scoredAt, score = TrendingScore(30, 0.0))

    private fun candidate(
        id: Int,
        windowEnd: LocalDate? = day,
        scoredAt: Instant? = now.minusSeconds(3_600),
        score: TrendingScore? = TrendingScore(0, 0.0),
    ) = TrendingRanker.Candidate(id, scoredAt, windowEnd, score)
}

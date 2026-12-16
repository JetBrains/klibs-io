package io.klibs.core.trending

import BaseUnitWithDbLayerTest
import io.klibs.core.trending.enums.TrendingDayStatus
import io.klibs.core.trending.repository.TrendingDayRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.jdbc.Sql
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@TestPropertySource(properties = ["klibs.trending.enabled=true"])
class TrendingRankingServiceTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var uut: TrendingRankingService

    @Autowired
    private lateinit var store: TrendingScoreStore

    @Autowired
    private lateinit var dayRepository: TrendingDayRepository

    private val now: Instant = Instant.parse("2026-12-16T01:15:00Z")
    private val day: LocalDate = LocalDate.of(2026, 12, 15)

    @Test
    @Sql("classpath:sql/TrendingRankingServiceTest/seed.sql", "classpath:sql/TrendingRankingServiceTest/seed-ranking.sql")
    fun `stores structural exclusions, no_data and the gate outcome`() {
        store.recordSuccess(GitHubStarSignal.ID, SINGLE, TrendingScore(30, 0.0), day, now.minusSeconds(3_600))

        val result = uut.rankIfNotPublished(now)!!

        // Candidates: 710001 (fresh) and 710006 (never fetched) → coverage 0.5 < 0.9.
        assertEquals(TrendingDayStatus.INSUFFICIENT_COVERAGE, result.status)
        assertEquals(0.5, result.coverage)
        assertEquals(
            mapOf("hidden" to 1, "archived" to 1, "shared_repo" to 2, "no_data" to 1),
            result.exclusions,
        )
        val stored = dayRepository.findAll().single()
        assertEquals(emptyList(), stored.entries)
    }

    @Test
    @Sql("classpath:sql/TrendingRankingServiceTest/seed.sql", "classpath:sql/TrendingRankingServiceTest/seed-ranking.sql")
    fun `publishes once coverage passes and then keeps the day fixed`() {
        store.recordSuccess(GitHubStarSignal.ID, SINGLE, TrendingScore(30, 0.0), day, now.minusSeconds(3_600))
        store.recordSuccess(GitHubStarSignal.ID, UNFETCHED, TrendingScore(0, 0.0), day, now.minusSeconds(3_600))

        val result = uut.rankIfNotPublished(now)!!

        assertEquals(TrendingDayStatus.PUBLISHED, result.status)
        val stored = assertNotNull(
            dayRepository.findFirstBySignalAndStatusOrderByDayDesc(GitHubStarSignal.ID, TrendingDayStatus.PUBLISHED)
        )
        val entry = stored.entries.single()
        assertEquals(SINGLE, entry.projectId)
        assertEquals(30, entry.windowCount)
        assertEquals(15.0, entry.pace)
        assertEquals(day.minusDays(13), entry.windowStart)
        assertEquals(day, entry.windowEnd)

        assertNull(uut.rankIfNotPublished(now.plusSeconds(3_600)))
    }

    @Test
    @Sql("classpath:sql/TrendingRankingServiceTest/seed.sql", "classpath:sql/TrendingRankingServiceTest/seed-ranking.sql")
    fun `a later run replaces a day stored below the coverage gate`() {
        store.recordSuccess(GitHubStarSignal.ID, SINGLE, TrendingScore(30, 0.0), day, now.minusSeconds(3_600))
        uut.rankIfNotPublished(now)
        store.recordSuccess(GitHubStarSignal.ID, UNFETCHED, TrendingScore(0, 0.0), day, now.minusSeconds(3_600))

        val result = uut.rankIfNotPublished(now.plusSeconds(3_600))!!

        assertEquals(TrendingDayStatus.PUBLISHED, result.status)
        val stored = dayRepository.findAll().single()
        assertEquals(TrendingDayStatus.PUBLISHED, stored.status)
        assertEquals(listOf(SINGLE), stored.entries.map { it.projectId })
    }

    private companion object {
        const val SINGLE = 710001
        const val UNFETCHED = 710006
    }
}

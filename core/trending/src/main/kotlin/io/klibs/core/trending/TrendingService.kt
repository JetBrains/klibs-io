package io.klibs.core.trending

import io.klibs.core.search.dto.api.toDTO
import io.klibs.core.search.service.SearchService
import io.klibs.core.trending.dto.TrendingProjectDTO
import io.klibs.core.trending.dto.TrendingResponseDTO
import io.klibs.core.trending.enums.TrendingDayStatus
import io.klibs.core.trending.repository.TrendingDayRepository
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

/** Serves the latest published trending day, with card data joined live from the search index. */
@Service
class TrendingService(
    private val dayRepository: TrendingDayRepository,
    private val searchService: SearchService,
    private val clock: Clock,
    registry: MeterRegistry,
) {

    init {
        Gauge.builder(PUBLISHED_AGE) { publishedAgeSecondsOrNaN() }
            .description("Klibs: Seconds since the end of the latest published trending day")
            .register(registry)
    }

    /**
     * One page of the latest published day; [page] starts at 1. The day is served however old it is,
     * flagged as stale once it is more than [STALE_AFTER_DAYS] days behind today.
     */
    fun latest(page: Int, limit: Int): TrendingResponseDTO {
        val signal = GitHubStarSignal.ID
        val day = dayRepository.findFirstBySignalAndStatusOrderByDayDesc(signal, TrendingDayStatus.PUBLISHED)
            ?: return TrendingResponseDTO(signal = signal, day = null, stale = false, projects = emptyList())

        // Entries are already in rank order; hidden or missing projects drop out and the next one moves up.
        val cards = searchService.findProjectCardsByIds(day.entries.map { it.projectId })
        val projects = day.entries
            .mapNotNull { entry ->
                cards[entry.projectId]?.let { card ->
                    TrendingProjectDTO(
                        project = card.toDTO(),
                        windowCount = entry.windowCount,
                        pastWindowMedian = entry.pastWindowMedian,
                        pace = entry.pace,
                        windowStart = entry.windowStart,
                        windowEnd = entry.windowEnd,
                    )
                }
            }
            .drop((page - 1) * limit)
            .take(limit)
        val stale = day.day.isBefore(LocalDate.now(clock).minusDays(STALE_AFTER_DAYS))
        return TrendingResponseDTO(signal = signal, day = day.day, stale = stale, projects = projects)
    }

    /**
     * Measured from the end of the day (`day + 1` 00:00 UTC), so the gauge crosses [STALE_AFTER_DAYS] days
     * at the same moment [latest] starts flagging the day as stale.
     */
    private fun publishedAgeSecondsOrNaN(): Double =
        runCatching {
            dayRepository.findLatestDay(GitHubStarSignal.ID, TrendingDayStatus.PUBLISHED)
                ?.let { day ->
                    val end = day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
                    Duration.between(end, clock.instant()).seconds.toDouble()
                }
        }
            .onFailure { logger.debug("Could not read the latest published trending day", it) }
            .getOrNull()
            ?: Double.NaN

    companion object {
        private val logger = LoggerFactory.getLogger(TrendingService::class.java)

        /**
         * The ranker runs hourly and publishes yesterday once coverage passes. A day or two of failed runs or
         * low coverage is normal; beyond 3 days the list is flagged as out of date.
         */
        const val STALE_AFTER_DAYS = 3L

        const val PUBLISHED_AGE = "klibs.trending.published.age.seconds"
    }
}

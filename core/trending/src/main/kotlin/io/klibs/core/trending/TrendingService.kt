package io.klibs.core.trending

import io.klibs.core.search.dto.api.toDTO
import io.klibs.core.search.service.SearchService
import io.klibs.core.trending.dto.TrendingProjectDTO
import io.klibs.core.trending.dto.TrendingResponseDTO
import io.klibs.core.trending.enums.TrendingDayStatus
import io.klibs.core.trending.repository.TrendingDayRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.LocalDate

/** Serves the latest published trending day, with card data joined live from the search index. */
@Service
class TrendingService(
    private val dayRepository: TrendingDayRepository,
    private val searchService: SearchService,
    private val clock: Clock,
) {

    /** One page of the latest published day; [page] starts at 1. */
    fun latest(page: Int, limit: Int): TrendingResponseDTO {
        val signal = GitHubStarSignal.ID
        val day = dayRepository.findFirstBySignalAndStatusOrderByDayDesc(signal, TrendingDayStatus.PUBLISHED)
        val oldestServed = LocalDate.now(clock).minusDays(MAX_AGE_DAYS)
        if (day == null || day.day.isBefore(oldestServed)) {
            return TrendingResponseDTO(signal = signal, day = null, projects = emptyList())
        }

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
        return TrendingResponseDTO(signal = signal, day = day.day, projects = projects)
    }

    private companion object {
        /**
         * The ranker runs hourly and publishes yesterday once coverage passes. Serving a day for up to 3 days
         * rides out a day or two of failed runs or low coverage; beyond that the list is too old to call trending.
         */
        const val MAX_AGE_DAYS = 3L
    }
}

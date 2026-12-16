package io.klibs.core.trending

import io.klibs.core.trending.configuration.TrendingProperties
import io.klibs.core.trending.entity.TrendingDayEntity
import io.klibs.core.trending.enums.TrendingDayStatus
import io.klibs.core.trending.enums.TrendingExclusion
import io.klibs.core.trending.repository.TrendingDayRepository
import io.klibs.core.trending.repository.TrendingScoreRepository
import io.klibs.core.trending.repository.TrendingScoreRepository.RankingCandidateRow
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Computes and stores the trending day for the GitHub stars signal. */
@Service
class TrendingRankingService(
    private val scoreRepository: TrendingScoreRepository,
    private val dayRepository: TrendingDayRepository,
    private val ranker: TrendingRanker,
    private val properties: TrendingProperties,
) {

    /**
     * Ranks the last complete UTC day unless it is already published. A day below the coverage gate is
     * stored as [TrendingDayStatus.INSUFFICIENT_COVERAGE] and replaced on the next run.
     * Returns the stored day, or null when it was already published.
     */
    @Transactional
    fun rankIfNotPublished(now: Instant): TrendingDayEntity? {
        val day = LocalDate.ofInstant(now, ZoneOffset.UTC).minusDays(1)
        if (dayRepository.existsByDayAndSignalAndStatus(day, SIGNAL, TrendingDayStatus.PUBLISHED)) return null
        return rank(day, now)
    }

    private fun rank(day: LocalDate, now: Instant): TrendingDayEntity {
        val rows = scoreRepository.findRankingCandidates(SIGNAL)
        val exclusionByProject = rows.associate { it.projectId to structuralExclusion(it) }
        val structural = exclusionByProject.values.filterNotNull().groupingBy { it }.eachCount()
        val candidates = toCandidates(rows.filter { exclusionByProject[it.projectId] == null })

        val result = ranker.rank(day, now, candidates)
        val published = result.coverage >= properties.minCoverage
        val entity = dayRepository.findByDayAndSignal(day, SIGNAL)
            ?: TrendingDayEntity(
                day = day,
                signal = SIGNAL,
                status = TrendingDayStatus.INSUFFICIENT_COVERAGE,
                coverage = 0.0,
                exclusions = emptyMap(),
                entries = emptyList(),
                computedAt = now,
            )
        entity.status = if (published) TrendingDayStatus.PUBLISHED else TrendingDayStatus.INSUFFICIENT_COVERAGE
        entity.coverage = result.coverage
        entity.exclusions = (structural + result.exclusions).mapKeys { (reason, _) -> reason.key }
        entity.entries = if (published) result.entries else emptyList()
        entity.computedAt = now
        return dayRepository.save(entity)
    }

    private fun toCandidates(rows: List<RankingCandidateRow>): List<TrendingRanker.Candidate> = rows.map {
        val windowCount = it.windowCount
        val pastWindowMedian = it.pastWindowMedian
        TrendingRanker.Candidate(
            projectId = it.projectId,
            scoredAt = it.scoredAt,
            windowEnd = it.windowEnd,
            score = if (windowCount != null && pastWindowMedian != null) {
                TrendingScore(windowCount, pastWindowMedian)
            } else {
                null
            },
        )
    }

    /** The first reason that makes a project ineligible regardless of its counts, or null when it is eligible. */
    private fun structuralExclusion(row: RankingCandidateRow): TrendingExclusion? = when {
        row.hidden -> TrendingExclusion.HIDDEN
        row.archived -> TrendingExclusion.ARCHIVED
        row.unreachable -> TrendingExclusion.UNREACHABLE
        row.repoProjectsCount > 1 -> TrendingExclusion.SHARED_REPO
        else -> null
    }

    private companion object {
        const val SIGNAL = GitHubStarSignal.ID
    }
}

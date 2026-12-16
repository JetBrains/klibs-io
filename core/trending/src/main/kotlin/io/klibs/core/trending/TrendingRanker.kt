package io.klibs.core.trending

import io.klibs.core.trending.configuration.TrendingProperties
import io.klibs.core.trending.entity.TrendingEntry
import io.klibs.core.trending.enums.TrendingExclusion
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * Pace against the project's own past windows, from the [TrendingScore] stored at fetch time.
 *
 * - `pace = windowCount / max(pastWindowMedian, FLOOR)`. Entry needs `windowCount >= minNew` and `pace >= minPace`.
 * - Order: pace descending, then windowCount descending, then project id.
 */
class TrendingRanker(private val params: TrendingProperties.SignalParams) {

    data class Candidate(
        val projectId: Int,
        val scoredAt: Instant?,
        val windowEnd: LocalDate?,
        /** Null when the repository has too little history. */
        val score: TrendingScore?,
    )

    data class Result(
        val coverage: Double,
        val exclusions: Map<TrendingExclusion, Int>,
        val entries: List<TrendingEntry>,
    )

    private data class Scored(
        val candidate: Candidate,
        val windowEnd: LocalDate,
        val score: TrendingScore,
        val pace: Double,
    )

    /** Outcome for one candidate: either a score or the reason it is left out. */
    private data class Classified(val scored: Scored?, val exclusion: TrendingExclusion?, val fresh: Boolean)

    fun rank(day: LocalDate, now: Instant, candidates: List<Candidate>): Result {
        val classified = candidates.map { classify(it, day, now) }
        val exclusions = classified.mapNotNull { it.exclusion }.groupingBy { it }.eachCount()
        val entries = toEntries(classified.mapNotNull { it.scored })
        val coverage = if (candidates.isEmpty()) 0.0 else classified.count { it.fresh }.toDouble() / candidates.size
        return Result(coverage, exclusions, entries)
    }

    fun pace(score: TrendingScore): Double = score.windowCount / maxOf(score.pastWindowMedian, FLOOR)

    private fun classify(candidate: Candidate, day: LocalDate, now: Instant): Classified {
        val windowEnd = candidate.windowEnd
        val scoredAt = candidate.scoredAt
        return when {
            windowEnd == null || scoredAt == null ->
                Classified(scored = null, exclusion = TrendingExclusion.NO_DATA, fresh = false)

            !scoredAt.isAfter(now.minus(FRESHNESS)) || windowEnd.isBefore(day.minusDays(GRACE_DAYS)) ->
                Classified(scored = null, exclusion = TrendingExclusion.STALE, fresh = false)

            candidate.score == null ->
                Classified(scored = null, exclusion = TrendingExclusion.TOO_YOUNG, fresh = true)

            else -> Classified(
                Scored(candidate, windowEnd, candidate.score, pace(candidate.score)),
                exclusion = null,
                fresh = true,
            )
        }
    }

    private fun toEntries(scored: List<Scored>): List<TrendingEntry> = scored
        .filter { it.score.windowCount >= params.minNew && it.pace >= params.minPace }
        .sortedWith(
            compareByDescending<Scored> { it.pace }
                .thenByDescending { it.score.windowCount }
                .thenBy { it.candidate.projectId }
        )
        .mapIndexed { i, it ->
            TrendingEntry(
                projectId = it.candidate.projectId,
                rank = i + 1,
                windowCount = it.score.windowCount,
                pastWindowMedian = it.score.pastWindowMedian,
                pace = it.pace,
                windowStart = it.windowEnd.minusDays(TrendingScore.WINDOW_DAYS - 1),
                windowEnd = it.windowEnd,
            )
        }

    companion object {
        /**
         * Lower bound for the past-window median in the pace. Keeps a zero median from dividing by zero and keeps
         * quiet repositories from jumping on noise: a median of 0.5 counts as 2.0, so 10 new stars give pace 5, not 20.
         */
        const val FLOOR = 2.0

        /**
         * How far a project's `windowEnd` may lag behind the ranked day. A repository whose daily fetch slipped
         * past midnight has a window ending the day before yesterday, e.g. ranking 15 December with a window
         * ending 13 December still counts; it is ranked on that window.
         */
        const val GRACE_DAYS = 2L

        /** The 24 h fetch cadence plus 2 h of slack for queue lag, so one slightly late fetch is not stale. */
        val FRESHNESS: Duration = Duration.ofHours(26)
    }
}

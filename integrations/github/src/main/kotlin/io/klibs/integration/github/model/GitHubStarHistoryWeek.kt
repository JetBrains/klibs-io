package io.klibs.integration.github.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * One calendar week of `GET /repos/{owner}/{repo}/stargazers/history`.
 *
 * [weekStart] is Sunday 00:00 UTC. [days] holds 7 daily counts of new stars, Sunday first.
 * Only stars that still exist are counted, so past days can decrease when a star is removed.
 */
data class GitHubStarHistoryWeek(
    val weekStart: Instant,
    val days: List<Int>,
) {
    /** Daily counts keyed by UTC calendar day. */
    fun dailyCounts(): List<Pair<LocalDate, Int>> {
        val firstDay = weekStart.atZone(ZoneOffset.UTC).toLocalDate()
        return days.mapIndexed { i, count -> firstDay.plusDays(i.toLong()) to count }
    }
}

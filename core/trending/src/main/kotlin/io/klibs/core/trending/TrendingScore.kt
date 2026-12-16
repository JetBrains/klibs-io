package io.klibs.core.trending

import java.time.LocalDate

/**
 * New count in the latest [WINDOW_DAYS]-day window and the median count of the past windows before it,
 * computed from daily counts.
 */
data class TrendingScore(val windowCount: Int, val pastWindowMedian: Double) {

    companion object {
        const val WINDOW_DAYS = 14L
        const val MAX_PAST_WINDOWS = 13
        const val MIN_PAST_WINDOWS = 2

        /**
         * History needed before the window starts.
         */
        const val MIN_HISTORY_DAYS = 28L

        /**
         * Score for the window ending on [windowEnd].
         * Days missing from [counts] are zero.
         */
        fun of(counts: Map<LocalDate, Int>, historyStart: LocalDate, windowEnd: LocalDate): TrendingScore? {
            val windowStart = windowEnd.minusDays(WINDOW_DAYS - 1)
            if (historyStart.plusDays(MIN_HISTORY_DAYS).isAfter(windowStart)) return null
            val pastWindowCounts = (1..MAX_PAST_WINDOWS)
                .asSequence()
                .map { k -> windowEnd.minusDays(WINDOW_DAYS * k) }
                .takeWhile { pastEnd -> !pastEnd.minusDays(WINDOW_DAYS - 1).isBefore(historyStart) }
                .map { pastEnd -> sum(counts, pastEnd) }
                .toList()
            if (pastWindowCounts.size < MIN_PAST_WINDOWS) return null
            return TrendingScore(sum(counts, windowEnd), median(pastWindowCounts))
        }

        private fun sum(counts: Map<LocalDate, Int>, end: LocalDate): Int =
            (0 until WINDOW_DAYS).sumOf { counts[end.minusDays(it)] ?: 0 }

        private fun median(values: List<Int>): Double {
            val sorted = values.sorted()
            val n = sorted.size
            return if (n % 2 == 1) sorted[n / 2].toDouble() else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
        }
    }
}

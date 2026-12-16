package io.klibs.core.trending.entity

import java.time.LocalDate

/** One qualifying project on a trending day. Stored as an element of `trending_day.entries`. */
data class TrendingEntry(
    val projectId: Int,
    val rank: Int,
    val windowCount: Int,
    val pastWindowMedian: Double,
    val pace: Double,
    val windowStart: LocalDate,
    val windowEnd: LocalDate,
)

package io.klibs.core.trending.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.time.LocalDate

/**
 * Latest score of one signal for one project.
 */
@Entity
@Table(name = "trending_score")
class TrendingScoreEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    val id: Long? = null,

    @Column(name = "signal")
    val signal: String,

    @Column(name = "project_id")
    val projectId: Int,

    @Column(name = "scored_at")
    var scoredAt: Instant? = null,

    @Column(name = "window_end")
    var windowEnd: LocalDate? = null,

    @Column(name = "window_count")
    var windowCount: Int? = null,

    @Column(name = "past_window_median")
    var pastWindowMedian: Double? = null,

    @Column(name = "last_error_at")
    var lastErrorAt: Instant? = null,

    @Column(name = "last_error")
    var lastError: String? = null,
)

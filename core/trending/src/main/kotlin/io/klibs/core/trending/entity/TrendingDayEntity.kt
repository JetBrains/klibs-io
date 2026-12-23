package io.klibs.core.trending.entity

import io.klibs.core.trending.enums.TrendingDayStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.time.LocalDate

/** One ranker result per day and signal: the evidence record and the source for `GET /trending`. */
@Entity
@Table(name = "trending_day")
class TrendingDayEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    val id: Long? = null,

    @Column(name = "day")
    val day: LocalDate,

    @Column(name = "signal")
    val signal: String,

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    var status: TrendingDayStatus,

    @Column(name = "coverage")
    var coverage: Double,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "exclusions", columnDefinition = "jsonb")
    var exclusions: Map<String, Int>,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "entries", columnDefinition = "jsonb")
    var entries: List<TrendingEntry>,

    @Column(name = "computed_at")
    var computedAt: Instant,
)

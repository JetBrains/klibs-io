package io.klibs.core.trending.repository

import io.klibs.core.trending.entity.TrendingDayEntity
import io.klibs.core.trending.enums.TrendingDayStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface TrendingDayRepository : JpaRepository<TrendingDayEntity, Long> {

    fun findByDayAndSignal(day: LocalDate, signal: String): TrendingDayEntity?

    fun existsByDayAndSignalAndStatus(day: LocalDate, signal: String, status: TrendingDayStatus): Boolean

    fun findFirstBySignalAndStatusOrderByDayDesc(signal: String, status: TrendingDayStatus): TrendingDayEntity?

    @Query("SELECT MAX(d.day) FROM TrendingDayEntity d WHERE d.signal = :signal AND d.status = :status")
    fun findLatestDay(signal: String, status: TrendingDayStatus): LocalDate?
}

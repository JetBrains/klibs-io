package io.klibs.core.trending.repository

import io.klibs.core.trending.entity.TrendingDayEntity
import io.klibs.core.trending.enums.TrendingDayStatus
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate

interface TrendingDayRepository : JpaRepository<TrendingDayEntity, Long> {

    fun findByDayAndSignal(day: LocalDate, signal: String): TrendingDayEntity?

    fun existsByDayAndSignalAndStatus(day: LocalDate, signal: String, status: TrendingDayStatus): Boolean

    fun findFirstBySignalAndStatusOrderByDayDesc(signal: String, status: TrendingDayStatus): TrendingDayEntity?
}

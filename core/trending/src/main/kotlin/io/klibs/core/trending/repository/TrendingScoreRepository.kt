package io.klibs.core.trending.repository

import io.klibs.core.trending.entity.TrendingScoreEntity
import org.springframework.data.jpa.repository.JpaRepository

interface TrendingScoreRepository : JpaRepository<TrendingScoreEntity, Long> {

    fun findBySignalAndProjectId(signal: String, projectId: Int): TrendingScoreEntity?
}

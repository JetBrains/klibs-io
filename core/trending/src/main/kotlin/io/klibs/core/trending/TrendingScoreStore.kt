package io.klibs.core.trending

import io.klibs.core.trending.entity.TrendingScoreEntity
import io.klibs.core.trending.repository.TrendingScoreRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate

@Service
class TrendingScoreStore(
    private val scoreRepository: TrendingScoreRepository,
) {

    @Transactional
    fun recordSuccess(signal: String, projectId: Int, score: TrendingScore?, windowEnd: LocalDate, at: Instant) {
        val entity = findOrCreate(signal, projectId)
        entity.scoredAt = at
        entity.windowEnd = windowEnd
        entity.windowCount = score?.windowCount
        entity.pastWindowMedian = score?.pastWindowMedian
        scoreRepository.save(entity)
    }

    @Transactional
    fun recordError(signal: String, projectId: Int, error: String, at: Instant) {
        val entity = findOrCreate(signal, projectId)
        entity.lastErrorAt = at
        entity.lastError = error.take(MAX_ERROR_LENGTH)
        scoreRepository.save(entity)
    }

    private fun findOrCreate(signal: String, projectId: Int): TrendingScoreEntity =
        scoreRepository.findBySignalAndProjectId(signal, projectId)
            ?: TrendingScoreEntity(signal = signal, projectId = projectId)

    private companion object {
        const val MAX_ERROR_LENGTH = 500
    }
}

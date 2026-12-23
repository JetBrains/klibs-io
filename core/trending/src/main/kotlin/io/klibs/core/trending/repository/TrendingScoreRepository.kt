package io.klibs.core.trending.repository

import io.klibs.core.trending.entity.TrendingScoreEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.time.LocalDate

interface TrendingScoreRepository : JpaRepository<TrendingScoreEntity, Long> {

    fun findBySignalAndProjectId(signal: String, projectId: Int): TrendingScoreEntity?

    /**
     * Every project with its repository facts and its score for [signal] (if any).
     */
    @Query(
        nativeQuery = true,
        value = """
            SELECT p.id                                   AS projectId,
                   EXISTS (SELECT 1 FROM project_hidden ph WHERE ph.project_id = p.id)
                                                          AS hidden,
                   r.archived                             AS archived,
                   r.unreachable_since IS NOT NULL        AS unreachable,
                   (SELECT count(*) FROM project p2 WHERE p2.scm_repo_id = p.scm_repo_id)
                                                          AS repoProjectsCount,
                   s.scored_at                            AS scoredAt,
                   s.window_end                           AS windowEnd,
                   s.window_count                         AS windowCount,
                   s.past_window_median                   AS pastWindowMedian
            FROM project p
                     JOIN scm_repo r ON r.id = p.scm_repo_id
                     LEFT JOIN trending_score s ON s.project_id = p.id AND s.signal = :signal
        """
    )
    fun findRankingCandidates(@Param("signal") signal: String): List<RankingCandidateRow>

    interface RankingCandidateRow {
        val projectId: Int
        val hidden: Boolean
        val archived: Boolean
        val unreachable: Boolean
        val repoProjectsCount: Long
        val scoredAt: Instant?
        val windowEnd: LocalDate?
        val windowCount: Int?
        val pastWindowMedian: Double?
    }
}

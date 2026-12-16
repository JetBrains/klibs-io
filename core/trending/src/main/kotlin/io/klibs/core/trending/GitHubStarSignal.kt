package io.klibs.core.trending

import io.klibs.core.project.repository.ProjectRepository
import io.klibs.core.scm.repository.ScmRepositoryEntity
import io.klibs.core.trending.configuration.TrendingProperties
import io.klibs.core.trending.repository.TrendingScoreRepository
import io.klibs.integration.github.GitHubIntegration
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * New GitHub stars per project, scored from `GET /repos/{owner}/{repo}/stargazers/history`.
 */
@Service
class GitHubStarSignal(
    private val gitHubIntegration: GitHubIntegration,
    private val projectRepository: ProjectRepository,
    private val scoreRepository: TrendingScoreRepository,
    private val store: TrendingScoreStore,
    private val properties: TrendingProperties,
) {

    /**
     * Fetches star history for [repo] and stores its score.
     * A failed fetch is recorded and rethrown.
     */
    fun syncIfDue(repo: ScmRepositoryEntity, now: Instant) {
        if (!properties.enabled) return
        if (repo.unreachableSince != null) return
        val projectId = findSingleProjectId(repo) ?: return
        if (isInCooldown(repo, projectId, now)) return

        val weeks = try {
            gitHubIntegration.getStarHistory(repo.ownerLogin, repo.name)
        } catch (e: Exception) {
            // Logged by the caller.
            store.recordError(ID, projectId, e.message ?: e.javaClass.name, now)
            throw e
        }
        if (weeks == null) {
            store.recordError(ID, projectId, "repository not found", now)
            logger.warn("Star history not found for {}/{}", repo.ownerLogin, repo.name)
            return
        }

        // The current UTC day is still in progress, so the last complete day is yesterday.
        val windowEnd = LocalDate.ofInstant(now, ZoneOffset.UTC).minusDays(1)
        val counts = weeks
            .flatMap { it.dailyCounts() }
            .filter { (day, _) -> !day.isAfter(windowEnd) }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, values) -> values.sum() }
        val historyStart = LocalDate.ofInstant(repo.createdTs, ZoneOffset.UTC)
        val score = TrendingScore.of(counts, historyStart, windowEnd)

        store.recordSuccess(ID, projectId, score, windowEnd, now)
        logger.debug("Star history scored for {}/{} up to {}: {}", repo.ownerLogin, repo.name, windowEnd, score)
    }

    private fun findSingleProjectId(repo: ScmRepositoryEntity): Int? {
        val projectIds = projectRepository.findIdsByScmRepoId(repo.idNotNull)
        if (projectIds.size != 1) {
            logger.debug(
                "Star history skipped for {}/{}: repository backs {} projects, expected 1",
                repo.ownerLogin, repo.name, projectIds.size,
            )
            return null
        }
        return projectIds.single()
    }

    private fun isInCooldown(repo: ScmRepositoryEntity, projectId: Int, now: Instant): Boolean {
        val scoredAt = scoreRepository.findBySignalAndProjectId(ID, projectId)?.scoredAt ?: return false
        if (!scoredAt.isAfter(now.minus(MIN_FETCH_INTERVAL))) return false
        logger.debug(
            "Star history skipped for {}/{}: scored at {} is within {}",
            repo.ownerLogin, repo.name, scoredAt, MIN_FETCH_INTERVAL,
        )
        return true
    }

    companion object {
        /** Stored in the `signal` column. At most 32 characters. */
        const val ID = "github_stars"

        /** Below the update loop's 24 h cadence, so queue lag never skips a day, but a retry soon after is a no-op. */
        private val MIN_FETCH_INTERVAL: Duration = Duration.ofHours(20)

        private val logger = LoggerFactory.getLogger(GitHubStarSignal::class.java)
    }
}

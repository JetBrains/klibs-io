package io.klibs.core.trending

import BaseUnitWithDbLayerTest
import com.ninjasquad.springmockk.MockkBean
import io.klibs.core.owner.ScmOwnerType
import io.klibs.core.scm.repository.ScmRepositoryEntity
import io.klibs.core.trending.repository.TrendingScoreRepository
import io.klibs.integration.github.GitHubApiException
import io.klibs.integration.github.GitHubIntegration
import io.klibs.integration.github.model.GitHubStarHistoryWeek
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.jdbc.Sql
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@TestPropertySource(properties = ["klibs.trending.enabled=true"])
class GitHubStarSignalTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var uut: GitHubStarSignal

    @Autowired
    private lateinit var scoreRepository: TrendingScoreRepository

    @MockkBean
    private lateinit var gitHubIntegration: GitHubIntegration

    // Wednesday 16 December 2026. The week of Sunday 13 December is in progress.
    private val now: Instant = Instant.parse("2026-12-16T10:00:00Z")

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `scores complete days up to yesterday`() {
        every { gitHubIntegration.getStarHistory("trending-test", "single") } returns listOf(
            week("2026-12-13T00:00:00Z", 6, 4, 0, 9, 0, 0, 0),
            week("2026-12-06T00:00:00Z", 0, 1, 0, 0, 0, 0, 2),
        )

        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now)

        val score = scoreRepository.findBySignalAndProjectId(GitHubStarSignal.ID, SINGLE_PROJECT_ID)!!
        // 1 + 2 + 6 + 4 in the window ending 15 December; 16 December (count 9) is today and incomplete.
        assertEquals(13, score.windowCount)
        assertEquals(0.0, score.pastWindowMedian)
        assertEquals(now, score.scoredAt)
        assertEquals(LocalDate.of(2026, 12, 15), score.windowEnd)
        assertNull(score.lastError)
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `a later fetch replaces the score, so removed stars disappear`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns
                listOf(week("2026-12-06T00:00:00Z", 3, 3, 3, 0, 0, 0, 0))
        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now.minusSeconds(86_400 * 2))

        every { gitHubIntegration.getStarHistory(any(), any()) } returns
                listOf(week("2026-12-06T00:00:00Z", 3, 0, 2, 0, 0, 0, 0))
        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now)

        val score = scoreRepository.findBySignalAndProjectId(GitHubStarSignal.ID, SINGLE_PROJECT_ID)!!
        assertEquals(5, score.windowCount)
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `a failed fetch keeps the score and the last success`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns
                listOf(week("2026-12-06T00:00:00Z", 3, 0, 0, 0, 0, 0, 0))
        val firstFetch = now.minusSeconds(86_400)
        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), firstFetch)

        every { gitHubIntegration.getStarHistory(any(), any()) } throws
                GitHubApiException(502, "url", "bad gateway")
        assertFailsWith<GitHubApiException> { uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now) }

        val score = scoreRepository.findBySignalAndProjectId(GitHubStarSignal.ID, SINGLE_PROJECT_ID)!!
        assertEquals(firstFetch, score.scoredAt)
        assertEquals(LocalDate.of(2026, 12, 14), score.windowEnd)
        assertEquals(now, score.lastErrorAt)
        assertEquals(3, score.windowCount)
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `a repository with too little history is fetched without a score`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns
                listOf(week("2026-12-06T00:00:00Z", 3, 0, 0, 0, 0, 0, 0))

        uut.syncIfDue(repo(SINGLE_REPO_ID, "single").copy(createdTs = now.minusSeconds(86_400 * 30)), now)

        val score = scoreRepository.findBySignalAndProjectId(GitHubStarSignal.ID, SINGLE_PROJECT_ID)!!
        assertEquals(now, score.scoredAt)
        assertNull(score.windowCount)
        assertNull(score.pastWindowMedian)
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `a first fetch that fails records the error without a success`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns null

        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now)

        val score = scoreRepository.findBySignalAndProjectId(GitHubStarSignal.ID, SINGLE_PROJECT_ID)!!
        assertNull(score.scoredAt)
        assertNull(score.windowEnd)
        assertEquals("repository not found", score.lastError)
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `skips a fetch within 20 hours of the last success`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns emptyList()

        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now.minusSeconds(3_600 * 19))
        uut.syncIfDue(repo(SINGLE_REPO_ID, "single"), now)

        verify(exactly = 1) { gitHubIntegration.getStarHistory(any(), any()) }
    }

    @Test
    @Sql("classpath:sql/GitHubStarSignalTest/seed.sql")
    fun `skips shared and unreachable repositories`() {
        every { gitHubIntegration.getStarHistory(any(), any()) } returns
                listOf(week("2026-12-06T00:00:00Z", 3, 0, 0, 0, 0, 0, 0))

        uut.syncIfDue(repo(SHARED_REPO_ID, "shared"), now)
        uut.syncIfDue(repo(SINGLE_REPO_ID, "single").copy(unreachableSince = now), now)

        assertEquals(emptyList(), scoreRepository.findAll().map { it.projectId }, "no repository should be fetched")
    }

    private fun week(start: String, vararg days: Int) = GitHubStarHistoryWeek(Instant.parse(start), days.toList())

    private fun repo(id: Int, name: String) = ScmRepositoryEntity(
        id = id,
        nativeId = id.toLong(),
        name = name,
        description = null,
        defaultBranch = "main",
        createdTs = Instant.EPOCH,
        ownerId = 710001,
        ownerType = ScmOwnerType.ORGANIZATION,
        ownerLogin = "trending-test",
        homepage = null,
        hasGhPages = false,
        hasIssues = true,
        hasWiki = false,
        archived = false,
        hasReadme = false,
        licenseKey = null,
        licenseName = null,
        stars = 0,
        openIssues = 0,
        lastActivityTs = Instant.EPOCH,
        updatedAtTs = Instant.EPOCH,
    )

    private companion object {
        const val SINGLE_REPO_ID = 710001
        const val SHARED_REPO_ID = 710002
        const val SINGLE_PROJECT_ID = 710001
    }
}

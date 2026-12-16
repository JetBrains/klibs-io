package io.klibs.integration.github

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.benmanes.caffeine.cache.Caffeine
import io.klibs.integration.github.health.GitHubRateLimitInfo
import io.klibs.integration.github.model.GitHubIssue
import io.klibs.integration.github.model.GitHubLicense
import io.klibs.integration.github.model.GitHubPullRequest
import io.klibs.integration.github.model.GitHubRepository
import io.klibs.integration.github.model.GitHubStarHistoryWeek
import io.klibs.integration.github.model.GitHubStarHistoryWeekResponse
import io.klibs.integration.github.model.GitHubUser
import io.klibs.integration.github.model.GitHubUserByIdResponse
import io.klibs.integration.github.model.GqlCommitAuthorsResponse
import io.klibs.integration.github.model.GqlRepositoryArchivedAtResponse
import io.klibs.integration.github.model.ReadmeFetchResult
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import java.io.FileNotFoundException
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.kohsuke.github.GHDirection
import org.kohsuke.github.GHIssueState
import org.kohsuke.github.GHPullRequestQueryBuilder
import org.kohsuke.github.GHRepository
import org.kohsuke.github.GitHub
import org.kohsuke.github.HttpException
import org.kohsuke.github.MarkdownMode
import org.kohsuke.github.authorization.AuthorizationProvider
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
internal class GitHubIntegrationKohsukeLibrary(
    private val meterRegistry: MeterRegistry,
    private val githubApi: GitHub,
    @param:Qualifier("anonymousGithubApi")
    private val anonymousGithubApi: GitHub,
    private val okHttpClient: okhttp3.OkHttpClient,
    private val gitHubAuthorizationProvider: AuthorizationProvider,
    private val jsonMapper: ObjectMapper,
    @param:Value("\${klibs.integration.github.index-requests.repository:JetBrains/klibs-io}")
    private val klibsRepoName: String,
) : GitHubIntegration {

    private val lastSuccessfulRequestTime = AtomicReference(Instant.now())

    private val klibsRepo: GHRepository by lazy {
        executeNullable { githubApi.getRepository(klibsRepoName) }
            ?: throw IllegalStateException("Could not fetch target repository: $klibsRepoName")
    }
    private val repositoryCache = Caffeine.newBuilder()
        .maximumSize(200)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<Long, GHRepository?>()

    init {
        Gauge.builder("klibs.github.lastSuccessfulRequestTime") {
            (Instant.now().toEpochMilli() - lastSuccessfulRequestTime.get().toEpochMilli()).toDouble()
        }
            .description("Time since the last successful GitHub API request (ms)")
            .register(meterRegistry)
    }

    override fun getRepository(nativeId: Long): GitHubRepository? {
        val ghRepository = getRepositoryById(nativeId) ?: return null

        return ghRepository.toModel()
    }

    override fun getRepository(owner: String, name: String): GitHubRepository? {
        val ghRepository = executeNullableWithAnonymousFallback { github ->
            github.getRepository("$owner/$name")
        } ?: return null

        repositoryCache.put(ghRepository.id, ghRepository)

        return ghRepository.toModel()
    }

    override fun getForkParentFullName(owner: String, name: String): String? =
        executeNullableWithAnonymousFallback { github ->
            github.getRepository("$owner/$name").takeIf { it.isFork }?.parent?.fullName
        }

    override fun getUser(login: String): GitHubUser? {
        githubApi.refreshCache()

        val ghUser = executeNullableWithAnonymousFallback { github ->
            github.getUser(login)
        } ?: return null

        return GitHubUser.of(
            id = ghUser.id,
            login = ghUser.login,
            type = ghUser.type,
            name = ghUser.name,
            company = ghUser.company,
            blog = ghUser.blog,
            location = ghUser.location,
            email = ghUser.email,
            bio = ghUser.bio,
            twitterUsername = ghUser.twitterUsername,
            followers = ghUser.followersCount,
        )
    }

    override fun getUser(nativeId: Long): GitHubUser? {
        val sample = Timer.start(meterRegistry)
        try {
            return executeUserByIdRequest(nativeId, gitHubAuthorizationProvider.encodedAuthorization)
        } finally {
            sample.stop(meterRegistry.timer("klibs.github.request.time"))
            lastSuccessfulRequestTime.set(Instant.now())
        }
    }

    private fun executeUserByIdRequest(nativeId: Long, authorization: String?): GitHubUser? {
        val url = "$GITHUB_API_URL/user/$nativeId"
        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Accept", "application/vnd.github+json")
            .apply { authorization?.let { addHeader("Authorization", it) } }
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            return when (response.code) {
                200 -> jsonMapper
                    .readValue(response.body?.string().orEmpty(), GitHubUserByIdResponse::class.java)
                    .toModel()

                404 -> {
                    logger.debug("GitHub user with native id {} not found.", nativeId)
                    null
                }

                403 -> {
                    val responseBody = response.body?.string().orEmpty()
                    if (authorization != null && isIpAllowListRejection(response.code, responseBody)) {
                        logger.warn("GitHub user-by-id request was blocked by an organization IP allow list; retrying anonymously")
                        executeUserByIdRequest(nativeId, null)
                    } else {
                        throw GitHubApiException(response.code, url, responseBody)
                    }
                }

                else -> throw GitHubApiException(response.code, url, response.body?.string().orEmpty())
            }
        }
    }

    override fun getArchivedAt(owner: String, name: String): Instant? {
        val responseBody = postGraphQl(
            REPOSITORY_ARCHIVED_AT_QUERY,
            mapOf("owner" to owner, "name" to name)
        ) ?: run {
            logger.warn("GitHub GraphQL archivedAt request failed for $owner/$name")
            return null
        }

        val response = jsonMapper.readValue(responseBody, GqlRepositoryArchivedAtResponse::class.java)
        if (!response.errors.isNullOrEmpty()) {
            logger.warn("GraphQL archivedAt errors for $owner/$name: ${response.errors.toString().take(300)}")
            return null
        }

        val repository = response.data?.repository
            ?: run {
                logger.warn("GraphQL archivedAt response does not contain repository for $owner/$name")
                return null
            }

        return repository.archivedAt?.let {
            runCatching { Instant.parse(it) }
                .onFailure { error -> logger.warn("Unable to parse GitHub archivedAt for $owner/$name: $it", error) }
                .getOrNull()
        }
    }

    override fun getLicense(repositoryId: Long): GitHubLicense? {
        val license = getRepositoryById(repositoryId)?.license ?: return null
        return GitHubLicense(
            key = license.key,
            name = license.name
        )
    }

    override fun getReadmeWithModifiedSinceCheck(
        repositoryId: Long,
        modifiedSince: Instant
    ): ReadmeFetchResult {
        val sample = Timer.start(meterRegistry)
        try {
            val url = "$GITHUB_API_URL/repositories/$repositoryId/readme"
            val ifModifiedSince = ZonedDateTime.ofInstant(modifiedSince, ZoneOffset.UTC)
                .format(DateTimeFormatter.RFC_1123_DATE_TIME)

            return executeReadmeRequest(
                repositoryId,
                modifiedSince,
                url,
                ifModifiedSince,
                gitHubAuthorizationProvider.encodedAuthorization,
            )
        } finally {
            sample.stop(meterRegistry.timer("klibs.github.request.time"))
            lastSuccessfulRequestTime.set(Instant.now())
        }
    }

    private fun executeReadmeRequest(
        repositoryId: Long,
        modifiedSince: Instant,
        url: String,
        ifModifiedSince: String,
        authorization: String?,
    ): ReadmeFetchResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Accept", "application/vnd.github.raw")
            .addHeader("If-Modified-Since", ifModifiedSince)
            .apply { authorization?.let { addHeader("Authorization", it) } }
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            return when (response.code) {
                200 -> ReadmeFetchResult.Content(response.body?.string().orEmpty())
                304 -> {
                    logger.debug("README of {} content not modified since {}.", repositoryId, modifiedSince)
                    ReadmeFetchResult.NotModified
                }
                404 -> {
                    logger.debug("README of {} not found.", repositoryId)
                    ReadmeFetchResult.NotFound
                }
                403 -> {
                    val responseBody = response.body?.string().orEmpty()
                    if (authorization != null && isIpAllowListRejection(response.code, responseBody)) {
                        logger.warn("GitHub README request was blocked by an organization IP allow list; retrying anonymously")
                        executeReadmeRequest(repositoryId, modifiedSince, url, ifModifiedSince, null)
                    } else {
                        logger.error("ERROR: ${response.code} from GitHub API at $url.")
                        ReadmeFetchResult.Error(status = response.code)
                    }
                }
                else -> {
                    logger.error("ERROR: ${response.code} from GitHub API at $url.")
                    ReadmeFetchResult.Error(status = response.code)
                }
            }
        }
    }

    override fun markdownRenderRaw(markdownText: String): String? {
        return githubApi.renderMarkdown(markdownText).readText()
    }

    override fun markdownRender(markdownText: String, contextRepositoryId: Long): String? {
        return getRepositoryById(contextRepositoryId)?.markdownRender(markdownText, MarkdownMode.MARKDOWN)
    }

    override fun markdownToHtml(markdownText: String, contextRepositoryId: Long?): String? {
        return if (contextRepositoryId == null) {
            markdownRenderRaw(markdownText)
        } else {
            getRepositoryById(contextRepositoryId)?.markdownRender(markdownText, MarkdownMode.GFM)
        }
    }

    override fun getRateLimitInfo(): GitHubRateLimitInfo {
        val rateLimit = githubApi.rateLimit
        return GitHubRateLimitInfo(
            limit = rateLimit.getLimit(),
            remaining = rateLimit.getRemaining(),
            resetAt = rateLimit.resetDate.toInstant()
        )
    }

    override fun getLastSuccessfulRequestTime(): Instant {
        return lastSuccessfulRequestTime.get()
    }

    override fun getRepositoryTopics(repositoryId: Long): List<String> {
        val topics = getRepositoryById(repositoryId)?.listTopics() ?: emptyList()
        return topics.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }
    }

    override fun recentIssues(repositoryId: Long, since: Instant): List<GitHubIssue> {
        val repo = getRepositoryById(repositoryId) ?: return emptyList()

        // GitHub treats PRs as a subtype of issues: the /issues endpoint returns BOTH issues and PRs
        // in one response, with PRs flagged via isPullRequest. We drop PR rows here — PRs come
        // through recentPrs() so we can pick up merged_at, which /issues doesn't expose cleanly.
        return buildList {
            val iterator = repo.queryIssues()
                .state(GHIssueState.ALL)
                .sort(org.kohsuke.github.GHIssueQueryBuilder.Sort.UPDATED)
                .direction(GHDirection.DESC)
                .since(Date.from(since))
                .list()
                .iterator()

            while (iterator.hasNext()) {
                val issue = try {
                    iterator.next()
                } catch (e: Exception) {
                    logger.warn("Failed to page issues for repo $repositoryId: ${e.message}")
                    break
                }
                if (issue.isPullRequest) continue
                val updatedAt = issue.updatedAt?.toInstant() ?: continue
                add(
                    GitHubIssue(
                        number = issue.number,
                        createdAt = issue.createdAt.toInstant(),
                        closedAt = issue.closedAt?.toInstant(),
                        updatedAt = updatedAt,
                    )
                )
            }
        }
    }

    override fun recentPrs(repositoryId: Long, since: Instant): List<GitHubPullRequest> {
        val repo = getRepositoryById(repositoryId) ?: return emptyList()

        // No `.since()` support on /pulls — sort updated-desc and stop as soon as we cross the window.
        return buildList {
            val iterator = repo.queryPullRequests()
                .state(GHIssueState.ALL)
                .sort(GHPullRequestQueryBuilder.Sort.UPDATED)
                .direction(GHDirection.DESC)
                .list()
                .iterator()
            while (iterator.hasNext()) {
                val pr = try {
                    iterator.next()
                } catch (e: Exception) {
                    logger.warn("Failed to page PRs for repo $repositoryId: ${e.message}")
                    break
                }
                val updatedAt = pr.updatedAt?.toInstant() ?: continue
                if (updatedAt.isBefore(since)) break
                add(
                    GitHubPullRequest(
                        number = pr.number,
                        createdAt = pr.createdAt.toInstant(),
                        closedAt = pr.closedAt?.toInstant(),
                        mergedAt = pr.mergedAt?.toInstant(),
                        updatedAt = updatedAt,
                    )
                )
            }
        }
    }

    override fun getCommitsByWeek(repositoryId: Long): List<Int> {
        val repo = getRepositoryById(repositoryId)
            ?: error("Repository not found for repoId=$repositoryId")
        return repo.statistics.participation.allCommits
            ?: error("Participation stats unavailable for repoId=$repositoryId")
    }

    override fun getCommitAuthorCounts(owner: String, name: String, since: Instant): Map<String, Int> {
        val sinceIso = DateTimeFormatter.ISO_INSTANT.format(since)
        val counts = mutableMapOf<String, Int>()
        var cursor: String? = null

        while (true) {
            val variables = buildMap<String, Any> {
                put("owner", owner)
                put("name", name)
                put("since", sinceIso)
                cursor?.let { put("cursor", it) }
            }
            val responseBody = postGraphQl(COMMIT_AUTHORS_QUERY, variables)
                ?: error("GitHub GraphQL request failed for $owner/$name")
            val response = jsonMapper.readValue(responseBody, GqlCommitAuthorsResponse::class.java)
            if (!response.errors.isNullOrEmpty()) {
                error("GraphQL errors for $owner/$name: ${response.errors.toString().take(300)}")
            }
            val history = response.data?.repository?.defaultBranchRef?.target?.history
                ?: return emptyMap()

            history.nodes.forEach { node ->
                val identity = node.author?.user?.login ?: node.author?.email ?: return@forEach
                counts[identity] = (counts[identity] ?: 0) + 1
            }
            if (!history.pageInfo.hasNextPage) break
            cursor = history.pageInfo.endCursor ?: break
        }
        return counts
    }

    override fun getStarHistory(owner: String, name: String): List<GitHubStarHistoryWeek>? {
        val sample = Timer.start(meterRegistry)
        try {
            return executeStarHistoryRequest(owner, name, gitHubAuthorizationProvider.encodedAuthorization)
        } finally {
            sample.stop(meterRegistry.timer("klibs.github.request.time"))
            lastSuccessfulRequestTime.set(Instant.now())
        }
    }

    /** The kohsuke client has no star-history call, so the endpoint is called directly. */
    private fun executeStarHistoryRequest(
        owner: String,
        name: String,
        authorization: String?,
    ): List<GitHubStarHistoryWeek>? {
        val url = starHistoryUrl(owner, name)
        okHttpClient.newCall(buildStarHistoryRequest(url, authorization)).execute().use { response ->
            return when (response.code) {
                200 -> jsonMapper
                    .readValue(response.body?.string().orEmpty(), Array<GitHubStarHistoryWeekResponse>::class.java)
                    .map { it.toModel() }

                404 -> {
                    logger.debug("GitHub repository {}/{} not found for star history.", owner, name)
                    null
                }

                403 -> retryStarHistoryAnonymouslyIfIpBlocked(owner, name, authorization, response)

                else -> throw GitHubApiException(response.code, url, response.body?.string().orEmpty())
            }
        }
    }

    private fun starHistoryUrl(owner: String, name: String): String =
        "$GITHUB_API_URL/repos/$owner/$name/stargazers/history?per_page=${GitHubIntegration.STAR_HISTORY_WEEKS}&page=1"

    private fun buildStarHistoryRequest(url: String, authorization: String?): Request =
        Request.Builder()
            .url(url)
            .get()
            .addHeader("Accept", "application/vnd.github+json")
            .apply { authorization?.let { addHeader("Authorization", it) } }
            .build()

    private fun retryStarHistoryAnonymouslyIfIpBlocked(
        owner: String,
        name: String,
        authorization: String?,
        response: Response,
    ): List<GitHubStarHistoryWeek>? {
        val responseBody = response.body?.string().orEmpty()
        if (authorization == null || !isIpAllowListRejection(response.code, responseBody)) {
            throw GitHubApiException(response.code, response.request.url.toString(), responseBody)
        }
        logger.warn("GitHub star-history request was blocked by an organization IP allow list; retrying anonymously")
        return executeStarHistoryRequest(owner, name, null)
    }

    override fun addKlibsIssueLabel(number: Int, label: String) {
        executeNullable {
            klibsRepo.getIssue(number).addLabels(label)
        }
    }

    override fun addKlibsIssueComment(number: Int, body: String) {
        executeNullable {
            klibsRepo.getIssue(number).comment(body)
        }
    }

    private fun GHRepository.toModel(): GitHubRepository {
        return GitHubRepository(
            nativeId = this.id,
            name = this.name,
            createdAt = this.createdAt.toInstant(),
            description = this.description?.takeIf { it.isNotBlank() },
            defaultBranch = requireNotNull(this.defaultBranch) {
                "The default branch is null for ${this.id}"
            },
            owner = this.owner.login,
            homepage = this.homepage?.takeIf { it.isNotBlank() },
            hasGhPages = this.hasPages(),
            hasIssues = this.hasIssues(),
            hasWiki = this.hasWiki(),
            archived = this.isArchived,
            stars = this.stargazersCount,
            openIssues = this.openIssueCount,
            lastActivity = this.pushedAt.toInstant(),
        )
    }

    private fun getRepositoryById(id: Long): GHRepository? {
        return repositoryCache.get(id) {
            executeNullableWithAnonymousFallback { github ->
                github.getRepositoryById(it)
            }
        }
    }

    private fun GHRepository.markdownRender(markdownContent: String, mode: MarkdownMode): String {
        return this.renderMarkdown(markdownContent, mode).readText()
    }

    private fun <T> executeNullable(block: () -> T): T? {
        // Start timing the request
        val sample = Timer.start(meterRegistry)

        return try {
            block()
        } catch (e: FileNotFoundException) {
            null
        } finally {
            // Record the request time
            sample.stop(meterRegistry.timer("klibs.github.request.time"))
            lastSuccessfulRequestTime.set(Instant.now())
        }
    }

    private fun <T> executeNullableWithAnonymousFallback(block: (GitHub) -> T): T? = executeNullable {
        try {
            block(githubApi)
        } catch (e: HttpException) {
            if (!e.isIpAllowListRejection()) throw e

            logger.warn("GitHub request was blocked by an organization IP allow list; retrying anonymously")
            block(anonymousGithubApi)
        }
    }


    private fun HttpException.isIpAllowListRejection(): Boolean {
        return isIpAllowListRejection(responseCode, message.orEmpty())
    }

    private fun isIpAllowListRejection(responseCode: Int, response: String): Boolean {
        return responseCode == 403 &&
                (response.contains("Although you appear to have the correct authorization credentials") ||
            response.contains("organization has an IP allow list enabled") ||
            response.contains("your IP address is not permitted to access this resource"))
    }

    /** POSTs a GraphQL query+variables to GitHub. Returns the raw response body or null on non-200. */
    private fun postGraphQl(query: String, variables: Map<String, Any>): String? {
        val payload = jsonMapper.writeValueAsString(mapOf("query" to query, "variables" to variables))
        val sample = Timer.start(meterRegistry)
        try {
            val builder = Request.Builder()
                .url("$GITHUB_API_URL/graphql")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("Authorization", gitHubAuthorizationProvider.encodedAuthorization)
            okHttpClient.newCall(builder.build()).execute().use { response ->
                return when (response.code) {
                    200 -> response.body?.string()
                    else -> {
                        logger.warn("GraphQL POST returned {}", response.code)
                        null
                    }
                }
            }
        } finally {
            sample.stop(meterRegistry.timer("klibs.github.request.time"))
            lastSuccessfulRequestTime.set(Instant.now())
        }
    }

    companion object {
        private const val GITHUB_API_URL = "https://api.github.com"
        private val logger = org.slf4j.LoggerFactory.getLogger(GitHubIntegrationKohsukeLibrary::class.java)

        private val COMMIT_AUTHORS_QUERY = """
            query CommitAuthors(${'$'}owner: String!, ${'$'}name: String!, ${'$'}since: GitTimestamp!, ${'$'}cursor: String) {
              repository(owner: ${'$'}owner, name: ${'$'}name) {
                defaultBranchRef {
                  target {
                    ... on Commit {
                      history(since: ${'$'}since, first: 100, after: ${'$'}cursor) {
                        nodes {
                          author {
                            user { login }
                            email
                          }
                        }
                        pageInfo {
                          hasNextPage
                          endCursor
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        private val REPOSITORY_ARCHIVED_AT_QUERY = """
            query RepositoryArchivedAt(${'$'}owner: String!, ${'$'}name: String!) {
              repository(owner: ${'$'}owner, name: ${'$'}name) {
                archivedAt
              }
            }
        """.trimIndent()
    }
}

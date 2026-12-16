package io.klibs.core.search.repository

import io.klibs.core.owner.ScmOwnerType
import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.pckg.util.getTargetsVector
import io.klibs.core.search.controller.SearchSort
import io.klibs.core.search.dto.repository.Category
import io.klibs.core.search.dto.repository.SearchProjectResult
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class ProjectSearchRepositoryJdbc(
    private val jdbcClient: JdbcClient
) : ProjectSearchRepository {

    /**
     * This is an ugly implementation with StringBuilder, but FTS needs to be reimplemented anyway.
     *
     * WATCH OUT for SQL injection. Pass raw user input only as SQL params, no in-place usage.
     */
    override fun find(
        rawQuery: String?,
        targetGroupFilters: List<Map<TargetGroup, Set<String>>>,
        ownerLogin: String?,
        sortBy: SearchSort,
        tags: List<String>,
        markers: List<String>,
        page: Int,
        limit: Int
    ): List<SearchProjectResult> {
        val isQueryPresent = rawQuery?.isBlank() == false
        val offset = limit * (page - 1)
        val orderBy = when {
            sortBy == SearchSort.RELEVANCY && isQueryPresent -> "weighted_rank DESC, project_id ASC"
            sortBy == SearchSort.MOST_DEPENDENTS -> "dependent_count DESC, project_id ASC"
            sortBy == SearchSort.MOST_HEALTHY -> "health_score DESC NULLS LAST, project_id ASC"
            sortBy == SearchSort.MOST_STARS -> "stars DESC, project_id ASC"
            else -> "stars DESC, project_id ASC"
        }

        val exactMatchQuery = rawQuery?.normalizeSearchQuery()
        val exactMatchWildcardQuery = rawQuery?.normalizeSearchQuery()?.addWildcardPostfix()
        val (wildcardQueryWithSpecialSymbols, wildcardQueryWithoutSpecialSymbols) = rawQuery?.let {
            createWildcardSubqueries(
                it
            )
        } ?: Pair("", "")

        val targetCondition = formTargetCondition(targetGroupFilters)

        val sql = buildString {
            append("SELECT project_id, owner_type, owner_login, repo_name, name, stars, license_name, latest_version")
            append(", latest_version_ts, plain_description, tags, markers, dependent_count, health_score")
            append(", dates.created_ts, dates.last_activity_ts")

            // For debugging and testing purposes
            append(", targets_vector")

            if (isQueryPresent && sortBy == SearchSort.RELEVANCY) {
                append(
                    ", (ts_rank_cd(fts, :exactMatchQuery ::tsquery) * 0.7 + " +
                            "ts_rank_cd(fts, :wildcardQueryWithSpecialSymbols ::tsquery || wildcardQueryWithoutSpecialSymbols || :exactMatchWildcardQuery ::tsquery) * 0.3 + " +
                            "log(stars + 1) * 0.7) AS weighted_rank"
                )
            }
            appendLine(" FROM project_index")
            appendLine(projectDatesJoin("project_index"))

            var prefix = "WHERE"

            if (isQueryPresent) {
                appendLine(", to_tsquery('english', :wildcardQueryWithoutSpecialSymbols) wildcardQueryWithoutSpecialSymbols")
                appendLine(
                    " WHERE (:wildcardQueryWithSpecialSymbols ::tsquery || wildcardQueryWithoutSpecialSymbols || :exactMatchWildcardQuery ::tsquery) @@ fts"
                )
                prefix = "AND"
            }

            if (ownerLogin != null) {
                appendLine(" $prefix owner_login = :ownerLogin")

                prefix = "AND"
            }

            if (tags.isNotEmpty()) {
                appendLine(" $prefix tags @> ARRAY[:tags]::text[]")

                prefix = "AND"
            }

            if (markers.isNotEmpty()) {
                appendLine(" $prefix markers && :markers::varchar[]")
                prefix = "AND"
            }

            if (targetCondition != null) {
                appendLine(" $prefix $targetCondition")

                prefix = "AND"
            }

            appendLine(" ORDER BY $orderBy")
            appendLine(" LIMIT $limit")
            appendLine(" OFFSET $offset")
        }

        @Suppress("SqlSourceToSinkFlow")
        return jdbcClient.sql(sql)
            .param("exactMatchQuery", exactMatchQuery)
            .param("exactMatchWildcardQuery", exactMatchWildcardQuery)
            .param("wildcardQueryWithSpecialSymbols", wildcardQueryWithSpecialSymbols)
            .param("wildcardQueryWithoutSpecialSymbols", wildcardQueryWithoutSpecialSymbols)
            .param("ownerLogin", ownerLogin)
            .param("tags", tags.toTypedArray())
            .param("markers", markers.toTypedArray())
            .query(PROJECT_OVERVIEW_ROW_MAPPER)
            .list()
    }

    /**
     * Processes a raw search query by splitting it into words, handling special characters, and appending
     * search-specific wildcard syntax for use in a full-text search. The method returns a Pair of strings
     * where:
     * - First component (withSpecialChars): Contains terms with special characters (punctuation), each wrapped in
     *   single quotes and with a wildcard suffix. Terms with apostrophes have them escaped by doubling.
     *   If no special characters are found, returns an empty string.
     * - Second component (withoutSpecialChars): Contains individual words without special characters and
     *   split words from the special character terms, each with a wildcard suffix.
     *
     * Example 1:
     * ```
     * Input: "api-server:1.0 stable"
     * Output: Pair(
     *   first = "'api-server:1.0':*",
     *   second = "api:*|server:*|1:*|0:*|stable:*"
     * )
     * ```
     *
     * Example 2:
     * ```
     * Input: "user's guide"
     * Output: Pair(
     *   first = "'user''s':*",
     *   second = "guide:*|user:*|s:*"
     * )
     * ```
     *
     * Example 3:
     * ```
     * Input: "kotlin java"
     * Output: Pair(
     *   first = "",
     *   second = "kotlin:*|java:*"
     * )
     * ```
     *
     * @param rawQuery The raw user-inputted search query string that may include spaces or special characters.
     * @return A Pair where first component contains terms with special characters and second component contains
     *         individual words, all formatted for full-text search with wildcards.
     * @throws AssertionError if the input query is blank
     */
    internal fun createWildcardSubqueries(rawQuery: String): Pair<String, String> {
        assert(rawQuery.isNotBlank())

        val words = rawQuery.trim().split("\\s+".toRegex())

        val withSpecialChars =
            words.filter { it.hasSpecialCharacters() }.distinct()

        val withoutSpecialChars = (words.filter { !it.hasSpecialCharacters() } +
                withSpecialChars
                    .flatMap { it.split(Regex("\\p{Punct}")) }
                    .filter { it.isNotBlank() }).distinct()


        return Pair(withSpecialChars.map { it.normalizeSearchQuery() }.joinToQuery(), withoutSpecialChars.joinToQuery())
    }

    private fun List<String>.joinToQuery(): String = this.joinToString(separator = "|") { it.addWildcardPostfix() }

    private fun String.hasSpecialCharacters(): Boolean = contains(Regex("\\p{Punct}"))

    private fun String.normalizeSearchQuery(): String = escapeApostrophe().coverWithApostrophe()

    private fun String.coverWithApostrophe(): String = "'$this'"

    private fun String.escapeApostrophe(): String = replace("'", "''")

    private fun String.addWildcardPostfix(): String = "$this:*"

    fun findCategoriesWithProjects(limit: Int): Map<Category, List<SearchProjectResult>> {
        val sql = """
            SELECT c.id AS category_id, c.name AS category_name, c.subtitle AS category_subtitle,
                   c.markers AS category_markers,
                   pi.project_id, pi.owner_type, pi.owner_login, pi.repo_name, pi.name,
                   pi.stars, pi.license_name, pi.latest_version, pi.latest_version_ts,
                   pi.plain_description, pi.tags, pi.markers, pi.targets_vector, pi.dependent_count, pi.health_score,
                   dates.created_ts, dates.last_activity_ts
            FROM category c
            LEFT JOIN LATERAL (
                SELECT * FROM project_index
                WHERE project_index.markers && c.markers
                ORDER BY  stars DESC, project_id
                LIMIT :limit
            ) pi ON true
            LEFT ${projectDatesJoin("pi")}
            ORDER BY c.id, pi.stars DESC NULLS LAST, pi.project_id NULLS LAST
        """.trimIndent()

        val result = linkedMapOf<Category, MutableList<SearchProjectResult>>()

        jdbcClient.sql(sql)
            .param("limit", limit)
            .query { rs, _ ->
                val category = Category(
                    name = rs.getString("category_name"),
                    subtitle = rs.getString("category_subtitle"),
                    markers = rs.getArray("category_markers")?.array
                        ?.let { it as? Array<*> }?.map { it.toString() } ?: emptyList()
                )
                val project = if (rs.getObject("project_id") != null) {
                    PROJECT_OVERVIEW_ROW_MAPPER.mapRow(rs, 0)
                } else null

                result.getOrPut(category) { mutableListOf() }.also { list ->
                    project?.let { list.add(it) }
                }
            }
            .list()

        return result
    }

    /**
     * Card data for [ids] from `project_index`, in no particular order. Hidden projects are filtered live,
     * so hiding takes effect before the next index refresh. Missing ids are skipped.
     */
    fun findCardsByIds(ids: Collection<Int>): List<SearchProjectResult> {
        if (ids.isEmpty()) return emptyList()
        val sql = """
            SELECT pi.project_id, pi.owner_type, pi.owner_login, pi.repo_name, pi.name,
                   pi.stars, pi.license_name, pi.latest_version, pi.latest_version_ts,
                   pi.plain_description, pi.tags, pi.markers, pi.targets_vector, pi.dependent_count, pi.health_score,
                   dates.created_ts, dates.last_activity_ts
            FROM project_index pi
            ${projectDatesJoin("pi")}
            WHERE pi.project_id IN (:ids)
              AND NOT EXISTS (SELECT 1 FROM project_hidden ph WHERE ph.project_id = pi.project_id)
        """.trimIndent()

        return jdbcClient.sql(sql)
            .param("ids", ids)
            .query(PROJECT_OVERVIEW_ROW_MAPPER)
            .list()
    }

    fun refreshIndex() {
        jdbcClient.sql("REFRESH MATERIALIZED VIEW CONCURRENTLY project_index")
            .update()
    }

    private companion object {

        private fun projectDatesJoin(indexAlias: String) = """
            JOIN LATERAL (
                SELECT repo.created_ts,
                       CASE WHEN $indexAlias.owner_login = 'androidx' THEN $indexAlias.latest_version_ts
                            ELSE repo.last_activity_ts END AS last_activity_ts
                FROM project p JOIN scm_repo repo ON repo.id = p.scm_repo_id
                WHERE p.id = $indexAlias.project_id
            ) dates ON true
        """.trimIndent()

        private val PROJECT_OVERVIEW_ROW_MAPPER = RowMapper<SearchProjectResult> { rs, _ ->
            SearchProjectResult(
                id = rs.getInt("project_id"),
                name = rs.getString("name"),
                repoName = rs.getString("repo_name"),
                description = rs.getString("plain_description"),
                vcsStars = rs.getInt("stars"),
                ownerType = ScmOwnerType.findBySerializableName(rs.getString("owner_type")),
                ownerLogin = rs.getString("owner_login"),
                licenseName = rs.getString("license_name"),
                latestVersion = rs.getString("latest_version"),
                latestVersionPublishedAt = rs.getTimestamp("latest_version_ts").toInstant(),
                createdAt = rs.getTimestamp("created_ts").toInstant(),
                lastActivityAt = rs.getTimestamp("last_activity_ts").toInstant(),
                markers = rs.getArray("markers")?.array?.let { it as? Array<*> }?.map { it.toString() } ?: emptyList(),
                targets = rs.getTargetsVector("targets_vector"),
                tags = rs.getArray("tags")?.array?.let { it as? Array<*> }?.map { it.toString() } ?: emptyList(),
                dependentCount = rs.getInt("dependent_count"),
                ossHealthScore = rs.getObject("health_score") as Int?,
            )
        }
    }
}
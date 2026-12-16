package io.klibs.integration.github.model

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant

/** Raw week of `GET /repos/{owner}/{repo}/stargazers/history`: `week` is the Sunday start in epoch seconds. */
@JsonIgnoreProperties(ignoreUnknown = true)
internal data class GitHubStarHistoryWeekResponse(
    val week: Long,
    val days: List<Int> = emptyList(),
) {
    fun toModel(): GitHubStarHistoryWeek = GitHubStarHistoryWeek(Instant.ofEpochSecond(week), days)
}

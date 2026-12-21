package io.klibs.core.search.dto.repository

import io.klibs.core.owner.ScmOwnerType
import java.time.Instant

data class SearchProjectResult(
    val id: Int,
    val name: String,
    val repoName: String,
    val description: String?,

    val vcsStars: Int,

    val ownerType: ScmOwnerType,
    val ownerLogin: String,

    val licenseName: String?,

    val latestVersion: String,
    val latestVersionPublishedAt: Instant,
    val createdAt: Instant,
    val lastActivityAt: Instant,

    val targets: List<String> = emptyList(),

    val tags: List<String>,
    val markers: List<String>,

    val dependentCount: Int = 0,

    val ossHealthScore: Int? = null,
    val likesCount: Long = 0,
)
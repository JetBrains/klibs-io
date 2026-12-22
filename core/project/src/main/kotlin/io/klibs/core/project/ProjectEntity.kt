package io.klibs.core.project

import java.time.Instant

data class ProjectEntity(
    val id: Int?,
    val scmRepoId: Int,
    var ownerId: Int,
    var name: String,
    val description: String?,
    var minimizedReadme: String?,

    val latestVersion: String,
    val latestVersionTs: Instant,

    val dependentCount: Int = 0,
    val likesCount: Long = 0,
) {
    val idNotNull: Int get() = requireNotNull(id)
}

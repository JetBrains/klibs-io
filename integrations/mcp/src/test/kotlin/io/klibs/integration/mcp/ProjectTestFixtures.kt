package io.klibs.integration.mcp

import io.klibs.core.owner.ScmOwnerType
import io.klibs.core.pckg.model.PackageOverview
import io.klibs.core.pckg.model.PackagePlatform
import io.klibs.core.pckg.model.PackageTarget
import io.klibs.core.project.dto.AllowedTag
import io.klibs.core.search.dto.repository.SearchProjectResult
import java.time.Instant

internal fun allowedTag(name: String) = AllowedTag(name, null, emptyList(), emptyList(), emptyList())

internal fun createSearchProjectResult(
    id: Int = 1,
    name: String = "test-project",
    ownerLogin: String = "test-owner",
    tags: List<String> = emptyList(),
) = SearchProjectResult(
    id = id,
    name = name,
    repoName = name,
    description = "Test project",
    vcsStars = 100,
    ownerType = ScmOwnerType.ORGANIZATION,
    ownerLogin = ownerLogin,
    licenseName = "Apache-2.0",
    latestVersion = "1.0.0",
    latestVersionPublishedAt = Instant.now(),
    createdAt = Instant.EPOCH,
    lastActivityAt = Instant.EPOCH,
    targets = emptyList(),
    tags = tags,
    markers = emptyList()
)

internal fun createPackageOverview(
    groupId: String,
    artifactId: String,
    version: String,
    latestStableVersion: String? = version,
    description: String? = "Test package",
    dependentCount: Int = 0,
    releasedAt: Instant = Instant.now()
) = PackageOverview(
    id = 1L,
    groupId = groupId,
    artifactId = artifactId,
    version = version,
    latestStableVersion = latestStableVersion,
    releasedAt = releasedAt,
    description = description,
    dependentCount = dependentCount,
    targets = listOf(PackageTarget(PackagePlatform.COMMON, null))
)

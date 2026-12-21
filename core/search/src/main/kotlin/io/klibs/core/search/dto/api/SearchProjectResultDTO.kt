package io.klibs.core.search.dto.api

import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.search.dto.repository.SearchProjectResult
import io.swagger.v3.oas.annotations.media.Schema

@Schema(
    name = "ProjectSearchResults",
    description = "Overview of a project that matches the search query"
)
data class SearchProjectResultDTO(
    @Schema(
        description = "Unique id of the project",
        example = "4"
    )
    val id: Int,

    @Schema(
        description = "Name of the project. Unique only on combination with owner's login",
        example = "kstatemachine"
    )
    val name: String,

    @Schema(
        description = "Project's description. Can be AI generated or come from the SCM repo. Nullable",
        example = "KStateMachine is a powerful Kotlin Multiplatform library with clean DSL syntax for creating complex state machines and statecharts driven by Kotlin Coroutines."
    )
    val description: String?,

    @Schema(
        description = "Link to the SCM, such as GitHub",
        example = "https://github.com/KStateMachine/kstatemachine"
    )
    val scmLink: String,

    @Schema(
        description = "SCM stars or any other similar metric.",
        example = "351"
    )
    val scmStars: Int,

    @field:Schema(description = "Number of users who like this project", example = "2456")
    val likesCount: Long,

    @Schema(
        description = "Owner's type. Author means an individual contributor (personal profile).",
        example = "organization",
        allowableValues = ["organization", "author"]
    )
    val ownerType: String,

    @Schema(
        description = "Unique login of the owner, regardless of type",
        example = "KStateMachine"
    )
    val ownerLogin: String,

    @Schema(
        description = "The name of the license from SCM, can be displayed on frontend. Not guaranteed to be the same as package licenses",
        example = "Boost Software License 1.0"
    )
    val licenseName: String?,

    @Schema(
        description = "Latest version of the project. Not guaranteed to be the same as package versions",
        example = "0.31.1"
    )
    val latestReleaseVersion: String?,

    @Schema(
        description = "Epoch millis of when the latest release was published",
        example = "1725375720000"
    )
    val latestReleasePublishedAtMillis: Long?,

    @Schema(description = "Epoch millis of when the project's repository was created", example = "1725375720000")
    val createdAtMillis: Long,

    @Schema(description = "Epoch millis of the project's last activity", example = "1725375720000")
    val lastActivityAtMillis: Long,

    @Schema(
        description = "Targets supported by the project's packages. Map where keys are target groups (e.g. 'JVM', 'IOS') and values are sets of specific targets within that group.",
        type = "object",
        example = """{"JVM": ["11", "17"], "IOS": ["ios_arm64", "ios_x64"]}"""
    )
    val targetGroups: Map<TargetGroup, Set<String>>,

    @Schema(
        description = "Tags associated with the project. Can be used for filtering or grouping",
        example = "[Compose UI, Jetpack Compose]"
    )
    val tags: List<String>,

    @Schema(
        description = "Markers associated with the project.",
        example = "[Compose UI, Jetpack Compose]"
    )
    val markers: List<String>,

    @Schema(
        description = "Number of distinct other projects in the index that depend on this project's packages",
        example = "42"
    )
    val dependentCount: Int,

    @Schema(
        description = "OSS Health Index (0-100). Null when insufficient data is available.",
        example = "74",
        nullable = true
    )
    val ossHealthScore: Int?,
)

fun SearchProjectResult.toDTO(): SearchProjectResultDTO {
    return SearchProjectResultDTO(
        id = this.id,
        name = this.name,
        description = this.description,
        scmLink = "https://github.com/${this.ownerLogin}/${this.repoName}",
        scmStars = this.vcsStars,
        likesCount = this.likesCount,
        ownerType = this.ownerType.serializableName,
        ownerLogin = this.ownerLogin,
        licenseName = this.licenseName,
        latestReleaseVersion = this.latestVersion,
        latestReleasePublishedAtMillis = this.latestVersionPublishedAt.toEpochMilli(),
        createdAtMillis = this.createdAt.toEpochMilli(),
        lastActivityAtMillis = this.lastActivityAt.toEpochMilli(),
        targetGroups = TargetGroup.getTargetGroupsFromTargets(this.targets),
        tags = this.tags,
        markers = markers,
        dependentCount = this.dependentCount,
        ossHealthScore = this.ossHealthScore,
    )
}
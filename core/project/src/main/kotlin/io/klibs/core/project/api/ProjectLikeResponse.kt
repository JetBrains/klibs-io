package io.klibs.core.project.api

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Saved like state and the resulting total")
data class ProjectLikeResponse(
    @field:Schema(description = "ID of the Kotlin Multiplatform project", example = "42")
    val projectId: Int,

    @field:Schema(description = "Number of users who like the project", example = "2456")
    val likesCount: Long,

    @field:Schema(description = "Whether the requesting user likes the project", example = "true")
    val likedByMe: Boolean,
)

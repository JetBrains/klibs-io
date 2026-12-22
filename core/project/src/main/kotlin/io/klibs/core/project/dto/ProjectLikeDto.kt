package io.klibs.core.project.dto

data class ProjectLikeDto(
    val projectId: Int,
    val likesCount: Long,
    val likedByMe: Boolean,
)

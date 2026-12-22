package io.klibs.core.project.api

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Current totals and the user's like states for the requested projects")
data class ProjectLikeStatusResponse(
    @field:Schema(
        description = "Like state of each visible existing requested project",
        example = """[{"projectId":42,"likesCount":25,"likedByMe":true}]""",
    )
    val projects: List<ProjectLikeResponse>,
)

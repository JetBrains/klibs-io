package io.klibs.core.project.api

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Positive

@Schema(description = "Project whose like is being changed")
data class ProjectLikeRequest(
    @field:Schema(description = "ID of the Kotlin Multiplatform project", example = "42")
    @field:Positive(message = "Project ID must be positive")
    val projectId: Int,
)

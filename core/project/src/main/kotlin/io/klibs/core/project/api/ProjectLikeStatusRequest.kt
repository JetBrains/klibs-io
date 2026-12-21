package io.klibs.core.project.api

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size

@Schema(description = "Projects currently displayed on a page; at most 100 per request")
data class ProjectLikeStatusRequest(
    @field:Schema(description = "IDs of the displayed Kotlin Multiplatform projects", example = "[42, 43]")
    @field:Size(min = 1, max = 100, message = "Provide between 1 and 100 project IDs")
    val projectIds: Set<
        @NotNull(message = "Project IDs must not be null")
        @Positive(message = "Project IDs must be positive") Int
    >,
)

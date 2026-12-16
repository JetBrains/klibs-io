package io.klibs.core.trending.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "Trending projects of the latest published day")
data class TrendingResponseDTO(
    @field:Schema(description = "Signal that produced the list", example = "github_stars")
    val signal: String,

    @field:Schema(
        description = "Day the list was computed for (UTC). Null when no day has ever been published",
        example = "2026-12-15",
    )
    val day: LocalDate?,

    @field:Schema(description = "True when the day is more than 3 days behind today (UTC) and may be out of date")
    val stale: Boolean,

    @field:Schema(description = "One page of trending projects in rank order")
    val projects: List<TrendingProjectDTO>,
)

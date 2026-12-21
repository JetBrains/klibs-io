package io.klibs.core.trending.dto

import io.klibs.core.search.dto.api.SearchProjectResultDTO
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "One trending project with the numbers behind its place")
data class TrendingProjectDTO(
    @field:Schema(description = "Project card data, as in search results")
    val project: SearchProjectResultDTO,

    @field:Schema(description = "New count in the window (for github_stars: new stars still present)", example = "84")
    val windowCount: Int,

    @field:Schema(description = "Median count of up to 13 past 14-day windows before the window", example = "21.0")
    val pastWindowMedian: Double,

    @field:Schema(description = "windowCount / max(pastWindowMedian, 2.0)", example = "4.0")
    val pace: Double,

    @field:Schema(description = "First day of the 14-day window (UTC)", example = "2026-12-02")
    val windowStart: LocalDate,

    @field:Schema(description = "Last day of the 14-day window (UTC)", example = "2026-12-15")
    val windowEnd: LocalDate,
)

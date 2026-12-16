package io.klibs.core.trending.controller

import io.klibs.core.trending.TrendingService
import io.klibs.core.trending.dto.TrendingResponseDTO
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/trending")
@Tag(name = "Trending", description = "Projects gaining interest faster than their own usual pace")
@Validated
class TrendingController(private val trendingService: TrendingService) {

    @Operation(summary = "Get one page of trending projects of the latest published day")
    @GetMapping
    fun getTrending(
        @RequestParam("page", required = false, defaultValue = DEFAULT_PAGE)
        @Parameter(
            description = "Page index beginning with 1 (1..N)",
            schema = Schema(type = "integer", minimum = "1", defaultValue = DEFAULT_PAGE)
        )
        @Min(value = 1, message = "Page must be >= 1")
        page: Int,

        @RequestParam("limit", required = false, defaultValue = DEFAULT_LIMIT)
        @Parameter(
            description = "The size of the page to be returned",
            schema = Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = DEFAULT_LIMIT)
        )
        @Min(value = 1, message = "Limit must be >= 1")
        @Max(value = 50, message = "Limit must be <= 50")
        limit: Int,
    ): TrendingResponseDTO = trendingService.latest(page, limit)

    private companion object {
        const val DEFAULT_PAGE = "1"

        /** One row of cards on the home page. */
        const val DEFAULT_LIMIT = "6"
    }
}

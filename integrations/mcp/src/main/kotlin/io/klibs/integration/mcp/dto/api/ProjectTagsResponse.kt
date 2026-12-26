package io.klibs.integration.mcp.dto.api

data class ProjectTagsResponse(
    val tags: String, // Space-separated to save tokens
    val page: Int,
    val hasNextPage: Boolean,
)

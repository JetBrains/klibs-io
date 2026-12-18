package io.klibs.integration.mcp.service

import io.klibs.core.project.dto.AllowedTag
import io.klibs.core.project.service.TagService
import io.klibs.integration.mcp.dto.service.McpProjectTagsPageDto
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated

internal const val DEFAULT_TAGS_PAGE = 1
internal const val DEFAULT_TAGS_PAGE_SIZE = 200
internal const val MAX_TAGS_PAGE_SIZE = 500

@Service
@Validated
class McpProjectTagService(
    private val tagService: TagService,
) {
    fun listProjectTags(
        @Min(value = 1, message = "Page must be >= {value}")
        page: Int = DEFAULT_TAGS_PAGE,
        @Min(value = 1, message = "Page size must be >= {value}")
        @Max(value = MAX_TAGS_PAGE_SIZE.toLong(), message = "Page size must be <= {value}")
        pageSize: Int = DEFAULT_TAGS_PAGE_SIZE,
    ): McpProjectTagsPageDto {
        val allowedTagsPage = tagService.getAllowedProjectTagsPage(page, pageSize)
        return McpProjectTagsPageDto(
            tags = allowedTagsPage.tags.map(AllowedTag::name),
            page = page,
            hasNextPage = allowedTagsPage.hasNextPage,
        )
    }

    fun resolveTags(tags: List<String>): List<String> {
        if (tags.isEmpty()) return emptyList()

        val allowedTagNamesByLowercase = tagService.getAllowedProjectTags()
            .associate { it.name.lowercase() to it.name }
        val allowedTagNamesBySubmittedTag = tags.associateWith { allowedTagNamesByLowercase[it.lowercase()] }
        val unknownTags = allowedTagNamesBySubmittedTag.filterValues { it == null }.keys
        require(unknownTags.isEmpty()) {
            "Unknown project tags: ${unknownTags.joinToString { "\"$it\"" }}. " +
                    "Call listProjectTags to get the allowed tag names."
        }
        return allowedTagNamesBySubmittedTag.values.filterNotNull().distinct()
    }
}

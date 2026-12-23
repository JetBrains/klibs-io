package io.klibs.integration.mcp.tool

import io.klibs.core.project.service.DEFAULT_TAGS_PAGE
import io.klibs.core.project.service.DEFAULT_TAGS_PAGE_SIZE
import io.klibs.core.project.service.MAX_TAGS_PAGE_SIZE
import io.klibs.core.project.service.TagService
import io.klibs.integration.mcp.dto.api.ProjectTagsResponse
import io.klibs.integration.mcp.mapper.McpToolMapper
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.ai.tool.annotation.Tool
import org.springframework.ai.tool.annotation.ToolParam
import org.springframework.stereotype.Service

@Service
class McpProjectTagTool(
    private val tagService: TagService,
    private val mcpToolMapper: McpToolMapper,
) {
    private val logger: Logger = LoggerFactory.getLogger(McpProjectTagTool::class.java)

    @Tool(
        description = """Lists project tags for searchProjects in alphabetical order.
            Response fields:
            - tags: Tag names separated by spaces
            - page: The index of the page returned, starting at 1
            - hasNextPage: Whether there is a next page"""
    )
    fun listProjectTags(
        @ToolParam(
            description = "Page index, starting at 1. Defaults to $DEFAULT_TAGS_PAGE.",
            required = false,
        )
        page: Int? = null,
        @ToolParam(
            description = "Number of tags per page, between 1 and $MAX_TAGS_PAGE_SIZE. " +
                    "Defaults to $DEFAULT_TAGS_PAGE_SIZE.",
            required = false,
        )
        pageSize: Int? = null,
    ): ProjectTagsResponse {
        logger.info("MCP: Listing project tags, page: $page, pageSize: $pageSize")

        val tagsPage = tagService.getAllowedProjectTagsPage(page, pageSize)
        return mcpToolMapper.mapToProjectTagsResponse(tagsPage)
    }
}

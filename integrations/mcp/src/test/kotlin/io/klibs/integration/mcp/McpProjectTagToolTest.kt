package io.klibs.integration.mcp

import io.klibs.integration.mcp.dto.api.ProjectTagsResponse
import io.klibs.integration.mcp.dto.service.McpProjectTagsPageDto
import io.klibs.integration.mcp.mapper.McpToolMapper
import io.klibs.integration.mcp.service.DEFAULT_TAGS_PAGE
import io.klibs.integration.mcp.service.DEFAULT_TAGS_PAGE_SIZE
import io.klibs.integration.mcp.service.McpProjectTagService
import io.klibs.integration.mcp.tool.McpProjectTagTool
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class McpProjectTagToolTest {

    private val mcpProjectTagService = mockk<McpProjectTagService>()
    private val uut = McpProjectTagTool(mcpProjectTagService, McpToolMapper())

    @Test
    fun `listProjectTags with no arguments returns the default page as space-separated tags`() {
        every {
            mcpProjectTagService.listProjectTags(page = DEFAULT_TAGS_PAGE, pageSize = DEFAULT_TAGS_PAGE_SIZE)
        } returns McpProjectTagsPageDto(listOf("compose", "http-client"), page = DEFAULT_TAGS_PAGE, hasNextPage = true)

        val result = uut.listProjectTags()

        assertEquals(ProjectTagsResponse("compose http-client", page = DEFAULT_TAGS_PAGE, hasNextPage = true), result)
    }
}

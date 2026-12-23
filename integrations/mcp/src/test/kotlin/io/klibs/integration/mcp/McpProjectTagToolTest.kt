package io.klibs.integration.mcp

import io.klibs.core.project.dto.AllowedTagsPageDto
import io.klibs.core.project.service.DEFAULT_TAGS_PAGE
import io.klibs.core.project.service.TagService
import io.klibs.integration.mcp.dto.api.ProjectTagsResponse
import io.klibs.integration.mcp.mapper.McpToolMapper
import io.klibs.integration.mcp.tool.McpProjectTagTool
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class McpProjectTagToolTest {

    private val tagService = mockk<TagService>()
    private val uut = McpProjectTagTool(tagService, McpToolMapper())

    @Test
    fun `listProjectTags with no arguments returns the default page as space-separated tags`() {
        every {
            tagService.getAllowedProjectTagsPage(page = null, pageSize = null)
        } returns
                AllowedTagsPageDto(
                    listOf(allowedTag("compose"), allowedTag("http-client")),
                    page = DEFAULT_TAGS_PAGE,
                    hasNextPage = true
                )

        val result = uut.listProjectTags()

        assertEquals(ProjectTagsResponse("compose http-client", page = DEFAULT_TAGS_PAGE, hasNextPage = true), result)
    }

    @Test
    fun `listProjectTags returns the tag names of the requested page`() {
        every { tagService.getAllowedProjectTagsPage(page = 2, pageSize = 1) } returns
                AllowedTagsPageDto(listOf(allowedTag("http-client")), page = 2, hasNextPage = false)

        val result = uut.listProjectTags(page = 2, pageSize = 1)

        assertEquals(ProjectTagsResponse("http-client", page = 2, hasNextPage = false), result)
    }
}

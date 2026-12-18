package io.klibs.integration.mcp

import io.klibs.core.project.dto.AllowedTagsPageDto
import io.klibs.core.project.service.TagService
import io.klibs.integration.mcp.dto.service.McpProjectTagsPageDto
import io.klibs.integration.mcp.service.McpProjectTagService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class McpProjectTagServiceTest {

    private val tagService = mockk<TagService> {
        every { getAllowedProjectTags() } returns
            listOf(allowedTag("http-client"), allowedTag("compose"), allowedTag("sdk"))
    }
    private val uut = McpProjectTagService(tagService)

    @Test
    fun `listProjectTags returns the tag names of the requested page`() {
        every { tagService.getAllowedProjectTagsPage(page = 2, pageSize = 1) } returns
            AllowedTagsPageDto(listOf(allowedTag("http-client")), hasNextPage = true)

        val result = uut.listProjectTags(page = 2, pageSize = 1)

        assertEquals(McpProjectTagsPageDto(listOf("http-client"), page = 2, hasNextPage = true), result)
    }

    @Test
    fun `resolveTags drops duplicates and is case-insensitive`() {
        val result = uut.resolveTags(listOf("COMPOSE", "HTTP-Client", "compose"))

        assertEquals(listOf("compose", "http-client"), result)
    }

    @Test
    fun `resolveTags rejects unknown tags listing every invalid name once`() {
        val exception = assertThrows<IllegalArgumentException> {
            uut.resolveTags(listOf("COMPOSE", "http client", "compose ", "http client"))
        }

        assertEquals(
            "Unknown project tags: \"http client\", \"compose \". Call listProjectTags to get the allowed tag names.",
            exception.message,
        )
    }
}

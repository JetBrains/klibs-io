package io.klibs.integration.mcp

import io.klibs.core.project.dto.AllowedTagsPageDto
import io.klibs.core.project.service.TagService
import io.klibs.integration.mcp.mapper.McpToolMapper
import io.klibs.integration.mcp.service.DEFAULT_TAGS_PAGE
import io.klibs.integration.mcp.service.MAX_TAGS_PAGE_SIZE
import io.klibs.integration.mcp.service.McpProjectTagService
import io.klibs.integration.mcp.tool.McpProjectTagTool
import io.mockk.every
import io.mockk.mockk
import jakarta.validation.ConstraintViolationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor

@SpringJUnitConfig(McpProjectTagToolValidationTest.Config::class)
class McpProjectTagToolValidationTest {

    @Autowired
    private lateinit var uut: McpProjectTagTool

    @Test
    fun `rejects page below 1`() {
        assertThrows<ConstraintViolationException> { uut.listProjectTags(page = 0) }
    }

    @Test
    fun `rejects pageSize below 1`() {
        assertThrows<ConstraintViolationException> { uut.listProjectTags(pageSize = 0) }
    }

    @Test
    fun `rejects pageSize above the limit`() {
        assertThrows<ConstraintViolationException> { uut.listProjectTags(pageSize = MAX_TAGS_PAGE_SIZE + 1) }
    }

    @Test
    fun `accepts pageSize at the limit`() {
        val result = uut.listProjectTags(pageSize = MAX_TAGS_PAGE_SIZE)

        assertEquals("compose", result.tags)
    }

    @Configuration
    class Config {
        @Bean
        fun mcpProjectTagService(): McpProjectTagService {
            val tagService = mockk<TagService> {
                every { getAllowedProjectTagsPage(DEFAULT_TAGS_PAGE, MAX_TAGS_PAGE_SIZE) } returns
                    AllowedTagsPageDto(listOf(allowedTag("compose")), hasNextPage = false)
            }
            return McpProjectTagService(tagService)
        }

        @Bean
        fun mcpProjectTagTool(mcpProjectTagService: McpProjectTagService) =
            McpProjectTagTool(mcpProjectTagService, McpToolMapper())

        companion object {
            @Bean
            @JvmStatic
            fun methodValidationPostProcessor() = MethodValidationPostProcessor()
        }
    }
}

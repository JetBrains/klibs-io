package io.klibs.core.project

import io.klibs.core.project.mapper.AllowedTagMapper
import io.klibs.core.project.repository.AllowedProjectTagsRepository
import io.klibs.core.project.service.DEFAULT_TAGS_PAGE
import io.klibs.core.project.service.DEFAULT_TAGS_PAGE_SIZE
import io.klibs.core.project.service.MAX_TAGS_PAGE_SIZE
import io.klibs.core.project.service.TagService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.validation.ConstraintViolationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor

@SpringJUnitConfig(TagServiceValidationTest.Config::class)
class TagServiceValidationTest {

    @Autowired
    private lateinit var uut: TagService

    @Autowired
    private lateinit var repository: AllowedProjectTagsRepository

    @Test
    fun `only missing pagination arguments use defaults`() {
        val explicitPage = uut.getAllowedProjectTagsPage(page = 3)
        val defaultPage = uut.getAllowedProjectTagsPage(pageSize = 10)

        assertEquals(3, explicitPage.page)
        assertEquals(1, defaultPage.page)
        verify(exactly = 1) { repository.findAll(match<Pageable> { it.pageNumber == 2 && it.pageSize == DEFAULT_TAGS_PAGE_SIZE }) }
        verify(exactly = 1) { repository.findAll(match<Pageable> { it.pageNumber == DEFAULT_TAGS_PAGE - 1 && it.pageSize == 10 }) }
    }

    @Test
    fun `rejects page below 1`() {
        assertThrows<ConstraintViolationException> { uut.getAllowedProjectTagsPage(page = 0, pageSize = 1) }
    }

    @Test
    fun `rejects pageSize below 1`() {
        assertThrows<ConstraintViolationException> { uut.getAllowedProjectTagsPage(page = 1, pageSize = 0) }
    }

    @Test
    fun `rejects pageSize above the limit`() {
        assertThrows<ConstraintViolationException> {
            uut.getAllowedProjectTagsPage(page = 1, pageSize = MAX_TAGS_PAGE_SIZE + 1)
        }
    }

    @Test
    fun `accepts pageSize at the limit`() {
        assertDoesNotThrow { uut.getAllowedProjectTagsPage(page = 2, pageSize = MAX_TAGS_PAGE_SIZE) }
    }

    @Configuration
    class Config {
        @Bean
        fun allowedProjectTagsRepository(): AllowedProjectTagsRepository = mockk {
            every { findAll(any<Pageable>()) } returns Page.empty()
        }

        @Bean
        fun tagService(repository: AllowedProjectTagsRepository) = TagService(mockk(), repository, AllowedTagMapper())

        companion object {
            @Bean
            @JvmStatic
            fun methodValidationPostProcessor() = MethodValidationPostProcessor()
        }
    }
}

package io.klibs.core.project

import io.klibs.core.project.entity.AllowedTagEntity
import io.klibs.core.project.mapper.AllowedTagMapper
import io.klibs.core.project.repository.AllowedProjectTagsRepository
import io.klibs.core.project.service.TagService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TagServiceTest {

    private val repository = mockk<AllowedProjectTagsRepository> {
        every { findAll() } returns listOf(AllowedTagEntity("http-client", null), AllowedTagEntity("compose", null))
    }
    private val uut = TagService(mockk(), repository, AllowedTagMapper())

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

        assertEquals("Unknown project tags: \"http client\", \"compose \".", exception.message)
    }
}

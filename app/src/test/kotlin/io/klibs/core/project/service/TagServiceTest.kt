package io.klibs.core.project.service

import BaseUnitWithDbLayerTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.jdbc.Sql
import org.springframework.transaction.annotation.Transactional

@ActiveProfiles("test")
@Transactional
class TagServiceTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var uut: TagService

    @Test
    @Sql("/sql/TagServiceTest/replace-allowed-tags.sql")
    fun `getAllowedProjectTagsPage returns the first page ordered by name with a next page`() {
        val result = uut.getAllowedProjectTagsPage(page = 1, pageSize = 2)

        assertEquals(listOf("compose", "http-client"), result.tags.map { it.name })
        assertTrue(result.hasNextPage)
    }

    @Test
    @Sql("/sql/TagServiceTest/replace-allowed-tags.sql")
    fun `getAllowedProjectTagsPage returns the last page without a next page`() {
        val result = uut.getAllowedProjectTagsPage(page = 2, pageSize = 2)

        assertEquals(listOf("sdk"), result.tags.map { it.name })
        assertFalse(result.hasNextPage)
    }

    @Test
    @Sql("/sql/TagServiceTest/replace-allowed-tags.sql")
    fun `getAllowedProjectTagsPage returns an empty page past the last page`() {
        val result = uut.getAllowedProjectTagsPage(page = 3, pageSize = 2)

        assertEquals(emptyList<String>(), result.tags.map { it.name })
        assertFalse(result.hasNextPage)
    }
}

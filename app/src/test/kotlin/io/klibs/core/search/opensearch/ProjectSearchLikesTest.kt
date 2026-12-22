package io.klibs.core.search.opensearch

import BaseOpenSearchTest
import io.klibs.core.project.service.ProjectLikeService
import io.klibs.core.search.controller.SearchSort
import io.klibs.core.search.dto.opensearch.OpenSearchIndexSpec
import io.klibs.core.search.repository.ProjectSearchRepositoryOpenSearch
import io.klibs.core.user.entity.UserEntity
import io.klibs.core.user.repository.UserRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.jdbc.Sql
import java.util.UUID
import kotlin.test.assertEquals

@ActiveProfiles("test")
class ProjectSearchLikesTest : BaseOpenSearchTest() {
    @Autowired private lateinit var uut: ProjectSearchRepositoryOpenSearch
    @Autowired private lateinit var indexer: OpenSearchIndexer
    @Autowired private lateinit var projectIndexSpec: OpenSearchIndexSpec
    @Autowired private lateinit var projectLikeService: ProjectLikeService
    @Autowired private lateinit var users: UserRepository

    @Test
    @Sql("classpath:sql/ProjectSearchLikesTest/seed.sql")
    fun `OpenSearch returns current like counts without reindexing`() {
        indexer.sync(projectIndexSpec)
        val user = users.save(UserEntity(externalUserIdHash = UUID.randomUUID().toString().padEnd(64, '0')))
        projectLikeService.setLiked(PROJECT_ID, user.id, true)

        assertEquals(1L, searchLikesCount())

        projectLikeService.setLiked(PROJECT_ID, user.id, false)
        assertEquals(0L, searchLikesCount())
    }

    private fun searchLikesCount(): Long = uut.find(
        query = "atomicfu",
        targetGroupFilters = emptyList(),
        ownerLogin = null,
        sortBy = SearchSort.RELEVANCY,
        tags = emptyList(),
        markers = emptyList(),
        page = 1,
        limit = 10,
    ).single().likesCount

    private companion object {
        const val PROJECT_ID = 18
    }
}

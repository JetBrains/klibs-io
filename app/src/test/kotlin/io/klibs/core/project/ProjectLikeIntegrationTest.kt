package io.klibs.core.project

import BaseUnitWithDbLayerTest
import com.fasterxml.jackson.databind.ObjectMapper
import io.klibs.core.search.dto.api.SearchProjectsRequest
import io.klibs.core.project.entity.ProjectHiddenEntity
import io.klibs.core.project.entity.ProjectLikeEntity
import io.klibs.core.project.enums.HideOrigin
import io.klibs.core.project.repository.ProjectHiddenRepository
import io.klibs.core.project.repository.ProjectLikeRepository
import io.klibs.core.project.repository.ProjectRepository
import io.klibs.core.project.service.ProjectLikeService
import io.klibs.core.search.service.SearchService
import io.klibs.core.user.entity.UserEntity
import io.klibs.core.user.repository.UserRepository
import io.klibs.core.user.service.UserSessionService
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@ActiveProfiles("test")
@TestPropertySource(properties = [
    "klibs.auth.hub.enabled=true",
    "klibs.auth.hmac-secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "klibs.auth.trusted-frontend-origin=https://frontend.example",
    "klibs.auth.session.cookie-name=test_session",
    "klibs.auth.session.cookie-secure=true",
])
class ProjectLikeIntegrationTest : BaseUnitWithDbLayerTest() {
    @Autowired private lateinit var uut: ProjectLikeService
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var likes: ProjectLikeRepository
    @Autowired private lateinit var projects: ProjectRepository
    @Autowired private lateinit var hiddenProjects: ProjectHiddenRepository
    @Autowired private lateinit var sessions: UserSessionService
    @Autowired private lateinit var searchService: SearchService
    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var jdbcClient: JdbcClient
    @Autowired private lateinit var objectMapper: ObjectMapper

    @BeforeEach
    fun refreshViews() {
        searchService.refreshSearchViews()
    }

    @Test
    @Sql(scripts = [SEED])
    fun `liking twice stores one like and increments the total once`() {
        val user = user()
        repeat(2) { assertEquals(1L, uut.setLiked(PROJECT_ID, user.id, true)?.likesCount) }
        assertEquals(1L, likes.count())
        val likedIds = uut.getStatuses(user.id, listOf(PROJECT_ID, OTHER_PROJECT_ID))
            .filter { it.likedByMe }.map { it.projectId }.toSet()
        assertEquals(setOf(PROJECT_ID), likedIds)
        assertEquals(
            mapOf(PROJECT_ID to 1L, OTHER_PROJECT_ID to 0L),
            uut.getCounts(listOf(PROJECT_ID, OTHER_PROJECT_ID)),
        )
    }

    @Test
    @Sql(scripts = [SEED])
    fun `liking changes the counter without changing project metadata`() {
        val before = assertNotNull(projects.findById(PROJECT_ID))

        uut.setLiked(PROJECT_ID, user().id, true)

        assertEquals(before.copy(likesCount = 1), projects.findById(PROJECT_ID))
    }

    @Test
    @Sql(scripts = [SEED])
    fun `unliking twice leaves other users and projects untouched`() {
        val first = user()
        val second = user()
        uut.setLiked(PROJECT_ID, first.id, true)
        uut.setLiked(PROJECT_ID, second.id, true)
        uut.setLiked(OTHER_PROJECT_ID, first.id, true)
        repeat(2) { assertEquals(1L, uut.setLiked(PROJECT_ID, first.id, false)?.likesCount) }
        assertNull(likes.findByProjectIdAndUserId(PROJECT_ID, first.id))
        assertNotNull(likes.findByProjectIdAndUserId(PROJECT_ID, second.id))
        assertNotNull(likes.findByProjectIdAndUserId(OTHER_PROJECT_ID, first.id))
        assertEquals(
            mapOf(PROJECT_ID to 1L, OTHER_PROJECT_ID to 1L),
            uut.getCounts(listOf(PROJECT_ID, OTHER_PROJECT_ID)),
        )
    }

    @Test
    @Sql(scripts = [SEED])
    fun `unliking a project with no likes leaves its total at zero`() {
        assertEquals(0L, uut.setLiked(PROJECT_ID, user().id, false)?.likesCount)
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `concurrent retries by one user create one like`() {
        val user = user()
        concurrently { uut.setLiked(PROJECT_ID, user.id, true) }
        assertEquals(1L, likes.count())
        assertEquals(1L, uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
    }

    @Test
    @Sql(scripts = [SEED])
    fun `concurrent likes by different users are all counted`() {
        val users = List(WORKERS) { user() }
        concurrently { index -> uut.setLiked(PROJECT_ID, users[index].id, true) }
        assertEquals(WORKERS.toLong(), likes.count())
        assertEquals(WORKERS.toLong(), uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
    }

    @Test
    @Sql(scripts = [SEED])
    fun `concurrent unlikes remove one like without decrementing twice`() {
        val user = user()
        uut.setLiked(PROJECT_ID, user.id, true)
        concurrently { uut.setLiked(PROJECT_ID, user.id, false) }
        assertEquals(0L, likes.count())
        assertEquals(0L, uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
    }

    @Test
    @Sql(scripts = [SEED])
    fun `a failed like rolls back the counter`() {
        assertFailsWith<DataIntegrityViolationException> { uut.setLiked(PROJECT_ID, UUID.randomUUID(), true) }
        assertEquals(0L, uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `a hidden project cannot be liked`() {
        val user = user()
        hiddenProjects.save(ProjectHiddenEntity(PROJECT_ID, Instant.EPOCH, HideOrigin.MANUAL, "Hidden by maintainer"))
        assertNull(uut.setLiked(PROJECT_ID, user.id, true))
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `a missing project cannot be liked`() {
        assertNull(uut.setLiked(Int.MAX_VALUE, user().id, true))
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `status returns current totals and personal flags for liked and unliked projects`() {
        val first = user()
        val second = user()
        uut.setLiked(PROJECT_ID, first.id, true)
        uut.setLiked(PROJECT_ID, second.id, true)
        val before = uut.getStatuses(first.id, listOf(PROJECT_ID, OTHER_PROJECT_ID)).associateBy { it.projectId }
        assertEquals(2L, before.getValue(PROJECT_ID).likesCount)
        assertEquals(true, before.getValue(PROJECT_ID).likedByMe)
        assertEquals(0L, before.getValue(OTHER_PROJECT_ID).likesCount)
        assertEquals(false, before.getValue(OTHER_PROJECT_ID).likedByMe)

        uut.setLiked(PROJECT_ID, first.id, false)
        val after = uut.getStatuses(first.id, listOf(PROJECT_ID)).single()
        assertEquals(1L, after.likesCount)
        assertEquals(false, after.likedByMe)
    }

    @Test
    @Sql(scripts = [SEED])
    fun `status does not expose a hidden project's counter`() {
        val user = user()
        uut.setLiked(PROJECT_ID, user.id, true)
        hiddenProjects.save(ProjectHiddenEntity(PROJECT_ID, Instant.EPOCH, HideOrigin.MANUAL, "Hidden by maintainer"))
        val statuses = uut.getStatuses(user.id, listOf(PROJECT_ID, OTHER_PROJECT_ID))
        assertEquals(listOf(OTHER_PROJECT_ID), statuses.map { it.projectId })
    }

    @Test
    @Sql(scripts = [SEED])
    fun `project details by ID return the saved like count`() {
        uut.setLiked(PROJECT_ID, user().id, true)
        mockMvc.get("/project/$PROJECT_ID/details").andExpect {
            status { isOk() }
            jsonPath("$.likesCount") { value(1) }
        }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `project details by name return the saved like count`() {
        uut.setLiked(PROJECT_ID, user().id, true)
        mockMvc.get("/project/Kotlin/kotlinx-atomicfu/details").andExpect {
            status { isOk() }
            jsonPath("$.likesCount") { value(1) }
        }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `comparison returns the saved like count`() {
        uut.setLiked(PROJECT_ID, user().id, true)
        mockMvc.post("/compare/projects") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"projects":[{"ownerLogin":"Kotlin","projectName":"kotlinx-atomicfu"}]}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].likesCount") { value(1) }
        }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `Postgres search returns the saved like count without refreshing the view`() {
        uut.setLiked(PROJECT_ID, user().id, true)
        mockMvc.post("/search/projects") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(SearchProjectsRequest(query = "atomicfu"))
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].likesCount") { value(1) }
        }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `categories return the saved like count without refreshing the view`() {
        uut.setLiked(PROJECT_ID, user().id, true)
        val response = mockMvc.get("/categories/projects")
            .andExpect { status { isOk() } }.andReturn().response
        val category = objectMapper.readTree(response.contentAsString)["categories"]
            .single { it["category"]["name"].asText() == "Compose UI" }
        assertEquals(1L, category["projects"].single()["likesCount"].asLong())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `a like persists its supplied creation timestamp`() {
        val createdAt = Instant.parse("2026-12-18T10:00:00Z")
        val like = likes.save(ProjectLikeEntity(PROJECT_ID, user().id, createdAt))
        val stored = jdbcClient.sql("SELECT created_at FROM project_like WHERE id = :id")
            .param("id", like.id)
            .query { rs, _ -> rs.getTimestamp("created_at").toInstant() }
            .single()
        assertEquals(createdAt, stored)
    }

    @Test
    @Sql(scripts = [SEED])
    fun `the real session identifies the user for like unlike and status`() {
        val user = user()
        val cookie = Cookie("test_session", sessions.createSession(user).token)
        mockMvc.put(PATH) {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectId":18}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.likedByMe") { value(true) }
            jsonPath("$.likesCount") { value(1) }
        }
        val response = mockMvc.post("$PATH/status") {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectIds":[18,19]}"""
        }.andExpect { status { isOk() } }.andReturn().response
        val states = objectMapper.readTree(response.contentAsString)["projects"]
            .associateBy { it["projectId"].asInt() }
        assertEquals(1L, states.getValue(PROJECT_ID)["likesCount"].asLong())
        assertEquals(true, states.getValue(PROJECT_ID)["likedByMe"].asBoolean())
        assertEquals(false, states.getValue(OTHER_PROJECT_ID)["likedByMe"].asBoolean())
        mockMvc.delete(PATH) {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectId":18}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.likedByMe") { value(false) }
            jsonPath("$.likesCount") { value(0) }
        }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `a guest cannot like a project`() {
        mockMvc.put(PATH) {
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectId":18}"""
        }.andExpect { status { isUnauthorized() } }
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `untrusted origin cannot change a user's likes`() {
        val cookie = Cookie("test_session", sessions.createSession(user()).token)
        mockMvc.put(PATH) {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, "https://untrusted.example")
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectId":18}"""
        }.andExpect { status { isForbidden() } }
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `nonpositive project ID is rejected`() {
        val cookie = Cookie("test_session", sessions.createSession(user()).token)
        mockMvc.put(PATH) {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectId":0}"""
        }.andExpect { status { isBadRequest() } }
        assertEquals(0L, likes.count())
    }

    @Test
    @Sql(scripts = [SEED])
    fun `status rejects an unbounded list of project IDs`() {
        val cookie = Cookie("test_session", sessions.createSession(user()).token)
        mockMvc.post("$PATH/status") {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectIds":${(1..101).toList()}}"""
        }.andExpect { status { isBadRequest() } }
    }

    @Test
    @Sql(scripts = [SEED])
    fun `deleting a project removes its likes and preserves other project totals`() {
        val user = user()
        uut.setLiked(PROJECT_ID, user.id, true)
        uut.setLiked(OTHER_PROJECT_ID, user.id, true)
        jdbcClient.sql("DELETE FROM project WHERE id = :id").param("id", OTHER_PROJECT_ID).update()
        assertNull(likes.findByProjectIdAndUserId(OTHER_PROJECT_ID, user.id))
        assertNotNull(likes.findByProjectIdAndUserId(PROJECT_ID, user.id))
        assertEquals(1L, uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
    }

    @Test
    @Sql(scripts = [SEED])
    fun `hard deletion of a user cannot silently leave an incorrect total`() {
        val user = user()
        uut.setLiked(PROJECT_ID, user.id, true)
        assertFailsWith<DataIntegrityViolationException> { users.delete(user) }
        assertEquals(1L, uut.getCounts(listOf(PROJECT_ID))[PROJECT_ID])
        assertNotNull(likes.findByProjectIdAndUserId(PROJECT_ID, user.id))
    }

    @Test
    @Sql(scripts = [SEED])
    fun `status rejects a null project ID`() {
        val cookie = Cookie("test_session", sessions.createSession(user()).token)
        mockMvc.post("$PATH/status") {
            cookie(cookie)
            header(HttpHeaders.ORIGIN, ORIGIN)
            contentType = MediaType.APPLICATION_JSON
            content = """{"projectIds":[null]}"""
        }.andExpect { status { isBadRequest() } }
    }

    private fun user() = users.save(UserEntity(externalUserIdHash = UUID.randomUUID().toString().padEnd(64, '0')))

    private fun concurrently(action: (Int) -> Unit) {
        val executor = Executors.newFixedThreadPool(WORKERS)
        val barrier = CyclicBarrier(WORKERS)
        try {
            val tasks = List(WORKERS) { index -> executor.submit {
                barrier.await(10, TimeUnit.SECONDS)
                action(index)
            } }
            tasks.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS)
        }
    }

    private companion object {
        const val SEED = "classpath:sql/ProjectLikeIntegrationTest/seed.sql"
        const val PROJECT_ID = 18
        const val OTHER_PROJECT_ID = 19
        const val WORKERS = 8
        const val PATH = "/user/project-likes"
        const val ORIGIN = "https://frontend.example"
    }
}

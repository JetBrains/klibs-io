package io.klibs.core.trending

import BaseUnitWithDbLayerTest
import com.ninjasquad.springmockk.MockkBean
import io.klibs.core.search.service.SearchService
import io.klibs.core.trending.entity.TrendingDayEntity
import io.klibs.core.trending.entity.TrendingEntry
import io.klibs.core.trending.enums.TrendingDayStatus
import io.klibs.core.trending.repository.TrendingDayRepository
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.nullValue
import io.mockk.every
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TrendingControllerTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var dayRepository: TrendingDayRepository

    @Autowired
    private lateinit var searchService: SearchService

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @MockkBean
    private lateinit var clock: Clock

    private val now: Instant = Instant.parse("2026-12-16T10:00:00Z")
    private val yesterday: LocalDate = LocalDate.of(2026, 12, 15)

    @BeforeEach
    fun setUp() {
        every { clock.instant() } returns now
        every { clock.zone } returns ZoneOffset.UTC
        searchService.refreshSearchViews()
    }

    @Test
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `serves the latest published day in rank order without hidden or missing projects`() {
        jdbcClient.sql("INSERT INTO project_hidden (project_id, origin) VALUES (50003, 'MANUAL')").update()
        saveDay(yesterday, TrendingDayStatus.PUBLISHED, listOf(50002, 99999, 50003, 50001))
        saveDay(yesterday.minusDays(1), TrendingDayStatus.PUBLISHED, listOf(50004))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.signal", `is`("github_stars"))
            jsonPath("$.day", `is`(yesterday.toString()))
            jsonPath("$.projects[*].project.id", contains(50002, 50001))
            jsonPath("$.projects[0].windowCount", `is`(20))
            jsonPath("$.projects[0].pastWindowMedian", `is`(2.5))
            jsonPath("$.projects[0].pace", `is`(8.0))
            jsonPath("$.projects[0].windowStart", `is`(yesterday.minusDays(13).toString()))
            jsonPath("$.projects[0].windowEnd", `is`(yesterday.toString()))
        }
    }

    @Test
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `ignores days that are not published`() {
        saveDay(yesterday, TrendingDayStatus.INSUFFICIENT_COVERAGE, emptyList())
        saveDay(yesterday.minusDays(1), TrendingDayStatus.PUBLISHED, listOf(50001))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", `is`(yesterday.minusDays(1).toString()))
            jsonPath("$.projects[*].project.id", contains(50001))
        }
    }

    @Test
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `pages through visible projects in rank order`() {
        jdbcClient.sql("INSERT INTO project_hidden (project_id, origin) VALUES (50003, 'MANUAL')").update()
        saveDay(yesterday, TrendingDayStatus.PUBLISHED, listOf(50002, 50003, 50001, 50004))

        mockMvc.get("/trending?page=2&limit=2").andExpect {
            status { isOk() }
            jsonPath("$.projects[*].project.id", contains(50004))
        }
        mockMvc.get("/trending?page=3&limit=2").andExpect {
            status { isOk() }
            jsonPath("$.projects", hasSize<Any>(0))
        }
    }

    @Test
    fun `rejects a page below 1 and a limit above 50`() {
        mockMvc.get("/trending?page=0").andExpect { status { isBadRequest() } }
        mockMvc.get("/trending?limit=51").andExpect { status { isBadRequest() } }
    }

    @Test
    fun `returns an empty list when the latest published day is more than 3 days old`() {
        saveDay(yesterday.minusDays(3), TrendingDayStatus.PUBLISHED, listOf(50001))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", nullValue())
            jsonPath("$.projects", hasSize<Any>(0))
        }
    }

    private fun saveDay(day: LocalDate, status: TrendingDayStatus, projectIds: List<Int>) {
        dayRepository.save(
            TrendingDayEntity(
                day = day,
                signal = GitHubStarSignal.ID,
                status = status,
                coverage = 0.95,
                exclusions = emptyMap(),
                entries = projectIds.mapIndexed { i, id ->
                    TrendingEntry(id, i + 1, 20, 2.5, 8.0, day.minusDays(13), day)
                },
                computedAt = now,
            )
        )
    }
}

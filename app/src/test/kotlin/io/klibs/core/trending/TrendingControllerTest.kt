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
import io.micrometer.core.instrument.MeterRegistry
import io.mockk.every
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrendingControllerTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var dayRepository: TrendingDayRepository

    @Autowired
    private lateinit var searchService: SearchService

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Autowired
    private lateinit var meterRegistry: MeterRegistry

    @MockkBean
    private lateinit var clock: Clock

    private val now: Instant = Instant.parse("2026-12-16T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private val yesterday: LocalDate = today.minusDays(1)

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
            jsonPath("$.stale", `is`(false))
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
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `serves a day 3 days behind today as fresh`() {
        saveDay(today.minusDays(3), TrendingDayStatus.PUBLISHED, listOf(50001))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", `is`(today.minusDays(3).toString()))
            jsonPath("$.stale", `is`(false))
            jsonPath("$.projects[*].project.id", contains(50001))
        }
    }

    @Test
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `serves a day 4 days behind today flagged as stale`() {
        saveDay(today.minusDays(4), TrendingDayStatus.PUBLISHED, listOf(50001))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", `is`(today.minusDays(4).toString()))
            jsonPath("$.stale", `is`(true))
            jsonPath("$.projects[*].project.id", contains(50001))
        }
    }

    @Test
    @Sql("classpath:sql/TrendingControllerTest/seed.sql")
    fun `keeps serving a month-old day flagged as stale`() {
        saveDay(today.minusDays(30), TrendingDayStatus.PUBLISHED, listOf(50001))

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", `is`(today.minusDays(30).toString()))
            jsonPath("$.stale", `is`(true))
            jsonPath("$.projects[*].project.id", contains(50001))
        }
    }

    @Test
    fun `returns no day when nothing was ever published`() {
        saveDay(yesterday, TrendingDayStatus.INSUFFICIENT_COVERAGE, emptyList())

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.day", nullValue())
            jsonPath("$.stale", `is`(false))
            jsonPath("$.projects", hasSize<Any>(0))
        }
    }

    @Test
    fun `reports the age of the latest published day from the end of that day`() {
        val gauge = meterRegistry.get(TrendingService.PUBLISHED_AGE).gauge()
        assertTrue(gauge.value().isNaN())

        saveDay(yesterday.minusDays(1), TrendingDayStatus.PUBLISHED, emptyList())
        saveDay(yesterday, TrendingDayStatus.INSUFFICIENT_COVERAGE, emptyList())

        // Latest published day is 2026-12-14, it ended at 2026-12-15T00:00Z; now is 2026-12-16T10:00Z.
        assertEquals(Duration.ofHours(34).seconds.toDouble(), gauge.value())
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

package io.klibs.app.job

import io.klibs.core.trending.configuration.TrendingProperties
import io.klibs.core.trending.TrendingRankingService
import io.klibs.core.trending.entity.TrendingDayEntity
import io.klibs.core.trending.enums.TrendingDayStatus
import net.javacrumbs.shedlock.core.LockAssert
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Component
@ConditionalOnProperty("klibs.trending.enabled", havingValue = "true")
class TrendingRankerJob(
    private val trendingRankingService: TrendingRankingService,
    private val properties: TrendingProperties,
) {

    @Scheduled(cron = "0 15 * * * *", zone = "UTC")
    @SchedulerLock(name = "trendingRankerLock", lockAtMostFor = "10m")
    fun rank() {
        LockAssert.assertLocked()
        val now = Instant.now()
        trendingRankingService.rankIfNotPublished(now)?.let { logOutcome(it, now) }
    }

    private fun logOutcome(day: TrendingDayEntity, now: Instant) {
        when {
            day.status == TrendingDayStatus.PUBLISHED -> logger.info(
                "Trending day ${day.day} published: ${day.entries.size} entries, " +
                    "coverage ${day.coverage}, exclusions ${day.exclusions}"
            )

            isLastRunForDay(now) -> logger.error(
                "Trending day ${day.day} will not be published: coverage ${day.coverage} " +
                    "below ${properties.minCoverage} on its last run, exclusions ${day.exclusions}"
            )

            // Expected while data warms up after enabling, so only the final miss is an error.
            else -> logger.warn(
                "Trending day ${day.day} not published yet: coverage ${day.coverage} " +
                    "below ${properties.minCoverage}, exclusions ${day.exclusions}"
            )
        }
    }

    /** The next run ranks the following day, so a day still below the gate now is never published. */
    private fun isLastRunForDay(now: Instant): Boolean =
        LocalDate.ofInstant(now.plus(RUN_INTERVAL), ZoneOffset.UTC) != LocalDate.ofInstant(now, ZoneOffset.UTC)

    private companion object {
        val RUN_INTERVAL: Duration = Duration.ofHours(1)

        val logger = LoggerFactory.getLogger(TrendingRankerJob::class.java)
    }
}

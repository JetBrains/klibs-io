package io.klibs.core.trending.configuration

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "klibs.trending")
data class TrendingProperties(
    val enabled: Boolean,

    /**
     * Share of candidate projects with fresh data needed to publish a day. With 0.9 and 100 candidates,
     * at least 90 need fresh data, otherwise the day is stored as `INSUFFICIENT_COVERAGE` and not served.
     */
    val minCoverage: Double,

    val githubStars: SignalParams,
) {
    data class SignalParams(
        /** Minimum window count. With 10, a repository with 9 new stars does not qualify. */
        val minNew: Int,

        /** Minimum pace. With 2.0, a repository needs at least twice its past-window median, e.g. 10 against 5. */
        val minPace: Double,
    )
}

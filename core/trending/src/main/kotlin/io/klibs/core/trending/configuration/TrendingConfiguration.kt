package io.klibs.core.trending.configuration

import io.klibs.core.trending.TrendingProperties
import io.klibs.core.trending.TrendingRanker
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
@EnableConfigurationProperties(TrendingProperties::class)
class TrendingConfiguration {

    @Bean
    fun gitHubStarsRanker(properties: TrendingProperties): TrendingRanker = TrendingRanker(properties.githubStars)

    /** Injected so tests can pin "now" for the staleness window of `GET /trending`. */
    @Bean
    @ConditionalOnMissingBean
    fun clock(): Clock = Clock.systemUTC()
}

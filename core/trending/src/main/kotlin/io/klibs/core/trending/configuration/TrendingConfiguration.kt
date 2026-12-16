package io.klibs.core.trending.configuration

import io.klibs.core.trending.TrendingProperties
import io.klibs.core.trending.TrendingRanker
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@EnableConfigurationProperties(TrendingProperties::class)
class TrendingConfiguration {

    @Bean
    fun gitHubStarsRanker(properties: TrendingProperties): TrendingRanker = TrendingRanker(properties.githubStars)
}

package io.klibs.core.trending.configuration

import io.klibs.core.trending.TrendingProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration

@Configuration
@EnableConfigurationProperties(TrendingProperties::class)
class TrendingConfiguration

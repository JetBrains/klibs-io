package io.klibs.app.configuration

import io.klibs.app.configuration.properties.BasicAuthenticationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.provisioning.InMemoryUserDetailsManager
import org.springframework.security.web.SecurityFilterChain

@Configuration
class SecurityConfiguration(
    private val environment: Environment
) {

    @Bean
    fun filterChain(http: HttpSecurity): SecurityFilterChain {
        http {
            csrf {
                disable()
            }

            cors {
                disable()
            }

            httpBasic { }

            authorizeHttpRequests {
                authorize(HttpMethod.GET, HUB_SIGN_IN_PATH, permitAll)
                authorize(HttpMethod.GET, HUB_CALLBACK_PATH, permitAll)
                authorize(HttpMethod.GET, CURRENT_USER_PATH, permitAll)
                authorize(HttpMethod.POST, SIGN_OUT_PATH, permitAll)
                authorize(USER_ACTIONS_PATH, denyAll)

                authorize(HttpMethod.GET, "/categories.json", permitAll)
                authorize(HttpMethod.GET, "/sitemap.xml", permitAll)

                authorize(HttpMethod.GET, "/categories/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/categories/**", permitAll)

                authorize(HttpMethod.GET, "/tags/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/tags/**", permitAll)

                authorize(HttpMethod.GET, "/owner/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/owner/**", permitAll)

                authorize(HttpMethod.GET, "/package/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/package/**", permitAll)

                authorize(HttpMethod.GET, "/project/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/project/**", permitAll)

                authorize(HttpMethod.POST, "/search/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/search/**", permitAll)

                authorize(HttpMethod.GET, "/ping", permitAll)
                authorize(HttpMethod.OPTIONS, "/ping", permitAll)

                authorize(HttpMethod.POST, "/compare/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/compare/**", permitAll)

                // GitHub webhook endpoint authenticates incoming requests via X-Hub-Signature-256.
                authorize(HttpMethod.POST, "/webhooks/github/**", permitAll)

                // Notifications from the klibs-io-notifier Gradle plugin about artifacts newly published to Maven Central
                authorize(HttpMethod.POST, "/notify/**", permitAll)
                authorize(HttpMethod.OPTIONS, "/notify/**", permitAll)

                // NOTE:
                //  - /actuator/metrics and /actuator/prometheus are intentionally OPEN at the application level
                //  - They are CLOSED at the nginx level
                // The reason is to let the common Prometheus scraper fetch metrics without app-level auth,
                // while still preventing external/public access via the edge proxy.
                authorize("/actuator/metrics", permitAll)
                authorize("/actuator/prometheus", permitAll)

                // Allow all requests to the MCP server
                authorize("/mcp/**", permitAll)

                authorize("/error", permitAll)

                if (environment.matchesProfiles("prod")) {
                    authorize("/blacklist/**", hasRole("ADMIN"))
                    authorize("/project-visibility/**", hasRole("ADMIN"))
                    // All other actuator endpoints require the "actuator" role in prod
                    // (the metrics/prometheus endpoints above remain permitAll for Prometheus scraping).
                    authorize("/actuator/**", hasRole("actuator"))
                    authorize("/api-docs/**", hasRole("api-docs"))
                    authorize("/package-description/**", hasRole("ADMIN"))
                    authorize(HttpMethod.PATCH, "/content/**", hasRole("content-manager"))
                    authorize(HttpMethod.POST, "/tags/allowed/**", hasRole("ADMIN"))
                    authorize(HttpMethod.DELETE, "/tags/allowed/**", hasRole("ADMIN"))
                    authorize("/package-index-request/**", hasRole("ADMIN"))
                    authorize("/suspicious-candidates/**", hasRole("ADMIN"))
                } else {
                    authorize("/blacklist/**", permitAll)
                    authorize("/project-visibility/**", permitAll)
                    authorize("/actuator/**", permitAll)
                    authorize("/api-docs/**", permitAll)
                    authorize(HttpMethod.PATCH, "/content/**", permitAll)
                    authorize("/package-description/**", permitAll)
                    authorize(HttpMethod.POST, "/tags/allowed/**", permitAll)
                    authorize(HttpMethod.DELETE, "/tags/allowed/**", permitAll)
                    authorize("/package-index-request/**", permitAll)
                    authorize("/suspicious-candidates/**", permitAll)
                }

                authorize(anyRequest, authenticated)
            }
        }
        return http.build()
    }

    @Bean
    fun basicAuthUsers(basicAuthenticationProperties: BasicAuthenticationProperties): UserDetailsService {
        val basicAuthUsers = basicAuthenticationProperties.users.map {
            User.builder()
                .username(it.username)
                .password(it.password)
                .roles(*it.roles.toTypedArray())
                .build()
        }
        return InMemoryUserDetailsManager(basicAuthUsers)
    }

}

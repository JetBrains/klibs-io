package io.klibs.core.search.opensearch

import BaseOpenSearchTest
import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.search.controller.SearchSort
import io.klibs.core.search.dto.opensearch.OpenSearchIndexSpec
import io.klibs.core.search.repository.ProjectSearchRepository
import io.klibs.core.search.repository.ProjectSearchRepositoryJdbc
import io.klibs.core.search.repository.ProjectSearchRepositoryOpenSearch
import io.klibs.core.search.service.SearchService
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.jdbc.Sql
import kotlin.test.assertTrue

/**
 * KTL-5445: choosing the Android or JVM platform drops a library that supports it, when the library's
 * Android or JVM target was indexed without a version.
 *
 * androidx libraries come from the Gradle module metadata on Google Maven, which has no JVM version,
 * so their JVM and Android targets are stored with an empty version. A library whose
 * kotlin-tooling-metadata has no Android `targetCompatibility` gets a NULL one. The platform filter,
 * asked for "any Android" or "any JVM", only matches versioned targets such as `JVM_1.8`.
 *
 * Covers both search backends: the OpenSearch repository and the PostgreSQL FTS fallback.
 */
class ProjectSearchPlatformFilterTest : BaseOpenSearchTest() {

    @Autowired
    private lateinit var indexer: OpenSearchIndexer

    @Autowired
    @Qualifier("projectIndexSpec")
    private lateinit var projectSpec: OpenSearchIndexSpec

    @Autowired
    private lateinit var openSearch: ProjectSearchRepositoryOpenSearch

    @Autowired
    private lateinit var postgres: ProjectSearchRepositoryJdbc

    @Autowired
    private lateinit var searchService: SearchService

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest(name = "{0} platform, stored version [{1}]")
    @MethodSource("platformsAndMissingVersions")
    @Sql(value = [SEED])
    fun `OpenSearch keeps datastore when its platform is chosen`(
        platform: String,
        storedVersion: String?,
        filter: List<Map<TargetGroup, Set<String>>>,
    ) {
        storeDatastoreJvmAndAndroidVersionAs(storedVersion)
        indexer.sync(projectSpec)

        assertPlatformFilterKeepsDatastore(openSearch, platform, filter)
    }

    @ParameterizedTest(name = "{0} platform, stored version [{1}]")
    @MethodSource("platformsAndMissingVersions")
    @Sql(value = [SEED])
    fun `PostgreSQL fallback keeps datastore when its platform is chosen`(
        platform: String,
        storedVersion: String?,
        filter: List<Map<TargetGroup, Set<String>>>,
    ) {
        storeDatastoreJvmAndAndroidVersionAs(storedVersion)
        searchService.refreshSearchViews()

        assertPlatformFilterKeepsDatastore(postgres, platform, filter)
    }

    private fun storeDatastoreJvmAndAndroidVersionAs(version: String?) {
        jdbcTemplate.update(
            "UPDATE package_target SET target = ? WHERE package_id = ? AND platform IN ('JVM', 'ANDROIDJVM')",
            version,
            DATASTORE_PACKAGE_ID,
        )
    }

    private fun assertPlatformFilterKeepsDatastore(
        repository: ProjectSearchRepository,
        platform: String,
        filter: List<Map<TargetGroup, Set<String>>>,
    ) {
        val unfiltered = search(repository, emptyList())
        assertTrue(DATASTORE in unfiltered, "`datastore` must find androidx/datastore, got $unfiltered")

        val filtered = search(repository, filter)
        // The control proves the filter itself runs: a library with versioned targets passes it.
        assertTrue(CONTROL in filtered, "$platform filter must keep $CONTROL, got $filtered")
        assertTrue(
            DATASTORE in filtered,
            "$platform filter must keep androidx/datastore, which supports $platform; got $filtered",
        )
    }

    private fun search(repository: ProjectSearchRepository, filter: List<Map<TargetGroup, Set<String>>>) =
        repository.find(
            query = "datastore",
            targetGroupFilters = filter,
            ownerLogin = null,
            sortBy = SearchSort.MOST_STARS,
            tags = emptyList(),
            markers = emptyList(),
            page = 1,
            limit = 20,
        ).map { it.name }

    private companion object {
        private const val SEED = "classpath:sql/ProjectSearchPlatformFilterTest/seed.sql"
        private const val DATASTORE_PACKAGE_ID = 66001
        private const val DATASTORE = "datastore"
        private const val CONTROL = "multiplatform-settings"

        // What the frontend sends for klibs.io/?platforms=android and ?platforms=jvm (frontend/src/app/types.ts).
        private val ANDROID = listOf(
            mapOf(TargetGroup.AndroidNative to emptySet<String>(), TargetGroup.AndroidJvm to emptySet()),
        )
        private val JVM = listOf(mapOf(TargetGroup.JVM to emptySet<String>()))

        @JvmStatic
        fun platformsAndMissingVersions(): List<Arguments> = listOf(
            // Empty version: how the Google Maven (androidx) indexer stores it.
            Arguments.of("Android", "", ANDROID),
            Arguments.of("JVM", "", JVM),
            // NULL version: a target whose kotlin-tooling-metadata carries no version.
            Arguments.of("Android", null, ANDROID),
            Arguments.of("JVM", null, JVM),
        )
    }
}

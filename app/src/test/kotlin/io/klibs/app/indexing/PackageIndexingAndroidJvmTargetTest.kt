package io.klibs.app.indexing

import BaseUnitWithDbLayerTest
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ninjasquad.springmockk.MockkBean
import io.klibs.app.indexing.discoverer.impl.CentralSonatypePackageDiscoverer
import io.klibs.core.pckg.entity.IndexingRequestEntity
import io.klibs.core.pckg.repository.IndexingRequestRepository
import io.klibs.integration.ai.PackageDescriptionGenerator
import io.klibs.integration.github.GitHubIntegration
import io.klibs.integration.maven.ScraperType
import io.klibs.integration.maven.androidx.GradleMetadata
import io.klibs.integration.maven.delegate.KotlinToolingMetadataDelegate
import io.klibs.integration.maven.delegate.KotlinToolingMetadataDelegateImpl
import io.klibs.integration.maven.delegate.KotlinToolingMetadataDelegateStubImpl
import io.klibs.integration.maven.service.MavenPom
import io.klibs.integration.maven.service.MavenStaticDataProvider
import io.klibs.integration.maven.service.PomWithReleaseDate
import io.klibs.integration.maven.service.impl.GoogleMavenCentralMirrorStaticDataProvider
import io.klibs.integration.maven.service.impl.GoogleMavenStaticDataProvider
import io.klibs.integration.maven.service.impl.SonatypeCentralStaticDataProvider
import io.mockk.every
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.apache.maven.model.Model
import org.jetbrains.kotlin.tooling.KotlinToolingMetadata
import org.jetbrains.kotlin.tooling.KotlinToolingMetadataParsingResult
import org.jetbrains.kotlin.tooling.parseJson
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

/**
 * KTL-5446: the Android block of a package page is empty for io.coil-kt.coil3:coil:3.4.0.
 *
 * Coil 3.4.0 builds its Android target with the AGP KMP library plugin, whose kotlin-tooling-metadata.json
 * lists the target as `platformType: androidJvm` with no `extras`, so there is no `targetCompatibility` to read.
 * Coil 3.3.0 (the classic KotlinAndroidTarget) still has it. Both fixtures are the files published on Maven Central.
 * KGP writes `extras.android` only for its own KotlinAndroidTarget,
 * so the indexer falls back to the version of the JVM target.
 *
 * AndroidX packages (the GOOGLE_MAVEN scraper) publish no kotlin-tooling-metadata.json: their targets come from
 * the Gradle module metadata, which has no JVM version, so their Android version is blank and the indexer uses 1.8.
 */
class PackageIndexingAndroidJvmTargetTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var uut: PackageIndexingService

    @Autowired
    private lateinit var indexingRequestRepository: IndexingRequestRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @MockkBean
    private lateinit var mavenStaticDataProvider: SonatypeCentralStaticDataProvider

    @MockkBean
    private lateinit var googleMavenStaticDataProvider: GoogleMavenCentralMirrorStaticDataProvider

    @MockkBean
    private lateinit var androidxStaticDataProvider: GoogleMavenStaticDataProvider

    @MockkBean
    private lateinit var packageDescriptionGenerator: PackageDescriptionGenerator

    @MockkBean
    private lateinit var gitHubIntegration: GitHubIntegration

    @MockkBean
    private lateinit var discoverer: CentralSonatypePackageDiscoverer

    @BeforeEach
    fun stubScraperTypes() {
        every { mavenStaticDataProvider.scraperType } returns ScraperType.CENTRAL_SONATYPE
        every { googleMavenStaticDataProvider.scraperType } returns ScraperType.GOOGLE_MAVEN_CENTRAL_MIRROR
        every { androidxStaticDataProvider.scraperType } returns ScraperType.GOOGLE_MAVEN
    }

    @Test
    fun `coil 3_3_0 with a classic Android target shows its JVM version in the Android block`() {
        indexCoil("3.3.0")

        assertEquals(listOf("1.8"), storedAndroidJvmTargets("3.3.0"))
        assertEquals(listOf("1.8"), androidBlockOfPackagePage("3.3.0"))
    }

    @Test
    fun `coil 3_4_0 with an AGP KMP Android target stores a JVM version for its Android target`() {
        indexCoil("3.4.0")

        // No Android version is published, so the JVM target's version (11) is used; its Android bytecode is Java 11
        assertEquals(listOf("11"), storedAndroidJvmTargets("3.4.0"))
    }

    @Test
    fun `coil 3_4_0 with an AGP KMP Android target shows a JVM version in the Android block`() {
        indexCoil("3.4.0")

        assertEquals(listOf("11"), androidBlockOfPackagePage("3.4.0"))
    }

    @Test
    fun `AGP KMP Android target without a JVM target falls back to JVM 1_8`() {
        indexCoil("3.4.0", toolingMetadataJson = withoutJvmTarget(publishedToolingMetadataJson("3.4.0")))

        assertEquals(listOf("1.8"), storedAndroidJvmTargets("3.4.0"))
        assertEquals(listOf("1.8"), androidBlockOfPackagePage("3.4.0"))
    }

    @Test
    fun `androidx package of the GOOGLE_MAVEN scraper shows JVM 1_8 in the Android block`() {
        val version = "1.1.7"
        val moduleMetadata = objectMapper.readValue(
            testResource("/gradle-module-metadata/datastore-core-$version.module"),
            GradleMetadata::class.java
        )
        index(
            provider = androidxStaticDataProvider,
            scraperType = ScraperType.GOOGLE_MAVEN,
            groupId = ANDROIDX_GROUP_ID,
            artifactId = ANDROIDX_ARTIFACT_ID,
            version = version,
            toolingMetadata = KotlinToolingMetadataDelegateStubImpl(moduleMetadata),
        )

        // datastore-core-android 1.1.7 is Java 8 bytecode (class file major version 52)
        assertEquals(listOf("1.8"), storedAndroidJvmTargets(version, ANDROIDX_GROUP_ID, ANDROIDX_ARTIFACT_ID))
        assertEquals(listOf("1.8"), androidBlockOfPackagePage(version, ANDROIDX_GROUP_ID, ANDROIDX_ARTIFACT_ID))
    }

    private fun indexCoil(version: String, toolingMetadataJson: String = publishedToolingMetadataJson(version)) {
        index(
            provider = mavenStaticDataProvider,
            scraperType = ScraperType.CENTRAL_SONATYPE,
            groupId = GROUP_ID,
            artifactId = ARTIFACT_ID,
            version = version,
            toolingMetadata = KotlinToolingMetadataDelegateImpl(parseToolingMetadata(toolingMetadataJson)),
        )
    }

    private fun index(
        provider: MavenStaticDataProvider,
        scraperType: ScraperType,
        groupId: String,
        artifactId: String,
        version: String,
        toolingMetadata: KotlinToolingMetadataDelegate,
    ) {
        indexingRequestRepository.save(
            IndexingRequestEntity(
                groupId = groupId,
                artifactId = artifactId,
                version = version,
                repo = scraperType
            )
        )
        val pom = MavenPom(Model().apply {
            this.groupId = groupId
            this.artifactId = artifactId
            this.version = version
            description = "A Kotlin Multiplatform library."
        })
        every { provider.getPomWithReleaseDate(any()) } returns
            PomWithReleaseDate(pom, Instant.parse("2026-01-01T00:00:00Z"))
        every { provider.getKotlinToolingMetadata(any()) } returns toolingMetadata

        assertTrue(uut.processPackageQueue(), "The index request should be processed")
        assertEquals(0L, indexingRequestRepository.count(), "The index request should succeed and leave the queue")
    }

    private fun testResource(resource: String): String =
        requireNotNull(javaClass.getResource(resource)) { "Missing test resource $resource" }.readText()

    private fun publishedToolingMetadataJson(version: String): String =
        testResource("/tooling-metadata/coil-$version-kotlin-tooling-metadata.json")

    /** The same metadata as an Android-only library would publish: the `jvm` target removed. */
    private fun withoutJvmTarget(json: String): String {
        val root = objectMapper.readTree(json) as ObjectNode
        val targets = root.get("projectTargets") as ArrayNode
        val jvmIndex = targets.indexOfFirst { it.path("platformType").asText() == "jvm" }
        check(jvmIndex >= 0) { "The fixture has no jvm target" }
        targets.remove(jvmIndex)
        return objectMapper.writeValueAsString(root)
    }

    private fun parseToolingMetadata(json: String): KotlinToolingMetadata =
        when (val result = KotlinToolingMetadata.parseJson(json)) {
            is KotlinToolingMetadataParsingResult.Success -> result.value
            is KotlinToolingMetadataParsingResult.Failure -> error("Unparsable tooling metadata: ${result.reason}")
        }

    /** `package_target.target` of every ANDROIDJVM row of the indexed package. */
    private fun storedAndroidJvmTargets(
        version: String,
        groupId: String = GROUP_ID,
        artifactId: String = ARTIFACT_ID,
    ): List<String?> =
        jdbcTemplate.query(
            """
            SELECT pt.target FROM package_target pt JOIN package p ON p.id = pt.package_id
            WHERE p.group_id = ? AND p.artifact_id = ? AND p.version = ? AND pt.platform = 'ANDROIDJVM'
            """.trimIndent(),
            { rs, _ -> rs.getString("target") },
            groupId, artifactId, version
        )

    /** What the package page draws in its Android block: `targetGroups.AndroidJvm` of the details response. */
    private fun androidBlockOfPackagePage(
        version: String,
        groupId: String = GROUP_ID,
        artifactId: String = ARTIFACT_ID,
    ): List<String> {
        val body = mockMvc.get("/package/$groupId/$artifactId/$version/details")
            .andExpect { status { isOk() } }
            .andReturn().response.contentAsString
        val androidJvm = objectMapper.readTree(body).path("targetGroups").path("AndroidJvm")
        assertNotNull(androidJvm.takeIf { it.isArray }, "The package should have an Android target group: $body")
        return androidJvm.map { it.asText() }
    }

    private companion object {
        const val GROUP_ID = "io.coil-kt.coil3"
        const val ARTIFACT_ID = "coil"
        const val ANDROIDX_GROUP_ID = "androidx.datastore"
        const val ANDROIDX_ARTIFACT_ID = "datastore-core"
    }
}

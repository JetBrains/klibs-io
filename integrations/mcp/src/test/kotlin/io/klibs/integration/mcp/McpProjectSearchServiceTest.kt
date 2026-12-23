package io.klibs.integration.mcp

import io.klibs.core.pckg.service.PackageService
import io.klibs.core.project.service.TagService
import io.klibs.core.project.service.UnknownProjectTagsException
import io.klibs.core.search.service.SearchService
import io.klibs.integration.mcp.service.McpProjectSearchService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant

class McpProjectSearchServiceTest {

    private val searchService = mockk<SearchService>()
    private val packageService = mockk<PackageService>()
    private val tagService = mockk<TagService> {
        every { resolveTags(emptyList()) } returns emptyList()
    }
    private val uut = McpProjectSearchService(searchService, packageService, tagService)

    @Test
    fun `searchProjects returns projects with packages`() {
        val projectResult = createSearchProjectResult(
            id = 1,
            name = "kstatemachine",
            ownerLogin = "KStateMachine",
        )

        every {
            searchService.search(any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(projectResult)

        val packageOverview = createPackageOverview(
            groupId = "io.github.kstatemachine",
            artifactId = "kstatemachine-core",
            version = "0.32.0-alpha",
            latestStableVersion = "0.31.1",
            description = "KStateMachine core module"
        )
        every { packageService.getLatestPackagesByProjectId(1) } returns listOf(packageOverview)

        val result = uut.mcpProjectSearch(
            query = "state machine",
            targetFilters = emptyList(),
        )

        assertEquals(1, result.projects.size)
        val project = result.projects[0]
        assertEquals("kstatemachine", project.project.name)
        assertEquals("KStateMachine", project.project.ownerLogin)
        assertEquals(1, project.packages.size)
        assertEquals(1, project.totalPackages)
        assertEquals("io.github.kstatemachine", project.packages[0].groupId)
        assertEquals("kstatemachine-core", project.packages[0].artifactId)
        assertEquals("0.32.0-alpha", project.packages[0].version)
        assertEquals("0.31.1", project.packages[0].latestStableVersion)
        assertEquals("KStateMachine core module", project.packages[0].description)
    }

    @Test
    fun `searchProjects returns empty list when no projects found`() {
        every {
            searchService.search(any(), any(), any(), any(), any(), any(), any(), any())
        } returns emptyList()

        val result = uut.mcpProjectSearch(
            query = "nonexistent",
            targetFilters = emptyList(),
        )

        assertTrue(result.projects.isEmpty())
    }

    @Test
    fun `searchProjects searches by resolved tags`() {
        every { tagService.resolveTags(listOf("COMPOSE")) } returns listOf("compose")
        every {
            searchService.search(any(), any(), any(), any(), any(), listOf("compose"), any(), any())
        } returns emptyList()

        uut.mcpProjectSearch(query = null, targetFilters = emptyList(), tags = listOf("COMPOSE"))

        verify(exactly = 1) {
            searchService.search(any(), any(), any(), any(), any(), listOf("compose"), any(), any())
        }
    }

    @Test
    fun `searchProjects caps packages at the default limit and reports totalPackages`() {
        val projectResult = createSearchProjectResult(id = 1, name = "big-project", ownerLogin = "owner")

        every {
            searchService.search(any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(projectResult)

        val packages = (1..25).map { i ->
            createPackageOverview("group", "artifact-$i", "1.0.0")
        }
        every { packageService.getLatestPackagesByProjectId(1) } returns packages

        val result = uut.mcpProjectSearch(
            query = "big",
            targetFilters = emptyList(),
        )

        assertEquals(1, result.projects.size)
        assertEquals(10, result.projects[0].packages.size)
        assertEquals(25, result.projects[0].totalPackages)
    }

    @Test
    fun `searchProjects honours an explicit maxPackagesPerProject`() {
        val projectResult = createSearchProjectResult(id = 1, name = "big-project", ownerLogin = "owner")

        every {
            searchService.search(any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(projectResult)

        val packages = (1..25).map { i ->
            createPackageOverview("group", "artifact-$i", "1.0.0")
        }
        every { packageService.getLatestPackagesByProjectId(1) } returns packages

        val result = uut.mcpProjectSearch(
            query = "big",
            targetFilters = emptyList(),
            maxPackagesPerProject = 3,
        )

        assertEquals(3, result.projects[0].packages.size)
        assertEquals(25, result.projects[0].totalPackages)
    }

    @Test
    fun `searchProjects orders packages by dependent count then newest first`() {
        val projectResult = createSearchProjectResult(id = 1, name = "proj", ownerLogin = "owner")

        every {
            searchService.search(any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(projectResult)

        // popular is older but most-depended; newerNiche is newest but unused; oldNiche ties on 0 dependents
        val popular = createPackageOverview("group", "popular", "1.0.0", dependentCount = 42, releasedAt = Instant.parse("2020-01-01T00:00:00Z"))
        val newerNiche = createPackageOverview("group", "newer-niche", "2.0.0", dependentCount = 0, releasedAt = Instant.parse("2024-01-01T00:00:00Z"))
        val oldNiche = createPackageOverview("group", "old-niche", "1.0.0", dependentCount = 0, releasedAt = Instant.parse("2019-01-01T00:00:00Z"))
        every { packageService.getLatestPackagesByProjectId(1) } returns listOf(oldNiche, newerNiche, popular)

        val result = uut.mcpProjectSearch(
            query = "proj",
            targetFilters = emptyList(),
        )

        // most dependents first; ties broken by newest release
        assertEquals(listOf("popular", "newer-niche", "old-niche"), result.projects[0].packages.map { it.artifactId })
    }

    @Test
    fun `searchProjects points to listProjectTags when submitted tags are unknown`() {
        every { tagService.resolveTags(listOf("http client")) } throws
                UnknownProjectTagsException(setOf("http client"))

        val exception = assertThrows<IllegalArgumentException> {
            uut.mcpProjectSearch(query = null, targetFilters = emptyList(), tags = listOf("http client"))
        }

        assertEquals(
            "Unknown project tags: \"http client\". Call listProjectTags to get the allowed tag names.",
            exception.message,
        )
    }
}

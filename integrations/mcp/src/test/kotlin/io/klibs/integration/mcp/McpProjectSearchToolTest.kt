package io.klibs.integration.mcp

import io.klibs.core.pckg.model.PackageOverview
import io.klibs.core.pckg.model.PackagePlatform
import io.klibs.core.pckg.model.PackageTarget
import io.klibs.core.pckg.model.TargetGroup
import io.klibs.integration.mcp.dto.service.McpProjectSearchResultDto
import io.klibs.integration.mcp.mapper.McpToolMapper
import io.klibs.integration.mcp.service.McpProjectSearchService
import io.klibs.integration.mcp.tool.McpProjectSearchTool
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class McpProjectSearchToolTest {

    private val mcpProjectSearchService = mockk<McpProjectSearchService>()
    private val mcpToolMapper = McpToolMapper()
    private val uut = McpProjectSearchTool(mcpProjectSearchService, mcpToolMapper)

    @Test
    fun `searchProjects passes all parameters to service`() {
        val serviceResponse = McpProjectSearchResultDto(projects = emptyList())
        val targetFilters = listOf(mapOf(TargetGroup.JVM to setOf("11", "17")))
        val tags = listOf("compose", "sdk")

        every {
            mcpProjectSearchService.mcpProjectSearch(
                query = "kotlin",
                targetFilters = targetFilters,
                tags = tags,
            )
        } returns serviceResponse

        val result = uut.searchProjects(
            query = "kotlin",
            targetGroupFilters = targetFilters,
            tags = tags,
        )

        assertTrue(result.projects.isEmpty())
        verify(exactly = 1) {
            mcpProjectSearchService.mcpProjectSearch(
                query = "kotlin",
                targetFilters = targetFilters,
                tags = tags,
            )
        }
    }

    @Test
    fun `searchProjects maps latest and latest stable versions onto packages`() {
        val packageOverview = PackageOverview(
            id = 1L,
            groupId = "io.github.kstatemachine",
            artifactId = "kstatemachine-core",
            version = "0.32.0-alpha",
            latestStableVersion = "0.31.1",
            releasedAt = Instant.now(),
            description = "KStateMachine core module",
            targets = listOf(PackageTarget(PackagePlatform.COMMON, null))
        )
        val serviceResponse = McpProjectSearchResultDto(
            projects = listOf(
                McpProjectSearchResultDto.ProjectInfoDto(
                    project = createSearchProjectResult(
                        name = "kstatemachine",
                        ownerLogin = "KStateMachine",
                        tags = listOf("state-management"),
                    ),
                    packages = listOf(packageOverview),
                    totalPackages = 1
                )
            )
        )

        every {
            mcpProjectSearchService.mcpProjectSearch(query = "state machine", targetFilters = emptyList())
        } returns serviceResponse

        val result = uut.searchProjects(query = "state machine", targetGroupFilters = emptyList())

        val mappedProject = result.projects.single()
        assertEquals("kstatemachine", mappedProject.projectName)
        assertEquals("KStateMachine", mappedProject.projectAuthor)
        assertEquals("Test project", mappedProject.description)
        assertEquals(emptyList<String>(), mappedProject.targets)
        assertEquals(listOf("state-management"), mappedProject.tags)
        assertEquals(1, mappedProject.totalPackages)

        val mappedPackage = mappedProject.packages.single()
        assertEquals("io.github.kstatemachine", mappedPackage.groupId)
        assertEquals("kstatemachine-core", mappedPackage.artifactId)
        assertEquals("0.32.0-alpha", mappedPackage.latestVersion)
        assertEquals("0.31.1", mappedPackage.latestStableVersion)
        assertEquals("KStateMachine core module", mappedPackage.description)
    }

}

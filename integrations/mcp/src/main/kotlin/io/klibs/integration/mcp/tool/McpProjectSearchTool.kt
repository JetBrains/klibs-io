package io.klibs.integration.mcp.tool

import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.search.dto.validation.SearchLimits.MAX_QUERY_LENGTH
import io.klibs.core.search.dto.validation.SearchLimits.MAX_TAGS
import io.klibs.integration.mcp.dto.api.ProjectSearchResponse
import io.klibs.integration.mcp.mapper.McpToolMapper
import io.klibs.integration.mcp.service.DEFAULT_MAX_PACKAGES_PER_PROJECT
import io.klibs.integration.mcp.service.MAX_PACKAGES_PER_PROJECT
import io.klibs.integration.mcp.service.McpProjectSearchService
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.ai.tool.annotation.Tool
import org.springframework.ai.tool.annotation.ToolParam
import org.springframework.stereotype.Service

@Service
class McpProjectSearchTool(
    private val mcpProjectSearchService: McpProjectSearchService,
    private val mcpToolMapper: McpToolMapper
) {
    private val logger: Logger = LoggerFactory.getLogger(McpProjectSearchTool::class.java)

    @Tool(
        description = """Searches for Kotlin Multiplatform projects by keywords, platforms/targets, and project tags.
            Request arguments additional information:
              Available groups and their targets:
              - JVM: 1.6, 1.7, 1.8, 9-25+
              - AndroidJvm: 1.6, 1.7, 1.8, 9-25+
              - IOS: ios_arm32, ios_arm64, ios_x64, ios_simulator_arm64
              - MacOS: macos_arm64, macos_x64
              - Linux: linux_arm32_hfp, linux_arm64, linux_mips32, linux_mipsel32, linux_x64
              - Windows: mingw_x64, mingw_x86
              - JavaScript: js_ir, js_legacy, js_pre_ir
              - TvOS: tvos_arm64, tvos_simulator_arm64, tvos_x64
              - WatchOS: watchos_arm32, watchos_arm64, watchos_device_arm64, watchos_simulator_arm64, watchos_x64, watchos_x86
              - AndroidNative: android_arm32, android_arm64, android_x64, android_x86
              - Wasm: wasm32
              Example: {"JVM": ["11", "17"], "IOS": ["ios_arm64"]}
              To filter by group only (any target within): {"IOS": [], "JVM": []}
            
            Response fields per project:
            - projectName: Name of the project
            - projectAuthor: Owner/author login
            - description: Short summary of what the project does, or null if unavailable
            - targets: List of supported targets
            - tags: List of project tags
            - packages: The project's packages (newest first), capped at maxPackagesPerProject, each with groupId, artifactId, latestVersion, latestStableVersion (or null if the package has no stable release), and description
            - totalPackages: Total number of packages the project publishes (may exceed the returned count; raise maxPackagesPerProject to retrieve more)"""
    )
    fun searchProjects(
        @ToolParam(
            description = "Free text search keywords (e.g. 'serialization', 'state machine', 'compose ui'). " +
                    "At most $MAX_QUERY_LENGTH characters.",
            required = false,
        )
        query: String? = null,
        @ToolParam(
            description = "List of target-group maps. Groups within the same map are combined with OR; " +
                    "separate maps in the list are combined with AND. " +
                    "Keys are target groups (e.g. 'JVM', 'IOS'), " +
                    "values are sets of specific targets within that group. " +
                    "Empty set means any target in the group. " +
                    "Example: [{\"JVM\": [\"11\", \"17\"]}, {\"IOS\": [], \"TvOS\": []}].",
            required = false
        )
        targetGroupFilters: List<Map<TargetGroup, Set<String>>>? = emptyList(),
        @ToolParam(
            description = "Maximum number of packages to return per project (newest first), " +
                    "between 1 and $MAX_PACKAGES_PER_PROJECT. Defaults to $DEFAULT_MAX_PACKAGES_PER_PROJECT. " +
                    "Increase only when a project's totalPackages exceeds the returned count and you need more artifacts.",
            required = false
        )
        maxPackagesPerProject: Int? = null,
        @ToolParam(
            description = "Up to $MAX_TAGS tag names (e.g. 'compose', 'sdk', 'web', 'coroutines', 'desktop', 'utility', " +
                    "'ui', 'client', 'service-sdk', 'wrapper', 'serialization', 'kotlin-flow'), case-insensitive. " +
                    "A project must have all of them. Call listProjectTags for allowed names.",
            required = false
        )
        tags: List<String>? = null,
    ): ProjectSearchResponse {
        logger.info("MCP: Searching for projects with query: $query, targetFilters: $targetGroupFilters, tags: $tags")

        val maxPackages = maxPackagesPerProject ?: DEFAULT_MAX_PACKAGES_PER_PROJECT

        return mcpProjectSearchService.mcpProjectSearch(
            query = query,
            targetFilters = targetGroupFilters.orEmpty(),
            maxPackagesPerProject = maxPackages,
            tags = tags.orEmpty(),
        ).let { mcpToolMapper.mapToProjectSearchResponse(it) }
    }
}

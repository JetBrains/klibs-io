package io.klibs.integration.mcp.service

import io.klibs.core.pckg.model.PackageOverview
import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.pckg.service.PackageService
import io.klibs.core.project.service.TagService
import io.klibs.core.project.service.UnknownProjectTagsException
import io.klibs.core.search.controller.SearchSort
import io.klibs.core.search.dto.validation.SearchLimits.MAX_TAGS
import io.klibs.core.search.service.SearchService
import io.klibs.integration.mcp.dto.service.McpProjectSearchResultDto
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated

internal const val DEFAULT_MAX_PACKAGES_PER_PROJECT = 10
internal const val MAX_PACKAGES_PER_PROJECT = 100

@Service
@Validated
class McpProjectSearchService(
    private val searchService: SearchService,
    private val packageService: PackageService,
    private val tagService: TagService,
) {
    private companion object {
        private const val SEARCH_RESULTS_LIMIT = 5
    }

    fun mcpProjectSearch(
        query: String?,
        targetFilters: List<Map<TargetGroup, Set<String>>>,
        @Min(1) @Max(MAX_PACKAGES_PER_PROJECT.toLong())
        maxPackagesPerProject: Int = DEFAULT_MAX_PACKAGES_PER_PROJECT,
        @Size(max = MAX_TAGS, message = "At most {max} tags may be submitted")
        tags: List<String> = emptyList(),
    ): McpProjectSearchResultDto {
        val searchResults = searchService.search(
            query = query,
            targetGroupFilters = targetFilters,
            ownerLogin = null,
            sort = SearchSort.RELEVANCY,
            markers = emptyList(),
            tags = resolveTags(tags),
            page = 1,
            limit = SEARCH_RESULTS_LIMIT
        )

        val projectResults = searchResults.map { project ->
            val allPackages = packageService.getLatestPackagesByProjectId(project.id)
            val packages = allPackages
                .sortedWith(compareByDescending<PackageOverview> { it.dependentCount }.thenByDescending { it.releasedAt })
                .take(maxPackagesPerProject)

            McpProjectSearchResultDto.ProjectInfoDto(
                project = project,
                packages = packages,
                totalPackages = allPackages.size
            )
        }

        return McpProjectSearchResultDto(projects = projectResults)
    }

    private fun resolveTags(tags: List<String>): List<String> = try {
        tagService.resolveTags(tags)
    } catch (e: UnknownProjectTagsException) {
        throw IllegalArgumentException("${e.message} Call listProjectTags to get the allowed tag names.")
    }
}

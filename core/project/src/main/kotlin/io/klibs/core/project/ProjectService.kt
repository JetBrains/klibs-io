package io.klibs.core.project

import io.klibs.core.pckg.service.PackageService
import io.klibs.core.pckg.model.PackageOverview
import io.klibs.core.pckg.model.PackagePlatform
import io.klibs.core.pckg.model.TargetGroup
import io.klibs.core.project.entity.Marker
import io.klibs.core.project.entity.TagEntity
import io.klibs.core.project.enums.TagOrigin
import io.klibs.core.project.repository.MarkerRepository
import io.klibs.core.project.repository.ProjectHiddenRepository
import io.klibs.core.project.repository.ProjectRepository
import io.klibs.core.project.repository.ProjectTagRepository
import io.klibs.core.project.repository.SitemapProjectEntry
import io.klibs.core.project.repository.TagRepository
import io.klibs.core.scm.repository.ScmRepositoryEntity
import io.klibs.core.scm.repository.ScmRepositoryRepository
import io.klibs.core.scm.repository.health.repository.ScmRepoHealthComponentsRepository
import io.klibs.core.project.repository.AllowedProjectTagsRepository
import io.klibs.core.project.service.ProjectLikeService
import io.klibs.core.project.utils.normalizeTag
import io.klibs.core.readme.AndroidxReadmeProvider
import io.klibs.core.readme.service.ReadmeService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ProjectService(
    private val packageService: PackageService,
    private val readmeService: ReadmeService,
    private val projectRepository: ProjectRepository,
    private val scmRepositoryRepository: ScmRepositoryRepository,
    private val markerRepository: MarkerRepository,
    private val tagRepository: TagRepository,
    private val projectTagRepository: ProjectTagRepository,
    private val allowedProjectTagsRepository: AllowedProjectTagsRepository,
    private val scmRepoHealthComponentsRepository: ScmRepoHealthComponentsRepository,
    private val projectHiddenRepository: ProjectHiddenRepository,
    private val projectLikeService: ProjectLikeService,
) {
    @Transactional(readOnly = true)
    fun getProjectDetailsByName(ownerLogin: String, projectName: String): ProjectDetails? {
        return getProjectDetailsByNames(listOf(projectName to ownerLogin)).firstOrNull()
    }

    @Transactional(readOnly = true)
    fun getProjectDetailsByNames(pairs: List<Pair<String, String>>): List<ProjectDetails> {
        val projects = projectRepository.findManyByProjectNameAndOwnerLogin(pairs).mapNotNull(::buildProjectDetails)
        val counts = projectLikeService.getCounts(projects.map { it.id })
        return projects.map { it.copy(likesCount = counts[it.id] ?: 0) }
    }

    @Transactional(readOnly = true)
    fun getProjectDetailsById(projectId: Int): ProjectDetails? {
        val projectEntity = projectRepository.findById(projectId) ?: return null
        val project = buildProjectDetails(projectEntity) ?: return null
        val count = projectLikeService.getCounts(listOf(projectId))[projectId] ?: 0
        return project.copy(likesCount = count)
    }

    private fun buildProjectDetails(projectEntity: ProjectEntity): ProjectDetails? {
        if (projectHiddenRepository.existsById(projectEntity.idNotNull)) {
            return null
        }

        val scmRepositoryEntity = requireNotNull(scmRepositoryRepository.findById(projectEntity.scmRepoId)) {
            "Unable to find the corresponding scm repository for an existing project: $projectEntity"
        }

        // Fetch platforms from project_index; returns null if project has no packages
        val projectPlatforms = projectRepository.findPlatformsById(projectEntity.idNotNull) ?: return null
        val projectTargetGroups = TargetGroup.getTargetGroupsFromTargets(projectRepository.findTargetsById(projectEntity.idNotNull))

        val healthScore = scmRepoHealthComponentsRepository.findByScmRepoId(scmRepositoryEntity.idNotNull)?.healthScore
        return projectEntity.toDetails(
            projectEntity = projectEntity,
            scmRepositoryEntity = scmRepositoryEntity,
            projectPlatforms = projectPlatforms,
            projectTargetGroups = projectTargetGroups,
            projectMarkers = markerRepository.findAllByProjectId(projectEntity.idNotNull),
            projectTags = tagRepository.getTagsByProjectId(projectEntity.idNotNull),
            dependentCount = projectEntity.dependentCount,
            ossHealthScore = healthScore,
        )
    }

    /**
     * @return null when there is no such project or it is hidden, so that the caller can answer "not found"
     */
    @Transactional(readOnly = true)
    fun getLatestProjectPackages(ownerLogin: String, projectName: String): List<PackageOverview>? {
        val projectEntity = findVisibleProject(ownerLogin, projectName) ?: return null
        return packageService.getLatestPackagesByProjectId(projectEntity.idNotNull)
    }

    @Transactional(readOnly = true)
    fun getProjectReadmeMd(ownerLogin: String, projectName: String): String? {
        val projectEntity = findVisibleProject(ownerLogin, projectName) ?: return null
        return readmeService.readReadmeMd(
            ReadmeService.ProjectInfo(
                projectEntity.idNotNull,
                projectEntity.scmRepoId,
                projectName,
                ownerLogin
            )
        )
    }

    @Transactional(readOnly = true)
    fun getProjectReadmeHtml(ownerLogin: String, projectName: String): String? {
        val projectEntity = findVisibleProject(ownerLogin, projectName) ?: return null
        return readmeService.readReadmeHtml(
            ReadmeService.ProjectInfo(
                projectEntity.idNotNull,
                projectEntity.scmRepoId,
                projectName,
                ownerLogin
            )
        )
    }

    /**
     * A hidden project is not served on any read path, so it must not be looked up on one either.
     */
    private fun findVisibleProject(ownerLogin: String, projectName: String): ProjectEntity? {
        val projectEntity = projectRepository.findByNameAndOwnerLogin(projectName, ownerLogin) ?: return null
        return projectEntity.takeUnless { projectHiddenRepository.existsById(it.idNotNull) }
    }

    @Transactional(readOnly = true)
    fun findAllForSitemap(): List<SitemapProjectEntry> = projectRepository.findAllForSitemap()

    @Transactional
    fun updateProjectDescription(projectName: String, ownerLogin: String, description: String) {
        projectRepository.updateDescription(projectName, ownerLogin, description)
    }

    @Transactional
    fun updateProjectTags(
        id: Int,
        tags: List<String>,
        tagsType: TagOrigin
    ): List<String> {
        return innerUpdateProjectTags(id, tags, tagsType)
    }

    @Transactional
    fun updateProjectTags(
        projectName: String,
        ownerLogin: String,
        tags: List<String>,
        tagsType: TagOrigin
    ): List<String> {
        val projectEntity = projectRepository.findByNameAndOwnerLogin(projectName, ownerLogin)
            ?: throw IllegalArgumentException("Project $ownerLogin/$projectName not found")
        val projectId = projectEntity.idNotNull

        return innerUpdateProjectTags(projectId, tags, tagsType)
    }

    private fun innerUpdateProjectTags(
        projectId: Int,
        tags: List<String>,
        tagsType: TagOrigin,
    ): List<String> {
        val normalizedTags = tags.asSequence()
            .map { normalizeTag(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        if (normalizedTags.isEmpty()) {
            if (tagsType == TagOrigin.GITHUB) {
                projectTagRepository.deleteByProjectIdAndOrigin(projectId, tagsType)
                return emptyList()
            } else {
                throw IllegalArgumentException(
                    "No one tag passed the normalization filter." +
                            " Make sure that your tags are correctly normalized:" +
                            " they should be lowercase, and words should be separated by a dash. Example: `compose-ui`"
                )
            }
        }

        val (validTags, invalidTags) = normalizedTags.partition { tag ->
            allowedProjectTagsRepository.existsById(tag)
        }

        if (invalidTags.isNotEmpty() && tagsType != TagOrigin.GITHUB) {
            throw IllegalArgumentException(
                "Invalid tags were provided. " +
                        "After normalization they are: ${invalidTags.joinToString(", ")}"
            )
        }

        projectTagRepository.deleteByProjectIdAndOrigin(projectId, tagsType)

        val entities = validTags.map { value ->
            TagEntity(
                projectId = projectId,
                value = value,
                origin = tagsType
            )
        }
        projectTagRepository.saveAll(entities)

        return validTags
    }

    private companion object {
        private val logger = LoggerFactory.getLogger(ProjectService::class.java)
    }
}

private fun ProjectEntity.toDetails(
    projectEntity: ProjectEntity,
    scmRepositoryEntity: ScmRepositoryEntity,
    projectPlatforms: List<PackagePlatform>,
    projectTargetGroups: Map<TargetGroup, Set<String>>,
    projectMarkers: List<Marker>,
    projectTags: List<String>,
    dependentCount: Int,
    ossHealthScore: Int?,
): ProjectDetails {
    return ProjectDetails(
        id = this.idNotNull,
        ownerType = scmRepositoryEntity.ownerType,
        ownerLogin = scmRepositoryEntity.ownerLogin,
        repoName = scmRepositoryEntity.name,
        name = this.name,
        description = projectEntity.description ?: scmRepositoryEntity.description,
        platforms = projectPlatforms,
        targetGroups = projectTargetGroups,
        latestReleaseVersion = projectEntity.latestVersion,
        latestReleasePublishedAt = projectEntity.latestVersionTs,
        linkHomepage = scmRepositoryEntity.homepage,
        hasGhPages = scmRepositoryEntity.hasGhPages,
        hasIssues = scmRepositoryEntity.hasIssues,
        hasWiki = scmRepositoryEntity.hasWiki,
        archived = scmRepositoryEntity.archived,
        archivedAt = scmRepositoryEntity.archivedAt,
        hasReadme = projectEntity.minimizedReadme != null,
        stars = scmRepositoryEntity.stars,
        createdAt = scmRepositoryEntity.createdTs,
        openIssues = scmRepositoryEntity.openIssues,
        lastActivityAt = if (scmRepositoryEntity.ownerLogin == AndroidxReadmeProvider.OWNER_NAME) {
            projectEntity.latestVersionTs
        } else {
            scmRepositoryEntity.lastActivityTs
        },
        licenseName = scmRepositoryEntity.licenseName,
        updatedAt = scmRepositoryEntity.updatedAtTs,
        dependentCount = dependentCount,
        tags = projectTags,
        markers = projectMarkers.map { it.type },
        ossHealthScore = ossHealthScore,
    )
}

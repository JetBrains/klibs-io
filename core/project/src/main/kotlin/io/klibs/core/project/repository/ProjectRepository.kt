package io.klibs.core.project.repository

import io.klibs.core.pckg.model.PackagePlatform
import io.klibs.core.project.ProjectEntity
import java.time.Instant

interface ProjectRepository {

    fun insert(projectEntity: ProjectEntity): ProjectEntity

    fun updateLatestVersion(id: Int, latestVersion: String, latestVersionTs: Instant): ProjectEntity

    fun updateDescription(projectName: String, ownerLogin: String, description: String)

    fun updateDescription(id: Int, description: String?)

    fun updateMinimizedReadme(id: Int, minimizedReadme: String?)

    fun updateOwnerId(projectId: Int, newOwnerId: Int)

    fun updateName(projectId: Int, name: String)

    fun findById(id: Int): ProjectEntity?

    fun findByScmRepoId(scmRepoId: Int): ProjectEntity?

    /** Ids of every project backed by an SCM repository; a repository can back several projects. */
    fun findIdsByScmRepoId(scmRepoId: Int): List<Int>

    fun findByNameAndScmRepoId(name: String, scmRepoId: Int): ProjectEntity?

    fun findByNameAndOwnerLogin(name: String, ownerLogin: String): ProjectEntity?

    fun findByOwnerLogin(ownerLogin: String, limit: Int, lastId: Int): List<ProjectEntity>

    fun findManyByProjectNameAndOwnerLogin(pairs: List<Pair<String, String>>): List<ProjectEntity>

    fun findWithoutDescription(): ProjectEntity?

    fun findWithoutTags(): ProjectEntity?

    fun findProjectsByPackages(groupId: String, artifactId: String?): Set<Int>

    /**
     * Returns platforms from project_index materialized view.
     * Returns null if project is not in project_index (i.e., has no packages).
     */
    fun findPlatformsById(projectId: Int): List<PackagePlatform>?

    /**
     * Returns `platform_target` tokens from the project_index materialized view.
     * Returns an empty list if project is not in project_index (i.e., has no packages).
     */
    fun findTargetsById(projectId: Int): List<String>

    fun findAllForSitemap(): List<SitemapProjectEntry>

    /**
     * Full recompute of `project.dependent_count` for every project in the DB. Used by the
     * scheduled refresh job.
     */
    fun recomputeAllDependentCounts()
}

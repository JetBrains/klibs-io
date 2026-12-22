package io.klibs.core.project.service

import io.klibs.core.project.dto.ProjectLikeDto
import io.klibs.core.project.entity.ProjectLikeEntity
import io.klibs.core.project.repository.ProjectHiddenRepository
import io.klibs.core.project.repository.ProjectLikeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Service
class ProjectLikeService(
    private val projectLikeRepository: ProjectLikeRepository,
    private val projectHiddenRepository: ProjectHiddenRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun getCounts(projectIds: Collection<Int>): Map<Int, Long> =
        if (projectIds.isEmpty()) emptyMap()
        else projectLikeRepository.findCounts(projectIds).associate { it.projectId to it.likesCount }

    @Transactional(readOnly = true)
    fun getStatuses(userId: UUID, projectIds: Collection<Int>): List<ProjectLikeDto> =
        if (projectIds.isEmpty()) emptyList()
        else projectLikeRepository.findStatuses(userId, projectIds)

    @Transactional
    fun setLiked(projectId: Int, userId: UUID, liked: Boolean): ProjectLikeDto? {
        // Lock the project before checking the like so concurrent requests cannot change the counter twice.
        val likesCount = projectLikeRepository.lockProjectLikesCount(projectId) ?: return null
        if (projectHiddenRepository.existsById(projectId)) return null
        val existing = projectLikeRepository.findByProjectIdAndUserId(projectId, userId)
        val updatedLikesCount = when {
            liked && existing == null -> {
                projectLikeRepository.save(ProjectLikeEntity(projectId, userId, clock.instant()))
                likesCount + 1
            }
            !liked && existing != null -> {
                projectLikeRepository.delete(existing)
                likesCount - 1
            }
            else -> likesCount
        }
        if (updatedLikesCount != likesCount) {
            projectLikeRepository.updateLikesCount(projectId, updatedLikesCount)
        }
        return ProjectLikeDto(projectId, updatedLikesCount, liked)
    }
}

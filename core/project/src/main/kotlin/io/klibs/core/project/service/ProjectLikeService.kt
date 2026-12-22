package io.klibs.core.project.service

import io.klibs.core.project.dto.ProjectLikeDto
import io.klibs.core.project.entity.ProjectLikeEntity
import io.klibs.core.project.repository.ProjectHiddenRepository
import io.klibs.core.project.repository.ProjectLikeRepository
import io.klibs.core.project.repository.ProjectLikesRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ProjectLikeService(
    private val projectLikesRepository: ProjectLikesRepository,
    private val projectLikeRepository: ProjectLikeRepository,
    private val projectHiddenRepository: ProjectHiddenRepository,
) {
    @Transactional(readOnly = true)
    fun getCounts(projectIds: Collection<Int>): Map<Int, Long> =
        if (projectIds.isEmpty()) emptyMap()
        else projectLikesRepository.findAllByIdIn(projectIds).associate { it.id to it.likesCount }

    @Transactional(readOnly = true)
    fun getStatuses(userId: UUID, projectIds: Collection<Int>): List<ProjectLikeDto> =
        if (projectIds.isEmpty()) emptyList()
        else projectLikesRepository.findStatuses(userId, projectIds)

    @Transactional
    fun setLiked(projectId: Int, userId: UUID, liked: Boolean): ProjectLikeDto? {
        // Lock the project before checking the like so concurrent requests cannot change the counter twice.
        val project = projectLikesRepository.lockById(projectId) ?: return null
        if (projectHiddenRepository.existsById(projectId)) return null
        val existing = projectLikeRepository.findByProjectIdAndUserId(projectId, userId)
        when {
            liked && existing == null -> {
                projectLikeRepository.save(ProjectLikeEntity(projectId, userId))
                project.likesCount++
            }
            !liked && existing != null -> {
                projectLikeRepository.delete(existing)
                project.likesCount--
            }
        }
        return ProjectLikeDto(projectId, project.likesCount, liked)
    }
}

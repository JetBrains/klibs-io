package io.klibs.core.project.repository

import io.klibs.core.project.dto.ProjectLikeDto
import io.klibs.core.project.entity.ProjectLikesEntity
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.util.UUID

interface ProjectLikesRepository : Repository<ProjectLikesEntity, Int> {
    fun findAllByIdIn(projectIds: Collection<Int>): List<ProjectLikesEntity>

    @Query("""
        SELECT new io.klibs.core.project.dto.ProjectLikeDto(
            p.id, p.likesCount, CASE WHEN l.id IS NULL THEN false ELSE true END
        )
        FROM ProjectLikesEntity p
        LEFT JOIN ProjectLikeEntity l ON l.projectId = p.id AND l.userId = :userId
        WHERE p.id IN :projectIds
          AND NOT EXISTS (SELECT h.projectId FROM ProjectHiddenEntity h WHERE h.projectId = p.id)
    """)
    fun findStatuses(userId: UUID, projectIds: Collection<Int>): List<ProjectLikeDto>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProjectLikesEntity p WHERE p.id = :projectId")
    fun lockById(projectId: Int): ProjectLikesEntity?
}

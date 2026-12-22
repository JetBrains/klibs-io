package io.klibs.core.project.repository

import io.klibs.core.project.dto.ProjectLikeCountDto
import io.klibs.core.project.dto.ProjectLikeDto
import io.klibs.core.project.entity.ProjectLikeEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface ProjectLikeRepository : JpaRepository<ProjectLikeEntity, Long> {
    fun findByProjectIdAndUserId(projectId: Int, userId: UUID): ProjectLikeEntity?

    @Query(
        value = """
            SELECT id AS projectId, likes_count AS likesCount
            FROM project
            WHERE id IN :projectIds
        """,
        nativeQuery = true,
    )
    fun findCounts(projectIds: Collection<Int>): List<ProjectLikeCountDto>

    @Query(
        value = """
            SELECT p.id AS projectId, p.likes_count AS likesCount, (l.id IS NOT NULL) AS likedByMe
            FROM project p
            LEFT JOIN project_like l ON l.project_id = p.id AND l.user_id = :userId
            WHERE p.id IN :projectIds
              AND NOT EXISTS (SELECT 1 FROM project_hidden h WHERE h.project_id = p.id)
        """,
        nativeQuery = true,
    )
    fun findStatuses(userId: UUID, projectIds: Collection<Int>): List<ProjectLikeDto>

    @Query(
        value = "SELECT likes_count FROM project WHERE id = :projectId FOR NO KEY UPDATE",
        nativeQuery = true,
    )
    fun lockProjectLikesCount(projectId: Int): Long?

    @Modifying
    @Query(
        value = "UPDATE project SET likes_count = :likesCount WHERE id = :projectId",
        nativeQuery = true,
    )
    fun updateLikesCount(projectId: Int, likesCount: Long): Int
}

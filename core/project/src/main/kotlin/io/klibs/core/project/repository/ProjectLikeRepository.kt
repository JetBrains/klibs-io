package io.klibs.core.project.repository

import io.klibs.core.project.entity.ProjectLikeEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface ProjectLikeRepository : JpaRepository<ProjectLikeEntity, Long> {
    fun findByProjectIdAndUserId(projectId: Int, userId: UUID): ProjectLikeEntity?
}

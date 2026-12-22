package io.klibs.core.project.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table

// Maps only the counter in the existing project table; catalog metadata is still owned by ProjectRepository.
@Entity
@Table(name = "project")
class ProjectLikesEntity(
    @Id
    val id: Int,

    @Column(name = "likes_count", nullable = false)
    var likesCount: Long,
)

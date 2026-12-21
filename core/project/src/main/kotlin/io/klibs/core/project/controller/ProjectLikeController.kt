package io.klibs.core.project.controller

import io.klibs.core.project.api.ProjectLikeRequest
import io.klibs.core.project.api.ProjectLikeResponse
import io.klibs.core.project.api.ProjectLikeStatusRequest
import io.klibs.core.project.api.ProjectLikeStatusResponse
import io.klibs.core.project.service.ProjectLikeService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/user/project-likes")
@Tag(name = "Project likes", description = "Like projects using the current user's session")
class ProjectLikeController(private val projectLikeService: ProjectLikeService) {
    @Operation(summary = "Like a project; repeating the request does not add another like")
    @PutMapping
    fun like(
        @Valid @RequestBody request: ProjectLikeRequest,
        @Parameter(hidden = true) @AuthenticationPrincipal userId: UUID,
    ): ResponseEntity<ProjectLikeResponse> = changeLike(request.projectId, userId, true)

    @Operation(summary = "Remove a project like; repeating the request leaves it removed")
    @DeleteMapping
    fun unlike(
        @Valid @RequestBody request: ProjectLikeRequest,
        @Parameter(hidden = true) @AuthenticationPrincipal userId: UUID,
    ): ResponseEntity<ProjectLikeResponse> = changeLike(request.projectId, userId, false)

    @Operation(summary = "Find the user's likes among the displayed projects")
    @PostMapping("/status")
    fun status(
        @Valid @RequestBody request: ProjectLikeStatusRequest,
        @Parameter(hidden = true) @AuthenticationPrincipal userId: UUID,
    ): ProjectLikeStatusResponse {
        val statuses = projectLikeService.getStatuses(userId, request.projectIds)
        return ProjectLikeStatusResponse(statuses.map {
            ProjectLikeResponse(it.projectId, it.likesCount, it.likedByMe)
        })
    }

    private fun changeLike(projectId: Int, userId: UUID, liked: Boolean): ResponseEntity<ProjectLikeResponse> {
        val result = projectLikeService.setLiked(projectId, userId, liked)
        if (result == null) {
            logger.info("Rejected project like change: projectId={}, liked={}", projectId, liked)
            return ResponseEntity.notFound().build()
        }
        return ResponseEntity.ok(ProjectLikeResponse(result.projectId, result.likesCount, result.likedByMe))
    }

    private companion object {
        val logger = LoggerFactory.getLogger(ProjectLikeController::class.java)
    }
}

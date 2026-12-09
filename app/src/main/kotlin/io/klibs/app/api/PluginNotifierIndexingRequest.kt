package io.klibs.app.api

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class PluginNotifierIndexingRequest(
    @field:NotBlank(message = "Group ID cannot be blank")
    @field:Size(max = 255, message = "Group ID cannot exceed 255 characters")
    val groupId: String,
    @field:NotBlank(message = "Artifact ID cannot be blank")
    @field:Size(max = 255, message = "Artifact ID cannot exceed 255 characters")
    val artifactId: String,
    @field:NotBlank(message = "Version cannot be blank")
    @field:Size(max = 255, message = "Version cannot exceed 255 characters")
    val version: String,
)

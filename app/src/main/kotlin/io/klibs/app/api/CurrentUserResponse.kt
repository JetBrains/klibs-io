package io.klibs.app.api

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

data class CurrentUserResponse(
    @field:Schema(
        description = "Local klibs.io user ID",
        example = "11111111-1111-1111-1111-111111111111",
    )
    val userId: UUID,

    @field:Schema(
        description = "Hub display name from the last sign-in in this browser; null when Hub didn't provide one",
        example = "Jane Doe",
        nullable = true,
    )
    val displayName: String?,

    @field:Schema(description = "Hub email for display only", example = "jane@example.com", nullable = true)
    val email: String?,

    @field:Schema(
        description = "Hub avatar URL; null when unavailable",
        example = "https://oauth.account.jetbrains.com/api/rest/avatar/example-user",
        nullable = true,
    )
    val avatarUrl: String?,
)

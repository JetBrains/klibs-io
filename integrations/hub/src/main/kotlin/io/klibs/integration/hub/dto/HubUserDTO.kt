package io.klibs.integration.hub.dto

/** Hub user from the userinfo endpoint. Neither field may be logged or persisted in the klibs DB. */
data class HubUserDTO(
    val id: String,
    val displayName: String?,
) {
    override fun toString(): String = "HubUserDTO(<redacted>)"
}

package io.klibs.core.user.model

import java.util.Base64

data class OAuthState(
    val expiresAt: Long,
    val nonce: String,
    val encodedReturnTo: String,
    val codeChallenge: String,
) {
    val returnTo: String
        get() = String(Base64.getUrlDecoder().decode(encodedReturnTo), Charsets.UTF_8)

    fun encode(): String = listOf(expiresAt.toString(), nonce, encodedReturnTo, codeChallenge)
        .joinToString(SEPARATOR.toString())

    companion object {
        const val SEPARATOR = '.'
        private const val PARTS_COUNT = 4

        /** Parse only after verifying the payload's signature. */
        fun fromString(payload: String): OAuthState? {
            val parts = payload.split(SEPARATOR)
            if (parts.size != PARTS_COUNT) return null
            val (expiry, nonce, encodedReturnTo, challenge) = parts
            return OAuthState(expiry.toLongOrNull() ?: return null, nonce, encodedReturnTo, challenge)
        }
    }
}

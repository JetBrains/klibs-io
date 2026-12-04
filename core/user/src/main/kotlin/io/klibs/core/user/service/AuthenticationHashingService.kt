package io.klibs.core.user.service

import io.klibs.core.user.model.ExternalUserIdentity
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class AuthenticationHashingService(secret: ByteArray) {
    private val secretKey = SecretKeySpec(secret, HMAC_ALGORITHM)

    fun hashSessionToken(token: String): String = computeHmac("$SESSION_TOKEN_PREFIX$token")

    fun hashExternalIdentity(identity: ExternalUserIdentity): String =
        computeHmac("$HUB_ACCOUNT_PREFIX${identity.externalUserId}")

    fun signOAuthState(payload: String): String = computeHmac("$OAUTH_STATE_PREFIX$payload")

    /** Binds a profile cookie payload to one local user, so it can't be replayed alongside another user's session. */
    fun signUserProfile(userId: UUID, payload: String): String = computeHmac("$USER_PROFILE_PREFIX$userId:$payload")

    private fun computeHmac(input: String): String {
        val hmac = Mac.getInstance(HMAC_ALGORITHM)
        hmac.init(secretKey)
        return hmac
            .doFinal(input.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { "%02x".format(it) }
    }

    private companion object {
        const val HMAC_ALGORITHM = "HmacSHA256"
        const val SESSION_TOKEN_PREFIX = "session-token:"
        const val HUB_ACCOUNT_PREFIX = "hub-account:"
        const val OAUTH_STATE_PREFIX = "oauth-state:"
        const val USER_PROFILE_PREFIX = "user-profile:"
    }
}

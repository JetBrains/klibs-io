package io.klibs.core.user.service

import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Service
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class UserProfileEncryptionService(
    private val profileEncryptionKey: SecretKey,
) {
    private val secureRandom = SecureRandom()

    fun encrypt(userId: UUID, profile: ByteArray): ByteArray {
        val iv = ByteArray(IV_SIZE_BYTES).also(secureRandom::nextBytes)
        return iv + cipher(Cipher.ENCRYPT_MODE, userId, iv).doFinal(profile)
    }

    fun decrypt(userId: UUID, encryptedProfile: ByteArray): ByteArray? {
        if (encryptedProfile.size < IV_SIZE_BYTES + TAG_SIZE_BITS / Byte.SIZE_BITS) return null
        val iv = encryptedProfile.copyOfRange(0, IV_SIZE_BYTES)
        val ciphertext = encryptedProfile.copyOfRange(IV_SIZE_BYTES, encryptedProfile.size)
        return try {
            cipher(Cipher.DECRYPT_MODE, userId, iv).doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    private fun cipher(mode: Int, userId: UUID, iv: ByteArray): Cipher = Cipher.getInstance(TRANSFORMATION).apply {
        init(mode, profileEncryptionKey, GCMParameterSpec(TAG_SIZE_BITS, iv))
        // The user ID is authenticated too, so another user's session cannot reuse this profile.
        updateAAD("$PROFILE_CONTEXT$userId".toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE_BYTES = 12
        const val TAG_SIZE_BITS = 128
        const val PROFILE_CONTEXT = "user-profile:v2:"
    }
}

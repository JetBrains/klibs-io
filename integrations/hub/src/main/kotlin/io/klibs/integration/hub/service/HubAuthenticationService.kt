package io.klibs.integration.hub.service

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import io.klibs.integration.hub.dto.HubUserDTO
import io.klibs.integration.hub.enums.HubAuthenticationFailure
import io.klibs.integration.hub.exception.HubAuthenticationException
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URI

@Service
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class HubAuthenticationService(
    private val hubHttpClient: OkHttpClient,
    private val objectMapper: ObjectMapper,
    private val properties: HubAuthenticationProperties,
    private val meterRegistry: MeterRegistry,
) {
    private val baseUrl = properties.baseUrl.trimEnd('/')

    fun createAuthorizationUri(state: String, codeChallenge: String): URI =
        baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("api/rest/oauth2/auth")
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", properties.clientId)
            .addQueryParameter("redirect_uri", properties.callbackUrl)
            .addQueryParameter("scope", properties.scope)
            .addQueryParameter("state", state)
            .addQueryParameter("request_credentials", "default")
            .addQueryParameter("code_challenge", codeChallenge)
            .addQueryParameter("code_challenge_method", "S256")
            .build()
            .toUri()

    fun createLogoutUri(): URI =
        baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("api/rest/oauth2/logout")
            .addQueryParameter("client_id", properties.clientId)
            // Start a fresh klibs login after Hub ends its session.
            .addQueryParameter("post_logout_redirect_uri", URI(properties.callbackUrl).resolve("sign-in").toString())
            .build()
            .toUri()

    fun authenticate(code: String, codeVerifier: String): HubUserDTO {
        try {
            val tokenResponse = execute(tokenRequest(code, codeVerifier), TOKEN_ENDPOINT, ::parseTokenResponse)
            val token = requiredText(tokenResponse, "access_token")
            if (!requiredText(tokenResponse, "token_type").equals("Bearer", ignoreCase = true)) {
                throw HubAuthenticationException(HubAuthenticationFailure.MALFORMED_RESPONSE)
            }
            val user = execute(userInfoRequest(token), USER_INFO_ENDPOINT, ::parseResponse)
            return HubUserDTO(
                id = requiredText(user, "sub"),
                // Display only: a missing or malformed name must not fail the login.
                displayName = optionalText(user, "name") ?: optionalText(user, "preferred_username"),
                email = optionalText(user, "email"),
                avatarUrl = optionalText(user, "picture"),
            )
        } catch (exception: Exception) {
            val failure = when (exception) {
                is HubAuthenticationException -> exception.failure
                is InterruptedIOException -> HubAuthenticationFailure.TIMEOUT
                is JsonProcessingException, is IllegalArgumentException -> HubAuthenticationFailure.MALFORMED_RESPONSE
                is IOException -> HubAuthenticationFailure.UNAVAILABLE
                else -> throw exception
            }
            log.warn("Hub authentication failed: {}", failure)
            if (exception is HubAuthenticationException) throw exception
            throw HubAuthenticationException(failure)
        }
    }

    // klibs.io is a public Hub client: it sends client_id instead of a secret, and PKCE proves the code is ours.
    private fun tokenRequest(code: String, codeVerifier: String): Request = Request.Builder()
        .url("$baseUrl/api/rest/oauth2/$TOKEN_ENDPOINT")
        .header("Accept", "application/json")
        .post(
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", properties.callbackUrl)
                .add("client_id", properties.clientId)
                .add("code_verifier", codeVerifier)
                .build(),
        )
        .build()

    private fun userInfoRequest(token: String): Request = Request.Builder()
        .url("$baseUrl/api/rest/oauth2/$USER_INFO_ENDPOINT")
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")
        .build()

    private fun execute(request: Request, endpoint: String, readResponse: (Response) -> JsonNode): JsonNode {
        val sample = Timer.start(meterRegistry)
        try {
            return hubHttpClient.newCall(request).execute().use { response ->
                readResponse(response)
            }
        } finally {
            sample.stop(
                Timer.builder("klibs.auth.hub.request")
                    .description("Time spent requesting and parsing a Hub response, including failures")
                    .tag("endpoint", endpoint)
                    .register(meterRegistry),
            )
        }
    }

    private fun parseTokenResponse(response: Response): JsonNode {
        if (response.code !in OAUTH_ERROR_STATUSES) return parseResponse(response)
        // Only the token endpoint reports a rejected authorization code as an OAuth error.
        if (readJson(response)["error"]?.isTextual == true) {
            throw HubAuthenticationException(HubAuthenticationFailure.OAUTH_ERROR)
        }
        throw HubAuthenticationException(HubAuthenticationFailure.MALFORMED_RESPONSE)
    }

    private fun parseResponse(response: Response): JsonNode {
        if (!response.isSuccessful) throw HubAuthenticationException(HubAuthenticationFailure.UNAVAILABLE)
        val json = readJson(response)
        if (json.has("error")) {
            throw HubAuthenticationException(HubAuthenticationFailure.MALFORMED_RESPONSE)
        }
        return json
    }

    private fun readJson(response: Response): JsonNode =
        objectMapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .readTree(response.body!!.byteStream())

    private fun requiredText(json: JsonNode, field: String): String =
        json[field]?.takeIf { it.isTextual }?.textValue()?.takeIf { it.isNotBlank() }
            ?: throw HubAuthenticationException(HubAuthenticationFailure.MALFORMED_RESPONSE)

    private fun optionalText(json: JsonNode, field: String): String? =
        json[field]?.takeIf { it.isTextual }?.textValue()?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        val log = LoggerFactory.getLogger(HubAuthenticationService::class.java)
        val OAUTH_ERROR_STATUSES = 400..401
        const val TOKEN_ENDPOINT = "token"
        const val USER_INFO_ENDPOINT = "userinfo"
    }
}

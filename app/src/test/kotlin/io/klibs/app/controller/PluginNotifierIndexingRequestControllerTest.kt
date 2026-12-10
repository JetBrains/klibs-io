package io.klibs.app.controller

import SmokeTestBase
import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.MockkSpyBean
import io.klibs.app.exceptions.UserRequestProcessingException
import io.klibs.app.service.UserIndexingRequestService
import io.klibs.app.service.impl.PluginNotifierRequestService
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.post

class PluginNotifierIndexingRequestControllerTest : SmokeTestBase() {

    @MockkSpyBean
    private lateinit var pluginNotifierRequestService: PluginNotifierRequestService

    @MockkBean(relaxUnitFun = true)
    private lateinit var userIndexingRequestService: UserIndexingRequestService

    @Test
    fun `accepts a valid indexing request from notifier and dispatches to the service`() {
        val payload = """
            {"groupId": "org.example", "artifactId": "lib", "version": "1.0.0-część"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isOk() }
            content { string("The indexing request has been successfully added to the klibs.io queue. You can check the indexing status of your artifact at https://klibs.io/package/org.example/lib/1.0.0-cz%C4%99%C5%9B%C4%87/status") }
        }

        verify(exactly = 1) {
            pluginNotifierRequestService.processRequest(match {
                it.groupId == "org.example" && it.artifactId == "lib" && it.version == "1.0.0-część"
            })
        }
        verify(exactly = 1) { userIndexingRequestService.saveGAVRequest("org.example", "lib", "1.0.0-część") }
    }

    @Test
    fun `returns 400 when groupId is blank`() {
        val payload = """
            {"groupId": "", "artifactId": "lib", "version": "1.0.0"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
            content { string("{\"groupId\":\"Group ID cannot be blank\"}") }
        }

        verify(exactly = 0) { pluginNotifierRequestService.processRequest(any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["groupId", "artifactId", "version"])
    fun `returns 400 when a coordinate field exceeds the maximum length`(field: String) {
        val coordinates = mutableMapOf(
            "groupId" to "org.example",
            "artifactId" to "lib",
            "version" to "1.0.0",
        )
        coordinates[field] = "a".repeat(256)
        val payload = """
            {"groupId": "${coordinates["groupId"]}", "artifactId": "${coordinates["artifactId"]}", "version": "${coordinates["version"]}"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
        }

        verify(exactly = 0) { pluginNotifierRequestService.processRequest(any()) }
    }

    @Test
    fun `accepts coordinate fields at the maximum length`() {
        val coordinate = "a".repeat(255)
        val payload = """
            {"groupId": "$coordinate", "artifactId": "$coordinate", "version": "$coordinate"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isOk() }
        }

        verify(exactly = 1) {
            userIndexingRequestService.saveGAVRequest(coordinate, coordinate, coordinate)
        }
    }

    @Test
    fun `returns 400 when groupId is missing`() {
        val payload = """
            {"artifactId": "lib", "version": "1.0.0"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
        }

        verify(exactly = 0) { pluginNotifierRequestService.processRequest(any()) }
    }

    @Test
    fun `returns 400 when artifactId is missing`() {
        val payload = """
            {"groupId": "org.example", "version": "1.0.0"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
        }

        verify(exactly = 0) { pluginNotifierRequestService.processRequest(any()) }
    }

    @Test
    fun `returns 400 when version is missing`() {
        val payload = """
            {"groupId": "org.example", "artifactId": "lib"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
        }

        verify(exactly = 0) { pluginNotifierRequestService.processRequest(any()) }
    }

    @Test
    fun `returns 400 when service throws UserRequestProcessingException`() {
        every { userIndexingRequestService.saveGAVRequest(any(), any(), any()) } throws
            UserRequestProcessingException("Artifact is banned")

        val payload = """
            {"groupId": "org.example", "artifactId": "lib", "version": "1.0.0"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isBadRequest() }
            content { string("The indexing request could not be processed by klibs.io: Artifact is banned") }
        }
    }

    @Test
    fun `returns 500 when service throws unexpected exception`() {
        every { userIndexingRequestService.saveGAVRequest(any(), any(), any()) } throws
            RuntimeException("Unexpected failure")

        val payload = """
            {"groupId": "org.example", "artifactId": "lib", "version": "1.0.0"}
        """.trimIndent()

        mockMvc.post("/notify/artifacts") {
            contentType = MediaType.APPLICATION_JSON
            content = payload
        }.andExpect {
            status { isInternalServerError() }
            content { string("The indexing request failed due to an internal klibs.io error") }
        }
    }
}

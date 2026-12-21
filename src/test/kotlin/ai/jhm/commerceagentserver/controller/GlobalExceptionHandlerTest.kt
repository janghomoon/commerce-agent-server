package ai.jhm.commerceagentserver.controller

import jakarta.validation.Valid
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlobalExceptionHandlerTest {
    @RestController
    class ExampleController {
        @PostMapping("/validate")
        fun validate(@Valid @RequestBody input: PolicySearchRequest) = input

        @GetMapping("/fail")
        fun fail(): String = error("internal-only")
    }

    private val mvc = MockMvcBuilders.standaloneSetup(ExampleController())
        .setControllerAdvice(GlobalExceptionHandler()).build()
    private val mapper = JsonMapper.builder().build()

    @Test
    fun identifiesInvalidFieldsWithoutEchoingInput() {
        val body = """{"question":"private text","asOf":"2026-12-18","topK":11}"""
        val response = mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content(body))
            .andReturn().response
        assertEquals(400, response.status)
        val json = mapper.readTree(response.contentAsByteArray)
        assertEquals("INVALID_REQUEST", json["code"].asString())
        assertEquals("topK", json["fields"][0].asString())
        assertFalse(response.contentAsString.contains("private text"))
    }

    @Test
    fun handlesUnreadableBodyAndPreservesAllowedMethods() {
        val response = mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{"))
            .andReturn().response
        assertEquals(400, response.status)
        assertEquals("INVALID_BODY", mapper.readTree(response.contentAsByteArray)["code"].asString())
        val wrongMethod = mvc.perform(get("/validate")).andReturn().response
        assertEquals(405, wrongMethod.status)
        assertTrue(wrongMethod.getHeader("Allow").orEmpty().contains("POST"))
    }

    @Test
    fun hidesInternalFailureDetails() {
        val response = mvc.perform(get("/fail")).andReturn().response
        assertEquals(500, response.status)
        assertEquals("INTERNAL_SERVER_ERROR", mapper.readTree(response.contentAsByteArray)["code"].asString())
        assertFalse(response.contentAsString.contains("internal-only"))
    }
}

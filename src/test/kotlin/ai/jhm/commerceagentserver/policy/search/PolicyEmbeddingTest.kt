package ai.jhm.commerceagentserver.policy.search

import ai.jhm.commerceagentserver.domain.agent.AgentTurnUsage
import ai.jhm.commerceagentserver.usage.ModelUsage
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PolicyEmbeddingTest {
    @Test
    fun rejectsMissingKey() {
        assertFailsWith<IllegalArgumentException> { openAiEmbedding("") }
    }

    @Test
    fun sendsModelAndDimensionsToLocalStub() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var body = ""
        val vector = List(1536) { 0.5 }.joinToString(",")
        server.createContext("/v1/embeddings") { exchange ->
            body = exchange.requestBody.bufferedReader().readText()
            val response = """
                {"object":"list","model":"text-embedding-3-small",
                 "data":[{"object":"embedding","index":0,"embedding":[$vector]}],
                 "usage":{"prompt_tokens":5,"total_tokens":5}}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val model = openAiEmbedding("test-only", "http://127.0.0.1:${server.address.port}/v1")
            val turn = AgentTurnUsage(java.util.UUID.randomUUID(), "DIRECT", "openai")
            ModelUsage.measure(turn) {
                assertEquals(1536, ModelUsage.embedding(model, "test").embed("교환 기한").size)
            }
            assertEquals(1, turn.embeddingCalls)
            assertEquals(5L, turn.embeddingTokens)
            val request = JsonMapper.builder().build().readTree(body)
            assertEquals("text-embedding-3-small", request["model"].asString())
            assertEquals(1536, request["dimensions"].asInt())
        } finally {
            server.stop(0)
        }
    }
}

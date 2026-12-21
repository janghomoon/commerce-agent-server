package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.domain.agent.AgentTurnUsage
import ai.jhm.commerceagentserver.usage.ModelUsage
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.client.ChatClient
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AgentModelTest {
    @Test
    fun openAiAdapterUsesDeclaredToolsAndDoesNotSendServerArguments() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = mutableListOf<String>()
        server.createContext("/v1/chat/completions") { exchange ->
            requests.add(exchange.requestBody.bufferedReader().readText())
            val response = """
                {"id":"chatcmpl-test","object":"chat.completion","created":1700000000,"model":"test",
                 "choices":[{"index":0,"finish_reason":"tool_calls","message":{"role":"assistant",
                 "tool_calls":[{"id":"t1","type":"function","function":{"name":"checkExchange","arguments":"{}"}}]}}],
                 "usage":{"prompt_tokens":8,"completion_tokens":2,"total_tokens":10}}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val model = openAiChat("test", "test-only", "http://127.0.0.1:${server.address.port}/v1")
            val tools = CommerceTools { ChatResponse(UUID.randomUUID(), "주문번호", it, null, "ORDER_REQUIRED") }
            val turn = AgentTurnUsage(UUID.randomUUID(), "MODEL", "openai")
            ModelUsage.measure(turn) {
                ChatClient.create(ModelUsage.chat(model, "test")).prompt().user("교환").tools(tools).call().chatResponse()
            }
            assertEquals(1, turn.chatCalls)
            assertEquals(8L, turn.inputTokens)
            assertEquals(2L, turn.outputTokens)
            assertEquals(Intent.EXCHANGE, tools.reply?.intent)
            val body = requests.single()
            assertFalse(body.contains("memberId"))
            assertFalse(body.contains("requestedAt"))
            val json = JsonMapper.builder().build().readTree(body)
            val names = json["tools"].values().map { it["function"]["name"].asString() }.toSet()
            assertEquals(Intent.entries.map { it.tool }.toSet(), names)
        } finally {
            server.stop(0)
        }
    }
}

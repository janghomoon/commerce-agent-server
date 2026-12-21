package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.domain.agent.AgentMessageRepository
import ai.jhm.commerceagentserver.domain.agent.AgentTurnUsageRepository
import ai.jhm.commerceagentserver.policy.search.PolicySearch
import ai.jhm.commerceagentserver.usage.ModelUsage
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.model.tool.ToolCallingChatOptions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.springframework.ai.chat.model.ChatResponse as ModelResponse

@EnabledIfEnvironmentVariable(named = "RUN_AGENT_TEST", matches = "true")
@ActiveProfiles("local")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "agent.mode=mock", "policy.search.mode=mock", "policy.redis.enabled=false",
        "agent.fixed-at=2026-12-18T05:00:00Z", "spring.flyway.enabled=false",
        "agent.demo-member-id=1001", "agent.requests-per-minute=6", "server.address=127.0.0.1",
    ],
)
class AgentSampleTest @Autowired constructor(
    private val agent: AgentService,
    private val messages: AgentMessageRepository,
    private val usage: AgentTurnUsageRepository,
    private val store: ConversationStore,
    private val workflow: CommerceWorkflow,
    private val search: PolicySearch,
    private val mapper: JsonMapper,
    @LocalServerPort private val port: Int,
) {
    @Test
    @Transactional
    fun timeoutRecordsFailureAndPreservesPendingQuestion() {
        val stub = object : ChatModel {
            override fun getOptions() = ToolCallingChatOptions.builder().build()

            override fun call(prompt: Prompt): ModelResponse = throw RuntimeException(java.net.SocketTimeoutException())
        }
        val service = AgentService(store, workflow, ChatClient.create(ModelUsage.chat(stub, "stub")), "openai", "mock", usage)
        val id = service.chat(1001, null, "교환").sessionId
        val error = assertFailsWith<ResponseStatusException> { service.chat(1001, id, "문의가 있어요") }
        assertEquals(504, error.statusCode.value())
        val turn = usage.findBySessionIdOrderById(id).last()
        assertTrue(!turn.successful)
        assertEquals(1, turn.chatCalls)
        assertEquals(null, turn.inputTokens)
        assertEquals(3, messages.findTop12BySessionIdOrderByIdDesc(id).size)
        assertEquals("SIZE_REQUIRED", service.chat(1001, id, "A123").reasonCode)
    }

    @Test
    @Transactional
    fun masksPromptHistoryAndPolicyContextButKeepsOrderForServer() {
        var sent = ""
        val model = object : ChatModel {
            override fun getOptions() = ToolCallingChatOptions.builder().build()

            override fun call(prompt: Prompt): ModelResponse {
                sent = prompt.userMessage.text.orEmpty()
                return MockChatModel().call(prompt)
            }
        }
        val service = AgentService(store, workflow, ChatClient.create(model), "mock", "mock", usage)
        val reply = service.chat(1003, null, "C305 반품 정책 이름: 홍길동 010-1234-5678 demo@example.org")
        assertEquals("ITEM_REQUIRED", reply.reasonCode)
        val state = store.load(reply.sessionId, 1003, java.time.Instant.now()).state
        assertEquals("C305", state.orderNo)
        val history = messages.findTop12BySessionIdOrderByIdDesc(reply.sessionId).single { it.role == "USER" }
        assertEquals("[주문번호] 반품 정책 [비공개] [비공개] [비공개]", sent)
        assertEquals(sent, state.policyQuestion)
        assertEquals(sent, history.content)
    }

    @Test
    @Transactional
    fun rejectsForeignOrderAcrossWorkflowsAndClearsSelection() {
        val id = agent.chat(1001, null, "A123 주문 조회").sessionId
        for (query in listOf("C305 주문 조회", "C305 교환", "C305 반품", "C305 합포장", "C305 불량", "C305 반품 정책", "X999 주문 조회")) {
            val reply = agent.chat(1001, id, query)
            assertEquals("ORDER_UNKNOWN", reply.reasonCode)
            assertTrue(reply.sources.isEmpty())
            assertEquals(null, store.load(id, 1001, java.time.Instant.now()).state.orderNo)
        }
        assertEquals("ORDER_REQUIRED", agent.chat(1001, id, "반품").reasonCode)
    }

    @Test
    @Transactional
    fun acceptsGuidedRepliesWithoutCallingModels() {
        val first = agent.chat(1003, null, "반품")
        assertTrue("주문번호" in first.message)
        val id = first.sessionId
        val items = agent.chat(1003, id, "주문번호는 C305입니다")
        assertEquals(listOf("1번", "2번"), items.quickReplies)
        val wear = agent.chat(1003, id, "2")
        assertEquals("WEAR_REQUIRED", wear.reasonCode)
        assertEquals(listOf("네", "아니요"), wear.quickReplies)
        assertEquals("TAG_REQUIRED", agent.chat(1003, id, "아니요").reasonCode)
        assertEquals("QUANTITY_REQUIRED", agent.chat(1003, id, "네").reasonCode)
        assertEquals("GIFT_RETURN", agent.chat(1003, id, "1").reasonCode)
        val turns = usage.findBySessionIdOrderById(id)
        assertEquals(6, turns.size)
        assertTrue(turns.all { it.successful && it.route == "DIRECT" && it.chatCalls == 0 && it.embeddingCalls == 0 })
    }

    @Test
    @Transactional
    fun exercisesAllBusinessTools() {
        val order = agent.chat(1001, null, "A123 주문 조회")
        assertEquals("ORDER_SUMMARY", order.reasonCode)
        val sale = agent.chat(1002, null, "B204 L 사이즈로 교환 1개 미착용 택 있음")
        assertEquals("BRAND_EXCEPTION", sale.reasonCode)
        val gift = agent.chat(1003, null, "바지만 반품하면 모자도 같이 보내야 하나요?")
        assertEquals("ORDER_REQUIRED", gift.reasonCode)
        val returned = agent.chat(1003, gift.sessionId, "C305 1개 안 입었고 택이 있어요")
        assertEquals("GIFT_RETURN", returned.reasonCode)
        assertEquals(250000, returned.result!!.remainingAmount!!.toInt())
        assertTrue(returned.sources.any { it.chunkId == "PR-001-2" })
        val pickup = agent.chat(1004, null, "D406 전체 합포장 가능한가요?")
        val grouped = agent.chat(1004, pickup.sessionId, "각 1개 미착용 택 부착")
        assertEquals(listOf(listOf(1, 2), listOf(3)), grouped.result?.pickupGroups)
        val defect = agent.chat(1005, null, "E507 지퍼 불량과 봉제 불량")
        assertEquals(4, defect.result?.missingEvidence?.size)
        val updated = agent.chat(1005, defect.sessionId, "상품 전체 사진")
        assertEquals(3, updated.result?.missingEvidence?.size)
        search.index()
        val directPolicy = agent.chat(1003, null, "교환 재고 정책")
        val turn = usage.findBySessionIdOrderById(directPolicy.sessionId).single()
        assertEquals("DIRECT", turn.route)
        assertEquals(0, turn.chatCalls)
        assertEquals(1, turn.embeddingCalls)
        val policy = agent.chat(1003, null, "C305 바지 부분 반품 후 남은 금액이 얼마면 볼캡을 회수하나요? 정책")
        assertEquals("POLICY_MATCH", policy.reasonCode)
        assertEquals(1, usage.findBySessionIdOrderById(policy.sessionId).single().embeddingCalls)
        assertTrue(policy.sources.any { it.chunkId == "PR-001-2" })
    }

    @Test
    @Transactional
    fun skipsModelForKnownInputsAndRequiresAToolForFreeText() {
        var calls = 0
        val stub = object : ChatModel {
            override fun getOptions() = ToolCallingChatOptions.builder().build()

            override fun call(prompt: Prompt): ModelResponse {
                calls++
                if (calls == 1) return MockChatModel().call(prompt)
                val invented = AssistantMessage.builder().content("재고 999개 예약 완료").build()
                return ModelResponse(listOf(Generation(invented)))
            }
        }
        val service = AgentService(store, workflow, ChatClient.create(ModelUsage.chat(stub, "stub")), "openai", "mock", usage)
        val first = service.chat(1001, null, "교환하고 싶어요")
        assertEquals("ORDER_REQUIRED", first.reasonCode)
        val id = first.sessionId
        assertEquals("SIZE_REQUIRED", service.chat(1001, id, "A123").reasonCode)
        assertEquals("WEAR_REQUIRED", service.chat(1001, id, "L로요").reasonCode)
        assertEquals("QUANTITY_REQUIRED", service.chat(1001, id, "안 입었고 택도 있어요").reasonCode)
        val result = service.chat(1001, id, "1개")
        assertEquals(5, result.result?.availableStock)
        assertEquals("ELIGIBLE", result.reasonCode)
        assertEquals(0, calls)
        val turns = usage.findBySessionIdOrderById(id)
        assertEquals(5, turns.size)
        assertTrue(turns.all { it.route == "DIRECT" && it.chatCalls == 0 })

        val change = service.chat(1001, id, "교환 말고 반품하고 싶어요")
        assertEquals(Intent.RETURN, change.intent)
        assertEquals("WEAR_REQUIRED", change.reasonCode)
        assertEquals(1, calls)
        assertEquals("TAG_REQUIRED", service.chat(1001, id, "아니요").reasonCode)
        assertEquals("QUANTITY_REQUIRED", service.chat(1001, id, "네").reasonCode)
        assertEquals(1, calls)
        val failure = assertFailsWith<ResponseStatusException> { service.chat(1001, id, "이건 어떻게 하면 좋을까요?") }
        assertEquals(503, failure.statusCode.value())
        val models = usage.findBySessionIdOrderById(id).filter { it.route == "MODEL" }
        assertEquals(listOf(true, false), models.map { it.successful })
        assertTrue(models.all { it.chatCalls == 1 })
        assertEquals(2, calls)
        assertEquals("ELIGIBLE", service.chat(1001, id, "1개").reasonCode)
        assertEquals(2, calls)
    }

    @Test
    @Transactional
    fun followsUpOnOnlyTheRequestedFact() {
        val start = agent.chat(1001, null, "A123 L 사이즈로 교환하고 싶어요 1개")
        assertEquals("WEAR_REQUIRED", start.reasonCode)
        val tag = agent.chat(1001, start.sessionId, "아니요")
        assertEquals("TAG_REQUIRED", tag.reasonCode)
        val done = agent.chat(1001, start.sessionId, "네")
        assertEquals("ELIGIBLE", done.reasonCode)
        assertEquals("INTENT_REQUIRED", agent.chat(1001, done.sessionId, "날씨 알려줘").reasonCode)
    }

    @Test
    fun continuesViaHttpAndRejectsInvalidInputs() {
        val uri = URI.create("http://127.0.0.1:$port/api/v1/agent/chat")
        HttpClient.newHttpClient().use { client ->
            fun send(json: String, expected: Int = 200): tools.jackson.databind.JsonNode {
                val request = HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                assertEquals(expected, response.statusCode(), response.body())
                if (expected == 429) {
                    assertTrue(response.headers().firstValue("Retry-After").orElseThrow().toLong() in 1L..60L)
                }
                return mapper.readTree(response.body())
            }
            val first = send("""{"message":"A123 교환하고 싶어요"}""")
            assertEquals("SIZE_REQUIRED", first["reasonCode"].asString())
            val id = first["sessionId"].asString()
            val second = send("""{"sessionId":"$id","message":"L로요. 1개 미착용 택 부착"}""")
            assertEquals("AVAILABLE", second["decision"].asString())
            assertEquals(5, second["result"]["availableStock"].asInt())
            val denied = send("""{"message":"C305 주문조회"}""")
            assertEquals("ORDER_UNKNOWN", denied["reasonCode"].asString())
            val spoof = send("""{"message":"C305 주문조회","memberId":1003}""")
            assertEquals("ORDER_UNKNOWN", spoof["reasonCode"].asString())
            val foreign = agent.chat(1003, null, "C305 주문 조회")
            send("""{"sessionId":"${foreign.sessionId}","message":"반품"}""", 404)
            send("""{"message":" "}""", 400)
            send("""{"message":"교환","sessionId":"00000000-0000-0000-0000-000000000000"}""", 404)
            val limited = send("""{"message":"교환"}""", 429)
            assertEquals("RATE_LIMIT_EXCEEDED", limited["code"].asString())
        }
    }
}

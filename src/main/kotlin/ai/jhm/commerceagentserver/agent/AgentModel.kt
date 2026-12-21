package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.usage.ModelUsage
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.model.tool.ToolCallingChatOptions
import org.springframework.ai.openai.OpenAiChatModel
import org.springframework.ai.openai.OpenAiChatOptions
import org.springframework.ai.tool.annotation.Tool
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.ai.chat.model.ChatResponse as ModelResponse

@Configuration
@Profile("local & !test")
class AgentModel {
    @Bean
    fun agentClock(@Value("\${agent.fixed-at:}") fixed: String): Clock =
        if (fixed.isBlank()) Clock.systemUTC() else Clock.fixed(Instant.parse(fixed), ZoneOffset.UTC)

    @Bean
    fun agentClient(
        @Value("\${agent.mode}") mode: String,
        @Value("\${agent.chat-model}") name: String,
        @Value("\${spring.ai.openai.api-key:}") key: String,
        @Value("\${agent.model-timeout}") timeout: Duration,
        @Value("\${policy.search.mode}") embeddings: String,
    ): ChatClient {
        val model = when (mode) {
            "mock" -> MockChatModel()
            "openai" -> {
                require(key.isNotBlank() && embeddings == "openai") { "OpenAI 모드와 API 키를 확인하세요." }
                openAiChat(name, key, timeout = timeout)
            }
            else -> error("agent.mode must be mock or openai")
        }
        return ChatClient.create(ModelUsage.chat(model, if (mode == "mock") "mock" else name))
    }
}

internal fun openAiChat(
    name: String,
    key: String,
    url: String = "https://api.openai.com/v1",
    timeout: Duration = Duration.ofSeconds(20),
): ChatModel {
    require(timeout.isPositive) { "모델 제한 시간은 양수여야 합니다." }
    val options = OpenAiChatOptions.builder()
        .apiKey(key).baseUrl(url).model(name).store(false)
        .timeout(timeout).maxRetries(0).maxCompletionTokens(300)
        .parallelToolCalls(false).build()
    return OpenAiChatModel.builder().options(options).build()
}

// 모의 모델도 실제 ChatClient의 도구 선택 및 실행 경로를 거친다.
internal class MockChatModel : ChatModel {
    override fun getOptions() = ToolCallingChatOptions.builder().build()

    override fun call(prompt: Prompt): ModelResponse {
        val previous = Intent.valueOf(prompt.systemMessage.text!!.substringBefore('\n'))
        val intent = ChatInput(prompt.userMessage.text!!).intent(previous)
        val call = AssistantMessage.ToolCall("mock-call", "function", intent.tool, "{}")
        val output = AssistantMessage.builder().content("").toolCalls(listOf(call)).build()
        return ModelResponse(listOf(Generation(output)))
    }
}

// 매 요청에 새로 생성한다. 모델에는 회원 ID와 주문 조건을 인자로 노출하지 않는다.
class CommerceTools(private val execute: (Intent) -> ChatResponse) {
    var reply: ChatResponse? = null
        private set

    private var called = false

    @Synchronized
    private fun run(intent: Intent): String {
        check(!called) { "한 요청에는 한 가지 업무만 처리할 수 있습니다." }
        called = true
        return execute(intent).also { reply = it }.reasonCode
    }

    @Tool(description = "구매 내역 자체를 묻는 경우에만 사용한다. 다른 업무의 선행 단계로 호출하지 않는다.", returnDirect = true)
    fun getOrderSummary() = run(Intent.ORDER)

    @Tool(description = "사이즈 교환 조건과 재고를 확인한다.", returnDirect = true)
    fun checkExchange() = run(Intent.EXCHANGE)

    @Tool(description = "반품 및 사은품 회수 여부를 확인한다.", returnDirect = true)
    fun checkReturn() = run(Intent.RETURN)

    @Tool(description = "반품 상품 합포장과 회수 그룹을 확인한다.", returnDirect = true)
    fun checkPickup() = run(Intent.PICKUP)

    @Tool(description = "상품 불량 증상과 검수 증빙을 확인한다.", returnDirect = true)
    fun checkDefect() = run(Intent.DEFECT)

    @Tool(description = "일반 규정 또는 정책 조항을 검색한다.", returnDirect = true)
    fun searchPolicy() = run(Intent.POLICY)

    @Tool(description = "사용자 의도가 불명확할 때 추가 질문한다.", returnDirect = true)
    fun clarify() = run(Intent.UNKNOWN)
}

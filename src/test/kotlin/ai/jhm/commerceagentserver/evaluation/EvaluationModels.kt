package ai.jhm.commerceagentserver.evaluation

import ai.jhm.commerceagentserver.agent.MockChatModel
import ai.jhm.commerceagentserver.agent.openAiChat
import ai.jhm.commerceagentserver.policy.search.MockEmbeddingModel
import ai.jhm.commerceagentserver.policy.search.openAiEmbedding
import ai.jhm.commerceagentserver.usage.ModelUsage
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.document.Document
import org.springframework.ai.embedding.EmbeddingModel
import org.springframework.ai.embedding.EmbeddingRequest
import org.springframework.ai.embedding.EmbeddingResponse
import java.util.concurrent.atomic.AtomicInteger

// 한 평가 프로세스 안에서 SDK 호출 직전에 제한한다. 색인은 배치의 입력 개수로 센다.
internal class EvaluationModels(val mode: String, private val key: String, private val followup: Boolean) {
    private val live = mode == "openai"
    val chatName = if (live) "gpt-4.1-mini" else "mock"
    val embeddingName = if (live) "text-embedding-3-small" else "mock-v1"
    val chats = AtomicInteger()
    val inputs = AtomicInteger()
    var chatReturned = false
        private set
    var embeddingTokens = 0L
        private set

    init {
        require(mode == "mock" || (live && key.isNotBlank() && System.getenv("ALLOW_PAID_EVAL") == "yes"))
    }

    fun client(): ChatClient {
        val delegate = if (live) openAiChat(chatName, key) else MockChatModel()
        val bounded = object : ChatModel by delegate {
            override fun getOptions() = delegate.options
            override fun call(prompt: Prompt): ChatResponse {
                check(chats.incrementAndGet() <= (if (followup) 9 else 30))
                chatReturned = false
                return delegate.call(prompt).also { chatReturned = true }
            }
        }
        return ChatClient.create(ModelUsage.chat(bounded, chatName))
    }

    fun embeddings(): EmbeddingModel {
        val delegate = if (live) openAiEmbedding(key) else MockEmbeddingModel()
        val bounded = object : EmbeddingModel {
            override fun dimensions() = 1536
            override fun getEmbeddingContent(document: Document) = delegate.getEmbeddingContent(document)
            override fun embed(document: Document) = embed(requireNotNull(getEmbeddingContent(document)))
            override fun call(request: EmbeddingRequest): EmbeddingResponse {
                check(inputs.addAndGet(request.instructions.size) <= (if (followup) 2 else 35))
                return delegate.call(request).also { response ->
                    if (live) embeddingTokens += response.metadata.usage.promptTokens
                }
            }
        }
        return ModelUsage.embedding(bounded, embeddingName)
    }
}

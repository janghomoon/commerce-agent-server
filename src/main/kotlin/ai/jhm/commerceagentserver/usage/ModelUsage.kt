package ai.jhm.commerceagentserver.usage

import ai.jhm.commerceagentserver.domain.agent.AgentTurnUsage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.document.Document
import org.springframework.ai.embedding.EmbeddingModel
import org.springframework.ai.embedding.EmbeddingRequest
import org.springframework.ai.embedding.EmbeddingResponse
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.http.HttpTimeoutException
import java.util.concurrent.TimeoutException

class ModelTimeoutException(cause: Throwable) : RuntimeException("모델 응답 시간 초과", cause)

private inline fun <T> modelCall(block: () -> T): T = try {
    block()
} catch (ex: RuntimeException) {
    val timedOut = generateSequence<Throwable>(ex) { it.cause }.any {
        it is SocketTimeoutException || it is HttpTimeoutException || it is TimeoutException ||
            (it is InterruptedIOException && it.message == "timeout")
    }
    if (timedOut) throw ModelTimeoutException(ex)
    throw ex
}

// 동기식 ChatClient.call() 경로에만 적용한다. 독립 실행되는 정책 색인과 검색은 집계하지 않는다.
internal object ModelUsage {
    private val current = ThreadLocal<AgentTurnUsage>()

    fun <T> measure(turn: AgentTurnUsage, block: () -> T): T {
        val start = System.nanoTime()
        current.set(turn)
        try {
            return block().also { turn.successful = true }
        } finally {
            current.remove()
            turn.durationMs = (System.nanoTime() - start) / 1_000_000
        }
    }

    fun chat(delegate: ChatModel, name: String): ChatModel = object : ChatModel by delegate {
        override fun getOptions() = delegate.options
        override fun call(prompt: Prompt): ChatResponse {
            val turn = current.get() ?: return modelCall { delegate.call(prompt) }
            turn.chatModel = name
            turn.chatCalls++
            val response = try {
                modelCall { delegate.call(prompt) }
            } catch (ex: RuntimeException) {
                turn.inputTokens = null
                turn.cachedTokens = null
                turn.outputTokens = null
                throw ex
            }
            if (turn.mode != "mock") {
                val usage = response.metadata.usage
                val measured = usage.promptTokens.takeIf { it > 0 }
                turn.inputTokens = measured?.let { turn.inputTokens?.plus(it) }
                turn.cachedTokens = measured?.let { turn.cachedTokens?.plus(usage.cacheReadInputTokens ?: 0L) }
                turn.outputTokens = measured?.let { turn.outputTokens?.plus(usage.completionTokens) }
            }
            return response
        }
    }

    fun embedding(delegate: EmbeddingModel, name: String): EmbeddingModel = object : EmbeddingModel {
        override fun dimensions() = delegate.dimensions()
        override fun embed(document: Document) = delegate.embed(document)
        override fun getEmbeddingContent(document: Document) = delegate.getEmbeddingContent(document)

        override fun call(request: EmbeddingRequest): EmbeddingResponse {
            val turn = current.get() ?: return modelCall { delegate.call(request) }
            turn.embeddingModel = name
            turn.embeddingCalls++
            val response = try {
                modelCall { delegate.call(request) }
            } catch (ex: RuntimeException) {
                turn.embeddingTokens = null
                throw ex
            }
            if (turn.mode != "mock") {
                val tokens = response.metadata.usage.promptTokens.takeIf { it > 0 }
                turn.embeddingTokens = tokens?.let { turn.embeddingTokens?.plus(it) }
            }
            return response
        }
    }
}

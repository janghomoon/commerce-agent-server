package ai.jhm.commerceagentserver.policy.search

import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.usage.ModelUsage
import org.springframework.ai.document.Document
import org.springframework.ai.document.MetadataMode
import org.springframework.ai.embedding.Embedding
import org.springframework.ai.embedding.EmbeddingModel
import org.springframework.ai.embedding.EmbeddingRequest
import org.springframework.ai.embedding.EmbeddingResponse
import org.springframework.ai.openai.OpenAiEmbeddingModel
import org.springframework.ai.openai.OpenAiEmbeddingOptions
import org.springframework.ai.vectorstore.pgvector.PgVectorStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration

private const val DIMENSIONS = 1536
private const val MODEL = "text-embedding-3-small"

@Configuration
@Profile("local & !test")
class PolicySearchConfig {
    @Bean
    fun policySearch(
        jdbc: JdbcTemplate,
        cache: PolicyCacheService,
        @Value("\${policy.search.mode}") mode: String,
        @Value("\${spring.ai.openai.api-key:}") key: String,
        @Value("\${agent.model-timeout}") timeout: Duration,
    ): PolicySearch {
        val model = when (mode) {
            "mock" -> MockEmbeddingModel()
            "openai" -> openAiEmbedding(key, timeout = timeout)
            else -> error("policy.search.mode must be mock or openai")
        }
        val name = if (mode == "mock") "mock-v1" else MODEL
        val store = PgVectorStore.builder(jdbc, ModelUsage.embedding(model, name))
            .vectorTableName("policy_vector").dimensions(DIMENSIONS).initializeSchema(false).build()
        return PolicySearch(cache::allChunks, jdbc, store, name)
    }
}

internal fun openAiEmbedding(
    key: String,
    baseUrl: String = "https://api.openai.com/v1",
    timeout: Duration = Duration.ofSeconds(20),
): OpenAiEmbeddingModel {
    require(timeout.isPositive) { "모델 제한 시간은 양수여야 합니다." }
    require(key.isNotBlank()) { "OpenAI 검색에는 OPENAI_API_KEY가 필요합니다." }
    val options = OpenAiEmbeddingOptions.builder()
        .baseUrl(baseUrl).apiKey(key).model(MODEL).dimensions(DIMENSIONS)
        .timeout(timeout).maxRetries(0).build()
    return OpenAiEmbeddingModel.builder().metadataMode(MetadataMode.NONE).options(options).build()
}

// 외부 호출 없이 한국어 검색 경로를 검증하는 문자 2-gram 빈도 벡터.
internal class MockEmbeddingModel : EmbeddingModel {
    override fun dimensions() = DIMENSIONS

    override fun embed(document: Document) = embed(requireNotNull(document.text))

    override fun call(request: EmbeddingRequest) = EmbeddingResponse(
        request.instructions.mapIndexed { index, text ->
            val vector = FloatArray(DIMENSIONS)
            val normalized = text.lowercase().filter { it.isLetterOrDigit() }
            require(normalized.isNotEmpty())
            normalized.windowed(minOf(2, normalized.length)).forEach {
                vector[Math.floorMod(it.hashCode(), DIMENSIONS)] += 1f
            }
            Embedding(vector, index)
        },
    )
}

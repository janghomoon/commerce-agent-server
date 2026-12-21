package ai.jhm.commerceagentserver.policy.search

import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.reader.PolicyChunk
import ai.jhm.commerceagentserver.privacy.ConsultationPrivacy
import org.springframework.ai.document.Document
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

data class IndexResult(val model: String, val indexed: Int, val unchanged: Int, val removed: Int)

data class PolicyHit(val score: Double, val chunk: PolicyChunk)

@Transactional(readOnly = true)
class PolicySearch(
    private val chunksProvider: () -> List<PolicyChunk>,
    private val jdbc: JdbcTemplate,
    private val store: VectorStore,
    private val model: String,
) {
    private fun candidates() = chunksProvider().filter { it.metadata.documentType in setOf("policy", "manual") }

    // 모델과 원문이 모두 일치하는 벡터만 현재 캐시의 출처와 연결한다.
    private fun fingerprint(chunk: PolicyChunk): String {
        val bytes = "$model\n${chunk.key}\n${chunk.text()}".toByteArray()
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
    }

    private fun PolicyChunk.text() = "${metadata.documentTitle}\n$title\n$content"

    @Transactional
    fun index(): IndexResult {
        jdbc.execute("LOCK TABLE policy_vector IN SHARE ROW EXCLUSIVE MODE")
        val previous = jdbc.queryForList(
            "SELECT id::text FROM policy_vector WHERE metadata->>'model' = ?",
            String::class.java,
            model,
        ).filterNotNull().toMutableSet()
        val chunks = candidates()
        val updates = chunks.mapNotNull { chunk ->
            val hash = fingerprint(chunk)
            val id = UUID.nameUUIDFromBytes(hash.toByteArray()).toString()
            if (previous.remove(id)) return@mapNotNull null
            Document(id, chunk.text(), mapOf("model" to model, "fingerprint" to hash, "key" to chunk.key))
        }
        if (updates.isNotEmpty()) store.add(updates)
        if (previous.isNotEmpty()) store.delete(previous.toList())
        return IndexResult(model, updates.size, chunks.size - updates.size, previous.size)
    }

    fun search(question: String, scope: PolicyQuery, topK: Int): List<PolicyHit> {
        val applicable = candidates().filter { scope.matches(it.metadata) }
            .groupBy { it.chunkId }.values.mapNotNull { it.singleOrNull() }
            .associateBy(::fingerprint)
        if (applicable.isEmpty()) return emptyList()
        val filter = FilterExpressionBuilder().`in`("fingerprint", applicable.keys.toList()).build()
        val request = SearchRequest.builder().query(ConsultationPrivacy.mask(question)).topK(topK).filterExpression(filter).build()
        return store.similaritySearch(request).orEmpty().mapNotNull { doc ->
            val chunk = applicable[doc.metadata["fingerprint"]] ?: return@mapNotNull null
            PolicyHit(requireNotNull(doc.score), chunk)
        }
    }
}

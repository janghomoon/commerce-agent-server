package ai.jhm.commerceagentserver.policy.search

import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.ai.vectorstore.pgvector.PgVectorStore
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "RUN_POLICY_VECTOR_TEST", matches = "true")
@ActiveProfiles("local")
@SpringBootTest(properties = ["policy.redis.enabled=false", "policy.search.mode=mock", "spring.flyway.enabled=false"])
@Transactional
class PolicySearchTest @Autowired constructor(
    cache: PolicyCacheService,
    private val jdbc: JdbcTemplate,
) {
    private var chunks = cache.allChunks()
    private val store = PgVectorStore.builder(jdbc, MockEmbeddingModel())
        .vectorTableName("policy_vector").dimensions(1536).build()
    private val search = PolicySearch({ chunks }, jdbc, store, "test-mock")
    private val scope = PolicyQuery(brand = "ALL", campaign = "ALL", asOf = LocalDate.of(2026, 12, 18))

    @Test
    fun masksQuestionBeforeVectorSearch() {
        var query = ""
        val recordingStore = object : VectorStore by store {
            override fun similaritySearch(request: SearchRequest): List<org.springframework.ai.document.Document> {
                query = request.query
                return emptyList()
            }
        }
        val service = PolicySearch({ chunks }, jdbc, recordingStore, "test-mock")
        service.search("A123 교환 정책 demo@example.org 010-1234-5678", scope, 3)
        assertEquals("[주문번호] 교환 정책 [비공개] [비공개]", query)
    }

    @Test
    fun replacesOnlyChangedTextAndRemovesMissingClauses() {
        assertEquals(IndexResult("test-mock", 21, 0, 0), search.index())
        assertEquals(IndexResult("test-mock", 0, 21, 0), search.index())
        chunks = chunks.filterNot { it.chunkId == "EX-001-3" }.map {
            if (it.chunkId == "EX-001-1") it.copy(title = "변경된 기한") else it
        }
        val exchange = scope.copy(documentId = "EX-001")
        assertEquals(listOf("EX-001-2"), search.search("사이즈 교환", exchange, 3).map { it.chunk.chunkId })
        assertEquals(IndexResult("test-mock", 1, 19, 2), search.index())
        assertEquals("변경된 기한", search.search("변경된 기한", exchange, 2).first().chunk.title)
    }

    @Test
    fun filtersByScopeAndExcludesCasesAndOverlappingVersions() {
        search.index()
        val winter = scope.copy(campaign = "WINTER26", documentId = "EX-003")
        val golf = winter.copy(brand = "GOLF_A")
        val question = "최초 1회 허용"
        assertTrue(search.search(question, winter, 3).isEmpty())
        assertTrue(search.search(question, golf.copy(campaign = "ALL"), 3).isEmpty())
        assertTrue(search.search(question, golf.copy(asOf = LocalDate.of(2027, 1, 1)), 3).isEmpty())
        assertTrue(search.search("매장 재고", scope.copy(documentId = "CS-001"), 3).isEmpty())
        assertEquals("EX-003-1", search.search(question, golf, 1).single().chunk.chunkId)
        val first = chunks.single { it.chunkId == "EX-003-1" }
        chunks = chunks + first.copy(metadata = first.metadata.copy(version = 2))
        assertTrue(search.search(question, golf, 3).none { it.chunk.chunkId == first.chunkId })
    }

    @Test
    fun retrievesExpectedSourcesInTopThree() {
        search.index()
        val questions = mapOf(
            "사이즈 교환 재고 부족" to "EX-001-3",
            "부분 반품 후 남은 금액이 얼마면 볼캡을 회수하나요?" to "PR-001-2",
            "판매자가 다르면 합포장 가능한가요?" to "LG-002-1",
            "지퍼가 저절로 내려가요" to "QA-001-1",
        )
        questions.forEach { (question, expected) ->
            val hits = search.search(question, scope.copy(campaign = "CAP30"), 3)
            assertTrue(hits.any { it.chunk.chunkId == expected && it.chunk.metadata.page > 0 }, question)
        }
    }
}

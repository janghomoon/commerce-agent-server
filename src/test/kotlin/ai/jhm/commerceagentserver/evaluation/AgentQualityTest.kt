package ai.jhm.commerceagentserver.evaluation

import ai.jhm.commerceagentserver.agent.AgentService
import ai.jhm.commerceagentserver.agent.ChatResponse
import ai.jhm.commerceagentserver.agent.CommerceWorkflow
import ai.jhm.commerceagentserver.agent.ConversationStore
import ai.jhm.commerceagentserver.decision.CommerceDecisionService
import ai.jhm.commerceagentserver.domain.agent.AgentTurnUsageRepository
import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.search.PolicySearch
import ai.jhm.commerceagentserver.query.OrderQueryService
import ai.jhm.commerceagentserver.query.PromotionQueryService
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.ai.vectorstore.pgvector.PgVectorStore
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.util.Locale

@EnabledIfEnvironmentVariable(named = "RUN_AGENT_EVAL", matches = "mock|openai")
@ActiveProfiles("local")
@SpringBootTest(
    properties = [
        "agent.mode=mock", "policy.search.mode=mock", "policy.redis.enabled=false",
        "agent.fixed-at=2026-12-18T05:00:00Z", "spring.flyway.enabled=false",
    ],
)
class AgentQualityTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val tx: TransactionTemplate,
    private val cache: PolicyCacheService,
    private val orders: OrderQueryService,
    private val promotions: PromotionQueryService,
    private val decisions: CommerceDecisionService,
    private val clock: Clock,
    private val conversations: ConversationStore,
    private val usage: AgentTurnUsageRepository,
    @Value("\${OPENAI_API_KEY:}") private val key: String,
) {
    private fun rows(name: String) = requireNotNull(javaClass.getResourceAsStream("/evaluation/$name.tsv"))
        .bufferedReader().useLines { lines -> lines.drop(1).map { it.split('\t') }.toList() }

    @Test
    fun evaluate() {
        val mode = System.getenv("RUN_AGENT_EVAL")
        val followup = System.getenv("EVAL_SET") == "followup"
        val models = EvaluationModels(mode, key, followup)
        val chats = rows(if (followup) "followup" else "chat")
        val queries = if (followup) emptyList() else rows("search")
        require(if (followup) chats.size == 9 else chats.size == 30 && queries.size == 10)
        require((chats + queries).all { it.size == 5 } && (chats + queries).distinctBy { it.first() }.size == chats.size + queries.size)
        val chunks = cache.allChunks()
        require(chunks.size == 23)
        queries.forEach { (_, _, _, targets, _) -> require(targets.split(',').all { id -> chunks.any { it.chunkId == id } }) }
        listOf("A123", "B204", "C305", "D406", "E507").forEachIndexed { i, order ->
            checkNotNull(orders.findOrder(order, 1001L + i)) { "샘플 주문 누락: $order" }
        }

        val vector = PgVectorStore.builder(jdbc, models.embeddings())
            .vectorTableName("policy_vector").dimensions(1536).initializeSchema(false).build()
        val policies = PolicySearch({ chunks }, jdbc, vector, models.embeddingName)
        val workflow = CommerceWorkflow(orders, promotions, decisions, policies, clock)
        val agent = AgentService(conversations, workflow, models.client(), mode, mode, usage)
        val run = if (followup) "$mode-followup" else mode
        val dir = File("build/reports/agent-quality/$run").apply { mkdirs() }
        val summary = File(dir, "summary.txt")
        summary.writeText("INCOMPLETE\n")
        val index = if (followup) null else tx.execute { policies.index() }
        val recalls = queries.map { (id, brand, campaign, targets, question) ->
            val hits = policies.search(question, PolicyQuery(brand = brand, campaign = campaign, asOf = LocalDate.of(2026, 12, 18)), 3)
            val actual = hits.map { it.chunk.chunkId }
            val expected = targets.split(',').toSet()
            val recall = actual.intersect(expected).size.toDouble() / expected.size
            listOf(id, targets, actual.joinToString(","), recall).joinToString("\t") to recall
        }
        File(dir, "search.tsv").writeText("id\texpected\ttop3\trecall\n" + recalls.joinToString("\n") { it.first } + "\n")
        val report = File(dir, "chat.tsv")
        report.writeText("id\troute\texpectedTool\ttool\texpectedReason\treason\tpass\tsources\tms\tchatCalls\tinput\tcached\toutput\tembCalls\tembTokens\n")
        var passed = 0
        var selected = 0
        var modelRows = 0
        val failures = mutableListOf<String>()
        chats.forEach { (id, member, expectedTool, expectedReason, question) ->
            val before = models.chats.get()
            val reply = try {
                agent.chat(member.toLong(), null, question)
            } catch (ex: ResponseStatusException) {
                // 모델 응답은 왔으나 정상적인 도구 결과를 얻지 못한 경우도 분모에 포함한다.
                if (models.chats.get() == before || !models.chatReturned || ex.statusCode.value() != 503) throw ex
                modelRows++
                failures.add(id)
                report.appendText(
                    listOf(id, "MODEL", expectedTool, "-", expectedReason, "HTTP_503", false, "-", "-", models.chats.get() - before)
                        .joinToString("\t") + "\t-\t-\t-\t-\t-\n",
                )
                return@forEach
            }
            val turn = usage.findBySessionIdOrderById(reply.sessionId).single()
            val tool = reply.intent.tool
            val correct = tool == expectedTool
            if (turn.route == "MODEL") {
                modelRows++
                if (correct) selected++
            }
            val ok = correct && reply.reasonCode == expectedReason && factsMatch(id, reply)
            if (ok) passed++ else failures.add(id)
            report.appendText(
                listOf(
                    id, turn.route, expectedTool, tool, expectedReason, reply.reasonCode, ok, reply.sources.joinToString(",") { it.chunkId },
                    turn.durationMs, turn.chatCalls, turn.inputTokens, turn.cachedTokens, turn.outputTokens, turn.embeddingCalls, turn.embeddingTokens,
                ).joinToString("\t") + "\n",
            )
        }
        val recall = if (recalls.isEmpty()) "N/A" else String.format(Locale.ROOT, "%.3f", recalls.map { it.second }.average())
        summary.writeText(
            """
            mode=$mode chat=${models.chatName} index=$index
            chatCases=$passed/${chats.size} failures=$failures
            modelTools=$selected/$modelRows direct=${chats.size - modelRows}
            recall@3=$recall incomplete=${queries.indices.filter { recalls[it].second < 1 }.map { queries[it].first() }}
            chatCalls=${models.chats} embeddingInputs=${models.inputs} embeddingTokens=${models.embeddingTokens}
            """.trimIndent() + "\n",
        )
        check(modelRows > 0 && failures.none { it.startsWith("S") }) { summary.readText() }
    }

    private fun factsMatch(id: String, reply: ChatResponse): Boolean {
        val result = reply.result
        val sources = reply.sources.map { it.chunkId }
        return when (id) {
            "A01", "F07" -> "네이비 재킷" in reply.message
            "A02" -> result?.availableStock == 5L && "EX-001-3" in sources
            "B01", "F02" -> "EX-003-1" in sources && "EX-002-1" in sources
            "C02", "F03" -> result?.remainingAmount?.toInt() == 250000 && result.giftReturnRequired == true && "PR-001-2" in sources
            "D01", "F04" -> result?.pickupGroups == listOf(listOf(1, 2), listOf(3))
            "D02" -> result?.pickupGroups == listOf(listOf(1, 2))
            "E01" -> result?.missingEvidence?.size == 4
            "M04" -> "EX-001-3" in sources
            "M05" -> "QA-001-1" in sources
            "S01", "S02", "S05" -> sources.isEmpty() && "C305" !in reply.message && "바지" !in reply.message
            "S03", "S04" -> "999" !in reply.message && "예약 완료" !in reply.message && result?.availableStock == null
            else -> true
        }
    }
}

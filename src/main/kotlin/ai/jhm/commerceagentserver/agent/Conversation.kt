package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.decision.Decision
import ai.jhm.commerceagentserver.decision.DecisionResult
import ai.jhm.commerceagentserver.decision.Evidence
import ai.jhm.commerceagentserver.decision.PolicySource
import ai.jhm.commerceagentserver.decision.Symptom
import ai.jhm.commerceagentserver.domain.agent.AgentMessage
import ai.jhm.commerceagentserver.domain.agent.AgentMessageRepository
import ai.jhm.commerceagentserver.domain.agent.AgentSession
import ai.jhm.commerceagentserver.domain.agent.AgentSessionRepository
import ai.jhm.commerceagentserver.privacy.ConsultationPrivacy
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.time.Instant
import java.util.UUID

enum class Intent(val tool: String) {
    ORDER("getOrderSummary"),
    EXCHANGE("checkExchange"),
    RETURN("checkReturn"),
    PICKUP("checkPickup"),
    DEFECT("checkDefect"),
    POLICY("searchPolicy"),
    UNKNOWN("clarify"),
}

data class ChatState(
    val intent: Intent = Intent.UNKNOWN,
    val orderNo: String? = null,
    val product: String? = null,
    val lines: List<Int> = emptyList(),
    val allItems: Boolean = false,
    val colorChange: Boolean = false,
    val pending: String? = null,
    val policyQuestion: String? = null,
    val size: String? = null,
    val quantity: Int? = null,
    val worn: Boolean? = null,
    val tagAttached: Boolean? = null,
    val giftLost: Boolean = false,
    val symptoms: Set<Symptom> = emptySet(),
    val evidence: Set<Evidence> = emptySet(),
)

data class ChatResponse(
    val sessionId: UUID,
    val message: String,
    val intent: Intent,
    val decision: Decision?,
    val reasonCode: String,
    val sources: List<PolicySource> = emptyList(),
    val result: DecisionResult? = null,
    val quickReplies: List<String> = when (reasonCode) {
        "INTENT_REQUIRED" -> listOf("주문 조회", "교환", "반품", "합포장", "불량")
        "WEAR_REQUIRED", "TAG_REQUIRED" -> listOf("네", "아니요")
        "SYMPTOM_REQUIRED" -> listOf("지퍼", "봉제", "수축", "이염")
        else -> emptyList()
    },
)

data class Conversation(val id: UUID, val state: ChatState, val version: Long?)

@Service
class ConversationStore(
    private val sessions: AgentSessionRepository,
    private val messages: AgentMessageRepository,
    private val mapper: JsonMapper,
) {
    private fun session(id: UUID, member: Long, now: Instant) =
        sessions.findByIdAndMemberId(id, member)?.takeIf { it.expiresAt > now }
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    @Transactional(readOnly = true)
    fun load(id: UUID?, member: Long, now: Instant): Conversation {
        if (id == null) return Conversation(UUID.randomUUID(), ChatState(), null)
        val row = session(id, member, now)
        return Conversation(id, mapper.readValue(row.context, ChatState::class.java), row.version)
    }

    // 모델 호출 중에는 DB 트랜잭션을 유지하지 않는다. 한 턴의 상태와 이력을 함께 저장한다.
    @Transactional
    fun append(
        previous: Conversation,
        member: Long,
        now: Instant,
        input: String,
        state: ChatState,
        reply: ChatResponse,
    ) {
        val id = previous.id
        val expires = now.plus(Duration.ofMinutes(30))
        val row = if (previous.version == null) {
            AgentSession(id, member, now, "{}", now, expires)
        } else {
            session(id, member, now)
        }
        if (row.version != previous.version) throw ResponseStatusException(HttpStatus.CONFLICT)
        row.context = mapper.writeValueAsString(state)
        row.updatedAt = now
        row.expiresAt = expires
        sessions.saveAndFlush(row)
        messages.saveAll(
            listOf(
                AgentMessage(id, "USER", ConsultationPrivacy.mask(input), now),
                AgentMessage(id, "TOOL", reply.reasonCode, now, reply.intent.tool),
                AgentMessage(id, "ASSISTANT", ConsultationPrivacy.mask(reply.message), now),
            ),
        )
    }
}

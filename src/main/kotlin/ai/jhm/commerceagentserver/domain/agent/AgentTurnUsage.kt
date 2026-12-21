package ai.jhm.commerceagentserver.domain.agent

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Entity
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

@Entity
class AgentTurnUsage(
    val sessionId: UUID,
    val route: String,
    val mode: String,
    val createdAt: Instant = Instant.now(),
    var successful: Boolean = false,
    var durationMs: Long = 0,
    var chatModel: String? = null,
    var chatCalls: Int = 0,
    var inputTokens: Long? = 0,
    var cachedTokens: Long? = 0,
    var outputTokens: Long? = 0,
    var embeddingModel: String? = null,
    var embeddingCalls: Int = 0,
    var embeddingTokens: Long? = 0,
) : IdentityEntity()

interface AgentTurnUsageRepository : JpaRepository<AgentTurnUsage, Long> {
    fun findBySessionIdOrderById(sessionId: UUID): List<AgentTurnUsage>
}

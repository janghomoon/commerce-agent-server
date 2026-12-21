package ai.jhm.commerceagentserver.domain.agent

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Version
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

@Entity
class AgentSession(
    @Id val id: UUID,
    val memberId: Long,
    val createdAt: Instant,
    @JdbcTypeCode(SqlTypes.JSON)
    var context: String,
    var updatedAt: Instant,
    var expiresAt: Instant,
    @Version var version: Long? = null,
)

@Entity
class AgentMessage(
    val sessionId: UUID,
    val role: String,
    @Column(columnDefinition = "text")
    val content: String,
    val createdAt: Instant,
    val toolName: String? = null,
) : IdentityEntity()

interface AgentSessionRepository : JpaRepository<AgentSession, UUID> {
    fun findByIdAndMemberId(id: UUID, memberId: Long): AgentSession?
}

interface AgentMessageRepository : JpaRepository<AgentMessage, Long> {
    fun findTop12BySessionIdOrderByIdDesc(sessionId: UUID): List<AgentMessage>
}

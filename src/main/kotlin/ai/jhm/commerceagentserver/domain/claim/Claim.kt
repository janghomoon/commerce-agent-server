package ai.jhm.commerceagentserver.domain.claim

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.order.Order
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.Instant

@Entity
@Table(
    name = "claim",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["order_id", "id"]),
    ],
)
class Claim(
    @Column(name = "claim_no", nullable = false, length = 50, unique = true)
    val claimNo: String,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    val order: Order,
    @Enumerated(EnumType.STRING)
    @Column(name = "claim_type", nullable = false, length = 20)
    val claimType: ClaimType,
    @Column(name = "status", nullable = false, length = 30)
    val status: String,
    @Column(name = "reason_code", nullable = false, length = 60)
    val reasonCode: String,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
    @Column(name = "completed_at")
    val completedAt: Instant? = null,
) : IdentityEntity()

enum class ClaimType {
    CANCEL,
    RETURN,
    EXCHANGE,
}

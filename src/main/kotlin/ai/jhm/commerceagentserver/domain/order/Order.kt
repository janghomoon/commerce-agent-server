package ai.jhm.commerceagentserver.domain.order

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.math.BigDecimal
import java.time.Instant

@Entity(name = "CommerceOrder")
@Table(name = "orders")
class Order(
    @Column(name = "order_no", nullable = false, length = 50, unique = true)
    val orderNo: String,
    @Column(name = "member_id", nullable = false)
    val memberId: Long,
    @Column(name = "order_status", nullable = false, length = 30)
    val orderStatus: String,
    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    val totalAmount: BigDecimal,
    @Column(name = "ordered_at", nullable = false)
    val orderedAt: Instant,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
) : IdentityEntity()

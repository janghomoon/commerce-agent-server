package ai.jhm.commerceagentserver.domain.claim

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.order.OrderItem
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.PrePersist
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.math.BigDecimal

@Entity
@Table(
    name = "claim_item",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["claim_id", "order_item_id"]),
    ],
)
class ClaimItem(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false)
    val claim: Claim,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_item_id", nullable = false)
    val orderItem: OrderItem,
    @Column(name = "quantity", nullable = false)
    val quantity: Int,
    @Column(name = "allocated_amount", nullable = false, precision = 15, scale = 2)
    val allocatedAmount: BigDecimal,
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exchange_option_id")
    val exchangeOption: ProductOption? = null,
) : IdentityEntity() {
    // 두 부모의 PK로 지연 조회하고, 공통 order_id는 한 번만 기록한다.
    // V1의 두 복합 외래 키가 각각 (order_id, id)를 검증한다.
    @Column(name = "order_id", nullable = false, updatable = false)
    var orderId: Long? = null
        protected set

    @PrePersist
    protected fun assignOrderId() {
        val id = requireNotNull(claim.order.id) { "클레임의 원주문을 먼저 저장해야 합니다." }
        require(id == orderItem.order.id) { "클레임과 주문 상품의 원주문이 다릅니다." }
        orderId = id
    }
}

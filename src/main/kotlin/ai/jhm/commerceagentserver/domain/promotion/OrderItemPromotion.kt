package ai.jhm.commerceagentserver.domain.promotion

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.order.OrderItem
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Entity
@Table(
    name = "order_item_promotion",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["order_item_id", "promotion_id"]),
    ],
)
class OrderItemPromotion(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_item_id", nullable = false)
    val orderItem: OrderItem,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "promotion_id", nullable = false)
    val promotion: Promotion,
) : IdentityEntity()

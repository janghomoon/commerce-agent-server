package ai.jhm.commerceagentserver.domain.promotion

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.order.Order
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.Instant

@Entity
@Table(
    name = "order_gift",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["order_id", "promotion_id", "gift_option_id"]),
    ],
)
class OrderGift(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    val order: Order,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "promotion_id", nullable = false)
    val promotion: Promotion,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gift_option_id", nullable = false)
    val giftOption: ProductOption,
    @Column(name = "issued_at", nullable = false)
    val issuedAt: Instant,
    @Column(name = "recovered_at")
    val recoveredAt: Instant? = null,
) : IdentityEntity()

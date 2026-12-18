package ai.jhm.commerceagentserver.domain.order

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.catalog.Brand
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.catalog.Seller
import ai.jhm.commerceagentserver.domain.inventory.Warehouse
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.math.BigDecimal
import java.time.Instant

@Entity
@Table(
    name = "order_item",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["order_id", "line_no"]),
        UniqueConstraint(columnNames = ["order_id", "id"]),
    ],
)
class OrderItem(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    val order: Order,
    @Column(name = "line_no", nullable = false)
    val lineNo: Int,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_option_id", nullable = false)
    val productOption: ProductOption,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "brand_id", nullable = false)
    val brand: Brand,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    val seller: Seller,
    @Column(name = "quantity", nullable = false)
    val quantity: Int,
    @Column(name = "payment_amount", nullable = false, precision = 15, scale = 2)
    val paymentAmount: BigDecimal,
    @Column(name = "delivery_status", nullable = false, length = 30)
    val deliveryStatus: String,
    @Column(name = "delivered_at")
    val deliveredAt: Instant? = null,
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "return_warehouse_id")
    val returnWarehouse: Warehouse? = null,
    @Column(name = "pickup_method", length = 30)
    val pickupMethod: String? = null,
) : IdentityEntity()

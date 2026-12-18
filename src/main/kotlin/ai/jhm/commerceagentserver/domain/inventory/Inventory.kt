package ai.jhm.commerceagentserver.domain.inventory

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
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
    name = "inventory",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["product_option_id", "warehouse_id"]),
    ],
)
class Inventory(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_option_id", nullable = false)
    val productOption: ProductOption,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    val warehouse: Warehouse,
    @Column(name = "on_hand_quantity", nullable = false)
    val onHandQuantity: Int,
    @Column(name = "reserved_quantity", nullable = false)
    val reservedQuantity: Int = 0,
    @Column(name = "updated_at", nullable = false)
    val updatedAt: Instant = Instant.now(),
) : IdentityEntity()

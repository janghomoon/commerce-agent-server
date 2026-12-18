package ai.jhm.commerceagentserver.domain.catalog

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Entity
@Table(
    name = "product_option",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["product_id", "color_code", "size_code"]),
    ],
)
class ProductOption(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    val product: Product,
    @Column(name = "sku", nullable = false, length = 80, unique = true)
    val sku: String,
    @Column(name = "color_code", nullable = false, length = 50)
    val colorCode: String,
    @Column(name = "size_code", nullable = false, length = 50)
    val sizeCode: String,
) : IdentityEntity()

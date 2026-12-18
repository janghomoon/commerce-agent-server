package ai.jhm.commerceagentserver.domain.catalog

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.math.BigDecimal
import java.time.Instant

@Entity
@Table(name = "product")
class Product(
    @Column(name = "product_code", nullable = false, length = 50, unique = true)
    val productCode: String,
    @Column(name = "product_name", nullable = false, length = 200)
    val productName: String,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "brand_id", nullable = false)
    val brand: Brand,
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    val seller: Seller,
    @Column(name = "price", nullable = false, precision = 15, scale = 2)
    val price: BigDecimal,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
) : IdentityEntity()

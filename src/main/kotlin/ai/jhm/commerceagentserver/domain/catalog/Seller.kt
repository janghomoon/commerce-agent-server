package ai.jhm.commerceagentserver.domain.catalog

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Table

@Entity
@Table(name = "seller")
class Seller(
    @Column(name = "seller_code", nullable = false, length = 50, unique = true)
    val sellerCode: String,
    @Column(name = "seller_name", nullable = false, length = 150)
    val sellerName: String,
    @Enumerated(EnumType.STRING)
    @Column(name = "seller_type", nullable = false, length = 20)
    val sellerType: SellerType,
) : IdentityEntity()

enum class SellerType {
    DIRECT,
    PARTNER,
}

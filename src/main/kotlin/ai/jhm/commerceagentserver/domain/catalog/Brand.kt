package ai.jhm.commerceagentserver.domain.catalog

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table

@Entity
@Table(name = "brand")
class Brand(
    @Column(name = "brand_code", nullable = false, length = 50, unique = true)
    val brandCode: String,
    @Column(name = "brand_name", nullable = false, length = 150)
    val brandName: String,
) : IdentityEntity()

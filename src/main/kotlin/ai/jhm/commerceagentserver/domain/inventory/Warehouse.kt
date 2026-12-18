package ai.jhm.commerceagentserver.domain.inventory

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table

@Entity
@Table(name = "warehouse")
class Warehouse(
    @Column(name = "warehouse_code", nullable = false, length = 50, unique = true)
    val warehouseCode: String,
    @Column(name = "warehouse_name", nullable = false, length = 150)
    val warehouseName: String,
) : IdentityEntity()

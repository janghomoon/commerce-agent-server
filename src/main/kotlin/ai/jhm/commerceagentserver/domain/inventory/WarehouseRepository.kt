package ai.jhm.commerceagentserver.domain.inventory

import org.springframework.data.jpa.repository.JpaRepository

interface WarehouseRepository : JpaRepository<Warehouse, Long> {
    fun findByWarehouseCode(warehouseCode: String): Warehouse?
}

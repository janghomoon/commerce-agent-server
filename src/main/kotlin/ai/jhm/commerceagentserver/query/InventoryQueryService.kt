package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.catalog.ProductOptionRepository
import ai.jhm.commerceagentserver.domain.inventory.InventoryRepository
import ai.jhm.commerceagentserver.domain.inventory.Warehouse
import ai.jhm.commerceagentserver.query.dto.InventoryDto
import ai.jhm.commerceagentserver.query.dto.WarehouseDto
import ai.jhm.commerceagentserver.query.dto.WarehouseStockDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class InventoryQueryService(
    private val options: ProductOptionRepository,
    private val inventory: InventoryRepository,
) {
    fun findBySku(sku: String): InventoryDto? = findBySkus(listOf(sku))[sku]

    fun findBySkus(skus: Collection<String>): Map<String, InventoryDto> {
        if (skus.isEmpty()) return emptyMap()
        val known = options.findAllBySkuIn(skus.distinct())
        if (known.isEmpty()) return emptyMap()
        val stocks = inventory.findAllByProductOptionIdIn(known.map { checkNotNull(it.id) })
            .groupBy { it.productOption.sku }
        return known.associate { option ->
            val warehouses = stocks[option.sku].orEmpty().sortedBy { it.warehouse.warehouseCode }.map {
                WarehouseStockDto(it.warehouse.toDto(), it.onHandQuantity, it.reservedQuantity, it.updatedAt)
            }
            option.sku to InventoryDto(option.sku, warehouses)
        }
    }
}

internal fun Warehouse.toDto() = WarehouseDto(warehouseCode, warehouseName)

package ai.jhm.commerceagentserver.query.dto

import java.math.BigDecimal
import java.time.Instant

data class ProductDto(
    val productCode: String,
    val productName: String,
    val brandCode: String,
    val sellerCode: String,
    val price: BigDecimal,
)

data class ProductOptionDto(
    val productCode: String,
    val productName: String,
    val sku: String,
    val colorCode: String,
    val sizeCode: String,
)

data class WarehouseDto(val warehouseCode: String, val warehouseName: String)

data class WarehouseStockDto(
    val warehouse: WarehouseDto,
    val onHandQuantity: Int,
    val reservedQuantity: Int,
    val updatedAt: Instant,
) {
    val availableQuantity: Int get() = onHandQuantity - reservedQuantity
}

data class InventoryDto(val sku: String, val stocks: List<WarehouseStockDto>) {
    // 재고 행이 없으면 미확인이다. 전량 예약된 재고의 가용 수량은 0이다.
    val availableQuantity: Long? = stocks.takeIf { it.isNotEmpty() }?.sumOf { it.availableQuantity.toLong() }
}

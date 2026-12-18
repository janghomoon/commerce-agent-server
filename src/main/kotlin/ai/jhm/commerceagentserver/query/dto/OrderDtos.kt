package ai.jhm.commerceagentserver.query.dto

import ai.jhm.commerceagentserver.domain.catalog.SellerType
import java.math.BigDecimal
import java.time.Instant

data class OrderDto(
    val orderNo: String,
    val orderStatus: String,
    val totalAmount: BigDecimal,
    val orderedAt: Instant,
    val items: List<OrderItemDto>,
)

data class OrderItemDto(
    val lineNo: Int,
    val option: ProductOptionDto,
    val brandCode: String,
    val sellerCode: String,
    val sellerType: SellerType,
    val quantity: Int,
    val paymentAmount: BigDecimal,
    val deliveryStatus: String,
    val deliveredAt: Instant?,
    val returnWarehouse: WarehouseDto?,
    val pickupMethod: String?,
)

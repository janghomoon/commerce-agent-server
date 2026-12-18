package ai.jhm.commerceagentserver.query.dto

import java.time.Instant

data class OrderPromotionsDto(val applications: List<ItemPromotionDto>, val gifts: List<OrderGiftDto>)

data class ItemPromotionDto(val lineNo: Int, val campaignCode: String, val promotionName: String)

data class OrderGiftDto(
    val campaignCode: String,
    val option: ProductOptionDto,
    val issuedAt: Instant,
    val recoveredAt: Instant?,
)

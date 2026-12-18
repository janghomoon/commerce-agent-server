package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.order.OrderRepository
import ai.jhm.commerceagentserver.domain.promotion.OrderGiftRepository
import ai.jhm.commerceagentserver.domain.promotion.OrderItemPromotionRepository
import ai.jhm.commerceagentserver.query.dto.ItemPromotionDto
import ai.jhm.commerceagentserver.query.dto.OrderGiftDto
import ai.jhm.commerceagentserver.query.dto.OrderPromotionsDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class PromotionQueryService(
    private val orders: OrderRepository,
    private val promotions: OrderItemPromotionRepository,
    private val gifts: OrderGiftRepository,
) {
    fun findByOrder(orderNo: String, memberId: Long): OrderPromotionsDto? {
        val order = orders.findByOrderNoAndMemberId(orderNo, memberId) ?: return null
        val orderId = checkNotNull(order.id)
        val applications = promotions.findAllByOrderItemOrderId(orderId).map {
            ItemPromotionDto(it.orderItem.lineNo, it.promotion.campaignCode, it.promotion.promotionName)
        }.sortedWith(compareBy({ it.lineNo }, { it.campaignCode }))
        val history = gifts.findAllByOrderIdOrderByIssuedAtAscIdAsc(orderId).map {
            OrderGiftDto(it.promotion.campaignCode, it.giftOption.toDto(), it.issuedAt, it.recoveredAt)
        }
        return OrderPromotionsDto(applications, history)
    }
}

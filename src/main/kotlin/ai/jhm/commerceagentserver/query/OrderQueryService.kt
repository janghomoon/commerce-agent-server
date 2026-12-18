package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.order.OrderItemRepository
import ai.jhm.commerceagentserver.domain.order.OrderRepository
import ai.jhm.commerceagentserver.query.dto.OrderDto
import ai.jhm.commerceagentserver.query.dto.OrderItemDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class OrderQueryService(
    private val orders: OrderRepository,
    private val items: OrderItemRepository,
) {
    fun findOrder(orderNo: String, memberId: Long): OrderDto? {
        val order = orders.findByOrderNoAndMemberId(orderNo, memberId) ?: return null
        val lines = items.findAllByOrderIdOrderByLineNo(checkNotNull(order.id)).map {
            OrderItemDto(
                lineNo = it.lineNo,
                option = it.productOption.toDto(),
                brandCode = it.brand.brandCode,
                sellerCode = it.seller.sellerCode,
                sellerType = it.seller.sellerType,
                quantity = it.quantity,
                paymentAmount = it.paymentAmount,
                deliveryStatus = it.deliveryStatus,
                deliveredAt = it.deliveredAt,
                returnWarehouse = it.returnWarehouse?.toDto(),
                pickupMethod = it.pickupMethod,
            )
        }
        return OrderDto(order.orderNo, order.orderStatus, order.totalAmount, order.orderedAt, lines)
    }
}

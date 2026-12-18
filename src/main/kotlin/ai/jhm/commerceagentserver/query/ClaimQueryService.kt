package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.claim.ClaimItemRepository
import ai.jhm.commerceagentserver.domain.claim.ClaimRepository
import ai.jhm.commerceagentserver.domain.order.OrderRepository
import ai.jhm.commerceagentserver.query.dto.ClaimDto
import ai.jhm.commerceagentserver.query.dto.ClaimItemDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ClaimQueryService(
    private val orders: OrderRepository,
    private val claims: ClaimRepository,
    private val items: ClaimItemRepository,
) {
    fun findHistory(orderNo: String, memberId: Long): List<ClaimDto>? {
        val order = orders.findByOrderNoAndMemberId(orderNo, memberId) ?: return null
        val orderId = checkNotNull(order.id)
        val history = claims.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)
        if (history.isEmpty()) return emptyList()
        val lines = items.findAllByOrderIdOrderById(orderId).groupBy { it.claim.claimNo }
        return history.map { claim ->
            ClaimDto(
                claimNo = claim.claimNo,
                claimType = claim.claimType,
                status = claim.status,
                reasonCode = claim.reasonCode,
                createdAt = claim.createdAt,
                completedAt = claim.completedAt,
                items = lines[claim.claimNo].orEmpty().map {
                    ClaimItemDto(it.orderItem.lineNo, it.quantity, it.allocatedAmount, it.exchangeOption?.sku)
                },
            )
        }
    }
}

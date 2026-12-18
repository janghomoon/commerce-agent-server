package ai.jhm.commerceagentserver.decision

import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.query.dto.ClaimDto
import ai.jhm.commerceagentserver.query.dto.ClaimItemDto
import ai.jhm.commerceagentserver.query.dto.OrderDto
import ai.jhm.commerceagentserver.query.dto.OrderItemDto
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class ClaimLine(val type: ClaimType, val completed: Boolean, val item: ClaimItemDto)

internal fun claimLines(history: List<ClaimDto>): Map<Int, List<ClaimLine>> = history.flatMap { claim ->
    val completed = when (claim.status) {
        "COMPLETED" -> true
        "REQUESTED", "PENDING", "APPROVED", "IN_PROGRESS" -> false
        "REJECTED", "WITHDRAWN", "CANCELLED", "CANCELED" -> return@flatMap emptyList()
        else -> throw MissingFact(ReasonCode.HISTORY_UNKNOWN)
    }
    if (claim.items.isEmpty()) throw MissingFact(ReasonCode.HISTORY_UNKNOWN)
    claim.items.map { ClaimLine(claim.claimType, completed, it) }
}.groupBy { it.item.lineNo }

internal data class OrderAssessment(
    val order: OrderDto,
    val requestDate: LocalDate,
    val policy: PolicyChecks,
    val history: Map<Int, List<ClaimLine>>,
) {
    val orderDate = order.orderedAt.seoulDate()

    fun validate(item: OrderItemDto, request: ItemRequest, exchange: Boolean): ReasonCode? {
        val delivered = item.deliveredAt?.seoulDate() ?: return ReasonCode.DELIVERY_UNKNOWN
        if (item.deliveryStatus != "DELIVERED" || delivered < orderDate || delivered > requestDate) {
            return ReasonCode.DELIVERY_UNKNOWN
        }
        val days = if (exchange) {
            policy.value(orderDate, "EX-001-1", "EXCHANGE_WINDOW", RuleUnit.DAYS)
        } else {
            policy.value(orderDate, "RT-001-1", "RETURN_WINDOW", RuleUnit.DAYS)
        }
        if (ChronoUnit.DAYS.between(delivered, requestDate).toBigDecimal() > days) return ReasonCode.PERIOD_EXPIRED
        if (request.worn == true) return ReasonCode.WORN
        if (request.tagAttached == false) return ReasonCode.TAG_REMOVED
        if (request.worn == null) return ReasonCode.WEAR_REQUIRED
        if (request.tagAttached == null) return ReasonCode.TAG_REQUIRED
        val quantity = request.quantity?.takeIf { it > 0 } ?: return ReasonCode.QUANTITY_REQUIRED
        val lines = history[item.lineNo].orEmpty()
        if (lines.any { !it.completed && (exchange || it.type != ClaimType.RETURN) }) return ReasonCode.CLAIM_PENDING
        val used = lines.filter { it.type != ClaimType.EXCHANGE }.sumOf { it.item.quantity.toLong() }
        if (used > item.quantity) return ReasonCode.HISTORY_UNKNOWN
        if (quantity > item.quantity - used) return ReasonCode.QUANTITY_EXCEEDED
        return null
    }
}

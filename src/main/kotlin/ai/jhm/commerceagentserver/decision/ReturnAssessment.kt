package ai.jhm.commerceagentserver.decision

import ai.jhm.commerceagentserver.domain.catalog.SellerType
import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.query.dto.OrderItemDto
import ai.jhm.commerceagentserver.query.dto.OrderPromotionsDto
import java.math.BigDecimal

internal fun OrderAssessment.assessGift(
    selected: Map<OrderItemDto, Int>,
    promotions: OrderPromotionsDto,
    giftLost: Boolean,
): DecisionResult {
    val eligible = promotions.applications.filter { it.campaignCode == "CAP30" }.map { it.lineNo }.toSet()
    val gifts = promotions.gifts.filter { it.campaignCode == "CAP30" }
    if (eligible.isEmpty() && gifts.isNotEmpty()) return DecisionResult(ReasonCode.PROMOTION_UNKNOWN)
    if (selected.keys.none { it.lineNo in eligible }) return DecisionResult(ReasonCode.ELIGIBLE)
    policy.cite(orderDate, "PR-001-1", "PR-001-2", "PR-001-3", campaign = "CAP30")
    val minimum = policy.value(orderDate, "PR-001-2", "GIFT_RETENTION_AMOUNT", RuleUnit.KRW)
    val issueMinimum = policy.value(orderDate, "PR-001-1", "GIFT_MIN_AMOUNT", RuleUnit.KRW)
    if (minimum.compareTo(issueMinimum) != 0) return DecisionResult(ReasonCode.POLICY_UNKNOWN)
    val lines = order.items.filter { it.lineNo in eligible }
    if (lines.size != eligible.size) return DecisionResult(ReasonCode.ALLOCATION_UNKNOWN)
    val remaining = lines.sumOf { remainingAmount(it, selected[it] ?: 0) }
    if (gifts.isEmpty()) return DecisionResult(ReasonCode.ELIGIBLE, remainingAmount = remaining, giftReturnRequired = false)
    if (gifts.size != 1) return DecisionResult(ReasonCode.GIFT_UNKNOWN, remainingAmount = remaining)
    val reason = when {
        gifts.single().recoveredAt != null -> ReasonCode.GIFT_RECOVERED
        remaining >= minimum -> ReasonCode.GIFT_KEEP
        giftLost -> return DecisionResult(ReasonCode.GIFT_LOST, remainingAmount = remaining)
        else -> ReasonCode.GIFT_RETURN
    }
    return DecisionResult(reason, remainingAmount = remaining, giftReturnRequired = reason == ReasonCode.GIFT_RETURN)
}

private fun OrderAssessment.remainingAmount(line: OrderItemDto, requested: Int): BigDecimal {
    val prior = history[line.lineNo].orEmpty().filter { it.type != ClaimType.EXCHANGE }
    if (prior.any { !it.completed }) throw MissingFact(ReasonCode.ALLOCATION_UNKNOWN)
    val units = line.quantity - prior.sumOf { it.item.quantity.toLong() }
    val amount = line.paymentAmount - prior.sumOf { it.item.allocatedAmount }
    if (units < requested || amount.signum() < 0 || (units == 0L && amount.signum() != 0)) {
        throw MissingFact(ReasonCode.ALLOCATION_UNKNOWN)
    }
    // V1에는 행 전체의 할인 배분액만 있다. 일부 수량의 할인 배분액은 추정하지 않는다.
    return when {
        requested == 0 -> amount
        requested.toLong() == units -> BigDecimal.ZERO
        else -> throw MissingFact(ReasonCode.ALLOCATION_UNKNOWN)
    }
}

private data class Route(val type: SellerType, val seller: String, val warehouse: String, val method: String)

internal fun OrderAssessment.assessPickup(items: Set<OrderItemDto>): DecisionResult {
    if (items.any { it.sellerType == SellerType.DIRECT }) policy.cite(requestDate, "LG-001-1")
    if (items.any { it.sellerType == SellerType.PARTNER }) policy.cite(requestDate, "LG-002-1")
    if (items.filter { it.sellerType == SellerType.PARTNER }.groupBy { it.sellerCode }.any { it.value.size > 1 }) {
        policy.cite(requestDate, "LG-002-2")
    }
    val groups = items.sortedBy { it.lineNo }.groupBy { item ->
        val warehouse = item.returnWarehouse?.warehouseCode
        val method = item.pickupMethod
        if (warehouse.isNullOrBlank() || method.isNullOrBlank() || item.sellerCode.isBlank()) {
            policy.cite(requestDate, if (item.sellerType == SellerType.DIRECT) "LG-001-2" else "LG-002-2")
            return DecisionResult(ReasonCode.ROUTE_UNKNOWN)
        }
        Route(item.sellerType, item.sellerCode, warehouse, method)
    }.values.map { group -> group.map { it.lineNo } }
    val reason = if (groups.size == 1) ReasonCode.SINGLE_PICKUP else ReasonCode.SPLIT_PICKUP
    return DecisionResult(reason, pickupGroups = groups)
}

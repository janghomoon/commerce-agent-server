package ai.jhm.commerceagentserver.decision

import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.query.ClaimQueryService
import ai.jhm.commerceagentserver.query.InventoryQueryService
import ai.jhm.commerceagentserver.query.OrderQueryService
import ai.jhm.commerceagentserver.query.PolicyRuleQueryService
import ai.jhm.commerceagentserver.query.ProductQueryService
import ai.jhm.commerceagentserver.query.PromotionQueryService
import ai.jhm.commerceagentserver.query.dto.OrderDto
import ai.jhm.commerceagentserver.query.dto.OrderItemDto
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service

@Service
@Profile("local", "test")
class CommerceDecisionService(
    private val orders: OrderQueryService,
    private val products: ProductQueryService,
    private val inventory: InventoryQueryService,
    private val claims: ClaimQueryService,
    private val promotions: PromotionQueryService,
    private val rules: PolicyRuleQueryService,
    private val cache: PolicyCacheService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private fun assess(inquiry: OrderInquiry, decide: (OrderDto, PolicyChecks) -> DecisionResult): DecisionResult {
        val policy = PolicyChecks(cache, rules)
        val result = try {
            val order = readFact(ReasonCode.ORDER_UNKNOWN) { orders.findOrder(inquiry.orderNo, inquiry.memberId) }
            decide(order, policy)
        } catch (e: MissingFact) {
            review(e)
        }
        return result.copy(sources = policy.sources)
    }

    private fun review(error: MissingFact): DecisionResult {
        error.cause?.let { log.warn("판단 자료 조회 실패 {} ({})", error.reason, it.javaClass.simpleName) }
        return DecisionResult(error.reason)
    }

    private fun assessment(inquiry: OrderInquiry, order: OrderDto, policy: PolicyChecks): OrderAssessment {
        val history = readFact(ReasonCode.HISTORY_UNKNOWN) { claims.findHistory(inquiry.orderNo, inquiry.memberId) }
        return OrderAssessment(order, inquiry.requestedAt.seoulDate(), policy, claimLines(history))
    }

    fun exchange(inquiry: OrderInquiry, request: ExchangeRequest): DecisionResult = assess(inquiry) { order, policy ->
        val item = order.items.singleOrNull { it.lineNo == request.item.lineNo }
            ?: return@assess DecisionResult(ReasonCode.ITEM_REQUIRED)
        val size = request.sizeCode?.takeIf { it.isNotBlank() } ?: return@assess DecisionResult(ReasonCode.SIZE_REQUIRED)
        val date = order.orderedAt.seoulDate()
        policy.cite(date, "EX-001-1", "EX-001-2", "EX-001-3")
        val facts = assessment(inquiry, order, policy)
        facts.validate(item, request.item, exchange = true)?.let { return@assess DecisionResult(it) }
        val campaigns = readFact(ReasonCode.PROMOTION_UNKNOWN) { promotions.findByOrder(inquiry.orderNo, inquiry.memberId) }
        val sale = campaigns.applications.any { it.lineNo == item.lineNo && it.campaignCode == "WINTER26" }
        val differentColor = request.colorCode != null && request.colorCode != item.option.colorCode
        val completed = facts.history[item.lineNo].orEmpty().count { it.completed && it.type == ClaimType.EXCHANGE }
        if (sale) {
            policy.cite(date, "EX-002-1", "EX-002-2", campaign = "WINTER26")
            if (item.brandCode != "GOLF_A") return@assess DecisionResult(ReasonCode.SALE_RESTRICTED)
            policy.cite(date, "EX-003-1", brand = item.brandCode, campaign = "WINTER26")
            if (differentColor) policy.cite(date, "EX-003-2", brand = item.brandCode, campaign = "WINTER26")
            val limit = policy.value(date, "EX-003-1", "MAX_EXCHANGES", RuleUnit.COUNT)
            if (completed.toBigDecimal() >= limit) return@assess DecisionResult(ReasonCode.EXCHANGE_LIMIT)
        }
        if (differentColor) return@assess DecisionResult(ReasonCode.COLOR_CHANGE)
        if (!sale && completed > 0) return@assess DecisionResult(ReasonCode.EXCHANGE_LIMIT)
        if (size == item.option.sizeCode) return@assess DecisionResult(ReasonCode.SAME_SIZE)
        val option = readFact(ReasonCode.INVENTORY_UNKNOWN) {
            products.findSizeOption(item.option.sku, size) ?: return@assess DecisionResult(ReasonCode.OPTION_NOT_FOUND)
        }
        val stock = readFact(ReasonCode.INVENTORY_UNKNOWN) { inventory.findBySku(option.sku)?.availableQuantity }
        val reason = when {
            stock < checkNotNull(request.item.quantity) -> ReasonCode.OUT_OF_STOCK
            sale -> ReasonCode.BRAND_EXCEPTION
            else -> ReasonCode.ELIGIBLE
        }
        DecisionResult(reason, availableStock = stock)
    }

    fun returnItems(inquiry: OrderInquiry, items: List<ItemRequest>, giftLost: Boolean = false): DecisionResult =
        checkReturn(inquiry, items) { facts, selected ->
            val history = readFact(ReasonCode.GIFT_UNKNOWN) { promotions.findByOrder(inquiry.orderNo, inquiry.memberId) }
            facts.assessGift(selected, history, giftLost)
        }

    fun pickup(inquiry: OrderInquiry, items: List<ItemRequest>): DecisionResult =
        checkReturn(inquiry, items) { facts, selected -> facts.assessPickup(selected.keys) }

    private fun checkReturn(
        inquiry: OrderInquiry,
        items: List<ItemRequest>,
        evaluate: (OrderAssessment, Map<OrderItemDto, Int>) -> DecisionResult,
    ): DecisionResult = assess(inquiry) { order, policy ->
        if (items.isEmpty() || items.distinctBy { it.lineNo }.size != items.size) {
            return@assess DecisionResult(ReasonCode.ITEM_REQUIRED)
        }
        val lines = order.items.associateBy { it.lineNo }
        val selected = items.associateBy { lines[it.lineNo] ?: return@assess DecisionResult(ReasonCode.ITEM_REQUIRED) }
        policy.cite(order.orderedAt.seoulDate(), "RT-001-1", "RT-001-2")
        val facts = assessment(inquiry, order, policy)
        for ((line, request) in selected) {
            facts.validate(line, request, exchange = false)?.let {
                return@assess DecisionResult(it, returnEligible = if (it.decision == Decision.UNAVAILABLE) false else null)
            }
        }
        val result = try {
            evaluate(facts, selected.mapValues { checkNotNull(it.value.quantity) })
        } catch (e: MissingFact) {
            review(e)
        }
        result.copy(returnEligible = true)
    }

    fun defect(
        inquiry: OrderInquiry,
        lineNo: Int?,
        symptoms: Set<Symptom>,
        evidence: Set<Evidence>,
    ): DecisionResult = assess(inquiry) { order, policy ->
        if (order.items.none { it.lineNo == lineNo }) return@assess DecisionResult(ReasonCode.ITEM_REQUIRED)
        policy.assessDefect(inquiry.requestedAt.seoulDate(), symptoms, evidence)
    }
}

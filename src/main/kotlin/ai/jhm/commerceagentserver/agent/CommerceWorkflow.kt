package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.decision.CommerceDecisionService
import ai.jhm.commerceagentserver.decision.Decision
import ai.jhm.commerceagentserver.decision.DecisionResult
import ai.jhm.commerceagentserver.decision.ExchangeRequest
import ai.jhm.commerceagentserver.decision.ItemRequest
import ai.jhm.commerceagentserver.decision.OrderInquiry
import ai.jhm.commerceagentserver.decision.PolicySource
import ai.jhm.commerceagentserver.decision.ReasonCode
import ai.jhm.commerceagentserver.decision.seoulDate
import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.search.PolicySearch
import ai.jhm.commerceagentserver.query.OrderQueryService
import ai.jhm.commerceagentserver.query.PromotionQueryService
import ai.jhm.commerceagentserver.query.dto.OrderDto
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.UUID

@Service
@Profile("local & !test")
class CommerceWorkflow(
    private val orders: OrderQueryService,
    private val promotions: PromotionQueryService,
    private val decisions: CommerceDecisionService,
    private val policies: PolicySearch,
    private val clock: Clock,
) {
    internal fun handle(id: UUID, member: Long, input: ChatInput, state: ChatState): ChatResponse {
        val intent = state.intent
        fun ask(code: String, message: String) = ChatResponse(id, message, intent, Decision.NEED_MORE_INFO, code)
        fun answer(result: DecisionResult) =
            ChatResponse(id, result.message(intent), intent, result.decision, result.reasonCode.name, result.sources, result)

        if (input.orders.size > 1) return ask("ORDER_REQUIRED", "주문 내역에서 주문번호 하나만 골라 입력해 주세요. A123 같은 형식입니다.")
        if (intent == Intent.UNKNOWN) return ask("INTENT_REQUIRED", "주문 조회, 교환, 반품, 합포장, 불량, 정책 중 어떤 문의인가요?")
        val now = clock.instant()
        val number = state.orderNo
        if (number == null) {
            if (intent == Intent.POLICY) return policy(id, state.policyQuestion ?: input.text, PolicyQuery(brand = "ALL", campaign = "ALL", asOf = now.seoulDate()))
            return ask("ORDER_REQUIRED", "주문 내역에 있는 주문번호만 입력해 주세요. A123 같은 형식입니다.")
        }
        val inquiry = OrderInquiry(number, member, now)
        val order = orders.findOrder(number, member) ?: return answer(DecisionResult(ReasonCode.ORDER_UNKNOWN))
        val summary = order.items.joinToString { "${it.lineNo}번 ${it.option.productName} ${it.option.sizeCode}" }
        if (intent == Intent.ORDER) return ChatResponse(id, summary, intent, null, "ORDER_SUMMARY")
        val selected = selectLines(order, state)
        if (selected.isEmpty() || (selected.size > 1 && intent !in setOf(Intent.RETURN, Intent.PICKUP))) {
            return ask("ITEM_REQUIRED", "대상 상품 번호를 입력해 주세요. $summary")
                .copy(quickReplies = order.items.map { "${it.lineNo}번" })
        }
        if (intent == Intent.POLICY) {
            val item = selected.single()
            val history = promotions.findByOrder(number, member) ?: return answer(DecisionResult(ReasonCode.PROMOTION_UNKNOWN))
            val campaigns = history.applications.filter { it.lineNo == item.lineNo }.map { it.campaignCode }.distinct()
            if (campaigns.size > 1) return answer(DecisionResult(ReasonCode.PROMOTION_UNKNOWN))
            val atRequest = state.policyQuestion?.contains(Regex("회수지|합포장|검수|불량|지퍼|봉제")) == true
            val scope = PolicyQuery(
                brand = item.brandCode,
                campaign = campaigns.singleOrNull() ?: "ALL",
                asOf = if (atRequest) now.seoulDate() else order.orderedAt.seoulDate(),
            )
            return policy(id, state.policyQuestion ?: input.text, scope)
        }
        if (input.mixedQuantities) return ask("QUANTITY_REQUIRED", "수량이 다른 상품은 한 상품씩 문의해 주세요.")
        val items = selected.map { ItemRequest(it.lineNo, state.quantity, state.worn, state.tagAttached) }
        val result = when (intent) {
            Intent.EXCHANGE -> decisions.exchange(inquiry, ExchangeRequest(items.single(), state.size, if (state.colorChange) "OTHER" else null))
            Intent.RETURN -> decisions.returnItems(inquiry, items, state.giftLost)
            Intent.PICKUP -> decisions.pickup(inquiry, items)
            Intent.DEFECT -> decisions.defect(inquiry, selected.single().lineNo, state.symptoms, state.evidence)
        }
        return answer(result)
    }

    private fun selectLines(order: OrderDto, state: ChatState) = when {
        state.allItems && state.intent in setOf(Intent.RETURN, Intent.PICKUP) -> order.items
        state.lines.isNotEmpty() -> order.items.filter { it.lineNo in state.lines }.takeIf { it.size == state.lines.size }.orEmpty()
        state.product != null -> order.items.filter { state.product in it.option.productName }.singleOrNull()?.let { listOf(it) }.orEmpty()
        else -> listOfNotNull(order.items.singleOrNull())
    }

    private fun policy(id: UUID, question: String, query: PolicyQuery): ChatResponse {
        val hits = policies.search(question, query, 3)
        if (hits.isEmpty()) {
            return ChatResponse(id, "적용 가능한 정책을 찾지 못했습니다. 담당자 확인이 필요합니다.", Intent.POLICY, Decision.REVIEW_REQUIRED, "POLICY_UNKNOWN")
        }
        val sources = hits.map { PolicySource(it.chunk.metadata.documentId, it.chunk.metadata.version, it.chunk.chunkId) }
        val first = hits.first().chunk
        val message = "관련 정책 후보입니다. ${first.title} — ${first.content} (${first.metadata.source} ${first.metadata.page}쪽)"
        return ChatResponse(id, message, Intent.POLICY, null, "POLICY_MATCH", sources)
    }
}

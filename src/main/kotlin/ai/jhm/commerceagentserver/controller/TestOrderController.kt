package ai.jhm.commerceagentserver.controller

import ai.jhm.commerceagentserver.decision.CommerceDecisionService
import ai.jhm.commerceagentserver.decision.DecisionResult
import ai.jhm.commerceagentserver.decision.Evidence
import ai.jhm.commerceagentserver.decision.ExchangeRequest
import ai.jhm.commerceagentserver.decision.ItemRequest
import ai.jhm.commerceagentserver.decision.OrderInquiry
import ai.jhm.commerceagentserver.decision.Symptom
import ai.jhm.commerceagentserver.query.OrderQueryService
import ai.jhm.commerceagentserver.query.dto.OrderDto
import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.Instant

data class ReturnCheck(@field:Valid val items: List<@NotNull ItemRequest>, val giftLost: Boolean = false)

data class PickupCheck(@field:Valid val items: List<@NotNull ItemRequest>)

data class DefectCheck(
    @field:Positive val lineNo: Int?,
    val symptoms: Set<@NotNull Symptom> = emptySet(),
    val evidence: Set<@NotNull Evidence> = emptySet(),
)

// 로컬 시나리오 재현용이다. 운영 API에서는 인증된 사용자 정보와 서버 시각을 사용해야 한다.
@Profile("local", "test")
@RestController
@RequestMapping("/test/orders/{orderNo}")
class TestOrderController(
    private val orders: OrderQueryService,
    private val decisions: CommerceDecisionService,
) {
    @GetMapping
    fun order(@PathVariable orderNo: String, @RequestParam @Positive memberId: Long): OrderDto =
        orders.findOrder(orderNo, memberId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    @PostMapping("/exchange")
    fun exchange(
        @PathVariable orderNo: String,
        @RequestParam @Positive memberId: Long,
        @RequestParam requestedAt: Instant,
        @Valid @RequestBody request: ExchangeRequest,
    ): DecisionResult = decisions.exchange(OrderInquiry(orderNo, memberId, requestedAt), request)

    @PostMapping("/return")
    fun returnItems(
        @PathVariable orderNo: String,
        @RequestParam @Positive memberId: Long,
        @RequestParam requestedAt: Instant,
        @Valid @RequestBody request: ReturnCheck,
    ): DecisionResult = decisions.returnItems(OrderInquiry(orderNo, memberId, requestedAt), request.items, request.giftLost)

    @PostMapping("/pickup")
    fun pickup(
        @PathVariable orderNo: String,
        @RequestParam @Positive memberId: Long,
        @RequestParam requestedAt: Instant,
        @Valid @RequestBody request: PickupCheck,
    ): DecisionResult = decisions.pickup(OrderInquiry(orderNo, memberId, requestedAt), request.items)

    @PostMapping("/defect")
    fun defect(
        @PathVariable orderNo: String,
        @RequestParam @Positive memberId: Long,
        @RequestParam requestedAt: Instant,
        @Valid @RequestBody request: DefectCheck,
    ): DecisionResult = decisions.defect(OrderInquiry(orderNo, memberId, requestedAt), request.lineNo, request.symptoms, request.evidence)
}

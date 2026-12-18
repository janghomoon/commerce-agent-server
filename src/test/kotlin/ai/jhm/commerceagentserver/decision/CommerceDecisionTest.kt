package ai.jhm.commerceagentserver.decision

import ai.jhm.commerceagentserver.domain.catalog.SellerType
import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.query.ClaimQueryService
import ai.jhm.commerceagentserver.query.InventoryQueryService
import ai.jhm.commerceagentserver.query.OrderQueryService
import ai.jhm.commerceagentserver.query.PolicyRuleQueryService
import ai.jhm.commerceagentserver.query.ProductQueryService
import ai.jhm.commerceagentserver.query.PromotionQueryService
import ai.jhm.commerceagentserver.query.dto.ClaimDto
import ai.jhm.commerceagentserver.query.dto.ClaimItemDto
import ai.jhm.commerceagentserver.query.dto.InventoryDto
import ai.jhm.commerceagentserver.query.dto.ItemPromotionDto
import ai.jhm.commerceagentserver.query.dto.OrderDto
import ai.jhm.commerceagentserver.query.dto.OrderGiftDto
import ai.jhm.commerceagentserver.query.dto.OrderItemDto
import ai.jhm.commerceagentserver.query.dto.OrderPromotionsDto
import ai.jhm.commerceagentserver.query.dto.PolicyRuleDto
import ai.jhm.commerceagentserver.query.dto.ProductOptionDto
import ai.jhm.commerceagentserver.query.dto.WarehouseDto
import ai.jhm.commerceagentserver.query.dto.WarehouseStockDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mockito
import org.mockito.Mockito.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.QueryTimeoutException
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@ActiveProfiles("test")
@SpringBootTest
class CommerceDecisionTest @Autowired constructor(private val cache: PolicyCacheService) {
    private val orders = mock(OrderQueryService::class.java)
    private val products = mock(ProductQueryService::class.java)
    private val inventory = mock(InventoryQueryService::class.java)
    private val claims = mock(ClaimQueryService::class.java)
    private val promotions = mock(PromotionQueryService::class.java)
    private val rules = mock(PolicyRuleQueryService::class.java)
    private val service = CommerceDecisionService(orders, products, inventory, claims, promotions, rules, cache)
    private val now = Instant.parse("2026-12-18T05:00:00Z")
    private val inquiry = OrderInquiry("A", 1, now)
    private val request = ItemRequest(1, 1, worn = false, tagAttached = true)
    private val option = ProductOptionDto("JK", "재킷", "M", "NAVY", "M")
    private val warehouse = WarehouseDto("W01", "이천")
    private val jacket = OrderItemDto(
        1, option, "BASIC", "S01", SellerType.DIRECT, 1, 250000.toBigDecimal(),
        "DELIVERED", Instant.parse("2026-12-11T03:00:00Z"), warehouse, "PARCEL",
    )
    private val pants = jacket.copy(lineNo = 2, paymentAmount = 100000.toBigDecimal())
    private val date = LocalDate.of(2026, 12, 10)

    private fun order(vararg items: OrderItemDto) {
        val data = OrderDto("A", "DELIVERED", items.sumOf { it.paymentAmount }, Instant.parse("2026-12-10T01:00:00Z"), items.toList())
        Mockito.`when`(orders.findOrder("A", 1)).thenReturn(data)
    }

    private fun rule(id: String, code: String, value: Int, unit: RuleUnit) =
        PolicyRuleDto(id.substringBeforeLast('-'), 1, id, code, value.toBigDecimal(), unit, date.withDayOfMonth(1), date.withDayOfMonth(31))

    private fun claim(type: ClaimType, status: String, line: Int = 1, amount: Int = 0) =
        ClaimDto("C", type, status, "TEST", now, null, listOf(ClaimItemDto(line, 1, amount.toBigDecimal(), null)))

    private fun stock(qty: Int) {
        val entry = WarehouseStockDto(warehouse, qty, 0, now)
        Mockito.`when`(inventory.findBySku("L")).thenReturn(InventoryDto("L", listOf(entry)))
    }

    @BeforeEach
    fun setup() {
        order(jacket)
        stock(5)
        Mockito.`when`(products.findSizeOption("M", "L")).thenReturn(option.copy(sku = "L", sizeCode = "L"))
        Mockito.`when`(promotions.findByOrder("A", 1)).thenReturn(OrderPromotionsDto(emptyList(), emptyList()))
        val values = listOf(
            rule("EX-001-1", "EXCHANGE_WINDOW", 7, RuleUnit.DAYS),
            rule("EX-003-1", "MAX_EXCHANGES", 1, RuleUnit.COUNT),
            rule("RT-001-1", "RETURN_WINDOW", 7, RuleUnit.DAYS),
            rule("PR-001-1", "GIFT_MIN_AMOUNT", 300000, RuleUnit.KRW),
            rule("PR-001-2", "GIFT_RETENTION_AMOUNT", 300000, RuleUnit.KRW),
        )
        values.groupBy { it.policyId }.forEach { (doc, rows) ->
            Mockito.`when`(rules.findEffectiveRules(doc, 1, date)).thenReturn(rows)
        }
    }

    @ParameterizedTest(name = "SC-01-{0} {2}")
    @CsvSource(
        "1, AVAILABLE, ELIGIBLE",
        "2, UNAVAILABLE, PERIOD_EXPIRED",
        "3, UNAVAILABLE, OUT_OF_STOCK",
        "4, REVIEW_REQUIRED, INVENTORY_UNKNOWN",
        "5, NEED_MORE_INFO, ITEM_REQUIRED",
        "6, NEED_MORE_INFO, TAG_REQUIRED",
    )
    fun exchange(case: Int, decision: Decision, reason: ReasonCode) {
        if (case == 3) stock(0)
        if (case == 4) Mockito.`when`(inventory.findBySku("L")).thenThrow(QueryTimeoutException("timeout"))
        if (case == 5) order(jacket, pants)
        val item = when (case) {
            5 -> request.copy(lineNo = null)
            6 -> request.copy(tagAttached = null)
            else -> request
        }
        val time = if (case == 2) Instant.parse("2026-12-18T15:00:00Z") else now
        val result = service.exchange(inquiry.copy(requestedAt = time), ExchangeRequest(item, "L"))
        assertEquals(decision, result.decision)
        assertEquals(reason, result.reasonCode)
        if (case == 1) {
            assertEquals(5L, result.availableStock)
            assertEquals(setOf("EX-001-1", "EX-001-2", "EX-001-3"), result.sources.map { it.chunkId }.toSet())
        }
        if (case == 3) assertEquals(0L, result.availableStock)
        if (case == 4) assertNull(result.availableStock)
    }

    @ParameterizedTest(name = "SC-02-{0} {2}")
    @CsvSource(
        "1, AVAILABLE, BRAND_EXCEPTION",
        "2, UNAVAILABLE, COLOR_CHANGE",
        "3, UNAVAILABLE, EXCHANGE_LIMIT",
        "4, UNAVAILABLE, SALE_RESTRICTED",
        "5, REVIEW_REQUIRED, HISTORY_UNKNOWN",
        "6, UNAVAILABLE, OUT_OF_STOCK",
    )
    fun seasonOff(case: Int, decision: Decision, reason: ReasonCode) {
        order(jacket.copy(brandCode = if (case == 4) "GOLF_B" else "GOLF_A"))
        val sale = ItemPromotionDto(1, "WINTER26", "겨울")
        Mockito.`when`(promotions.findByOrder("A", 1)).thenReturn(OrderPromotionsDto(listOf(sale), emptyList()))
        if (case == 3) Mockito.`when`(claims.findHistory("A", 1)).thenReturn(listOf(claim(ClaimType.EXCHANGE, "COMPLETED")))
        if (case == 5) Mockito.`when`(claims.findHistory("A", 1)).thenThrow(QueryTimeoutException("timeout"))
        stock(if (case == 6) 0 else 2)
        val result = service.exchange(inquiry, ExchangeRequest(request, "L", if (case == 2) "WHITE" else null))
        assertEquals(decision, result.decision)
        assertEquals(reason, result.reasonCode)
        if (case == 4) assertTrue(result.sources.none { it.documentId == "EX-003" })
        if (case == 1) {
            assertEquals(2L, result.availableStock)
            assertEquals(
                setOf("EX-001-1", "EX-001-2", "EX-001-3", "EX-002-1", "EX-002-2", "EX-003-1"),
                result.sources.map { it.chunkId }.toSet(),
            )
        }
    }

    private fun gift(recovered: Boolean = false) {
        val lines = listOf(1, 2).map { ItemPromotionDto(it, "CAP30", "볼캡 증정") }
        val cap = OrderGiftDto("CAP30", option, now, if (recovered) now else null)
        Mockito.`when`(promotions.findByOrder("A", 1)).thenReturn(OrderPromotionsDto(lines, listOf(cap)))
    }

    @ParameterizedTest(name = "SC-03-{0} {2}")
    @CsvSource(
        "1, AVAILABLE, GIFT_RETURN",
        "2, AVAILABLE, GIFT_KEEP",
        "3, AVAILABLE, GIFT_RETURN",
        "4, AVAILABLE, GIFT_RECOVERED",
        "5, REVIEW_REQUIRED, GIFT_UNKNOWN",
        "6, REVIEW_REQUIRED, GIFT_LOST",
    )
    fun partialReturn(case: Int, decision: Decision, reason: ReasonCode) {
        val balance = when (case) {
            2 -> 300000
            3 -> 299999
            else -> 250000
        }
        order(jacket.copy(paymentAmount = balance.toBigDecimal()), pants)
        gift(case == 4)
        if (case == 5) Mockito.`when`(promotions.findByOrder("A", 1)).thenThrow(QueryTimeoutException("timeout"))
        val result = service.returnItems(inquiry, listOf(request.copy(lineNo = 2)), giftLost = case == 6)
        assertEquals(decision, result.decision)
        assertEquals(reason, result.reasonCode)
        assertEquals(true, result.returnEligible)
        if (case != 5) assertEquals(balance.toBigDecimal(), result.remainingAmount)
        if (case < 5) assertEquals(case == 1 || case == 3, result.giftReturnRequired) else assertNull(result.giftReturnRequired)
        if (case == 1) {
            assertEquals(setOf("RT-001-1", "RT-001-2", "PR-001-1", "PR-001-2", "PR-001-3"), result.sources.map { it.chunkId }.toSet())
        }
    }

    @ParameterizedTest(name = "SC-04-{0} {2}")
    @CsvSource(
        "1, AVAILABLE, SPLIT_PICKUP",
        "2, AVAILABLE, SPLIT_PICKUP",
        "3, AVAILABLE, SINGLE_PICKUP",
        "4, REVIEW_REQUIRED, ROUTE_UNKNOWN",
        "5, AVAILABLE, SPLIT_PICKUP",
        "6, AVAILABLE, SINGLE_PICKUP",
    )
    fun pickup(case: Int, decision: Decision, reason: ReasonCode) {
        val route = when (case) {
            2 -> warehouse
            4 -> null
            else -> WarehouseDto("W02", "용인")
        }
        val partner = jacket.copy(lineNo = 3, sellerType = SellerType.PARTNER, sellerCode = "S02", returnWarehouse = route)
        val hat = if (case == 6) jacket.copy(lineNo = 3) else partner
        order(jacket, if (case == 5) pants.copy(pickupMethod = "VISIT") else pants, hat)
        val numbers = if (case == 3) listOf(1, 2) else listOf(1, 2, 3)
        val result = service.pickup(inquiry, numbers.map { request.copy(lineNo = it) })
        assertEquals(decision, result.decision)
        assertEquals(reason, result.reasonCode)
        val groups = when (case) {
            3, 6 -> listOf(numbers)
            4 -> null
            5 -> listOf(listOf(1), listOf(2), listOf(3))
            else -> listOf(listOf(1, 2), listOf(3))
        }
        assertEquals(groups, result.pickupGroups)
        assertEquals(groups?.let { it.size == 1 }, result.canPackTogether)
        if (case == 1) assertEquals(setOf("RT-001-1", "RT-001-2", "LG-001-1", "LG-002-1"), result.sources.map { it.chunkId }.toSet())
    }

    @ParameterizedTest(name = "SC-05-{0} {2}")
    @CsvSource(
        "1, NEED_MORE_INFO, EVIDENCE_REQUIRED",
        "2, REVIEW_REQUIRED, INSPECTION",
        "3, NEED_MORE_INFO, SEAM_EVIDENCE",
        "4, NEED_MORE_INFO, SHRINKAGE",
        "5, NEED_MORE_INFO, DYE_TRANSFER",
        "6, REVIEW_REQUIRED, POLICY_UNKNOWN",
    )
    fun defect(case: Int, decision: Decision, reason: ReasonCode) {
        val symptoms = when (case) {
            3 -> setOf(Symptom.SEAM)
            4 -> setOf(Symptom.SHRINKAGE)
            5 -> setOf(Symptom.DYE_TRANSFER)
            else -> setOf(Symptom.ZIPPER, Symptom.SEAM)
        }
        val photos = setOf(Evidence.PRODUCT_PHOTO, Evidence.SEAM_CLOSEUP, Evidence.ZIPPED_PHOTO, Evidence.OCCURRENCE_DESCRIPTION)
        val input = if (case == 6) inquiry.copy(requestedAt = Instant.parse("2027-01-01T00:00:00Z")) else inquiry
        val result = service.defect(input, 1, symptoms, if (case == 2) photos else emptySet())
        assertEquals(decision, result.decision)
        assertEquals(reason, result.reasonCode)
        val expected = when (case) {
            1 -> photos
            3 -> setOf(Evidence.PRODUCT_PHOTO, Evidence.SEAM_CLOSEUP)
            4 -> setOf(Evidence.CARE_LABEL, Evidence.WASH_METHOD, Evidence.DRY_METHOD, Evidence.DEFORMATION_PHOTO)
            5 -> setOf(Evidence.STAIN_PHOTO, Evidence.PRODUCT_PHOTO, Evidence.WASH_METHOD)
            else -> emptySet()
        }
        assertEquals(expected, result.missingEvidence)
        if (case == 1) assertEquals(setOf("QA-001-1", "QA-001-2", "QA-001-3"), result.sources.map { it.chunkId }.toSet())
    }

    @Test
    fun refusesUnauthorizedOrdersAndIncompletePolicy() {
        assertEquals(ReasonCode.ORDER_UNKNOWN, service.pickup(inquiry.copy(memberId = 9), listOf(request)).reasonCode)
        Mockito.`when`(rules.findEffectiveRules("EX-001", 1, date)).thenReturn(emptyList())
        assertEquals(ReasonCode.POLICY_UNKNOWN, service.exchange(inquiry, ExchangeRequest(request, "L")).reasonCode)
    }

    @Test
    fun subtractsPriorCancellationOnceAndRejectsDuplicateRequests() {
        order(jacket, pants)
        gift()
        Mockito.`when`(claims.findHistory("A", 1)).thenReturn(listOf(claim(ClaimType.CANCEL, "COMPLETED", 1, 250000)))
        val result = service.returnItems(inquiry, listOf(request.copy(lineNo = 2)))
        assertEquals(0.toBigDecimal(), result.remainingAmount)
        assertEquals(ReasonCode.QUANTITY_EXCEEDED, service.returnItems(inquiry, listOf(request)).reasonCode)
        assertEquals(ReasonCode.ITEM_REQUIRED, service.returnItems(inquiry, listOf(request, request)).reasonCode)
    }

    @Test
    fun missingStockIsNotZeroAndPendingClaimsBlockExchange() {
        val exchange = ExchangeRequest(request, "L")
        Mockito.`when`(inventory.findBySku("L")).thenReturn(InventoryDto("L", emptyList()))
        assertEquals(ReasonCode.INVENTORY_UNKNOWN, service.exchange(inquiry, exchange).reasonCode)
        Mockito.`when`(claims.findHistory("A", 1)).thenReturn(listOf(claim(ClaimType.EXCHANGE, "REQUESTED")))
        assertEquals(ReasonCode.CLAIM_PENDING, service.exchange(inquiry, exchange).reasonCode)
    }

    @Test
    fun doesNotGuessPartialLineAllocationOrMissingDeliveryDate() {
        order(jacket.copy(quantity = 2), pants)
        gift()
        assertEquals(ReasonCode.ALLOCATION_UNKNOWN, service.returnItems(inquiry, listOf(request)).reasonCode)
        order(jacket.copy(deliveredAt = null))
        assertEquals(ReasonCode.DELIVERY_UNKNOWN, service.pickup(inquiry, listOf(request)).reasonCode)
    }

    @Test
    fun onlyRequestsMissingEvidence() {
        val result = service.defect(inquiry, 1, setOf(Symptom.SEAM), setOf(Evidence.PRODUCT_PHOTO))
        assertEquals(setOf(Evidence.SEAM_CLOSEUP), result.missingEvidence)
    }
}

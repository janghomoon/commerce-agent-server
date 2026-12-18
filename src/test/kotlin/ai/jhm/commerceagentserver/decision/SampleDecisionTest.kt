package ai.jhm.commerceagentserver.decision

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.Instant
import kotlin.test.assertEquals

@EnabledIfEnvironmentVariable(named = "RUN_SAMPLE_QUERY_TEST", matches = "true")
@ActiveProfiles("local")
@SpringBootTest(properties = ["policy.redis.enabled=false", "spring.flyway.enabled=false"])
class SampleDecisionTest @Autowired constructor(private val service: CommerceDecisionService) {
    private val now = Instant.parse("2026-12-18T05:00:00Z")
    private val item = ItemRequest(1, 1, worn = false, tagAttached = true)

    @Test
    fun exchangeOnLastDay() {
        val result = service.exchange(OrderInquiry("A123", 1001, now), ExchangeRequest(item, "L"))
        assertEquals(ReasonCode.ELIGIBLE, result.reasonCode)
        assertEquals(5L, result.availableStock)
    }

    @Test
    fun seasonOffException() {
        val result = service.exchange(OrderInquiry("B204", 1002, now), ExchangeRequest(item, "L"))
        assertEquals(ReasonCode.BRAND_EXCEPTION, result.reasonCode)
        assertEquals(2L, result.availableStock)
    }

    @Test
    fun giftThreshold() {
        val result = service.returnItems(OrderInquiry("C305", 1003, now), listOf(item.copy(lineNo = 2)))
        assertEquals(ReasonCode.GIFT_RETURN, result.reasonCode)
        assertEquals(BigDecimal("250000.00"), result.remainingAmount)
        assertEquals(true, result.giftReturnRequired)
    }

    @Test
    fun separateSellers() {
        val result = service.pickup(OrderInquiry("D406", 1004, now), (1..3).map { item.copy(lineNo = it) })
        assertEquals(ReasonCode.SPLIT_PICKUP, result.reasonCode)
        assertEquals(listOf(listOf(1, 2), listOf(3)), result.pickupGroups)
    }

    @Test
    fun needsEvidenceForBothSymptoms() {
        val result = service.defect(OrderInquiry("E507", 1005, now), 1, setOf(Symptom.ZIPPER, Symptom.SEAM), emptySet())
        assertEquals(ReasonCode.EVIDENCE_REQUIRED, result.reasonCode)
        assertEquals(4, result.missingEvidence.size)
    }
}

package ai.jhm.commerceagentserver.query

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "RUN_SAMPLE_QUERY_TEST", matches = "true")
@ActiveProfiles("local")
@SpringBootTest(properties = ["policy.redis.enabled=false", "spring.flyway.enabled=false"])
class SampleQueryTest @Autowired constructor(
    private val orders: OrderQueryService,
    private val products: ProductQueryService,
    private val inventory: InventoryQueryService,
    private val claims: ClaimQueryService,
    private val promotions: PromotionQueryService,
    private val rules: PolicyRuleQueryService,
) {
    @Test
    fun readsFiveScenariosWithoutWritingFixtures() {
        val jacket = assertNotNull(orders.findOrder("A123", 1001L)).items.single()
        val replacement = assertNotNull(products.findSizeOption(jacket.option.sku, "L"))
        assertEquals(5L, inventory.findBySku(replacement.sku)?.availableQuantity)

        val vest = assertNotNull(orders.findOrder("B204", 1002L)).items.single()
        assertEquals("GOLF_A", vest.brandCode)
        assertEquals("WINTER26", promotions.findByOrder("B204", 1002L)?.applications?.single()?.campaignCode)
        assertTrue(assertNotNull(claims.findHistory("B204", 1002L)).isEmpty())
        val large = assertNotNull(products.findSizeOption(vest.option.sku, "L"))
        assertEquals(2L, inventory.findBySku(large.sku)?.availableQuantity)

        val giftOrder = assertNotNull(orders.findOrder("C305", 1003L))
        assertEquals(BigDecimal("350000.00"), giftOrder.items.sumOf { it.paymentAmount })
        val promo = assertNotNull(promotions.findByOrder("C305", 1003L))
        assertEquals(listOf(1, 2), promo.applications.map { it.lineNo })
        assertNull(promo.gifts.single().recoveredAt)
        val policy = rules.findEffectiveRules("PR-001", 1, LocalDate.of(2026, 12, 10))
        assertEquals(BigDecimal("300000.00"), policy.single { it.chunkId == "PR-001-2" }.ruleValue)

        val mixed = assertNotNull(orders.findOrder("D406", 1004L))
        assertEquals(listOf("S01", "S01", "S02"), mixed.items.map { it.sellerCode })
        assertEquals(listOf("W01", "W01", "W02"), mixed.items.map { it.returnWarehouse?.warehouseCode })
        assertEquals("JK05", orders.findOrder("E507", 1005L)?.items?.single()?.option?.productCode)
    }
}

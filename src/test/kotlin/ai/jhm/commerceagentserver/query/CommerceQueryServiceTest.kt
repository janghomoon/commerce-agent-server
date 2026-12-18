package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.IdentityEntity
import ai.jhm.commerceagentserver.domain.catalog.Brand
import ai.jhm.commerceagentserver.domain.catalog.Product
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.catalog.Seller
import ai.jhm.commerceagentserver.domain.catalog.SellerType
import ai.jhm.commerceagentserver.domain.claim.Claim
import ai.jhm.commerceagentserver.domain.claim.ClaimItem
import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.inventory.Inventory
import ai.jhm.commerceagentserver.domain.inventory.Warehouse
import ai.jhm.commerceagentserver.domain.order.Order
import ai.jhm.commerceagentserver.domain.order.OrderItem
import ai.jhm.commerceagentserver.domain.policy.PolicyRule
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.domain.promotion.OrderGift
import ai.jhm.commerceagentserver.domain.promotion.OrderItemPromotion
import ai.jhm.commerceagentserver.domain.promotion.Promotion
import jakarta.persistence.EntityManager
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@ActiveProfiles("test")
@SpringBootTest(properties = ["spring.jpa.properties.hibernate.generate_statistics=true"])
@Transactional
class CommerceQueryServiceTest @Autowired constructor(
    private val em: EntityManager,
    private val orders: OrderQueryService,
    private val products: ProductQueryService,
    private val inventory: InventoryQueryService,
    private val claims: ClaimQueryService,
    private val promotions: PromotionQueryService,
    private val rules: PolicyRuleQueryService,
) {
    private val now = Instant.parse("2026-12-18T00:00:00Z")
    private val amount = BigDecimal("99000.00")

    private fun <T : IdentityEntity> save(entity: T): T = entity.also(em::persist)

    private fun product(): Product {
        val brand = save(Brand("BRAND", "브랜드"))
        val seller = save(Seller("DIRECT", "자사", SellerType.DIRECT))
        return save(Product("JACKET", "재킷", brand, seller, amount))
    }

    private fun <T> query(expected: Long, action: () -> T): T {
        em.flush()
        em.clear()
        val stats = em.entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val before = stats.prepareStatementCount
        val result = action()
        assertEquals(expected, stats.prepareStatementCount - before)
        return result
    }

    @Test
    fun scopesOrderHistoryAndPreservesOrderTimeSeller() {
        val product = product()
        val partner = save(Seller("PARTNER", "입점", SellerType.PARTNER))
        val option = save(ProductOption(product, "M", "NAVY", "M"))
        val order = save(Order("TEST-A", 77L, "PAID", amount, now))
        save(OrderItem(order, 1, option, product.brand, partner, 1, amount, "PENDING"))

        val detail = assertNotNull(query(2) { orders.findOrder("TEST-A", 77L) })
        val item = detail.items.single()
        assertEquals("JACKET", item.option.productCode)
        assertEquals(SellerType.PARTNER, item.sellerType)
        assertEquals("PARTNER", item.sellerCode)
        assertNull(item.deliveredAt)
        assertNull(item.returnWarehouse)
        assertNull(item.pickupMethod)
        assertTrue(assertNotNull(claims.findHistory("TEST-A", 77L)).isEmpty())
        assertTrue(assertNotNull(promotions.findByOrder("TEST-A", 77L)).gifts.isEmpty())
        assertNull(orders.findOrder("TEST-A", 88L))
        assertNull(claims.findHistory("TEST-A", 88L))
        assertNull(promotions.findByOrder("TEST-A", 88L))
        assertNull(orders.findOrder("UNKNOWN", 77L))
    }

    @Test
    fun keepsColorAndDistinguishesMissingSkuUnknownStockAndZero() {
        val product = product()
        val medium = save(ProductOption(product, "M", "NAVY", "M"))
        val large = save(ProductOption(product, "L", "NAVY", "L"))
        save(ProductOption(product, "RED-L", "RED", "L"))
        val warehouse = save(Warehouse("A", "이천"))
        save(Inventory(medium, warehouse, 3, 3))
        save(Inventory(large, warehouse, 4, 2))
        save(Inventory(large, save(Warehouse("B", "용인")), 3))

        assertEquals("BRAND", query(1) { products.findProduct("JACKET") }?.brandCode)
        assertEquals("NAVY", products.findOption("M")?.colorCode)
        assertEquals("L", products.findSizeOption("M", "L")?.sku)
        assertNull(products.findSizeOption("M", "XL"))
        val stock = query(2) { inventory.findBySkus(listOf("M", "L", "L", "RED-L", "UNKNOWN")) }
        assertFalse("UNKNOWN" in stock)
        assertNull(stock.getValue("RED-L").availableQuantity)
        assertEquals(0L, stock.getValue("M").availableQuantity)
        assertEquals(5L, stock.getValue("L").availableQuantity)
        assertEquals(listOf(2, 3), stock.getValue("L").stocks.map { it.availableQuantity })
        assertTrue(query(0) { inventory.findBySkus(emptyList()) }.isEmpty())
    }

    @Test
    fun groupsClaimLinesAndKeepsRecoveredGifts() {
        val product = product()
        val option = save(ProductOption(product, "M", "NAVY", "M"))
        val large = save(ProductOption(product, "L", "NAVY", "L"))
        val order = save(Order("TEST-B", 77L, "PAID", amount, now))
        val line = save(OrderItem(order, 1, option, product.brand, product.seller, 1, amount, "DELIVERED"))
        val exchange = save(Claim("C1", order, ClaimType.EXCHANGE, "COMPLETED", "SIZE", now, now))
        save(ClaimItem(exchange, line, 1, amount, large))
        save(Claim("C2", order, ClaimType.RETURN, "REQUESTED", "SIZE", now.plusSeconds(1)))
        val promotion = save(Promotion("WINTER", "겨울", now, now.plusSeconds(3600)))
        save(OrderItemPromotion(line, promotion))
        save(OrderGift(order, promotion, large, now, now.plusSeconds(30)))

        val history = assertNotNull(query(3) { claims.findHistory("TEST-B", 77L) })
        assertEquals(listOf("C1", "C2"), history.map { it.claimNo })
        assertEquals("L", history.first().items.single().exchangeSku)
        assertTrue(history.last().items.isEmpty())
        val result = assertNotNull(query(3) { promotions.findByOrder("TEST-B", 77L) })
        assertEquals("WINTER", result.applications.single().campaignCode)
        assertEquals("L", result.gifts.single().option.sku)
        assertEquals(now.plusSeconds(30), result.gifts.single().recoveredAt)
    }

    @Test
    fun includesBothPolicyBoundariesForExactVersion() {
        val start = LocalDate.of(2026, 12, 1)
        val end = start.plusDays(30)
        save(PolicyRule("TEST", 1, "TEST-1", "MIN", amount, RuleUnit.KRW, start, end))
        for (day in listOf(start, end)) {
            val rule = rules.findEffectiveRules("TEST", 1, day).single()
            assertEquals("TEST-1", rule.chunkId)
            assertEquals(amount, rule.ruleValue)
        }
        assertTrue(rules.findEffectiveRules("TEST", 2, start).isEmpty())
        assertTrue(rules.findEffectiveRules("TEST", 1, end.plusDays(1)).isEmpty())
    }
}

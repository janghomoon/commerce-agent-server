package ai.jhm.commerceagentserver.domain

import ai.jhm.commerceagentserver.domain.catalog.Brand
import ai.jhm.commerceagentserver.domain.catalog.BrandRepository
import ai.jhm.commerceagentserver.domain.catalog.Product
import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.catalog.ProductOptionRepository
import ai.jhm.commerceagentserver.domain.catalog.ProductRepository
import ai.jhm.commerceagentserver.domain.catalog.Seller
import ai.jhm.commerceagentserver.domain.catalog.SellerRepository
import ai.jhm.commerceagentserver.domain.catalog.SellerType
import ai.jhm.commerceagentserver.domain.claim.Claim
import ai.jhm.commerceagentserver.domain.claim.ClaimItem
import ai.jhm.commerceagentserver.domain.claim.ClaimItemRepository
import ai.jhm.commerceagentserver.domain.claim.ClaimRepository
import ai.jhm.commerceagentserver.domain.claim.ClaimType
import ai.jhm.commerceagentserver.domain.inventory.Inventory
import ai.jhm.commerceagentserver.domain.inventory.InventoryRepository
import ai.jhm.commerceagentserver.domain.inventory.Warehouse
import ai.jhm.commerceagentserver.domain.inventory.WarehouseRepository
import ai.jhm.commerceagentserver.domain.order.Order
import ai.jhm.commerceagentserver.domain.order.OrderItem
import ai.jhm.commerceagentserver.domain.order.OrderItemRepository
import ai.jhm.commerceagentserver.domain.order.OrderRepository
import ai.jhm.commerceagentserver.domain.policy.PolicyRule
import ai.jhm.commerceagentserver.domain.policy.PolicyRuleRepository
import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.domain.promotion.OrderGift
import ai.jhm.commerceagentserver.domain.promotion.OrderGiftRepository
import ai.jhm.commerceagentserver.domain.promotion.OrderItemPromotion
import ai.jhm.commerceagentserver.domain.promotion.OrderItemPromotionRepository
import ai.jhm.commerceagentserver.domain.promotion.Promotion
import ai.jhm.commerceagentserver.domain.promotion.PromotionRepository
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@ActiveProfiles("test")
@SpringBootTest(properties = ["spring.jpa.properties.hibernate.generate_statistics=true"])
@Transactional
class CommerceRepositoryTest @Autowired constructor(private val em: EntityManager) {
    private val now = Instant.parse("2026-12-18T00:00:00Z")
    private val amount = BigDecimal("99000.00")

    private fun <T : IdentityEntity> save(entity: T): T = entity.also(em::persist)

    private fun singleQuery(check: () -> Unit) {
        em.flush()
        em.clear()
        val statistics = em.entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val before = statistics.prepareStatementCount
        check()
        assertEquals(1L, statistics.prepareStatementCount - before)
    }

    private fun product(): Product {
        val brand = save(Brand("B", "브랜드"))
        val seller = save(Seller("S", "판매자", SellerType.DIRECT))
        return save(Product("JK", "재킷", brand, seller, amount))
    }

    private fun item(order: Order, option: ProductOption, line: Int, warehouse: Warehouse? = null): OrderItem {
        val product = option.product
        return save(
            OrderItem(order, line, option, product.brand, product.seller, 1, amount, "DELIVERED", returnWarehouse = warehouse),
        )
    }

    @Test
    fun scopesOrderAndLoadsLinesInOneQuery(
        @Autowired orders: OrderRepository,
        @Autowired items: OrderItemRepository,
    ) {
        val order = orders.save(Order("A", 1L, "PAID", amount * 2.toBigDecimal(), now))
        val product = product()
        val option = save(ProductOption(product, "M", "BLACK", "M"))
        item(order, option, 2)
        item(order, save(ProductOption(product, "L", "BLACK", "L")), 1, save(Warehouse("W", "창고")))
        item(save(Order("B", 2L, "PAID", amount, now)), option, 1)

        assertNull(orders.findByOrderNoAndMemberId("A", 2L))
        val id = orders.findByOrderNoAndMemberId("A", 1L)!!.id!!
        singleQuery {
            val lines = items.findAllByOrderIdOrderByLineNo(id)
            assertEquals(listOf("L", "M"), lines.map { it.productOption.sku })
            assertEquals(listOf("W", null), lines.map { it.returnWarehouse?.warehouseCode })
            assertTrue(lines.all { it.productOption.product.productCode == "JK" && it.seller.sellerCode == "S" && it.brand.brandCode == "B" })
        }
    }

    @Test
    fun distinguishesMissingStockFromFullyReservedStock(
        @Autowired brands: BrandRepository,
        @Autowired sellers: SellerRepository,
        @Autowired products: ProductRepository,
        @Autowired options: ProductOptionRepository,
        @Autowired warehouses: WarehouseRepository,
        @Autowired inventory: InventoryRepository,
    ) {
        val product = product()
        val medium = save(ProductOption(product, "M", "BLACK", "M"))
        val large = save(ProductOption(product, "L", "BLACK", "L"))
        val missing = save(ProductOption(product, "XL", "BLACK", "XL"))
        val warehouse = save(Warehouse("W", "창고"))
        save(Inventory(medium, warehouse, 2, 2))
        save(Inventory(large, warehouse, 6, 1))
        save(Inventory(large, save(Warehouse("W2", "창고2")), 4))
        em.clear()

        assertEquals(product.brand.id, brands.findByBrandCode("B")?.id)
        assertEquals(product.seller.id, sellers.findBySellerCode("S")?.id)
        assertEquals(warehouse.id, warehouses.findByWarehouseCode("W")?.id)
        val id = products.findByProductCode("JK")!!.id!!
        assertEquals(large.id, options.findByProductIdAndColorCodeAndSizeCode(id, "BLACK", "L")?.id)
        assertNull(options.findByProductIdAndColorCodeAndSizeCode(id, "WHITE", "L"))
        assertEquals(medium.id, options.findBySku("M")?.id)
        singleQuery {
            val stock = inventory.findAllByProductOptionIdIn(listOf(medium.id!!, large.id!!, missing.id!!))
            val available = stock.associate { (it.productOption.sku to it.warehouse.warehouseCode) to it.onHandQuantity - it.reservedQuantity }
            assertEquals(mapOf(("M" to "W") to 0, ("L" to "W") to 5, ("L" to "W2") to 4), available)
        }
    }

    @Test
    fun keepsClaimsPromotionsAndGiftHistoryWithinOrder(
        @Autowired claims: ClaimRepository,
        @Autowired claimItems: ClaimItemRepository,
        @Autowired promotions: PromotionRepository,
        @Autowired applied: OrderItemPromotionRepository,
        @Autowired gifts: OrderGiftRepository,
    ) {
        val option = save(ProductOption(product(), "M", "BLACK", "M"))
        val promo = save(Promotion("WINTER", "겨울 행사", now, now.plusSeconds(60)))
        fun populate(number: String, recovered: Instant?): Long {
            val order = save(Order(number, 1L, "PAID", amount, now))
            val line = item(order, option, 1)
            val claim = save(Claim("C-$number", order, ClaimType.RETURN, "REQUESTED", "SIZE"))
            save(ClaimItem(claim, line, 1, amount))
            save(OrderItemPromotion(line, promo))
            save(OrderGift(order, promo, option, now, recovered))
            return order.id!!
        }

        val id = populate("A", now)
        populate("B", null)
        assertEquals(id, claims.findByClaimNo("C-A")?.order?.id)
        assertEquals("C-A", claims.findAllByOrderIdOrderByCreatedAtAscIdAsc(id).single().claimNo)
        assertEquals(promo.id, promotions.findByCampaignCode("WINTER")?.id)
        singleQuery {
            val line = claimItems.findAllByOrderIdOrderById(id).single()
            assertEquals("C-A", line.claim.claimNo)
            assertEquals(1, line.orderItem.lineNo)
            assertNull(line.exchangeOption)
        }
        singleQuery {
            val link = applied.findAllByOrderItemOrderId(id).single()
            assertEquals("WINTER", link.promotion.campaignCode)
            assertEquals(id, link.orderItem.order.id)
        }
        singleQuery {
            val gift = gifts.findAllByOrderIdOrderByIssuedAtAscIdAsc(id).single()
            assertEquals(now, gift.recoveredAt)
            assertEquals("WINTER", gift.promotion.campaignCode)
            assertEquals("JK", gift.giftOption.product.productCode)
        }
    }

    @Test
    fun filtersRulesByDocumentVersionAndInclusiveDates(@Autowired rules: PolicyRuleRepository) {
        val start = LocalDate.of(2026, 12, 1)
        val end = start.plusDays(30)
        fun rule(document: String, version: Int) =
            rules.save(PolicyRule(document, version, "$document-1", "MIN", amount, RuleUnit.KRW, start, end))

        val expected = rule("PR-001", 1)
        rule("PR-001", 2)
        rule("PR-002", 1)
        for (day in listOf(start, end)) {
            assertEquals(expected.id, rules.findEffectiveRules("PR-001", 1, day).single().id)
        }
        assertTrue(rules.findEffectiveRules("PR-001", 1, start.minusDays(1)).isEmpty())
        assertTrue(rules.findEffectiveRules("PR-001", 1, end.plusDays(1)).isEmpty())
    }
}

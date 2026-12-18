package ai.jhm.commerceagentserver.domain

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
import jakarta.persistence.PersistenceContext
import org.hibernate.Hibernate
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

@ActiveProfiles("test")
@SpringBootTest
@Transactional
class EntityMappingTest {
    @PersistenceContext
    private lateinit var em: EntityManager

    private val now = Instant.parse("2026-12-18T00:00:00Z")
    private val price = BigDecimal("99000.00")

    private fun <T : IdentityEntity> save(entity: T): T = entity.also(em::persist)

    private fun order(number: String) = save(Order(number, 1L, "PAID", price, now))

    private fun item(order: Order): OrderItem {
        val brand = save(Brand("B", "브랜드"))
        val seller = save(Seller("S", "판매자", SellerType.DIRECT))
        val product = save(Product("P", "재킷", brand, seller, price))
        val option = save(ProductOption(product, "SKU-M", "BLACK", "M"))
        return save(OrderItem(order, 1, option, brand, seller, 1, price, "DELIVERED", deliveredAt = now))
    }

    @Test
    fun loadsExchangeAndStockThroughLazyAssociations() {
        val order = order("A")
        val item = item(order)
        val replacement = save(ProductOption(item.productOption.product, "SKU-L", "BLACK", "L"))
        val stock = save(Inventory(replacement, save(Warehouse("W", "창고")), 5))
        val claim = save(Claim("C", order, ClaimType.EXCHANGE, "REQUESTED", "SIZE"))
        val line = save(ClaimItem(claim, item, 1, price, replacement))
        em.flush()
        em.clear()

        val loaded = em.find(ClaimItem::class.java, line.id!!)
        assertFalse(Hibernate.isInitialized(loaded.claim))
        assertFalse(Hibernate.isInitialized(loaded.orderItem))
        assertEquals(order.id, loaded.orderId)
        assertEquals(ClaimType.EXCHANGE, loaded.claim.claimType)
        assertEquals(loaded.claim.order.id, loaded.orderItem.order.id)
        assertEquals("M", loaded.orderItem.productOption.sizeCode)
        assertEquals(SellerType.DIRECT, loaded.orderItem.seller.sellerType)
        assertNull(loaded.orderItem.returnWarehouse)
        val inventory = em.find(Inventory::class.java, stock.id!!)
        assertEquals("L", loaded.exchangeOption?.sizeCode)
        assertEquals(inventory.productOption.id, loaded.exchangeOption?.id)
        assertEquals("W", inventory.warehouse.warehouseCode)
    }

    @Test
    fun rejectsItemFromAnotherOrder() {
        val claim = save(Claim("C", order("A"), ClaimType.RETURN, "REQUESTED", "SIZE"))
        val otherItem = item(order("B"))

        assertFailsWith<IllegalArgumentException> {
            em.persist(ClaimItem(claim, otherItem, 1, price))
        }
    }

    @Test
    fun loadsGiftAndPromotionAlongsidePolicyRule() {
        val item = item(order("A"))
        val promotion = save(Promotion("WINTER", "겨울 행사", now, now.plusSeconds(3600)))
        val applied = save(OrderItemPromotion(item, promotion))
        val gift = save(OrderGift(item.order, promotion, item.productOption, now))
        val start = LocalDate.of(2026, 12, 1)
        val rule = save(PolicyRule("PR-001", 1, "PR-001-2", "MIN_AMOUNT", price, RuleUnit.KRW, start, start.plusDays(30)))
        em.flush()
        em.clear()

        val loaded = em.find(OrderGift::class.java, gift.id!!)
        val link = em.find(OrderItemPromotion::class.java, applied.id!!)
        assertEquals(link.promotion.id, loaded.promotion.id)
        assertEquals(link.orderItem.order.id, loaded.order.id)
        assertEquals("SKU-M", loaded.giftOption.sku)
        assertNull(loaded.recoveredAt)
        val policy = em.find(PolicyRule::class.java, rule.id!!)
        assertEquals(RuleUnit.KRW, policy.unit)
        assertEquals(price, policy.ruleValue)
    }
}

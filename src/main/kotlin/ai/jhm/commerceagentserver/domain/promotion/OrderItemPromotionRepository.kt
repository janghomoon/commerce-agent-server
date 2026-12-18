package ai.jhm.commerceagentserver.domain.promotion

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface OrderItemPromotionRepository : JpaRepository<OrderItemPromotion, Long> {
    @EntityGraph(attributePaths = ["orderItem", "promotion"])
    fun findAllByOrderItemOrderId(orderId: Long): List<OrderItemPromotion>
}

package ai.jhm.commerceagentserver.domain.order

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface OrderItemRepository : JpaRepository<OrderItem, Long> {
    @EntityGraph(attributePaths = ["productOption.product", "brand", "seller", "returnWarehouse"])
    fun findAllByOrderIdOrderByLineNo(orderId: Long): List<OrderItem>
}

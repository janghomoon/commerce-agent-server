package ai.jhm.commerceagentserver.domain.promotion

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface OrderGiftRepository : JpaRepository<OrderGift, Long> {
    @EntityGraph(attributePaths = ["promotion", "giftOption.product"])
    fun findAllByOrderIdOrderByIssuedAtAscIdAsc(orderId: Long): List<OrderGift>
}

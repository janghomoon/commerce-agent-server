package ai.jhm.commerceagentserver.domain.claim

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface ClaimItemRepository : JpaRepository<ClaimItem, Long> {
    @EntityGraph(attributePaths = ["claim", "orderItem", "exchangeOption"])
    fun findAllByOrderIdOrderById(orderId: Long): List<ClaimItem>
}

package ai.jhm.commerceagentserver.domain.claim

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface ClaimRepository : JpaRepository<Claim, Long> {
    @EntityGraph(attributePaths = ["order"])
    fun findByClaimNo(claimNo: String): Claim?

    @EntityGraph(attributePaths = ["order"])
    fun findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId: Long): List<Claim>
}

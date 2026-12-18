package ai.jhm.commerceagentserver.domain.order

import org.springframework.data.jpa.repository.JpaRepository

interface OrderRepository : JpaRepository<Order, Long> {
    fun findByOrderNoAndMemberId(orderNo: String, memberId: Long): Order?
}

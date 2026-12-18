package ai.jhm.commerceagentserver.domain.catalog

import org.springframework.data.jpa.repository.JpaRepository

interface SellerRepository : JpaRepository<Seller, Long> {
    fun findBySellerCode(sellerCode: String): Seller?
}

package ai.jhm.commerceagentserver.domain.catalog

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface ProductRepository : JpaRepository<Product, Long> {
    @EntityGraph(attributePaths = ["brand", "seller"])
    fun findByProductCode(productCode: String): Product?
}

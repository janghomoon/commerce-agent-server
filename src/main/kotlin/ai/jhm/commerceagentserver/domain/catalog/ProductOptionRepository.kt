package ai.jhm.commerceagentserver.domain.catalog

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface ProductOptionRepository : JpaRepository<ProductOption, Long> {
    @EntityGraph(attributePaths = ["product"])
    fun findBySku(sku: String): ProductOption?

    fun findAllBySkuIn(skus: Collection<String>): List<ProductOption>

    @EntityGraph(attributePaths = ["product"])
    fun findByProductIdAndColorCodeAndSizeCode(productId: Long, colorCode: String, sizeCode: String): ProductOption?
}

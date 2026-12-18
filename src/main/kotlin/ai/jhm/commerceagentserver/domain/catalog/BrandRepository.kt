package ai.jhm.commerceagentserver.domain.catalog

import org.springframework.data.jpa.repository.JpaRepository

interface BrandRepository : JpaRepository<Brand, Long> {
    fun findByBrandCode(brandCode: String): Brand?
}

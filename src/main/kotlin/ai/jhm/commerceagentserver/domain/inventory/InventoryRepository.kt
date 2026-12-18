package ai.jhm.commerceagentserver.domain.inventory

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository

interface InventoryRepository : JpaRepository<Inventory, Long> {
    @EntityGraph(attributePaths = ["productOption", "warehouse"])
    fun findAllByProductOptionIdIn(optionIds: Collection<Long>): List<Inventory>
}

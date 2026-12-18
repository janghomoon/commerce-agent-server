package ai.jhm.commerceagentserver.domain.promotion

import org.springframework.data.jpa.repository.JpaRepository

interface PromotionRepository : JpaRepository<Promotion, Long> {
    fun findByCampaignCode(campaignCode: String): Promotion?
}

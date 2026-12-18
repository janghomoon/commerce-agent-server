package ai.jhm.commerceagentserver.domain.policy

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface PolicyRuleRepository : JpaRepository<PolicyRule, Long> {
    @Query(
        """
        select r from PolicyRule r
        where r.policyId = :policyId and r.version = :version
          and :asOf between r.effectiveFrom and r.effectiveTo
        order by r.chunkId, r.ruleCode
        """,
    )
    fun findEffectiveRules(policyId: String, version: Int, asOf: LocalDate): List<PolicyRule>
}

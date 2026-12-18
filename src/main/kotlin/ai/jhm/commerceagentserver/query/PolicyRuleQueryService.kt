package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.policy.PolicyRuleRepository
import ai.jhm.commerceagentserver.query.dto.PolicyRuleDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
@Transactional(readOnly = true)
class PolicyRuleQueryService(private val rules: PolicyRuleRepository) {
    fun findEffectiveRules(policyId: String, version: Int, asOf: LocalDate): List<PolicyRuleDto> =
        rules.findEffectiveRules(policyId, version, asOf).map {
            PolicyRuleDto(
                policyId = it.policyId,
                version = it.version,
                chunkId = it.chunkId,
                ruleCode = it.ruleCode,
                ruleValue = it.ruleValue,
                unit = it.unit,
                effectiveFrom = it.effectiveFrom,
                effectiveTo = it.effectiveTo,
            )
        }
}

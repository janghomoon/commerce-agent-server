package ai.jhm.commerceagentserver.query.dto

import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import java.math.BigDecimal
import java.time.LocalDate

data class PolicyRuleDto(
    val policyId: String,
    val version: Int,
    val chunkId: String,
    val ruleCode: String,
    val ruleValue: BigDecimal,
    val unit: RuleUnit,
    val effectiveFrom: LocalDate,
    val effectiveTo: LocalDate,
)

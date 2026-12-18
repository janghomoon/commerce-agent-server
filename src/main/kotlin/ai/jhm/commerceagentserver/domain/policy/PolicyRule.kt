package ai.jhm.commerceagentserver.domain.policy

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.math.BigDecimal
import java.time.LocalDate

@Entity
@Table(
    name = "policy_rule",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["policy_id", "version", "chunk_id", "rule_code"]),
    ],
)
class PolicyRule(
    @Column(name = "policy_id", nullable = false, length = 50)
    val policyId: String,
    @Column(name = "version", nullable = false)
    val version: Int,
    @Column(name = "chunk_id", nullable = false, length = 80)
    val chunkId: String,
    @Column(name = "rule_code", nullable = false, length = 60)
    val ruleCode: String,
    @Column(name = "rule_value", nullable = false, precision = 15, scale = 2)
    val ruleValue: BigDecimal,
    @Enumerated(EnumType.STRING)
    @Column(name = "unit", nullable = false, length = 20)
    val unit: RuleUnit,
    @Column(name = "effective_from", nullable = false)
    val effectiveFrom: LocalDate,
    @Column(name = "effective_to", nullable = false)
    val effectiveTo: LocalDate,
) : IdentityEntity()

enum class RuleUnit {
    DAYS,
    KRW,
    COUNT,
}

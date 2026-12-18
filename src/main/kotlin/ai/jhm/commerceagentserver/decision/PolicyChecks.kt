package ai.jhm.commerceagentserver.decision

import ai.jhm.commerceagentserver.domain.policy.RuleUnit
import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.reader.PolicyChunk
import ai.jhm.commerceagentserver.query.PolicyRuleQueryService
import ai.jhm.commerceagentserver.query.dto.PolicyRuleDto
import org.springframework.dao.DataAccessException
import org.springframework.transaction.TransactionException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun Instant.seoulDate(): LocalDate = atZone(ZoneId.of("Asia/Seoul")).toLocalDate()

internal class MissingFact(val reason: ReasonCode, cause: Throwable? = null) : RuntimeException(cause)

internal inline fun <T : Any> readFact(reason: ReasonCode, query: () -> T?): T = try {
    query() ?: throw MissingFact(reason)
} catch (e: DataAccessException) {
    throw MissingFact(reason, e)
} catch (e: TransactionException) {
    throw MissingFact(reason, e)
}

// 요청별로 근거 조항과 수치 규칙을 보관한다. 여러 버전이 동시에 유효하면 임의 선택하지 않는다.
internal class PolicyChecks(private val cache: PolicyCacheService, private val rules: PolicyRuleQueryService) {
    private val cited = linkedSetOf<PolicySource>()
    private val documents = mutableMapOf<LocalDate, List<PolicyChunk>>()
    private val values = mutableMapOf<Triple<String, Int, LocalDate>, List<PolicyRuleDto>>()

    val sources: List<PolicySource> get() = cited.toList()

    fun cite(date: LocalDate, vararg ids: String, brand: String = "ALL", campaign: String = "ALL") {
        val scope = PolicyQuery(brand = brand, campaign = campaign, asOf = date)
        val chunks = documents.getOrPut(date) { cache.list(PolicyQuery(asOf = date)) }
        for (id in ids) {
            val doc = id.substringBeforeLast('-')
            val type = if (doc.startsWith("QA-")) "manual" else "policy"
            val chunk = chunks.singleOrNull {
                it.chunkId == id && it.metadata.documentId == doc && it.metadata.documentType == type && scope.matches(it.metadata)
            } ?: throw MissingFact(ReasonCode.POLICY_UNKNOWN)
            val version = chunk.metadata.version
            if (cited.any { it.documentId == doc && it.version != version }) throw MissingFact(ReasonCode.POLICY_UNKNOWN)
            cited += PolicySource(doc, version, id)
        }
    }

    fun value(date: LocalDate, chunkId: String, code: String, unit: RuleUnit): BigDecimal {
        val source = cited.single { it.chunkId == chunkId }
        val document = Triple(source.documentId, source.version, date)
        val rows = values.getOrPut(document) {
            readFact(ReasonCode.POLICY_UNKNOWN) { rules.findEffectiveRules(source.documentId, source.version, date) }
        }
        val value = rows.singleOrNull { it.chunkId == chunkId && it.ruleCode == code && it.unit == unit }?.ruleValue
        if (value == null || value.signum() <= 0 || value.stripTrailingZeros().scale() > 0) {
            throw MissingFact(ReasonCode.POLICY_UNKNOWN)
        }
        return value
    }
}

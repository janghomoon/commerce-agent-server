package ai.jhm.commerceagentserver.query.dto

import ai.jhm.commerceagentserver.domain.claim.ClaimType
import java.math.BigDecimal
import java.time.Instant

data class ClaimDto(
    val claimNo: String,
    val claimType: ClaimType,
    val status: String,
    val reasonCode: String,
    val createdAt: Instant,
    val completedAt: Instant?,
    val items: List<ClaimItemDto>,
)

data class ClaimItemDto(
    val lineNo: Int,
    val quantity: Int,
    val allocatedAmount: BigDecimal,
    val exchangeSku: String?,
)

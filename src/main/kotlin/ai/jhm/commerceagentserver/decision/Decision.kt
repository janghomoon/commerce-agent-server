package ai.jhm.commerceagentserver.decision

import jakarta.validation.Valid
import jakarta.validation.constraints.Positive
import java.math.BigDecimal
import java.time.Instant

data class OrderInquiry(val orderNo: String, val memberId: Long, val requestedAt: Instant)

data class ItemRequest(
    @field:Positive val lineNo: Int?,
    @field:Positive val quantity: Int?,
    val worn: Boolean?,
    val tagAttached: Boolean?,
)

data class ExchangeRequest(@field:Valid val item: ItemRequest, val sizeCode: String?, val colorCode: String? = null)

enum class Decision { AVAILABLE, UNAVAILABLE, NEED_MORE_INFO, REVIEW_REQUIRED }

enum class ReasonCode(val decision: Decision) {
    ELIGIBLE(Decision.AVAILABLE),
    BRAND_EXCEPTION(Decision.AVAILABLE),
    GIFT_RETURN(Decision.AVAILABLE),
    GIFT_KEEP(Decision.AVAILABLE),
    GIFT_RECOVERED(Decision.AVAILABLE),
    SINGLE_PICKUP(Decision.AVAILABLE),
    SPLIT_PICKUP(Decision.AVAILABLE),

    PERIOD_EXPIRED(Decision.UNAVAILABLE),
    WORN(Decision.UNAVAILABLE),
    TAG_REMOVED(Decision.UNAVAILABLE),
    QUANTITY_EXCEEDED(Decision.UNAVAILABLE),
    CLAIM_PENDING(Decision.UNAVAILABLE),
    COLOR_CHANGE(Decision.UNAVAILABLE),
    SAME_SIZE(Decision.UNAVAILABLE),
    EXCHANGE_LIMIT(Decision.UNAVAILABLE),
    SALE_RESTRICTED(Decision.UNAVAILABLE),
    OPTION_NOT_FOUND(Decision.UNAVAILABLE),
    OUT_OF_STOCK(Decision.UNAVAILABLE),

    ITEM_REQUIRED(Decision.NEED_MORE_INFO),
    QUANTITY_REQUIRED(Decision.NEED_MORE_INFO),
    SIZE_REQUIRED(Decision.NEED_MORE_INFO),
    WEAR_REQUIRED(Decision.NEED_MORE_INFO),
    TAG_REQUIRED(Decision.NEED_MORE_INFO),
    SYMPTOM_REQUIRED(Decision.NEED_MORE_INFO),
    EVIDENCE_REQUIRED(Decision.NEED_MORE_INFO),
    SEAM_EVIDENCE(Decision.NEED_MORE_INFO),
    SHRINKAGE(Decision.NEED_MORE_INFO),
    DYE_TRANSFER(Decision.NEED_MORE_INFO),

    ORDER_UNKNOWN(Decision.REVIEW_REQUIRED),
    DELIVERY_UNKNOWN(Decision.REVIEW_REQUIRED),
    POLICY_UNKNOWN(Decision.REVIEW_REQUIRED),
    HISTORY_UNKNOWN(Decision.REVIEW_REQUIRED),
    INVENTORY_UNKNOWN(Decision.REVIEW_REQUIRED),
    PROMOTION_UNKNOWN(Decision.REVIEW_REQUIRED),
    ALLOCATION_UNKNOWN(Decision.REVIEW_REQUIRED),
    GIFT_UNKNOWN(Decision.REVIEW_REQUIRED),
    GIFT_LOST(Decision.REVIEW_REQUIRED),
    ROUTE_UNKNOWN(Decision.REVIEW_REQUIRED),
    INSPECTION(Decision.REVIEW_REQUIRED),
}

data class PolicySource(val documentId: String, val version: Int, val chunkId: String)

enum class Symptom { ZIPPER, SEAM, SHRINKAGE, DYE_TRANSFER }

enum class Evidence {
    ZIPPED_PHOTO,
    OCCURRENCE_DESCRIPTION,
    SEAM_CLOSEUP,
    PRODUCT_PHOTO,
    CARE_LABEL,
    WASH_METHOD,
    DRY_METHOD,
    DEFORMATION_PHOTO,
    STAIN_PHOTO,
}

data class DecisionResult(
    val reasonCode: ReasonCode,
    val sources: List<PolicySource> = emptyList(),
    val availableStock: Long? = null,
    val returnEligible: Boolean? = null,
    val remainingAmount: BigDecimal? = null,
    val giftReturnRequired: Boolean? = null,
    val pickupGroups: List<List<Int>>? = null,
    val missingEvidence: Set<Evidence> = emptySet(),
) {
    val decision: Decision get() = reasonCode.decision
    val canPackTogether: Boolean? get() = pickupGroups?.let { it.size == 1 }
}

package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.decision.DecisionResult
import ai.jhm.commerceagentserver.decision.Evidence
import ai.jhm.commerceagentserver.decision.ReasonCode
import java.util.Locale

private val evidenceLabels = mapOf(
    Evidence.ZIPPED_PHOTO to "지퍼를 끝까지 올린 사진",
    Evidence.OCCURRENCE_DESCRIPTION to "문제가 발생한 상황 설명",
    Evidence.SEAM_CLOSEUP to "봉제 부위 근접 사진",
    Evidence.PRODUCT_PHOTO to "상품 전체 사진",
    Evidence.CARE_LABEL to "세탁 라벨",
    Evidence.WASH_METHOD to "세탁 방법",
    Evidence.DRY_METHOD to "건조 방법",
    Evidence.DEFORMATION_PHOTO to "변형된 부분 사진",
    Evidence.STAIN_PHOTO to "이염 부위 사진",
)

internal fun DecisionResult.message(intent: Intent): String = when (reasonCode) {
    ReasonCode.ELIGIBLE, ReasonCode.BRAND_EXCEPTION -> if (intent == Intent.EXCHANGE) {
        "교환 가능합니다. 현재 가용 재고는 ${availableStock}개이며 예약된 상태는 아닙니다."
    } else {
        "반품 가능합니다."
    }
    ReasonCode.GIFT_RETURN -> "반품 후 행사 대상 잔액은 ${String.format(Locale.KOREA, "%,.0f", remainingAmount)}원입니다. 사은품도 함께 보내 주세요."
    ReasonCode.GIFT_KEEP -> "반품 가능하며 사은품은 보유하셔도 됩니다."
    ReasonCode.GIFT_RECOVERED -> "반품 가능하며 이미 회수된 사은품은 다시 보내지 않으셔도 됩니다."
    ReasonCode.SINGLE_PICKUP -> "선택한 상품을 한 상자에 포장해 주세요."
    ReasonCode.SPLIT_PICKUP ->
        "다음 그룹별로 따로 포장해 주세요. " +
            pickupGroups.orEmpty().joinToString(" / ") { group -> group.joinToString { "${it}번" } }
    ReasonCode.PERIOD_EXPIRED -> "접수 기한이 지났습니다."
    ReasonCode.WORN -> "착용한 상품은 단순 변심으로 처리할 수 없습니다."
    ReasonCode.TAG_REMOVED -> "택이 제거된 상품은 단순 변심으로 처리할 수 없습니다."
    ReasonCode.QUANTITY_EXCEEDED -> "요청 수량이 처리 가능한 수량을 초과했습니다."
    ReasonCode.CLAIM_PENDING -> "이미 처리 중인 요청이 있습니다."
    ReasonCode.COLOR_CHANGE -> "다른 색상으로 교환할 수 없습니다."
    ReasonCode.SAME_SIZE -> "현재 주문과 같은 사이즈입니다."
    ReasonCode.EXCHANGE_LIMIT -> "가능한 교환 횟수를 초과했습니다."
    ReasonCode.SALE_RESTRICTED -> "해당 행사 상품은 교환이 제한됩니다."
    ReasonCode.OPTION_NOT_FOUND -> "해당 사이즈 옵션을 찾을 수 없습니다."
    ReasonCode.OUT_OF_STOCK -> "요청 수량에 비해 재고가 부족합니다."
    ReasonCode.ITEM_REQUIRED -> "주문 상품 중 몇 번 상품인지 알려 주세요."
    ReasonCode.QUANTITY_REQUIRED -> "신청할 수량을 입력해 주세요. 예를 들어 1개로 입력하세요."
    ReasonCode.SIZE_REQUIRED -> "변경할 사이즈만 입력해 주세요. 예를 들어 L로 입력하세요."
    ReasonCode.WEAR_REQUIRED -> "상품을 착용하셨나요?"
    ReasonCode.TAG_REQUIRED -> "상품에 택이 붙어 있나요?"
    ReasonCode.SYMPTOM_REQUIRED -> "불량 증상을 선택하거나 직접 입력해 주세요."
    ReasonCode.SEAM_EVIDENCE, ReasonCode.EVIDENCE_REQUIRED, ReasonCode.SHRINKAGE, ReasonCode.DYE_TRANSFER ->
        "검수에 필요한 자료를 알려 주세요. " + missingEvidence.joinToString { evidenceLabels.getValue(it) }
    ReasonCode.INSPECTION -> "검수 후 담당자가 처리 가능 여부를 확인해야 합니다."
    ReasonCode.ORDER_UNKNOWN -> "주문을 확인할 수 없습니다. 주문번호를 확인해 주세요."
    ReasonCode.INVENTORY_UNKNOWN -> "재고를 확인할 수 없어 담당자 확인이 필요합니다."
    ReasonCode.GIFT_LOST -> "사은품 분실로 담당자 확인이 필요합니다."
    else -> "현재 정보로는 확정할 수 없어 담당자 확인이 필요합니다."
}

package ai.jhm.commerceagentserver.decision

import java.time.LocalDate

internal fun PolicyChecks.assessDefect(date: LocalDate, symptoms: Set<Symptom>, evidence: Set<Evidence>): DecisionResult {
    if (symptoms.isEmpty()) return DecisionResult(ReasonCode.SYMPTOM_REQUIRED)
    val required = mutableSetOf<Evidence>()
    if (Symptom.ZIPPER in symptoms) {
        cite(date, "QA-001-1")
        required += setOf(Evidence.ZIPPED_PHOTO, Evidence.OCCURRENCE_DESCRIPTION)
    }
    if (Symptom.SEAM in symptoms) {
        cite(date, "QA-001-2")
        required += setOf(Evidence.SEAM_CLOSEUP, Evidence.PRODUCT_PHOTO)
    }
    if (Symptom.ZIPPER in symptoms || Symptom.SEAM in symptoms) cite(date, "QA-001-3")
    if (Symptom.SHRINKAGE in symptoms) {
        cite(date, "QA-002-1")
        required += setOf(Evidence.CARE_LABEL, Evidence.WASH_METHOD, Evidence.DRY_METHOD, Evidence.DEFORMATION_PHOTO)
    }
    if (Symptom.DYE_TRANSFER in symptoms) {
        cite(date, "QA-002-2")
        required += setOf(Evidence.STAIN_PHOTO, Evidence.PRODUCT_PHOTO, Evidence.WASH_METHOD)
    }
    val missing = required - evidence
    val reason = when {
        missing.isEmpty() -> ReasonCode.INSPECTION
        symptoms.size > 1 -> ReasonCode.EVIDENCE_REQUIRED
        Symptom.SEAM in symptoms -> ReasonCode.SEAM_EVIDENCE
        Symptom.SHRINKAGE in symptoms -> ReasonCode.SHRINKAGE
        Symptom.DYE_TRANSFER in symptoms -> ReasonCode.DYE_TRANSFER
        else -> ReasonCode.EVIDENCE_REQUIRED
    }
    return DecisionResult(reason, missingEvidence = missing)
}

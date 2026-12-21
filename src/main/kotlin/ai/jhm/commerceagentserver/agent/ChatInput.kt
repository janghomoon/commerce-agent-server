package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.decision.Evidence
import ai.jhm.commerceagentserver.decision.Symptom
import ai.jhm.commerceagentserver.privacy.ConsultationPrivacy

// 모델이 회원 번호, 착용 여부, 수량 등을 임의로 채우지 않도록 사용자 입력에서만 추출한다.
internal class ChatInput(val text: String) {
    private val compact = text.replace(Regex("\\s+"), "")
    private fun has(pattern: String) = Regex(pattern).containsMatchIn(compact)

    val orders = ConsultationPrivacy.orderNumber.findAll(text.uppercase())
        .map { it.value }.distinct().toList()
    private val lines = Regex("(?<![0-9A-Za-z])([0-9]{1,3})\\s*번(?!째)").findAll(text)
        .map { it.groupValues[1].toInt() }.distinct().toList()
    private val product = listOf("바지", "재킷", "조끼", "모자")
        .filter { it in compact && (it != "모자" || !has("모자도|사은품|증정")) }.singleOrNull()
    private val sizes = Regex("(?<![A-Z0-9])(XXL|XL|XS|L|M|S)(?![A-Z0-9])").findAll(text.uppercase())
        .map { it.value }.toList()
    private val size = sizes.lastOrNull()
    private val quantities = Regex("(?<![0-9A-Za-z-])([0-9]{1,4})\\s*(개|장|벌)").findAll(text)
        .map { it.groupValues[1].toInt() }.distinct().toList()
    val mixedQuantities = quantities.size > 1
    private val quantity = quantities.singleOrNull() ?: if (has("한개|한장|한벌")) 1 else null
    private val worn = when {
        has("미착용|안입|안착용|착용한적없|착용안|착용하지않|입지않|입은적없") -> false
        has("입었|입어봤|착용했|착용함") -> true
        else -> null
    }
    private val tag = when {
        has("(택|태그)(은|이|도|을)?(없|제거|뗐|떼|잘랐|안붙)") -> false
        has("(택|태그)(은|이|도|을)?(있|부착|그대로|붙어|안뗐|달려)") -> true
        else -> null
    }
    private val symptoms = buildSet {
        if (has("지퍼|잠금장치")) add(Symptom.ZIPPER)
        if (has("봉제|실밥|터졌")) add(Symptom.SEAM)
        if (has("수축|줄었|변형")) add(Symptom.SHRINKAGE)
        if (has("이염|물들")) add(Symptom.DYE_TRANSFER)
    }

    private val allItems = has("전체(?!사진)|전부|모두")
    private val giftLost = has("분실|잃어버")
    private val evidence = buildSet {
        if (has("없|못|안찍")) return@buildSet
        addAll(Evidence.entries.filter { it.name in text.uppercase() })
        if (has("지퍼.*올린사진")) add(Evidence.ZIPPED_PHOTO)
        if (has("상황설명|발생상황")) add(Evidence.OCCURRENCE_DESCRIPTION)
        if (has("봉제.*근접사진")) add(Evidence.SEAM_CLOSEUP)
        if (has("상품전체사진")) add(Evidence.PRODUCT_PHOTO)
    }
    private val confirmation = when (compact.trimEnd('.', '!')) {
        "네", "예", "맞아요", "응" -> true
        "아니요", "아니오", "아뇨" -> false
        else -> null
    }
    private val colorChange = has("색상변경|다른색|색깔변경|색상도|색깔도")

    // 숫자만 보낸 경우에는 직전에 물어본 항목의 단위만 보완한다.
    fun guided(previous: ChatState): ChatInput {
        if (previous.pending == "ORDER_REQUIRED") {
            val number = orders.singleOrNull() ?: return this
            if (orderAnswer.matches(compact.uppercase())) return ChatInput(number)
        }
        if (!positiveCount.matches(text.trim())) return this
        return when (previous.pending) {
            "ITEM_REQUIRED" -> ChatInput("${compact}번")
            "QUANTITY_REQUIRED" -> ChatInput("${compact}개")
            else -> this
        }
    }

    // 문장 전체가 명시적 업무 요청 또는 대기 중인 질문의 답일 때만 모델을 생략한다.
    fun directIntent(previous: ChatState): Intent? {
        val value = compact.uppercase().trimEnd('.', '!', '?')
        if (value.length > 100 || orders.size > 1 || sizes.size > 1 || mixedQuantities) return null
        if (policyRequest.matches(value)) return Intent.POLICY
        val command = commandPattern.find(value)
        if (command != null) {
            val rest = value.removeRange(command.range)
            if (!factsOnly(rest)) return null
            return when (command.groupValues[1]) {
                "교환" -> Intent.EXCHANGE
                "반품" -> Intent.RETURN
                "합포장" -> Intent.PICKUP
                "불량" -> Intent.DEFECT
                else -> Intent.ORDER
            }
        }
        if (previous.intent == Intent.UNKNOWN && orders.singleOrNull() == value) return Intent.ORDER
        if (previous.intent == Intent.UNKNOWN || previous.pending == null) return null
        if (confirmation != null && previous.pending in setOf("WEAR_REQUIRED", "TAG_REQUIRED")) return previous.intent
        if (!factsOnly(value)) return null
        val answersQuestion = when (previous.pending) {
            "ORDER_REQUIRED" -> orders.isNotEmpty()
            "ITEM_REQUIRED" -> lines.isNotEmpty() || product != null || allItems
            "SIZE_REQUIRED" -> size != null
            "QUANTITY_REQUIRED" -> quantity != null
            "WEAR_REQUIRED" -> worn != null
            "TAG_REQUIRED" -> tag != null
            "SYMPTOM_REQUIRED" -> symptoms.isNotEmpty()
            "EVIDENCE_REQUIRED", "SEAM_EVIDENCE", "SHRINKAGE", "DYE_TRANSFER" -> evidence.isNotEmpty()
            else -> false
        }
        return previous.intent.takeIf { answersQuestion }
    }

    private fun factsOnly(value: String): Boolean {
        val normalized = orders.singleOrNull()?.let {
            value.removePrefix(it).removePrefix("주문을").removePrefix("주문")
        } ?: value
        return factPattern.replace(normalized, "").isEmpty()
    }

    private companion object {
        val orderAnswer = Regex("(?:주문번호(?:는)?)?[A-Z][0-9]{3,}(?:입니다|이요|요)?[.!]?")
        val positiveCount = Regex("[1-9][0-9]{0,2}")
        val commandPattern = Regex("(주문조회|주문내역|주문정보|교환|반품|합포장|불량)(?:하고싶어요|가능한가요|해주세요|할게요|요)?")
        val policyRequest = Regex("(?:교환|반품|사은품|합포장|재고|불량|배송|기한)+(?:정책|규정)(?:알려주세요)?")
        val factPattern = Regex(
            "(?:XXL|XL|XS|L|M|S)(?:사이즈)?(?:으로|로)?(?:요)?|(?:각)?(?:[0-9]{1,4}|한)(?:개|벌|장)(?:요)?|" +
                "[0-9]{1,3}번|재킷|바지|조끼|모자|전체|전부|모두|미착용|안입었(?:고|어요)|착용했어요|입었어요|" +
                "(?:택|태그)(?:은|이|도|을)?(?:있어요|있음|없어요|없음|부착|붙어있어요|그대로)|" +
                "지퍼|봉제|이염|수축|상품전체사진|봉제근접사진|상황설명|[.,]",
        )
    }

    fun intent(previous: Intent): Intent = when {
        has("(반품|환불)(말고|대신).{0,15}교환") -> Intent.EXCHANGE
        has("교환(말고|대신).{0,15}(반품|환불)") -> Intent.RETURN
        has("정책|규정|일반기준") -> Intent.POLICY
        has("불량|하자") || symptoms.isNotEmpty() -> Intent.DEFECT
        has("합포장|한상자|한박스|따로포장|회수지") -> Intent.PICKUP
        has("반품|돌려보|사은품|환불") -> Intent.RETURN
        has("교환|바꾸|바꿔|바꿀|사이즈변경") -> Intent.EXCHANGE
        has("주문조회|주문내역|주문정보") -> Intent.ORDER
        previous != Intent.UNKNOWN && (
            orders.isNotEmpty() || ConsultationPrivacy.ORDER_MARKER in text || lines.isNotEmpty() || product != null ||
                size != null || quantity != null || worn != null || tag != null || confirmation != null ||
                allItems || colorChange || giftLost || evidence.isNotEmpty()
            ) -> previous
        orders.isNotEmpty() || ConsultationPrivacy.ORDER_MARKER in text -> Intent.ORDER
        else -> Intent.UNKNOWN
    }

    fun merge(previous: ChatState, intent: Intent): ChatState {
        val order = orders.singleOrNull() ?: previous.orderNo
        val changedOrder = previous.orderNo != null && previous.orderNo != order
        val changedItem = (previous.lines.isNotEmpty() && lines.isNotEmpty() && lines != previous.lines) ||
            (previous.product != null && product != null && product != previous.product) ||
            (previous.allItems && (lines.isNotEmpty() || product != null)) ||
            (previous.product != null && lines.isNotEmpty()) || (previous.lines.isNotEmpty() && product != null)
        val reset = changedOrder || changedItem || intent != previous.intent ||
            (allItems && !previous.allItems && (previous.lines.isNotEmpty() || previous.product != null))
        val old = if (reset) ChatState() else previous
        return ChatState(
            intent = intent,
            orderNo = order,
            product = product ?: old.product,
            lines = lines.ifEmpty { old.lines },
            allItems = allItems || old.allItems,
            colorChange = colorChange || old.colorChange,
            policyQuestion = if (intent == Intent.POLICY) {
                ConsultationPrivacy.mask(if (has("정책|규정|기준")) text else old.policyQuestion ?: text)
            } else {
                null
            },
            size = size ?: old.size,
            quantity = if (mixedQuantities) null else quantity ?: old.quantity,
            worn = worn ?: confirmation?.takeIf { old.pending == "WEAR_REQUIRED" } ?: old.worn,
            tagAttached = tag ?: confirmation?.takeIf { old.pending == "TAG_REQUIRED" } ?: old.tagAttached,
            giftLost = giftLost || old.giftLost,
            symptoms = old.symptoms + symptoms,
            evidence = old.evidence + evidence,
        )
    }
}

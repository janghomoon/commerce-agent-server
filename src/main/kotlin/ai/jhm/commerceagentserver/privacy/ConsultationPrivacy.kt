package ai.jhm.commerceagentserver.privacy

internal object ConsultationPrivacy {
    val orderNumber = Regex("(?<![a-zA-Z0-9])[a-zA-Z][0-9]{3,}(?![a-zA-Z0-9])")
    const val ORDER_MARKER = "[주문번호]"

    private val email = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val phone = Regex("""(?<!\d)(?:\+82[ .-]?0?|0)(?:2|[1-6][0-9]|70)[ .-]?\d{3,4}[ .-]?\d{4}(?!\d)""")
    private val longNumber = Regex("""(?<!\d)\+?\d(?:[ -]?\d){9,}(?!\d)""")
    private val name = Regex("""(?:이름|성명|수령인|받는\s*분)(?:은|는|이)?\s*[:=]?\s*[가-힣]{2,5}""")
    private val address = Regex("""(?:배송지\s*주소|주소|배송지)(?:는|은)?\s*(?:[:=]\s*|\s+)[^\r\n;]+""")
    private val member = Regex("""(?:회원\s*(?:번호|[iI][dD]))(?:는|은)?\s*[:=]?\s*\d+""")

    // 주문번호는 서버가 주문 소유권을 확인할 때만 원래 값을 사용한다.
    fun forProcessing(text: String): String {
        var result = text
        for (pattern in listOf(address, email, member, longNumber, phone, name)) {
            result = pattern.replace(result, "[비공개]")
        }
        return result
    }

    fun mask(text: String): String = orderNumber.replace(forProcessing(text), ORDER_MARKER)
}

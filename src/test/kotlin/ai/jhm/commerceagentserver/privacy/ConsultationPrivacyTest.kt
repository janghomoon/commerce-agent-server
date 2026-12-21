package ai.jhm.commerceagentserver.privacy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ConsultationPrivacyTest {
    @Test
    fun removesContactDetailsAndIdentifiers() {
        val samples = listOf(
            "010-1234-5678", "+82 10 1234 5678", "0212345678", "01012345678",
            "demo+tag@example.org", "900101-1234567", "1234 5678 9012 3456",
            "성명: 홍길동", "이름은 김가상", "주소: 서울시 예시구 가상로 1", "회원번호 1001",
        )
        samples.forEach {
            assertEquals("[비공개]", ConsultationPrivacy.mask(it))
        }
    }

    @Test
    fun preservesOrderForLookupAndMasksItInText() {
        val text = "a123입니다. L로 교환 1개 300,000원 CAP30"
        assertEquals(text, ConsultationPrivacy.forProcessing(text))
        val safe = ConsultationPrivacy.mask(text)
        assertEquals("[주문번호]입니다. L로 교환 1개 300,000원 CAP30", safe)
        assertEquals(safe, ConsultationPrivacy.mask(safe))
        assertFalse("A123" in ConsultationPrivacy.forProcessing("A123@example.org"))
    }
}

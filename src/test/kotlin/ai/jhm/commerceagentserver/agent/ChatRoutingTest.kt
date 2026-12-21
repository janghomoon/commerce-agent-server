package ai.jhm.commerceagentserver.agent

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatRoutingTest {
    @Test
    fun routesOnlyExplicitCommandsAndAnswersToThePendingQuestion() {
        val start = ChatState()
        val size = ChatState(Intent.EXCHANGE, "A123", pending = "SIZE_REQUIRED")
        assertEquals(Intent.ORDER, ChatInput("A123 주문 조회").directIntent(start))
        assertEquals(Intent.EXCHANGE, ChatInput("A123 L로 교환 1개 미착용 택 부착").directIntent(start))
        assertEquals(Intent.EXCHANGE, ChatInput("L로요. 미착용 1개 택 부착").directIntent(size))
        assertEquals(Intent.POLICY, ChatInput("교환 재고 정책").directIntent(size))
        assertEquals(Intent.RETURN, ChatInput("반품할게요").directIntent(size))
        assertEquals(Intent.DEFECT, ChatInput("A123 지퍼 불량").directIntent(start))
        assertEquals(Intent.PICKUP, ChatInput("D406 전체 합포장 가능한가요?").directIntent(start))
        assertEquals(Intent.EXCHANGE, ChatInput("반품 말고 교환").intent(Intent.RETURN))
        assertEquals(Intent.EXCHANGE, ChatInput("환불 대신 L 사이즈로 교환할게요").intent(Intent.UNKNOWN))
        assertEquals(Intent.RETURN, ChatInput("교환 대신 그냥 환불해주세요").intent(Intent.EXCHANGE))
        assertNull(ChatInput("네").directIntent(size))
        assertNull(ChatInput("L").directIntent(start))
        assertNull(ChatInput("1개").directIntent(size))
        assertNull(ChatInput("L로요").directIntent(size.copy(pending = null)))
    }

    @Test
    fun sendsAmbiguousAndCompoundInputToModel() {
        val previous = ChatState(Intent.EXCHANGE, "A123", pending = "SIZE_REQUIRED")
        listOf("L, M", "L 말고 M은 어때요?", "L로 교환 안 되면 반품", "교환 취소", "A123 B204 교환", "교환 말고 반품", "1개와 2개 반품").forEach {
            assertNull(ChatInput(it).directIntent(previous), it)
        }
    }
}

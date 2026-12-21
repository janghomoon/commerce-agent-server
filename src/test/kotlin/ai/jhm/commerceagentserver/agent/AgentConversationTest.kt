package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.domain.agent.AgentMessageRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@ActiveProfiles("test")
@SpringBootTest
@Transactional
class AgentConversationTest @Autowired constructor(
    private val store: ConversationStore,
    private val messages: AgentMessageRepository,
) {
    @Test
    fun storesSeparateMessagesAndRejectsForeignExpiredAndStaleSessions() {
        val time = Instant.parse("2026-12-18T05:00:00Z")
        val first = store.load(null, 1, time)
        val state = ChatState(Intent.ORDER, orderNo = "A123")
        val reply = ChatResponse(first.id, "재킷", Intent.ORDER, null, "ORDER_SUMMARY")
        store.append(first, 1, time, "주문", state, reply)
        val loaded = store.load(first.id, 1, time)
        assertEquals(state, loaded.state)
        assertEquals(listOf("ASSISTANT", "TOOL", "USER"), messages.findTop12BySessionIdOrderByIdDesc(first.id).map { it.role })
        assertEquals(HttpStatus.NOT_FOUND, assertFailsWith<ResponseStatusException> { store.load(first.id, 2, time) }.statusCode)
        assertEquals(HttpStatus.NOT_FOUND, assertFailsWith<ResponseStatusException> { store.load(first.id, 1, time.plusSeconds(1800)) }.statusCode)
        store.append(loaded, 1, time.plusSeconds(1), "다시", state, reply)
        val stale = assertFailsWith<ResponseStatusException> { store.append(loaded, 1, time.plusSeconds(2), "중복", state, reply) }
        assertEquals(HttpStatus.CONFLICT, stale.statusCode)
    }

    @Test
    fun resetsFactsAndDoesNotFillUnknownInputs() {
        val initial = ChatInput("A123 L로 교환").merge(ChatState(), Intent.EXCHANGE)
        assertNull(initial.worn)
        assertNull(initial.quantity)
        assertNull(initial.tagAttached)
        val complete = ChatInput("안 입었고 택도 있어요. 1개").merge(initial, Intent.EXCHANGE)
        assertFalse(complete.worn!!)
        assertTrue(complete.tagAttached!!)
        assertEquals(1, complete.quantity)
        assertEquals(ChatState(Intent.EXCHANGE, "B204"), ChatInput("B204").merge(complete, Intent.EXCHANGE))
        assertEquals(ChatState(Intent.RETURN, "A123"), ChatInput("반품").merge(complete, Intent.RETURN))
        val another = ChatInput("2번").merge(complete.copy(lines = listOf(1)), Intent.EXCHANGE)
        assertNull(another.worn)
        assertNull(another.size)
    }
}

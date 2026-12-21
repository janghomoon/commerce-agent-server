package ai.jhm.commerceagentserver.controller

import ai.jhm.commerceagentserver.agent.AgentService
import ai.jhm.commerceagentserver.agent.ChatResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.net.InetAddress
import java.util.UUID

data class ChatRequest(
    @field:NotBlank @field:Size(max = 1000)
    val message: String,
    val sessionId: UUID? = null,
)

@Profile("local & !test")
@RestController
class AgentChatController(
    private val service: AgentService,
    private val currentMember: CurrentMember,
    private val limiter: ChatRateLimiter,
) {
    @PostMapping("/api/v1/agent/chat")
    fun chat(@Valid @RequestBody body: ChatRequest, request: HttpServletRequest): ChatResponse {
        // 인증 연동 전에는 로컬 실습에서만 서버 설정의 회원을 사용한다.
        if (!InetAddress.getByName(request.remoteAddr).isLoopbackAddress) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        val member = currentMember.memberId()
        limiter.check(member)
        return service.chat(member, body.sessionId, body.message.trim())
    }
}

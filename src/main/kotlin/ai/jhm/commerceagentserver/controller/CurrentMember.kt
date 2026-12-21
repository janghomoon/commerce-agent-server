package ai.jhm.commerceagentserver.controller

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

// 로그인 연동 시 인증된 사용자 정보에서 회원 번호를 읽는 구현으로 교체한다.
fun interface CurrentMember {
    fun memberId(): Long
}

@Component
@Profile("local & !test")
class LocalCurrentMember(
    @Value("\${agent.demo-member-id}") private val id: Long,
) : CurrentMember {
    init {
        require(id > 0) { "실습 회원 번호는 양수여야 합니다." }
    }

    override fun memberId() = id
}

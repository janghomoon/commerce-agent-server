package ai.jhm.commerceagentserver.controller

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Ticker
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Duration

@Configuration
@Profile("local & !test")
class ChatRateConfig {
    @Bean
    fun chatRateLimiter(@Value("\${agent.requests-per-minute}") limit: Int) = ChatRateLimiter(limit)
}

class ChatRateLimiter(private val limit: Int, private val ticker: Ticker = Ticker.systemTicker()) {
    init {
        require(limit > 0) { "분당 상담 요청 수는 양수여야 합니다." }
    }

    private val window = Duration.ofMinutes(1)
    private val requests = Caffeine.newBuilder()
        .ticker(ticker).expireAfterAccess(window)
        .build<Long, ArrayDeque<Long>>()

    // 샘플 주문의 고정 시각과 독립적으로 실제 경과 시간을 사용한다.
    fun check(member: Long) {
        val times = requests.get(member) { ArrayDeque() }
        synchronized(times) {
            val now = ticker.read()
            while (times.isNotEmpty() && now - times.first() >= window.toNanos()) times.removeFirst()
            if (times.size >= limit) {
                val remaining = window.toNanos() - (now - times.first())
                throw ChatRateExceeded(Math.ceilDiv(remaining, 1_000_000_000L))
            }
            times.addLast(now)
        }
    }
}

class ChatRateExceeded(val retrySeconds: Long) : ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS) {
    override fun getHeaders() = HttpHeaders().apply { set(HttpHeaders.RETRY_AFTER, retrySeconds.toString()) }
}

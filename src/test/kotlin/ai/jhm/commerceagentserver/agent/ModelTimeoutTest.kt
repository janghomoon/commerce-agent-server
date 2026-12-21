package ai.jhm.commerceagentserver.agent

import ai.jhm.commerceagentserver.policy.search.openAiEmbedding
import ai.jhm.commerceagentserver.usage.ModelTimeoutException
import ai.jhm.commerceagentserver.usage.ModelUsage
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.client.ChatClient
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModelTimeoutTest {
    @Test
    fun chatTimesOutWithoutRetry() = withDelayedServer { url, timeout ->
        val model = ModelUsage.chat(openAiChat("test", "test-only", url, timeout), "test")
        ChatClient.create(model).prompt().user("교환").call().chatResponse()
    }

    @Test
    fun embeddingTimesOutWithoutRetry() = withDelayedServer { url, timeout ->
        ModelUsage.embedding(openAiEmbedding("test-only", url, timeout), "test").embed("교환")
    }

    private fun withDelayedServer(call: (String, Duration) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        server.createContext("/v1/") { exchange ->
            calls.incrementAndGet()
            release.await(4, TimeUnit.SECONDS)
            exchange.close()
        }
        server.start()
        try {
            assertFailsWith<ModelTimeoutException> {
                call("http://127.0.0.1:${server.address.port}/v1", Duration.ofMillis(300))
            }
            assertEquals(1, calls.get())
        } finally {
            release.countDown()
            server.stop(0)
        }
    }
}

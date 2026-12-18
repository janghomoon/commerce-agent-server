package ai.jhm.commerceagentserver.policy.cache

import ai.jhm.commerceagentserver.policy.reader.PdfPolicyReader
import ai.jhm.commerceagentserver.policy.reader.PolicyChunkLoader
import ai.jhm.commerceagentserver.policy.reader.PolicyChunkParser
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import org.springframework.data.redis.core.StringRedisTemplate
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.nio.file.Path
import java.time.Duration
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.io.path.copyTo
import kotlin.io.path.deleteExisting
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "RUN_REDIS_TEST", matches = "true")
class RedisPolicyIntegrationTest {
    @Test
    fun subscriberLoadsWithoutPdfsAndRecoversMissedEvents(@TempDir dir: Path) {
        val config = LocalPolicyRedis()
        val factory = config.policyConnectionFactory()
        factory.afterPropertiesSet()
        try {
            val key = "commerce-agent:test:${UUID.randomUUID()}"
            val mapper = JsonMapper.builder().addModule(kotlinModule()).build()
            val loader = PolicyChunkLoader(PdfPolicyReader(), PolicyChunkParser())
            fun store(role: PolicyRole) = config.policyStore(factory, mapper, Duration.ofSeconds(30), key, role)

            val publisher = PolicyCacheService(loader, dir, store(PolicyRole.PUBLISHER))
            val source = Path.of("docs/policies")
            source.resolve("PR-001.pdf").copyTo(dir.resolve("PR-001.pdf"))
            publisher.warmUp()
            val redis = StringRedisTemplate(factory)
            val ttl = redis.getExpire(key, TimeUnit.MILLISECONDS)
            assertTrue(ttl in 1..30000)
            publisher.refresh()
            assertTrue(redis.getExpire(key, TimeUnit.MILLISECONDS) <= ttl)

            val subscriberStore = store(PolicyRole.SUBSCRIBER)
            val subscriber = PolicyCacheService(loader, dir.resolve("missing"), subscriberStore)
            val query = PolicyQuery(asOf = LocalDate.of(2026, 12, 18))
            subscriber.warmUp()
            assertEquals(3, subscriber.list(query).size)
            val listener = config.policySubscription(factory, subscriberStore, subscriber)
            listener.afterPropertiesSet()
            val second = dir.resolve("LG-001.pdf")
            try {
                listener.start()
                source.resolve("LG-001.pdf").copyTo(second)
                publisher.refresh()
                val until = System.nanoTime() + Duration.ofSeconds(4).toNanos()
                while (subscriber.list(query).size != 5 && System.nanoTime() < until) Thread.sleep(25)
                assertEquals(5, subscriber.list(query).size)
            } finally {
                listener.destroy()
            }
            second.deleteExisting()
            publisher.refresh()
            assertEquals(5, subscriber.list(query).size)
            subscriber.scheduledRefresh()
            assertEquals(3, subscriber.list(query).size)
        } finally {
            factory.destroy()
        }
    }
}

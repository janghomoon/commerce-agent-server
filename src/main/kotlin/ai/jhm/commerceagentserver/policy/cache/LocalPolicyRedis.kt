package ai.jhm.commerceagentserver.policy.cache

import ai.jhm.commerceagentserver.policy.reader.PolicyChunk
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.data.redis.connection.RedisStandaloneConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import tools.jackson.databind.json.JsonMapper
import java.time.Duration

@Configuration(proxyBeanMethods = false)
@Profile("local", "test")
@ConditionalOnProperty(name = ["policy.redis.enabled"], havingValue = "true")
class LocalPolicyRedis {
    @Bean
    fun policyConnectionFactory(): LettuceConnectionFactory {
        val client = LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build()
        val server = RedisStandaloneConfiguration("127.0.0.1", 6379)
        return LettuceConnectionFactory(server, client)
    }

    @Bean
    fun policyStore(
        factory: LettuceConnectionFactory,
        mapper: JsonMapper,
        @Value("\${policy.redis.ttl:24h}") ttl: Duration,
        @Value("\${policy.redis.key:commerce-agent:local:policies:v1}") key: String,
        @Value("\${policy.redis.role:publisher}") role: PolicyRole,
    ) = RedisPolicyStore(StringRedisTemplate(factory), mapper, ttl, key, role)

    @Bean
    @ConditionalOnProperty(name = ["policy.redis.role"], havingValue = "subscriber")
    fun policySubscription(
        factory: LettuceConnectionFactory,
        store: RedisPolicyStore,
        cache: PolicyCacheService,
    ) = RedisMessageListenerContainer().apply {
        setConnectionFactory(factory)
        addMessageListener({ _, _ -> cache.reloadFromRedis() }, ChannelTopic(store.channel))
    }
}

enum class PolicyRole { PUBLISHER, SUBSCRIBER }

data class CachedPdf(val hash: String, val chunks: List<PolicyChunk>)

data class PolicyPayload(val files: Map<String, CachedPdf>)

class RedisPolicyStore(
    private val redis: StringRedisTemplate,
    private val mapper: JsonMapper,
    ttl: Duration,
    private val key: String,
    val role: PolicyRole,
) {
    val channel = "$key:refresh"
    private val seconds = ttl.seconds.also { require(it > 0) }.toString()

    // Concurrent polls of the same files should publish once and leave the TTL untouched.
    private val publish = DefaultRedisScript(
        """
        if redis.call('GET', KEYS[1]) == ARGV[1] then return 0 end
        redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
        redis.call('PUBLISH', ARGV[3], 'updated')
        return 1
        """.trimIndent(),
        Long::class.javaObjectType,
    )

    fun read(): PolicyPayload? = redis.opsForValue().get(key)?.let { mapper.readValue(it, PolicyPayload::class.java) }

    fun save(payload: PolicyPayload) {
        check(role == PolicyRole.PUBLISHER)
        redis.execute(publish, listOf(key), mapper.writeValueAsString(payload), seconds, channel)
    }
}

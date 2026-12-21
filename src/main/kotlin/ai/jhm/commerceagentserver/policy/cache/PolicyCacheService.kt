package ai.jhm.commerceagentserver.policy.cache

import ai.jhm.commerceagentserver.policy.reader.PolicyChunk
import ai.jhm.commerceagentserver.policy.reader.PolicyChunkLoader
import ai.jhm.commerceagentserver.policy.reader.PolicyMetadata
import com.github.benmanes.caffeine.cache.Caffeine
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.nio.file.Path
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.HexFormat
import kotlin.io.path.readBytes

data class PolicyRefreshResult(
    val files: Int,
    val chunks: Int,
    val parsed: Int,
    val reused: Int,
    val removed: Int,
)

data class PolicyQuery(
    val documentId: String? = null,
    val brand: String? = null,
    val campaign: String? = null,
    val asOf: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul")),
) {
    fun matches(metadata: PolicyMetadata): Boolean = (documentId == null || documentId == metadata.documentId) &&
        applies(metadata.brand, brand) &&
        applies(metadata.campaign, campaign) &&
        asOf in metadata.effectiveFrom..metadata.effectiveTo

    private fun applies(scope: String, requested: String?) = requested == null || scope == "ALL" || scope == requested
}

@Service
@Profile("local", "test")
@EnableScheduling
class PolicyCacheService(
    private val loader: PolicyChunkLoader,
    @Value("\${policy.directory:docs/policies}") private val directory: Path,
    private val store: RedisPolicyStore? = null,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    internal class Snapshot(val files: Map<String, CachedPdf>) {
        private val byKey = Caffeine.newBuilder().build<String, PolicyChunk>()
        private val keysById: Map<String, List<String>>
        private val orderedKeys: List<String>

        init {
            val chunks = files.values.flatMap { it.chunks }
            orderedKeys = chunks.map { it.key }
            keysById = chunks.groupBy({ it.chunkId }, { it.key })
            chunks.forEach { byKey.put(it.key, it) }
        }

        val size: Int get() = byKey.asMap().size

        fun list(query: PolicyQuery): List<PolicyChunk> = orderedKeys.mapNotNull { key ->
            byKey.getIfPresent(key)?.takeIf { query.matches(it.metadata) }
        }

        fun find(chunkId: String, query: PolicyQuery): PolicyChunk? = keysById[chunkId].orEmpty().asSequence()
            .mapNotNull { byKey.getIfPresent(it) }
            .filter { query.matches(it.metadata) }
            .maxByOrNull { it.metadata.version }
    }

    private fun validatedSnapshot(files: Map<String, CachedPdf>): Snapshot {
        loader.validate(files.values.flatMap { it.chunks })
        return Snapshot(files)
    }

    @Volatile
    private var current = Snapshot(emptyMap())

    @PostConstruct
    fun warmUp() {
        log.info("Policy cache loaded: {}", refresh())
    }

    fun allChunks(): List<PolicyChunk> = current.files.values.flatMap { it.chunks }

    fun list(query: PolicyQuery): List<PolicyChunk> = current.list(query)

    fun find(chunkId: String, query: PolicyQuery): PolicyChunk? = current.find(chunkId, query)

    @Synchronized
    fun refresh(): PolicyRefreshResult {
        if (store?.role == PolicyRole.SUBSCRIBER) return reloadFromRedis()
        val previous = current
        val shared = try {
            store?.read()
        } catch (e: Exception) {
            log.warn("Policy cache read failed, using local PDFs", e)
            null
        }
        var parsed = 0
        val digest = MessageDigest.getInstance("SHA-256")
        val files = loader.files(directory).associate { file ->
            val name = file.fileName.toString()
            val bytes = file.readBytes()
            val hash = HexFormat.of().formatHex(digest.digest(bytes))
            val cached = previous.files[name]?.takeIf { it.hash == hash }
                ?: shared?.files?.get(name)?.takeIf { it.hash == hash }
            val pdf = cached ?: run {
                parsed++
                CachedPdf(hash, loader.parse(name, bytes))
            }
            name to pdf
        }
        val removed = (previous.files.keys - files.keys).size
        if (previous.files != files) {
            current = validatedSnapshot(files)
        }
        if (store != null && shared?.files != files) {
            try {
                store.save(PolicyPayload(files))
            } catch (e: Exception) {
                log.warn("Redis policy update failed, will retry on next refresh", e)
            }
        }
        return PolicyRefreshResult(files.size, current.size, parsed, files.size - parsed, removed)
    }

    @Synchronized
    fun reloadFromRedis(): PolicyRefreshResult {
        val payload = checkNotNull(store?.read()) { "Redis 정책 캐시가 없습니다. 발행 서버의 초기 적재를 확인하세요." }
        val files = payload.files
        val removed = (current.files.keys - files.keys).size
        require(files.isNotEmpty() && files.values.all { it.chunks.isNotEmpty() }) { "빈 정책 캐시" }
        if (files != current.files) {
            current = validatedSnapshot(files)
            log.info("Policy cache loaded from Redis: {} chunks", current.size)
        }
        return PolicyRefreshResult(files.size, current.size, 0, files.size, removed)
    }

    @Scheduled(fixedDelayString = "\${policy.refresh-delay:60s}", initialDelayString = "\${policy.refresh-delay:60s}")
    fun scheduledRefresh() {
        try {
            val result = refresh()
            if (result.parsed > 0 || result.removed > 0) log.info("Policy cache updated: {}", result)
        } catch (e: Exception) {
            log.warn("Policy refresh failed, keeping previous snapshot", e)
        }
    }
}

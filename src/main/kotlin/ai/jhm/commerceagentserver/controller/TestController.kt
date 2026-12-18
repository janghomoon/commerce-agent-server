package ai.jhm.commerceagentserver.controller

import ai.jhm.commerceagentserver.policy.cache.PolicyCacheService
import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.reader.PolicyChunk
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@Profile("local", "test")
@RestController
class TestController(private val cache: PolicyCacheService) {
    @GetMapping("/test")
    fun test() = mapOf("message" to "spring controller 확인")

    @GetMapping("/test/chunks")
    fun listChunks(@ModelAttribute query: PolicyQuery): List<PolicyChunk> = cache.list(query)

    @GetMapping("/test/chunks/{chunkId}")
    fun getChunk(@PathVariable chunkId: String, @ModelAttribute query: PolicyQuery): PolicyChunk =
        cache.find(chunkId, query) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    @PostMapping("/test/chunks/refresh")
    fun refresh() = cache.refresh()
}

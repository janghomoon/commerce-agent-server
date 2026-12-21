package ai.jhm.commerceagentserver.controller

import ai.jhm.commerceagentserver.policy.cache.PolicyQuery
import ai.jhm.commerceagentserver.policy.search.PolicySearch
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.context.annotation.Profile
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

data class PolicySearchRequest(
    @field:Size(min = 2, max = 500)
    @field:Pattern(regexp = "(?s).*[\\p{L}\\p{N}].*")
    val question: String,
    val asOf: LocalDate,
    val brand: String = "ALL",
    val campaign: String = "ALL",
    val documentId: String? = null,
    @field:Min(1) @field:Max(10)
    val topK: Int = 3,
)

@Profile("local & !test")
@RestController
@RequestMapping("/test/policies")
class TestPolicySearchController(private val policies: PolicySearch) {
    @PostMapping("/index")
    fun index() = policies.index()

    @PostMapping("/search")
    fun search(@Valid @RequestBody request: PolicySearchRequest) = with(request) {
        policies.search(question, PolicyQuery(documentId, brand, campaign, asOf), topK)
    }
}

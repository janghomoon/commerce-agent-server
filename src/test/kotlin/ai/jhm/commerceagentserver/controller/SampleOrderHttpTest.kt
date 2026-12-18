package ai.jhm.commerceagentserver.controller

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "RUN_SAMPLE_QUERY_TEST", matches = "true")
@ActiveProfiles("local")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["server.address=127.0.0.1", "policy.redis.enabled=false", "spring.flyway.enabled=false"],
)
class SampleOrderHttpTest(@LocalServerPort private val port: Int) {
    private val mapper = JsonMapper.builder().build()
    private val at = "2026-12-18T05:00:00Z"

    private fun item(line: Int) = """{"lineNo":$line,"quantity":1,"worn":false,"tagAttached":true}"""

    private fun call(path: String, body: String? = null, status: Int = 200): JsonNode {
        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/test/orders/$path"))
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body))
        val response = HttpClient.newHttpClient().use { it.send(request.build(), HttpResponse.BodyHandlers.ofString()) }
        assertEquals(status, response.statusCode(), path)
        return mapper.readTree(response.body())
    }

    @Test
    fun matchesOrderAndMember() {
        val order = call("A123?memberId=1001")
        assertEquals("JK01", order.path("items").path(0).path("option").path("productCode").asString())
        call("A123?memberId=1002", status = 404)
        call("A123", status = 400)
    }

    @Test
    fun checksExchangeAtKoreanMidnightAndBrandException() {
        val body = """{"item":${item(1)},"sizeCode":"L"}"""
        val path = "A123/exchange?memberId=1001&requestedAt="
        val last = call(path + "2026-12-18T14:59:59Z", body)
        assertEquals("AVAILABLE", last.path("decision").asString())
        assertEquals(5, last.path("availableStock").asInt())
        assertEquals(3, last.path("sources").size())
        assertEquals("PERIOD_EXPIRED", call(path + "2026-12-18T15:00:00Z", body).path("reasonCode").asString())
        val sale = call("B204/exchange?memberId=1002&requestedAt=$at", body)
        assertEquals("BRAND_EXCEPTION", sale.path("reasonCode").asString())
        assertEquals(2, sale.path("availableStock").asInt())
        val denied = call("A123/exchange?memberId=1002&requestedAt=$at", body)
        assertEquals("ORDER_UNKNOWN", denied.path("reasonCode").asString())
        assertTrue(denied.path("sources").isEmpty)
        assertTrue(denied.path("availableStock").isNull)
    }

    @Test
    fun checksGiftAndPickupGroups() {
        val gift = call("C305/return?memberId=1003&requestedAt=$at", """{"items":[${item(2)}]}""")
        assertEquals("GIFT_RETURN", gift.path("reasonCode").asString())
        assertEquals(250000, gift.path("remainingAmount").asInt())
        assertTrue(gift.path("giftReturnRequired").asBoolean())
        val items = (1..3).joinToString(",") { item(it) }
        val pickup = call("D406/pickup?memberId=1004&requestedAt=$at", """{"items":[$items]}""")
        assertTrue(pickup.path("returnEligible").asBoolean())
        assertFalse(pickup.path("canPackTogether").asBoolean())
        assertEquals("[[1,2],[3]]", pickup.path("pickupGroups").toString())
    }

    @Test
    fun requestsOnlyMissingEvidence() {
        val path = "E507/defect?memberId=1005&requestedAt=$at"
        val result = call(path, """{"lineNo":1,"symptoms":["SEAM"],"evidence":["PRODUCT_PHOTO"]}""")
        assertEquals("NEED_MORE_INFO", result.path("decision").asString())
        assertEquals("SEAM_CLOSEUP", result.path("missingEvidence").values().single().asString())
    }

    @Test
    fun distinguishesMalformedRequestsFromMissingFacts() {
        val path = "A123/exchange?memberId=1001&requestedAt=$at"
        val missing = call(path, """{"item":{"lineNo":1,"quantity":1,"worn":false},"sizeCode":"L"}""")
        assertEquals("TAG_REQUIRED", missing.path("reasonCode").asString())
        call(path, """{"item":{"lineNo":1,"quantity":-1},"sizeCode":"L"}""", 400)
        call("D406/pickup?memberId=1004&requestedAt=$at", """{"items":[null]}""", 400)
        call("E507/defect?memberId=1005&requestedAt=$at", """{"lineNo":1,"symptoms":["INVALID"]}""", 400)
    }
}

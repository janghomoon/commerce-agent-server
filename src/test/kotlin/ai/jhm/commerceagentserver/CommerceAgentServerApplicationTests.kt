package ai.jhm.commerceagentserver

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CommerceAgentServerApplicationTests {
    private val mapper = JsonMapper.builder().build()

    private fun get(port: Int, path: String): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path")).build()
        return HttpClient.newHttpClient().use { it.send(request, HttpResponse.BodyHandlers.ofString()) }
    }

    @Test
    fun testControllerReturnsMessage(@LocalServerPort port: Int) {
        val response = get(port, "/test")

        assertEquals(200, response.statusCode())
        assertEquals("""{"message":"spring controller 확인"}""", response.body())
    }

    @Test
    fun listsChunksAndFiltersByDocument(@LocalServerPort port: Int) {
        val all = get(port, "/test/chunks?asOf=2026-12-18")
        assertEquals(200, all.statusCode())
        assertEquals(23, mapper.readTree(all.body()).size())

        val gift = get(port, "/test/chunks?documentId=PR-001&asOf=2026-12-18")
        assertEquals(200, gift.statusCode())
        assertEquals(
            listOf("PR-001-1", "PR-001-2", "PR-001-3"),
            mapper.readTree(gift.body()).values().map { it.path("chunkId").asString() },
        )
    }

    @Test
    fun returnsChunkWithSourceOrNotFound(@LocalServerPort port: Int) {
        val response = get(port, "/test/chunks/PR-001-2?asOf=2026-12-18")
        assertEquals(200, response.statusCode())
        val chunk = mapper.readTree(response.body())
        assertEquals("회수 기준", chunk.path("title").asString())
        assertEquals("PR-001.pdf", chunk.path("metadata").path("source").asString())
        assertEquals(404, get(port, "/test/chunks/UNKNOWN").statusCode())
    }

    @Test
    fun filtersCachedPolicies(@LocalServerPort port: Int) {
        val path = "/test/chunks/EX-003-1?brand=GOLF_A&campaign=WINTER26"
        assertEquals(200, get(port, "$path&asOf=2026-12-31").statusCode())
        assertEquals(404, get(port, "$path&asOf=2027-01-01").statusCode())
        assertEquals(400, get(port, "$path&asOf=invalid").statusCode())
        val otherBrand = get(port, "/test/chunks?documentId=EX-003&brand=GOLF_B&asOf=2026-12-18")
        assertEquals("[]", otherBrand.body())
    }
}

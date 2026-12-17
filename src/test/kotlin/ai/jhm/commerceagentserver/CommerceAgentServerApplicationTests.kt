package ai.jhm.commerceagentserver

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CommerceAgentServerApplicationTests {

    @Test
    fun testControllerReturnsMessage(@LocalServerPort port: Int) {
        val request = HttpRequest.newBuilder(URI.create("http://localhost:$port/test")).build()
        val response = HttpClient.newHttpClient().use { it.send(request, HttpResponse.BodyHandlers.ofString()) }

        assertEquals(200, response.statusCode())
        assertEquals("""{"message":"spring controller 확인"}""", response.body())
    }
}

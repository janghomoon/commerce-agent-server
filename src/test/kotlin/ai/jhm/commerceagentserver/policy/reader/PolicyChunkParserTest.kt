package ai.jhm.commerceagentserver.policy.reader

import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class PolicyChunkParserTest {
    private val parser = PolicyChunkParser()
    private val reader = PdfPolicyReader()

    private fun page(id: String) = reader.read(Path.of("docs/policies/$id.pdf")).single()

    @Test
    fun separatesGiftClausesAndRetainsSource() {
        val chunks = parser.parse(page("PR-001"))
        assertEquals(listOf("지급 기준", "회수 기준", "잔액 계산과 예외"), chunks.map { it.title })
        val chunk = chunks[1]
        assertEquals("PR-001:v1:PR-001-2", chunk.key)
        assertContains(chunk.content, "300,000원 미만이면")
        assertFalse("PR-001-3" in chunk.content)
        assertEquals("PR-001.pdf", chunk.metadata.source)
        assertEquals(1, chunk.metadata.page)
        assertEquals("GIFT", chunk.metadata.intent)
        assertEquals("ALL", chunk.metadata.brand)
        assertEquals("CAP30", chunk.metadata.campaign)
        assertEquals("2026-12-01", chunk.metadata.effectiveFrom.toString())
        assertEquals("2026-12-31", chunk.metadata.effectiveTo.toString())
    }

    @Test
    fun distinguishesPolicyScopeAndReferenceCases() {
        val policy = parser.parse(page("EX-003")).first().metadata
        assertEquals("policy", policy.documentType)
        assertEquals("GOLF_A", policy.brand)
        assertEquals("WINTER26", policy.campaign)
        assertEquals("case", parser.parse(page("CS-001")).first().metadata.documentType)
        assertEquals("manual", parser.parse(page("QA-001")).first().metadata.documentType)
    }

    @Test
    fun rejectsMismatchedClauseAndEmptyBody() {
        val sample = page("PR-001")
        assertFailsWith<IllegalArgumentException> {
            parser.parse(sample.copy(text = sample.text.replace("PR-001-2", "EX-001-2")))
        }
        assertFailsWith<IllegalArgumentException> {
            parser.parse(sample.copy(text = sample.text + "\nPR-001-4 추가 조항"))
        }
    }
}

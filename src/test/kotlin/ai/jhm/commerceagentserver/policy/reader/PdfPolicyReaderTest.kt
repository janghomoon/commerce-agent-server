package ai.jhm.commerceagentserver.policy.reader

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfPolicyReaderTest {
    private val reader = PdfPolicyReader()
    private val policies = Path.of("docs/policies")

    @Test
    fun readsPolicyTextAndPreservesDocumentType() {
        val page = reader.read(policies.resolve("PR-001.pdf")).single()
        assertEquals("PR-001.pdf", page.fileName)
        assertEquals(1, page.pageNumber)
        assertContains(page.text, "업무 정책")
        assertContains(page.text, "PR-001-2 회수 기준")
        assertContains(page.text, "300,000원 미만이면 지급한 볼캡도 회수한다.")
        assertFalse("COMMERCE" in page.text)
        assertFalse("실습용 가상 자료" in page.text)
    }

    @Test
    fun readsAllSampleClauses() {
        val expected = mapOf(
            "CS-001" to 2, "EX-001" to 3, "EX-002" to 2, "EX-003" to 2,
            "LG-001" to 2, "LG-002" to 2, "PR-001" to 3,
            "QA-001" to 3, "QA-002" to 2, "RT-001" to 2,
        )
        for ((id, count) in expected) {
            val text = reader.read(policies.resolve("$id.pdf")).joinToString("\n") { it.text }
            assertFalse('\uFFFD' in text)
            val ids = Regex("(?m)^$id-[0-9]+").findAll(text).map { it.value }.toList()
            assertEquals((1..count).map { "$id-$it" }, ids)
        }
    }

    @Test
    fun keepsPagesSeparate() {
        val pages = reader.read(Path.of("docs/commerce-policy-guide.pdf"))
        assertEquals((1..11).toList(), pages.map { it.pageNumber })
        assertContains(pages[1].text, "EX-001-1")
        assertFalse("EX-002-1" in pages[1].text)
        assertContains(pages.last().text, "CS-001-2")
    }

    @Test
    fun reportsBrokenFileName(@TempDir dir: Path) {
        val file = dir.resolve("broken.pdf")
        file.writeText("invalid")
        val error = assertFailsWith<IOException> { reader.read(file) }
        assertContains(error.message.orEmpty(), "broken.pdf")
        assertTrue(error.cause is IOException)
    }

    @Test
    fun reportsPdfWithoutText(@TempDir dir: Path) {
        val file = dir.resolve("blank.pdf")
        PDDocument().use {
            it.addPage(PDPage())
            it.save(file.toFile())
        }
        val error = assertFailsWith<IOException> { reader.read(file) }
        assertContains(error.message.orEmpty(), "OCR")
    }
}

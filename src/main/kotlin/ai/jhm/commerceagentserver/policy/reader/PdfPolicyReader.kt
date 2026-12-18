package ai.jhm.commerceagentserver.policy.reader

import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.springframework.stereotype.Component
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.readBytes

data class PolicyPdfPage(val fileName: String, val pageNumber: Int, val text: String)

@Component
class PdfPolicyReader {
    fun read(file: Path): List<PolicyPdfPage> = read(file.fileName.toString(), file.readBytes())

    fun read(name: String, bytes: ByteArray): List<PolicyPdfPage> {
        try {
            return Loader.loadPDF(bytes).use { document ->
                val stripper = PDFTextStripper()
                val pages = (1..document.numberOfPages).map { number ->
                    stripper.startPage = number
                    stripper.endPage = number
                    PolicyPdfPage(name, number, clean(stripper.getText(document)))
                }
                if (pages.none { it.text.isNotBlank() }) {
                    throw IOException("추출할 텍스트가 없습니다. 스캔 문서라면 OCR이 필요합니다.")
                }
                pages
            }
        } catch (e: IOException) {
            throw IOException("정책 PDF 읽기 실패 ($name): ${e.message}", e)
        }
    }

    private fun clean(raw: String): String = raw.lineSequence()
        .map { it.trim().replace(horizontalSpace, " ").removePrefix("COMMERCE / CS").trimStart() }
        .filterNot { it.isBlank() || it.startsWith("교환·반품 상담 실습용 가상 자료") }
        .joinToString("\n")

    private val horizontalSpace = Regex("""\h+""")
}

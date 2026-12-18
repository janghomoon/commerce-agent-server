package ai.jhm.commerceagentserver.policy.reader

import org.springframework.stereotype.Component
import java.time.LocalDate

data class PolicyMetadata(
    val documentId: String,
    val version: Int,
    val documentTitle: String,
    val documentType: String,
    val effectiveFrom: LocalDate,
    val effectiveTo: LocalDate,
    val intent: String,
    val brand: String,
    val campaign: String,
    val source: String,
    val page: Int,
)

data class PolicyChunk(
    val chunkId: String,
    val title: String,
    val content: String,
    val metadata: PolicyMetadata,
) {
    val key: String get() = "${metadata.documentId}:v${metadata.version}:$chunkId"
}

@Component
class PolicyChunkParser {
    private val document = Regex("""([A-Z]{2}-[0-9]{3}) / v([1-9][0-9]*)""")
    private val period = Regex("""적용 기간 ([0-9-]+) ~ ([0-9-]+) ([A-Z_]+)""")
    private val scope = Regex("""브랜드 (.+) / 행사 (.+)""")
    private val heading = Regex("""(?m)^([A-Z]{2}-[0-9]{3}-[0-9]+) (.+)$""")

    fun parse(page: PolicyPdfPage): List<PolicyChunk> {
        val location = "${page.fileName} ${page.pageNumber}페이지"
        val headings = heading.findAll(page.text).toList()
        require(headings.isNotEmpty()) { "$location 조항이 없습니다." }
        val header = page.text.take(headings.first().range.first).trim().lines()
        require(header.size == 5) { "$location 정책 머리말 형식이 다릅니다." }

        fun fields(pattern: Regex, line: String) = requireNotNull(pattern.matchEntire(line)) {
            "$location 잘못된 정책 정보: $line"
        }.destructured

        val (id, version) = fields(document, header[1])
        val (from, to, intent) = fields(period, header[3])
        val (brand, campaign) = fields(scope, header[4])
        val type = when (header[0]) {
            "업무 정책" -> "policy"
            "품질 상담 매뉴얼" -> "manual"
            "상담 사례 / 참고용" -> "case"
            else -> error("$location 알 수 없는 문서 유형: ${header[0]}")
        }
        val metadata = PolicyMetadata(
            documentId = id,
            version = version.toInt(),
            documentTitle = header[2],
            documentType = type,
            effectiveFrom = LocalDate.parse(from),
            effectiveTo = LocalDate.parse(to),
            intent = intent,
            brand = normalizeScope(brand),
            campaign = normalizeScope(campaign),
            source = page.fileName,
            page = page.pageNumber,
        )
        require(metadata.effectiveFrom <= metadata.effectiveTo) { "$location 적용 기간이 잘못되었습니다." }

        return headings.mapIndexed { index, match ->
            val (chunkId, title) = match.destructured
            require(chunkId.startsWith("$id-")) { "$location 문서와 조항 ID가 다릅니다: $chunkId" }
            val end = headings.getOrNull(index + 1)?.range?.first ?: page.text.length
            val content = page.text.substring(match.range.last + 1, end).trim().replace('\n', ' ')
            require(content.isNotEmpty()) { "$location $chunkId 본문이 비어 있습니다." }
            PolicyChunk(chunkId, title, content, metadata)
        }
    }

    private fun normalizeScope(value: String) = if (value == "전체") "ALL" else value
}

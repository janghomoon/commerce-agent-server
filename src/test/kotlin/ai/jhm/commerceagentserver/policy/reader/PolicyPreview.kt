package ai.jhm.commerceagentserver.policy.reader

import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries

fun main(args: Array<String>) {
    require(args.size <= 1) { "정책 파일명 한 개만 지정하세요. 예: PR-001.pdf" }
    val files = Path.of("docs/policies").listDirectoryEntries("*.pdf")
        .filter { it.isRegularFile() && (args.isEmpty() || it.fileName.toString() == args.first()) }
        .sorted()
    require(files.isNotEmpty()) { "docs/policies에서 대상 PDF를 찾지 못했습니다." }

    val reader = PdfPolicyReader()
    var count = 0
    for (file in files) {
        for (page in reader.read(file)) {
            println("=== ${page.fileName} / ${page.pageNumber}페이지 ===")
            println(page.text)
            count++
        }
    }
    println("읽기 완료: ${files.size}개 파일, ${count}페이지")
}

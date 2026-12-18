package ai.jhm.commerceagentserver.policy.reader

import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

fun main(args: Array<String>) {
    require(args.size <= 1) { "조항 ID 한 개만 지정하세요. 예: PR-001-2" }
    val chunks = PolicyChunkLoader(PdfPolicyReader(), PolicyChunkParser()).load()
    val fileCount = chunks.map { it.metadata.source }.distinct().size

    val writer = JsonMapper.builder().build().writerWithDefaultPrettyPrinter()
    val output = Path.of("build/policies/chunks.json")
    Files.createDirectories(output.parent)
    val temp = Files.createTempFile(output.parent, "chunks-", ".tmp")
    try {
        writer.writeValue(temp.toFile(), chunks)
        Files.move(temp, output, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temp)
    }
    println("저장 완료: ${fileCount}개 파일, ${chunks.size}개 청크 → $output")
    if (args.isEmpty()) {
        chunks.forEach { println("${it.key}  ${it.title}") }
    } else {
        val matches = chunks.filter { it.chunkId == args.first() }
        require(matches.isNotEmpty()) { "조항을 찾지 못했습니다: ${args.first()}" }
        matches.forEach { println(writer.writeValueAsString(it)) }
    }
}

package ai.jhm.commerceagentserver.policy.reader

import org.springframework.stereotype.Component
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes

@Component
class PolicyChunkLoader(
    private val reader: PdfPolicyReader,
    private val parser: PolicyChunkParser,
) {
    fun files(directory: Path): List<Path> {
        val files = directory.listDirectoryEntries("*.pdf").filter { it.isRegularFile() }.sorted()
        require(files.isNotEmpty()) { "$directory 에 PDF가 없습니다." }
        return files
    }

    fun parse(name: String, bytes: ByteArray): List<PolicyChunk> =
        reader.read(name, bytes).flatMap(parser::parse)

    fun validate(chunks: List<PolicyChunk>) {
        val keys = mutableSetOf<String>()
        chunks.forEach { require(keys.add(it.key)) { "중복된 정책 청크: ${it.key}" } }
    }

    fun load(): List<PolicyChunk> = files(Path.of("docs/policies"))
        .flatMap { parse(it.fileName.toString(), it.readBytes()) }
        .also(::validate)
}

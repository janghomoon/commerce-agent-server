package ai.jhm.commerceagentserver.evaluation

import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

internal data class EvaluationMetrics(
    val route: String,
    val ms: Long,
    val chatCalls: Long,
    val input: Long,
    val cached: Long,
    val output: Long,
    val embeddingCalls: Long,
    val embeddingTokens: Long,
) {
    // 100만 토큰당 센트 단가를 적용하고 USD로 환산한다. 단가 출처는 docs/EVALUATION.md에 기록한다.
    val costUsd: BigDecimal
        get() = BigDecimal.valueOf((input - cached) * 40 + cached * 10 + output * 160 + embeddingTokens * 2, 8)

    companion object {
        fun load(file: File): List<EvaluationMetrics> {
            val lines = file.readLines()
            val headers = lines.first().split('\t')
            return lines.drop(1).mapIndexed { index, line ->
                val fields = headers.zip(line.split('\t')).toMap()
                fun number(key: String) = requireNotNull(fields[key]?.toLongOrNull()?.takeIf { it >= 0 }) {
                    "${file.name} ${index + 2}행의 $key 측정값을 확인하세요."
                }
                val input = number("input")
                val cached = number("cached")
                require(cached <= input) { "${file.name} ${index + 2}행의 캐시 토큰이 입력보다 많습니다." }
                EvaluationMetrics(
                    fields.getValue("route"),
                    number("ms"),
                    number("chatCalls"),
                    input,
                    cached,
                    number("output"),
                    number("embCalls"),
                    number("embTokens"),
                )
            }
        }

        fun row(label: String, sample: List<EvaluationMetrics>): String {
            require(sample.isNotEmpty()) { "$label 표본이 비어 있습니다." }
            val times = sample.map { it.ms }.sorted()
            val rank = times.lastIndex * 95
            val low = times[rank / 100]
            val high = times[(rank + 99) / 100]
            val p95 = low + (high - low) * (rank % 100) / 100.0
            val total = sample.sumOf { it.costUsd }
            val average = total.divide(sample.size.toBigDecimal(), 9, RoundingMode.HALF_UP)
            return String.format(
                Locale.US,
                "| %s | %d | %d / %d | %,.1f | %,.1f | %.1f / %.1f / %.1f | %s | %s |",
                label, sample.size, sample.sumOf { it.chatCalls }, sample.sumOf { it.embeddingCalls },
                times.average(), p95, sample.map { it.input }.average(), sample.map { it.output }.average(),
                sample.map { it.embeddingTokens }.average(), average.toPlainString(), total.toPlainString(),
            )
        }
    }
}

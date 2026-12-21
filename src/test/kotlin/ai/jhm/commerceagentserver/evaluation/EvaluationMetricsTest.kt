package ai.jhm.commerceagentserver.evaluation

import org.junit.jupiter.api.Test
import java.io.File
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EvaluationMetricsTest {
    @Test
    fun analyzeEvaluationResults() {
        val baseline = EvaluationMetrics.load(File("docs/evaluation/baseline.tsv"))
        val followup = EvaluationMetrics.load(File("docs/evaluation/followup.tsv"))
        val direct = baseline.filter { it.route == "DIRECT" }
        val model = baseline.filter { it.route == "MODEL" }
        val report = listOf(
            "| 표본 | 요청 | 채팅 / 임베딩 호출 | 평균 ms | P95 ms | 평균 토큰 (입력 / 출력 / 임베딩) | 건당 USD | 합계 USD |",
            "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |",
            EvaluationMetrics.row("최초 전체", baseline),
            EvaluationMetrics.row("최초 DIRECT", direct),
            EvaluationMetrics.row("최초 MODEL", model),
            EvaluationMetrics.row("추가 전체", followup),
        ).joinToString("\n")
        println(report)
        assertEquals(30, baseline.size)
        assertEquals(9, followup.size)
        assertEquals(9, direct.size)
        assertEquals(21, model.size)
        assertEquals(8, direct.count { it.chatCalls == 0L && it.embeddingCalls == 0L })
        assertEquals(BigDecimal("0.00460124"), (baseline + followup).sumOf { it.costUsd })
        assertTrue(report in File("docs/EVALUATION.md").readLines().joinToString("\n"), "평가 보고서의 집계표를 확인하세요.")
    }

    @Test
    fun billsCachedInputOnlyOnce() {
        val sample = EvaluationMetrics("MODEL", 42, 1, 1_000_000, 500_000, 0, 0, 0)
        assertEquals(BigDecimal("0.25000000"), sample.costUsd)
    }
}

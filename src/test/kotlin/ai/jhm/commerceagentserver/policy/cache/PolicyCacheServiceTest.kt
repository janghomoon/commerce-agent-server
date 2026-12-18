package ai.jhm.commerceagentserver.policy.cache

import ai.jhm.commerceagentserver.policy.reader.PdfPolicyReader
import ai.jhm.commerceagentserver.policy.reader.PolicyChunkLoader
import ai.jhm.commerceagentserver.policy.reader.PolicyChunkParser
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import java.time.LocalDate
import kotlin.io.path.copyTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PolicyCacheServiceTest {
    private val policies = Path.of("docs/policies")
    private val loader = PolicyChunkLoader(PdfPolicyReader(), PolicyChunkParser())
    private val query = PolicyQuery(asOf = LocalDate.of(2026, 12, 1))

    @Test
    fun storesEachVersionOfAClauseSeparately() {
        val original = loader.load().first { it.chunkId == "PR-001-2" }
        val revised = original.copy(
            title = "변경된 회수 기준",
            metadata = original.metadata.copy(version = 2, effectiveFrom = query.asOf.plusDays(1)),
        )
        val snapshot = PolicyCacheService.Snapshot(
            mapOf(
                "first.pdf" to CachedPdf("one", listOf(original)),
                "second.pdf" to CachedPdf("two", listOf(revised)),
            ),
        )
        assertEquals(2, snapshot.size)
        assertSame(original, snapshot.find(original.chunkId, query))
        val nextDay = query.copy(asOf = query.asOf.plusDays(1))
        assertSame(revised, snapshot.find(original.chunkId, nextDay))
        assertEquals(listOf(original, revised), snapshot.list(nextDay))
    }

    @Test
    fun checksScopeAndInclusiveDates() {
        val cache = PolicyCacheService(loader, policies)
        cache.warmUp()
        val sale = query.copy(brand = "GOLF_A", campaign = "WINTER26")
        assertEquals(23, cache.list(query).size)
        assertNotNull(cache.find("EX-003-1", sale))
        assertNotNull(cache.find("EX-003-1", sale.copy(asOf = sale.asOf.plusDays(30))))
        assertNull(cache.find("EX-003-1", sale.copy(brand = "GOLF_B")))
        assertNull(cache.find("EX-003-1", sale.copy(campaign = "CAP30")))
        assertNotNull(cache.find("EX-001-1", sale))
        assertTrue(cache.list(query.copy(asOf = query.asOf.minusDays(1))).isEmpty())
        assertNull(cache.find("EX-003-1", sale.copy(asOf = sale.asOf.plusMonths(1))))
    }

    @Test
    fun reusesUnchangedFilesAndDropsRemovedFiles(@TempDir dir: Path) {
        val cache = PolicyCacheService(loader, dir)
        policies.resolve("EX-001.pdf").copyTo(dir.resolve("EX-001.pdf"))
        val file = policies.resolve("PR-001.pdf").copyTo(dir.resolve("second.pdf"))
        assertEquals(PolicyRefreshResult(2, 6, 2, 0, 0), cache.refresh())
        val original = cache.find("EX-001-1", query)
        assertEquals(PolicyRefreshResult(2, 6, 0, 2, 0), cache.refresh())
        policies.resolve("LG-001.pdf").copyTo(file, overwrite = true)
        assertEquals(PolicyRefreshResult(2, 5, 1, 1, 0), cache.refresh())
        assertSame(original, cache.find("EX-001-1", query))
        assertNull(cache.find("PR-001-1", query))
        assertNotNull(cache.find("LG-001-1", query))
        file.deleteExisting()
        assertEquals(PolicyRefreshResult(1, 3, 0, 1, 1), cache.refresh())
        assertNull(cache.find("LG-001-1", query))
    }

    @Test
    fun failedBatchNeverPublishesPartialChanges(@TempDir dir: Path) {
        val cache = PolicyCacheService(loader, dir)
        val first = policies.resolve("PR-001.pdf").copyTo(dir.resolve("a.pdf"))
        cache.warmUp()
        val before = cache.list(query)
        policies.resolve("LG-001.pdf").copyTo(first, overwrite = true)
        val second = dir.resolve("b.pdf")
        second.writeText("invalid pdf")
        assertFailsWith<IOException> { cache.refresh() }
        assertEquals(before, cache.list(query))
        first.copyTo(second, overwrite = true)
        assertFailsWith<IllegalArgumentException> { cache.refresh() }
        assertEquals(before, cache.list(query))
        second.deleteExisting()
        first.deleteExisting()
        assertFailsWith<IllegalArgumentException> { cache.refresh() }
        assertEquals(before, cache.list(query))
        policies.resolve("LG-001.pdf").copyTo(first)
        assertEquals(1, cache.refresh().parsed)
        assertNotNull(cache.find("LG-001-1", query))
    }
}

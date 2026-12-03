package lab.proof

import lab.fixed.Indexer as FixedIndexer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

class FixedIndexerTest {
    private val input = listOf(
        listOf("a/Main.kt" to 120, "a/build.gradle.kts" to 40, "a/README.md" to 15),
        listOf("b/App.java" to 300, "b/Util.kt" to 75, "b/config.json" to 8),
        listOf("c/Test.kt" to 50, "c/Old.java" to 210, "c/notes.md" to 4, "c/data.json" to 1),
        listOf("d/Api.kt" to 95, "d/settings.gradle.kts" to 12),
    )

    @Test
    fun matchesSequentialReferenceOnSmallInput() {
        assertMatchesReference(input)
    }

    @Test
    fun matchesSequentialReferenceOnBenchmarkInput() {
        assertMatchesReference(makeInput())
    }

    private fun assertMatchesReference(parts: List<List<Pair<String, Int>>>) {
        val expected = sequentialReference(parts)
        repeat(20) {
            val indexer = FixedIndexer()
            parts.map { part -> thread { part.forEach { (path, lines) -> indexer.record(path, lines) } } }
                .forEach { it.join() }
            val actual = indexer.snapshot()
            assertEquals(expected.totalLines, actual.totalLines)
            assertEquals(expected.filesByExtension, actual.filesByExtension)
        }
    }
}

data class Reference(val totalLines: Long, val filesByExtension: Map<String, Int>)

fun sequentialReference(parts: List<List<Pair<String, Int>>>): Reference {
    val all = parts.flatten()
    return Reference(
        all.sumOf { it.second.toLong() },
        all.groupingBy { it.first.substringAfterLast('.') }.eachCount(),
    )
}

package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.jetbrains.lincheck.Lincheck
import org.jetbrains.lincheck.LincheckAssertionError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.concurrent.thread

private const val MISMATCH = "STATS MISMATCH"
private const val INVOCATIONS = 1_000

@Tag("race-proof")
class RaceProofTest {
    private var firstTrace: String? = null

    @Test
    fun checkTarget() {
        val target = requireNotNull(System.getProperty("kfd.target"))
        require(target in setOf("given", "fixed")) { "Unknown target: $target" }
        val failures = (1..100).count { defectReproduced(target) }
        println("RACE-PROOF: $failures/100 runs failed on $target/")
        assertEquals(0, failures, "Counterexample found")
    }

    private fun defectReproduced(target: String): Boolean {
        try {
            Lincheck.runConcurrentTest(INVOCATIONS) { runScenario(target) }
        } catch (e: LincheckAssertionError) {
            val trace = e.message.orEmpty()
            if (MISMATCH !in trace) throw e
            if (firstTrace == null) saveTrace(target, trace)
            return true
        }
        return false
    }

    private fun runScenario(target: String) {
        val (record, snapshot) = newIndexer(target)
        val first = thread { record("A.kt", 3) }
        val second = thread { record("B.java", 5) }
        first.join()
        second.join()
        val (lines, files) = snapshot()
        val expectedFiles = mapOf("kt" to 1, "java" to 1)
        check(lines == 8L && files == expectedFiles) {
            "$MISMATCH: expected totalLines=8, filesByExtension=$expectedFiles; " +
                    "actual totalLines=$lines, filesByExtension=$files"
        }
    }

    private fun newIndexer(target: String): Pair<(String, Int) -> Unit, () -> Pair<Long, Map<String, Int>>> =
        when (target) {
            "given" -> {
                val indexer = GivenIndexer()
                indexer::record to { indexer.snapshot().let { it.totalLines to it.filesByExtension } }
            }
            else -> {
                val indexer = FixedIndexer()
                indexer::record to { indexer.snapshot().let { it.totalLines to it.filesByExtension } }
            }
        }

    private fun saveTrace(target: String, trace: String) {
        firstTrace = trace
        val file = File("build/race-proof/first-trace-$target.txt")
        file.parentFile.mkdirs()
        file.writeText(trace)
        println("First trace (${file.path}):")
        println(trace)
    }
}
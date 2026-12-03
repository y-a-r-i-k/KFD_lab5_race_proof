package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

private const val WARMUP = 5
private const val MEASUREMENTS = 7
private const val JOIN_TIMEOUT_MS = 60_000L

@Tag("benchmark")
class ThroughputTest {
    private class Variant(
        val name: String,
        val workers: Int,
        val create: () -> Pair<(String, Int) -> Unit, () -> Reference>,
    )

    private class Run(val millis: Double?, val result: Reference?)

    private val given = { workers: Int ->
        Variant("given/, $workers пот.", workers) {
            val indexer = GivenIndexer()
            indexer::record to { indexer.snapshot().let { Reference(it.totalLines, it.filesByExtension) } }
        }
    }

    private val fixed = { workers: Int ->
        Variant("fixed/, $workers пот.", workers) {
            val indexer = FixedIndexer()
            indexer::record to { indexer.snapshot().let { Reference(it.totalLines, it.filesByExtension) } }
        }
    }

    @Test
    fun measure() {
        val input = makeInput()
        val expected = sequentialReference(input)
        val variants = listOf(given(THREADS), fixed(THREADS), fixed(1))

        val check = runOnce(fixed(THREADS), input)
        assertEquals(expected.totalLines, check.result?.totalLines)
        assertEquals(expected.filesByExtension, check.result?.filesByExtension)

        repeat(WARMUP) { variants.forEach { runOnce(it, input) } }

        val times = variants.associateWith { mutableListOf<Double?>() }
        val wrong = variants.associateWith { 0 }.toMutableMap()
        repeat(MEASUREMENTS) {
            variants.forEach { variant ->
                val run = runOnce(variant, input)
                times.getValue(variant) += run.millis
                if (run.result != null && run.result != expected) wrong[variant] = wrong.getValue(variant) + 1
            }
        }

        val runtime = Runtime.getRuntime()
        println("Условия: ${runtime.availableProcessors()} доступных процессоров, " +
            "${System.getProperty("os.name")} ${System.getProperty("os.arch")}, JDK ${System.getProperty("java.version")}")
        println("Вход: $FILES элементов, SEED=$SEED; генерация вне замера")
        println("Прогрев: $WARMUP запусков каждого варианта; далее $MEASUREMENTS измерений, мс (варианты чередуются):")
        val medians = variants.associateWith { variant ->
            val values = times.getValue(variant)
            val finished = values.filterNotNull()
            val median = if (finished.size == values.size) median(finished) else null
            val line = values.joinToString(" ") { it?.let(::format) ?: "не завершился" }
            val spread = if (finished.isNotEmpty()) "; разброс ${format(finished.min())}–${format(finished.max())}" else ""
            println("${variant.name}: $line; медиана ${median?.let(::format) ?: "нет"}$spread; " +
                "неверных результатов: ${wrong.getValue(variant)}/$MEASUREMENTS")
            median
        }

        val tGiven = medians.getValue(variants[0])
        val tFixed = medians.getValue(variants[1])
        val tOne = medians.getValue(variants[2])
        if (tGiven != null && tFixed != null) {
            println("Изменение времени: (${format(tFixed)} − ${format(tGiven)}) / ${format(tGiven)} × 100% ≈ " +
                "${"%+.1f".format((tFixed - tGiven) / tGiven * 100)}%")
        }
        if (tOne != null && tFixed != null) {
            println("Масштабирование fixed/: t_1 / t_8 = ${format(tOne)} / ${format(tFixed)} ≈ ${"%.2f".format(tOne / tFixed)}")
        }
    }

    private fun runOnce(variant: Variant, input: List<List<Pair<String, Int>>>): Run {
        val (record, snapshot) = variant.create()
        val parts = if (variant.workers == 1) listOf(input.flatten()) else input
        val start = System.nanoTime()
        val workers = parts.map { part -> thread { part.forEach { (path, lines) -> record(path, lines) } } }
        workers.forEach { it.join(JOIN_TIMEOUT_MS) }
        val elapsed = (System.nanoTime() - start) / 1_000_000.0
        if (workers.any { it.isAlive }) return Run(null, null)
        return Run(elapsed, snapshot())
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    private fun format(value: Double) = "%.1f".format(value)
}

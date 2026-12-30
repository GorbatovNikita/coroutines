
package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread
import kotlin.system.measureNanoTime

class ThroughputTest {

    @Test
    fun compareThroughput() {
        val chunks = makeInput()
        val all = chunks.flatten()

        val oneChunk = listOf(all)

        val expectedLines = all.sumOf { it.second }.toLong()

        val expectedFiles = all
            .groupingBy { it.first.substringAfterLast('.') }
            .eachCount()

        val fixedCheck = runFixed(chunks)

        val fixedOneCheck = runFixed(oneChunk)

        check(fixedOneCheck.first == expectedLines) {
            "Incorrect single-thread totalLines: " +
                "expected=$expectedLines, actual=${fixedOneCheck.first}"
        }

        check(fixedOneCheck.second == expectedFiles) {
            "Incorrect single-thread filesByExtension: " +
                "expected=$expectedFiles, actual=${fixedOneCheck.second}"
        }

        check(fixedCheck.first == expectedLines) {
            "Incorrect totalLines: expected=$expectedLines, actual=${fixedCheck.first}"
        }

        check(fixedCheck.second == expectedFiles) {
            "Incorrect filesByExtension: expected=$expectedFiles, actual=${fixedCheck.second}"
        }

        val warmups = 3
        val samples = 5

        repeat(warmups) {
            runGiven(chunks)
            runFixed(chunks)
            runFixed(oneChunk)
        }

        val givenEight = mutableListOf<Double>()
        val fixedEight = mutableListOf<Double>()
        val fixedOne = mutableListOf<Double>()

        repeat(samples) { iteration ->
            if (iteration % 2 == 0) {
                givenEight += measureMillis {
                    runGiven(chunks)
                }

                fixedEight += measureMillis {
                    runFixed(chunks)
                }
            } else {
                fixedEight += measureMillis {
                    runFixed(chunks)
                }

                givenEight += measureMillis {
                    runGiven(chunks)
                }
            }

            fixedOne += measureMillis {
                runFixed(oneChunk)
            }
        }

        println()
        println("========== INDEXER BENCHMARK ==========")

        println(
            "OS: ${System.getProperty("os.name")} " +
                "${System.getProperty("os.version")}"
        )

        println("Architecture: ${System.getProperty("os.arch")}")
        println("JDK: ${System.getProperty("java.version")}")
        println(
            "Available processors: ${Runtime.getRuntime().availableProcessors()}"
        )

        println("Input: ${all.size} elements, SEED=$SEED")
        println("Workers: $THREADS")
        println("Warmups: $warmups")
        println("Measurements: $samples")

        printSummary("given/, 8 threads", givenEight)
        printSummary("fixed/, 8 threads", fixedEight)
        printSummary("fixed/, 1 thread", fixedOne)

        val givenMedian = median(givenEight)
        val fixedEightMedian = median(fixedEight)
        val fixedOneMedian = median(fixedOne)

        val change =
            (fixedEightMedian - givenMedian) / givenMedian * 100.0

        val scaling = fixedOneMedian / fixedEightMedian

        println(
            "Change fixed vs given: %.2f%%".format(change)
        )

        println(
            "Scaling fixed (t1 / t8): %.2fx".format(scaling)
        )

        println("=======================================")
    }

    private fun runGiven(
        chunks: List<List<Pair<String, Int>>>
    ): Pair<Long, Map<String, Int>> {
        val indexer = GivenIndexer()

        runWorkers(chunks) { (path, lines) ->
            indexer.record(path, lines)
        }

        val result = indexer.snapshot()

        return result.totalLines to result.filesByExtension
    }

    private fun runFixed(
        chunks: List<List<Pair<String, Int>>>
    ): Pair<Long, Map<String, Int>> {
        val indexer = FixedIndexer()

        runWorkers(chunks) { (path, lines) ->
            indexer.record(path, lines)
        }

        val result = indexer.snapshot()

        return result.totalLines to result.filesByExtension
    }

    private fun runWorkers(
        chunks: List<List<Pair<String, Int>>>,
        action: (Pair<String, Int>) -> Unit
    ) {
        val workers = chunks.map { chunk ->
            thread {
                chunk.forEach(action)
            }
        }

        workers.forEach { it.join() }
    }

    private fun measureMillis(block: () -> Unit): Double {
        return measureNanoTime(block) / 1_000_000.0
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun printSummary(
        label: String,
        values: List<Double>
    ) {
        println(
            "$label (ms): " +
                values.joinToString(" ") { "%.3f".format(it) } +
                "; median=%.3f; range=%.3f..%.3f".format(
                    median(values),
                    values.minOrNull()!!,
                    values.maxOrNull()!!
                )
        )
    }
}

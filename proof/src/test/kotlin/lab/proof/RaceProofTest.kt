
package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.jetbrains.lincheck.Lincheck
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

@Tag("race-proof")
class RaceProofTest {

    private var firstTrace: String? = null

    @Test
    fun checkTarget() {
        val target = requireNotNull(System.getProperty("kfd.target"))

        require(target == "given" || target == "fixed") {
            "Unknown target: $target"
        }

        val failures = when (target) {
            "given" -> (1..100).count {
                givenDefectReproduced()
            }

            "fixed" -> (1..100).count {
                fixedDefectReproduced()
            }

            else -> error("Unknown target: $target")
        }

        println("RACE-PROOF: $failures/100 runs failed on $target/")

        if (target == "given") {
            assertTrue(
                failures >= 90,
                "Expected at least 90 failures, got $failures"
            )
        } else {
            assertEquals(
                0,
                failures,
                "Fixed implementation must have no failures"
            )
        }
    }

    private fun givenDefectReproduced(): Boolean {
        try {
            Lincheck.runConcurrentTest {
                val indexer = GivenIndexer()

                runScenario(
                    record = indexer::record,
                    snapshot = {
                        val result = indexer.snapshot()
                        result.totalLines to result.filesByExtension
                    }
                )
            }

            return false
        } catch (failure: Throwable) {
            val trace = failure.stackTraceToString()

            val isLincheckFailure =
                failure.javaClass.simpleName == "LincheckAssertionError"

            val isOurCheck =
                trace.contains("INDEXER_STATS_MISMATCH")

            val hasTrace =
                trace.contains("trace", ignoreCase = true) ||
                    trace.contains("interleaving", ignoreCase = true)

            if (!isLincheckFailure || !isOurCheck || !hasTrace) {
                throw failure
            }

            if (firstTrace == null) {
                firstTrace = trace
                println("FIRST RACE TRACE (given):\n$trace")
            }

            return true
        }
    }

    private fun fixedDefectReproduced(): Boolean {
        val indexer = FixedIndexer()

        val first = thread {
            indexer.record("A.kt", 3)
        }

        val second = thread {
            indexer.record("B.java", 5)
        }

        first.join()
        second.join()

        val result = indexer.snapshot()

        return result.totalLines != 8L ||
            result.filesByExtension != mapOf(
                "kt" to 1,
                "java" to 1
            )
    }

    private fun runScenario(
        record: (String, Int) -> Unit,
        snapshot: () -> Pair<Long, Map<String, Int>>
    ) {
        val first = thread {
            record("A.kt", 3)
        }

        val second = thread {
            record("B.java", 5)
        }

        first.join()
        second.join()

        val actual = snapshot()

        check(
            actual.first == 8L &&
                actual.second == mapOf("kt" to 1, "java" to 1)
        ) {
            "INDEXER_STATS_MISMATCH: " +
                "expected=(totalLines=8, filesByExtension={kt=1, java=1}), " +
                "actual=(totalLines=${actual.first}, filesByExtension=${actual.second})"
        }
    }
}

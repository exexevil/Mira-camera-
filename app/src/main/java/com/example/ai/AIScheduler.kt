package com.example.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class AIPriority {
    P0_CAPTURE_SAVE,
    P1_INTERACTIVE_EDITOR,
    P2_DOCUMENT_SCAN,
    P3_POST_CAPTURE_AI,
    P4_BACKGROUND_INDEX,
}

data class SchedulerMetrics(
    val activeJobs: Int = 0,
    val completedJobs: Long = 0L,
    val failedJobs: Long = 0L,
    val lastTaskName: String = "Idle",
    val lastDurationMs: Long = 0L,
    val peakDurationMs: Long = 0L,
)

/**
 * Bounded concurrency scheduler ensuring camera capture saving (P0) never waits behind
 * heavy background AI enhancement (P3) or indexing/export tasks (P4).
 * Always rethrows [CancellationException] so structured concurrency stays intact.
 */
object AIScheduler {
    private val heavyAiGate = Semaphore(permits = 1)
    private val backgroundGate = Semaphore(permits = 1)

    private val _metrics = MutableStateFlow(SchedulerMetrics())
    val metrics: StateFlow<SchedulerMetrics> = _metrics.asStateFlow()

    suspend fun <T> runPrioritized(
        priority: AIPriority,
        taskName: String,
        dispatcher: CoroutineDispatcher = if (priority == AIPriority.P0_CAPTURE_SAVE) Dispatchers.IO else Dispatchers.Default,
        block: suspend () -> T,
    ): T {
        val gate: Semaphore? = when (priority) {
            AIPriority.P0_CAPTURE_SAVE -> null
            AIPriority.P1_INTERACTIVE_EDITOR,
            AIPriority.P2_DOCUMENT_SCAN,
            AIPriority.P3_POST_CAPTURE_AI,
            -> heavyAiGate
            AIPriority.P4_BACKGROUND_INDEX -> backgroundGate
        }
        val execute: suspend () -> T = {
            val startedNs = System.nanoTime()
            _metrics.update { it.copy(activeJobs = it.activeJobs + 1, lastTaskName = taskName) }
            try {
                val result = withContext(dispatcher) { block() }
                val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                _metrics.update { curr ->
                    curr.copy(
                        activeJobs = (curr.activeJobs - 1).coerceAtLeast(0),
                        completedJobs = curr.completedJobs + 1L,
                        lastTaskName = taskName,
                        lastDurationMs = elapsedMs,
                        peakDurationMs = maxOf(curr.peakDurationMs, elapsedMs),
                    )
                }
                result
            } catch (ce: CancellationException) {
                _metrics.update { it.copy(activeJobs = (it.activeJobs - 1).coerceAtLeast(0)) }
                throw ce
            } catch (t: Throwable) {
                _metrics.update { curr ->
                    curr.copy(
                        activeJobs = (curr.activeJobs - 1).coerceAtLeast(0),
                        failedJobs = curr.failedJobs + 1L,
                        lastTaskName = "$taskName (err)",
                    )
                }
                throw t
            }
        }
        return if (gate != null) gate.withPermit { execute() } else execute()
    }

    fun recordDirectDuration(taskName: String, durationMs: Long) {
        _metrics.update { curr ->
            curr.copy(
                completedJobs = curr.completedJobs + 1L,
                lastTaskName = taskName,
                lastDurationMs = durationMs.coerceAtLeast(0L),
                peakDurationMs = maxOf(curr.peakDurationMs, durationMs.coerceAtLeast(0L)),
            )
        }
    }
}

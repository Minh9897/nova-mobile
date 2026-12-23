package com.nova.mobile.render

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs async work off the UI thread and guarantees that only the newest request
 * can deliver its result; stale background work never replaces newer edits.
 */
class LatestRequestRunner<T>(
    private val scope: CoroutineScope,
    private val workDispatcher: CoroutineDispatcher,
    private val resultContext: kotlin.coroutines.CoroutineContext,
) {
    private var job: Job? = null
    private var generation = 0L

    fun submit(
        compute: suspend () -> T,
        onResult: (T) -> Unit,
        onError: (Throwable) -> Unit = {},
    ) {
        val token = ++generation
        job?.cancel()
        job = scope.launch {
            val result = runCatching { withContext(workDispatcher) { compute() } }
            withContext(resultContext) {
                if (token == generation) {
                    result.fold(
                        onSuccess = { onResult(it) },
                        onFailure = { if (it !is kotlinx.coroutines.CancellationException) onError(it) },
                    )
                }
            }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
    }
}

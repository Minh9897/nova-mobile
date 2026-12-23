package com.nova.mobile

import com.nova.mobile.render.LatestRequestRunner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LatestRequestRunnerTest {
    @Test fun staleBackgroundWorkNeverReplacesNewerEdits() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val runner = LatestRequestRunner<String>(this, dispatcher, dispatcher)
        val delivered = mutableListOf<String>()
        val gate = CompletableDeferred<String>()
        runner.submit(compute = { gate.await() }, onResult = { delivered += it })
        runner.submit(compute = { "newer-edit" }, onResult = { delivered += it })
        advanceUntilIdle()
        assertEquals(listOf("newer-edit"), delivered)
        gate.complete("stale-edit")
        advanceUntilIdle()
        assertEquals(listOf("newer-edit"), delivered)
    }

    @Test fun cancellationPreventsDelivery() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val runner = LatestRequestRunner<String>(this, dispatcher, dispatcher)
        val delivered = mutableListOf<String>()
        runner.submit(compute = { "old" }, onResult = { delivered += it })
        runner.cancel()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), delivered)
    }
}

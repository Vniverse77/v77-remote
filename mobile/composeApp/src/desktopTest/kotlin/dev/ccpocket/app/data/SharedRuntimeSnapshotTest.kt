package dev.ccpocket.app.data

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regression test for the headless Android `START_STICKY` restart bug:
 * without an Activity (`setContent`), Compose's `GlobalSnapshotManager` never starts, so [SharedRuntime.ensure]
 * must flush global snapshot writes itself for `snapshotFlow` collectors to wake up.
 */
class SharedRuntimeSnapshotTest {
    @AfterTest
    fun tearDown() {
        SharedRuntime.shutdown()
    }

    @Test
    fun ensureFlushesSnapshotWritesWithoutComposeFrameClock() = runBlocking {
        SharedRuntime.ensure(
            dispatcher = Dispatchers.Default,
            snapshotDispatcher = Dispatchers.Default,
        )
        val state = mutableStateOf(0)
        val seen = mutableListOf<Int>()
        val collector = launch(Dispatchers.Default) {
            snapshotFlow { state.value }.take(2).toList(seen)
        }
        withTimeout(3_000) {
            while (seen.isEmpty()) kotlinx.coroutines.delay(10)
            state.value = 42
            collector.join()
        }
        assertEquals(listOf(0, 42), seen)
    }
}

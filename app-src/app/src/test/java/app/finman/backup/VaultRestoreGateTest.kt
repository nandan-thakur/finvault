package app.finman.backup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultRestoreGateTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @After fun clear() { if (!VaultRestoreGate.busy) VaultRestoreGate.acknowledge() }
    @Test(timeout = 5000) fun waitsForUiDisposalAndQueuedQueriesBeforeReplacement() {
        val queryInside = CountDownLatch(1); val releaseQuery = CountDownLatch(1)
        val replaced = CountDownLatch(1); val pool = Executors.newSingleThreadExecutor()
        VaultRestoreGate.attachUi()
        var detached = false
        try {
            VaultQueryExecutor.execute { queryInside.countDown(); releaseQuery.await() }
            assertTrue(queryInside.await(1, TimeUnit.SECONDS))
            val result = pool.submit { VaultRestoreGate.replacing(context) { replaced.countDown() } }
            val deadline = System.nanoTime() + 1_000_000_000L
            while (!VaultRestoreGate.busy && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue(VaultRestoreGate.busy)
            assertEquals(1, replaced.count)
            VaultRestoreGate.detachUi(); detached = true
            assertFalse(replaced.await(100, TimeUnit.MILLISECONDS))
            releaseQuery.countDown()
            result.get(2, TimeUnit.SECONDS)
            assertEquals(0, replaced.count)
            assertEquals(VaultRestoreGate.State.Complete, VaultRestoreGate.state.value)
            assertFalse(VaultRestoreGate.replacing)
        } finally {
            if (!detached) VaultRestoreGate.detachUi()
            releaseQuery.countDown(); pool.shutdownNow()
        }
    }
    @Test fun noUiOwnerLeavesHeadlessCallerIdleAfterSuccessOrFailure() {
        assertEquals(42, VaultRestoreGate.replacing(context) { 42 })
        assertEquals(VaultRestoreGate.State.Idle, VaultRestoreGate.state.value)
        try { VaultRestoreGate.replacing<Unit>(context) { error("synthetic failure") }; fail("must fail") }
        catch (_: IllegalStateException) { }
        assertEquals(VaultRestoreGate.State.Idle, VaultRestoreGate.state.value)
        assertFalse(VaultRestoreGate.replacing)
    }
}

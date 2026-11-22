package app.finman.backup

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class BackupOperationsTest {
    @Test(timeout = 5000) fun concurrentOperationsCannotEnterTogether() {
        val pool = Executors.newFixedThreadPool(2)
        val firstInside = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val secondInside = CountDownLatch(1)
        try {
            val first = pool.submit { BackupOperations.exclusive { firstInside.countDown(); releaseFirst.await() } }
            assertTrue(firstInside.await(2, TimeUnit.SECONDS))
            val second = pool.submit { secondStarted.countDown(); BackupOperations.exclusive { secondInside.countDown() } }
            assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
            assertFalse(secondInside.await(100, TimeUnit.MILLISECONDS))
            releaseFirst.countDown()
            first.get(2, TimeUnit.SECONDS); second.get(2, TimeUnit.SECONDS)
            assertEquals(0, secondInside.count)
        } finally { releaseFirst.countDown(); pool.shutdownNow() }
    }
    @Test fun sameThreadCanCallNestedOperations() {
        assertEquals(42, BackupOperations.exclusive { BackupOperations.exclusive { 42 } })
    }
    @Test(timeout = 5000) fun failureReleasesOwnerForAnotherThread() {
        try { BackupOperations.exclusive<Unit> { error("synthetic failure") }; fail("must fail") }
        catch (_: IllegalStateException) { }
        val pool = Executors.newSingleThreadExecutor()
        try { assertEquals(42, pool.submit<Int> { BackupOperations.exclusive { 42 } }.get(2, TimeUnit.SECONDS)) }
        finally { pool.shutdownNow() }
    }
}

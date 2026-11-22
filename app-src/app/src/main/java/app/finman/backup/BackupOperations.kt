package app.finman.backup

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** One in-process operation owns vault backup/restore staging at a time.
 * Blocking by design: use from an IO thread, never hold across a suspension.
 * This excludes backup jobs from one another, not arbitrary Room consumers. */
internal object BackupOperations {
    private val lock = ReentrantLock(true)
    fun <T> exclusive(block: () -> T): T = lock.withLock(block)
    fun ifIdle(block: () -> Unit): Boolean {
        if (!lock.tryLock()) return false
        try { block(); return true } finally { lock.unlock() }
    }
}

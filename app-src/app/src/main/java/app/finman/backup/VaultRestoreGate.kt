package app.finman.backup

import android.content.Context
import app.finman.autofill.AutofillSession
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI disposal and query-drain fence for the short live-file replacement.
 * BackupOperations already excludes other backup jobs. This separate fence
 * removes Room UI consumers before close; a timeout stops before replacement. */
internal object VaultRestoreGate {
    sealed interface State {
        data object Idle : State
        data object Working : State
        data object Complete : State
        data class Failed(val message: String) : State
    }
    private val monitor = Object()
    private var owners = 0
    private val generation = java.util.concurrent.atomic.AtomicLong()
    val epoch: Long get() = generation.get()
    @Volatile var replacing = false
        private set
    private val mutableState = MutableStateFlow<State>(State.Idle)
    val state = mutableState.asStateFlow()
    val busy get() = mutableState.value == State.Working
    fun attachUi() = synchronized(monitor) { owners++ }
    fun detachUi() = synchronized(monitor) { owners--; monitor.notifyAll() }
    fun acknowledge() { check(!busy); mutableState.value = State.Idle }

    fun <T> replacing(context: Context, block: () -> T): T {
        val hasUi = synchronized(monitor) { owners > 0 }
        check(mutableState.value == State.Idle) { "Finish the previous restore screen before starting another restore." }
        generation.incrementAndGet()
        mutableState.value = State.Working
        AutofillSession.invalidate(context)
        try {
            val deadline = System.nanoTime() + 20_000_000_000L
            synchronized(monitor) {
                while (owners > 0) {
                    check(System.nanoTime() < deadline) { "Could not pause the vault screen safely. Nothing was replaced. Close other FinVault screens and retry." }
                    monitor.wait(100)
                }
            }
            check(VaultQueryExecutor.awaitIdle(deadline)) { "Vault queries are still finishing. Nothing was replaced. Please retry." }
            replacing = true
            FileVault.wipeCache(context)
            val result = block()
            replacing = false
            mutableState.value = if (hasUi) State.Complete else State.Idle
            return result
        } catch (failure: Throwable) {
            replacing = false
            mutableState.value = if (hasUi) State.Failed(failure.message ?: "Restore stopped. Please retry.") else State.Idle
            throw failure
        } finally { replacing = false }
    }
}

/** Both Room executors use this accounting wrapper, so disposal is followed
 * by actual queued/running query completion rather than an arbitrary sleep. */
internal object VaultQueryExecutor : Executor {
    private val executor = Executors.newFixedThreadPool(4)
    private val monitor = Object()
    private var pending = 0
    override fun execute(command: Runnable) {
        synchronized(monitor) { pending++ }
        try {
            executor.execute {
                try { command.run() }
                finally { synchronized(monitor) { pending--; monitor.notifyAll() } }
            }
        } catch (failure: Throwable) {
            synchronized(monitor) { pending--; monitor.notifyAll() }
            throw failure
        }
    }
    fun awaitIdle(deadlineNanos: Long): Boolean = synchronized(monitor) {
        while (pending > 0) {
            if (System.nanoTime() >= deadlineNanos) return false
            monitor.wait(100)
        }
        true
    }
}

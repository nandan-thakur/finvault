package app.finman.autofill

import android.content.Context
import android.os.SystemClock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal const val EXTRA_SAVE_TOKEN = "app.finman.autofill.SAVE_TOKEN"

/** MainActivity is exported, so Intent extras alone are not a trusted save
 * request. Values stay in process memory and a random, one-use token links
 * the real system-service request to the confirmation UI. */
internal object AutofillSaveRequests {
    data class Request(val title: String, val username: String, val password: String,
        val domain: String, val updateId: Long, val origin: AutofillOrigin,
        val expires: Long = SystemClock.elapsedRealtime() + 300_000L,
        val epoch: Long = app.finman.backup.VaultRestoreGate.epoch,
        val updateScope: String? = null)
    private val requests = ConcurrentHashMap<String, Request>()
    fun put(request: Request): String {
        requests.entries.removeIf { it.value.expires <= SystemClock.elapsedRealtime() }
        if (requests.size >= 32) requests.entries.minByOrNull { it.value.expires }?.key?.let(requests::remove)
        return UUID.randomUUID().toString().also { requests[it] = request }
    }
    fun valid(context: Context, request: Request): Boolean = request.epoch == app.finman.backup.VaultRestoreGate.epoch && request.expires > SystemClock.elapsedRealtime() &&
        AutofillTrust.origin(context, request.origin.packageName, request.origin.host) == request.origin
    fun canUpdate(context: Context, request: Request, entry: app.finman.data.PasswordEntry): Boolean {
        val scope = "login:${entry.id}:${entry.createdAt}:${entry.url}"
        return request.updateId == entry.id && request.updateScope == scope &&
            AutofillTrust.approved(context, request.origin, scope)
    }
    fun take(context: Context, token: String): Request? = requests.remove(token)?.takeIf { valid(context, it) }
}

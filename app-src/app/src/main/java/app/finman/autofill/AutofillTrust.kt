package app.finman.autofill

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

/** A local approval pins the actual requesting package AND current signing
 * certificate set, one web origin (if present), and one selected vault item.
 * It is consent to that pairing, not proof of website ownership. */
internal data class AutofillOrigin(val packageName: String, val signers: String, val host: String?) {
    fun grantKey(item: String): String = digest("v1\u0000$packageName\u0000$signers\u0000${host.orEmpty()}\u0000$item")
}

internal fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal object AutofillTrust {
    private const val PREFS = "finman_autofill_approvals"
    fun origin(context: Context, pkg: String, webHost: String?): AutofillOrigin? = runCatching {
        require(pkg.isNotBlank())
        val canonical = webHost?.let { canonicalWebHost(it) ?: return null }
        val info = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        val certificates = info.signingInfo?.apkContentsSigners.orEmpty()
        require(certificates.isNotEmpty())
        val hashes = certificates.map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString("") { "%02x".format(it) }
        }.sorted().joinToString(":")
        AutofillOrigin(pkg, hashes, canonical)
    }.getOrNull()
    fun approved(context: Context, origin: AutofillOrigin, item: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(origin.grantKey(item), false)
    fun approve(context: Context, origin: AutofillOrigin, item: String) {
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(origin.grantKey(item), true).commit()) {
            "Could not save the autofill approval."
        }
    }
    fun clear(context: Context) {
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
            "Could not clear autofill approvals."
        }
    }
}
